#!/usr/bin/env python3
"""Checks the language packs (translations/<lang>.json) for upload to the `languages` release (one for every language).

Each pack is checked against res/values/strings.xml: every name it has is one of the app's, and every translation has
the English's placeholders (%1$s, %2$d …; a plural's "one" may leave out the count, as English's does). Then it's
rewritten in one fixed form (sorted, so a change shows as just that in a diff), and its size is put in Languages.ALL
(data/Languages.kt). A new language is added there by hand. A fix to a language is that file replaced in the release:
every version of the app downloads whatever's there.

usage: scripts/build_language_packs.py          (then: gh release upload languages translations/<lang>.json --clobber)
"""
import glob, json, os, re, sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res/values/strings.xml")
KT = os.path.join(ROOT, "app/src/main/java/com/jlees/miweather/data/Languages.kt")
PH = re.compile(r"%(\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfx]")


def unescape(s):  # Android's resource escapes, as getString hands the text back
    s = s or ""
    # (a value in plain quotes keeps its spaces; an escaped quote at either end is the text's own, not that)
    if len(s) > 1 and s.startswith('"') and s.endswith('"') and not s.endswith('\\"'): s = s[1:-1]
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), s)


def placeholders(s):
    return sorted(PH.findall(s.replace("%%", "")))


def english():
    root = ET.parse(RES).getroot()
    strings = {e.get("name"): unescape("".join(e.itertext())) for e in root.iter("string")}
    plurals = {e.get("name"): {i.get("quantity"): unescape("".join(i.itertext())) for i in e.iter("item")} for e in root.iter("plurals")}
    return strings, plurals


def check(path, strings, plurals):
    pack = json.load(open(path, encoding="utf-8"))
    bad = []
    for k, v in pack["strings"].items():
        if k not in strings: bad.append(f"{k}: not in strings.xml")
        elif placeholders(v) != placeholders(strings[k]): bad.append(f"{k}: placeholders {placeholders(v)} ≠ English {placeholders(strings[k])}")
    for k, forms in pack["plurals"].items():
        if k not in plurals: bad.append(f"{k}: not a plural in strings.xml"); continue
        want = set(placeholders(plurals[k]["other"]))
        for f, v in forms.items():
            got = set(placeholders(v))
            if not got <= want or (f != "one" and got != want): bad.append(f"{k}#{f}: placeholders {sorted(got)} ≠ English {sorted(want)}")
        if "other" not in forms: bad.append(f"{k}: no 'other' form")
    # a string's spaces at either end join it to the next (" and ", ", easing by …"): kept as English has them, except in
    # languages written without spaces between words (Japanese, Chinese), whose pieces join without them
    if pack["lang"].split("-")[0] not in ("ja", "zh"):
        def edges(t): return (len(t) - len(t.lstrip(" ")), len(t) - len(t.rstrip(" ")))
        for k, v in pack["strings"].items():
            if k in strings and v.strip(" ") and edges(v) != edges(strings[k]): bad.append(f"{k}: spaces at its ends differ from the English")
    # date patterns (java.time): quotes balanced, and only pattern letters outside them (a bad one falls back to English
    # in the app, but should never ship); WordsTest formats each one for real
    for k in ("h_mm_a", "mmm_d", "mmm_d_yyyy", "eeee_mmmm_d"):
        v = pack["strings"].get(k)
        if v is None: continue
        bare = re.sub(r"'[^']*'", "", v.replace("''", ""))
        if "'" in bare or re.search(r"[A-Za-z]", re.sub(r"[GuyDMLdQqYwWEecFaBhKkHmsSAnNVvzOXxZ]", "", bare)):
            bad.append(f"{k}: '{v}' isn't a date pattern")
    return pack, bad


def main():
    strings, plurals = english()
    kt = open(KT, encoding="utf-8").read()
    failed = False
    for path in sorted(glob.glob(os.path.join(ROOT, "translations/*.json"))):
        pack, bad = check(path, strings, plurals)
        code = pack["lang"]
        missing = len(strings) - 1 - len(pack["strings"])  # (app_name stays as it is)
        if bad:
            failed = True
            print(f"{code}: {len(bad)} problems\n  " + "\n  ".join(bad))
            continue
        data = (json.dumps(pack, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
        open(path, "wb").write(data)
        kb = max(1, round(len(data) / 1024))
        kt, n = re.subn(rf'Lang\("{code}", ("[^"]*", "[^"]*"), \d+\)', rf'Lang("{code}", \1, {kb})', kt)
        if not n:
            failed = True
            print(f'{code}: add Lang("{code}", "<its name in itself>", "<its name in English>", {kb}) to Languages.ALL')
        print(f"{code}: ok, {kb} KB" + (f", {missing} strings left in English" if missing > 0 else ""))
    open(KT, "w", encoding="utf-8").write(kt)
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
