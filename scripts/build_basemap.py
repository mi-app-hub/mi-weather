#!/usr/bin/env python3
"""Packs Natural Earth's world map (public domain, naturalearthdata.com) into the radar's offline map files:

    medium.bin  (1:50m)  bundled with the app: app/src/main/assets/basemap/medium.bin
    fine.bin    (1:10m)  the optional download (Settings > Radar > Offline Map), put on the GitHub release it's fetched from

Each holds land, lakes, rivers, country borders, state and province lines, and cities (each polygon its own shape, so
only those on screen are drawn); the detailed one also its minor islands (with the land), North America's and Europe's
smaller lakes (with the lakes) and rivers, towns' built-up areas, and roads; in Web Mercator (the map's own
projection), coordinates quantized to 2^22 across the world (about 10 m at the equator: finer than the data) and stored
as zigzag-varint steps, so each file is a few times smaller than the GeoJSON. Run it rarely, by hand:

    python3 -I scripts/build_basemap.py /path/to/an/empty/download/folder

The format (little-endian), read by app/.../radar/Basemap.kt; keep the two in step:
    "MIBM", version u8 (2), layer count u8
    per layer: kind u8 (0 land, 1 lakes, 2 rivers, 3 borders, 4 states, 5 cities, 6 built-up areas, 7 main roads,
               8 other roads, 9 smaller rivers), feature count varint; a reader skips the kinds it doesn't know
      shapes: per feature: bounding box (4 varints: x0 y0 x1 y1), part count varint, per part: point count varint,
              then the points as zigzag-varint steps from the previous (x then y; the first from 0,0)
      cities: per city: x varint, y varint, rank u8 (0 most important … 10), then four texts, each a length varint and
              UTF-8: its name, its state or province, its country, its country's two-letter code (for place search)
"""
import json, math, os, subprocess, sys

BASE = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/"
# per kind: Natural Earth's files (each layer's features in one), and which features of them (None: all)
LAYERS = [(0, ["land"], None), (1, ["lakes"], None), (2, ["rivers_lake_centerlines"], None),
          (3, ["admin_0_boundary_lines_land"], None), (4, ["admin_1_states_provinces_lines"], None),
          (5, ["populated_places_simple"], None)]
MAIN_ROADS = {"Major Highway", "Beltway", "Bypass"}
# the detailed map's more (only 1:10m has them): the islands and lakes too small for the main files go with them
DETAILED = {0: ["land", "minor_islands"], 1: ["lakes", "lakes_north_america", "lakes_europe"]}
EXTRA = [(6, ["urban_areas"], None),
         (7, ["roads"], lambda p: p.get("type") in MAIN_ROADS),
         (8, ["roads"], lambda p: p.get("featurecla") != "Ferry" and p.get("type") not in MAIN_ROADS),
         (9, ["rivers_north_america", "rivers_europe"], None)]
Q = 1 << 22
OUT = {"50m": os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "basemap", "medium.bin"),
       "10m": os.path.join(os.path.dirname(__file__), "..", "build", "basemap", "fine.bin")}


def varint(n, out):
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out.append(b | 0x80)
        else:
            out.append(b)
            return


def zz(n):
    return (n << 1) ^ (n >> 63)


def project(lon, lat):
    lat = max(-85.05, min(85.05, lat))
    x = (lon + 180) / 360
    y = (1 - math.log(math.tan(math.radians(lat)) + 1 / math.cos(math.radians(lat))) / math.pi) / 2
    return min(Q - 1, max(0, int(x * Q))), min(Q - 1, max(0, int(y * Q)))


def parts_of(geom):
    t, c = geom["type"], geom["coordinates"]
    if t == "Polygon":
        return c
    if t == "MultiPolygon":
        return [ring for poly in c for ring in poly]
    if t == "LineString":
        return [c]
    if t == "MultiLineString":
        return c
    return []


def pieces(geom):
    """A geometry as the shapes it's drawn as: each polygon of a multipolygon on its own (an island, a continent, with
    its own holes), so only those on screen are drawn; a line or multiline whole."""
    if geom["type"] == "MultiPolygon":
        return [{"type": "Polygon", "coordinates": poly} for poly in geom["coordinates"]]
    return [geom]


def pack_shapes(features, out):
    shapes = []
    for g in (piece for f in features if f.get("geometry") for piece in pieces(f["geometry"])):
        parts = []
        for p in parts_of(g):
            pts = [project(lon, lat) for lon, lat, *_ in p]
            # consecutive duplicates (after quantizing) carry nothing
            pts = [q for i, q in enumerate(pts) if i == 0 or q != pts[i - 1]]
            if len(pts) >= 2:
                parts.append(pts)
        if parts:
            shapes.append(parts)
    varint(len(shapes), out)
    for parts in shapes:
        xs = [x for p in parts for x, _ in p]
        ys = [y for p in parts for _, y in p]
        for v in (min(xs), min(ys), max(xs), max(ys)):
            varint(v, out)
        varint(len(parts), out)
        px = py = 0
        for p in parts:
            varint(len(p), out)
            for x, y in p:
                varint(zz(x - px), out)
                varint(zz(y - py), out)
                px, py = x, y


def pack_cities(features, out):
    cities = []
    for f in features:
        p = f.get("properties", {})
        g = f.get("geometry") or {}
        if g.get("type") != "Point" or not p.get("name"):
            continue
        lon, lat = g["coordinates"][:2]
        rank = int(p.get("scalerank") if p.get("scalerank") is not None else 10)
        cities.append((rank, -(p.get("pop_max") or 0), p["name"], lon, lat, p.get("adm1name") or "", p.get("adm0name") or "", p.get("iso_a2") or ""))
    cities.sort()  # most important first: drawn in that order, so the big names win the space
    varint(len(cities), out)
    for rank, _, name, lon, lat, region, country, cc in cities:
        x, y = project(lon, lat)
        varint(x, out)
        varint(y, out)
        out.append(max(0, min(10, rank)))
        for text in (name, region, country, "" if cc == "-99" else cc):
            b = text.encode("utf-8")
            varint(len(b), out)
            out.extend(b)


def main():
    if len(sys.argv) < 2:
        sys.exit("usage: build_basemap.py <empty folder for the downloads>")
    work = sys.argv[1]
    os.makedirs(work, exist_ok=True)
    for scale, dest in OUT.items():
        layers = LAYERS if scale == "50m" else [(k, DETAILED.get(k, names), keep) for k, names, keep in LAYERS] + EXTRA
        out = bytearray(b"MIBM")
        out += bytes([2, len(layers)])
        for kind, names, keep in layers:
            features = []
            for name in names:
                path = os.path.join(work, f"ne_{scale}_{name}.geojson")
                if not os.path.exists(path):
                    # (through curl: it uses the system's certificates, which some Python installs lack)
                    subprocess.run(["curl", "-sS", "--fail", "-L", "-o", path, BASE + f"ne_{scale}_{name}.geojson"], check=True)
                with open(path, encoding="utf-8") as f:
                    features += [x for x in json.load(f)["features"] if keep is None or keep(x.get("properties") or {})]
            out.append(kind)
            (pack_cities if kind == 5 else pack_shapes)(features, out)
            print(f"{scale} {'+'.join(names)} ({kind}): {len(features)} features, file now {len(out) // 1024} KB")
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        with open(dest, "wb") as f:
            f.write(out)
        print(f"{scale} -> {os.path.normpath(dest)} ({len(out) / 1048576:.1f} MB)")


if __name__ == "__main__":
    main()
