// Feedback on GitHub: the addresses of the app's issue forms (.github/ISSUE_TEMPLATE), with what the app already knows
// filled in (its version), so reports say what they were made on. Each form tags its issues (bug, enhancement). Nothing
// is sent until the person submits the form on GitHub themselves. (From the mi-brand skill's scaffold/feedback.)
package com.jlees.miweather.logic

import java.net.URLEncoder

object Feedback {
    const val REPO = "https://github.com/mi-app-hub/mi-weather"

    fun bugReport(version: String) = issueForm("bug_report.yml", "version" to version)
    fun featureRequest(version: String) = issueForm("feature_request.yml", "version" to version)
    fun languageRequest(version: String) = issueForm("language_request.yml", "version" to version)

    /** A new issue from form [template], with [fields] (form field id → value) filled in; blank ones left out. */
    fun issueForm(template: String, vararg fields: Pair<String, String?>): String =
        "$REPO/issues/new?template=$template" + fields.filter { !it.second.isNullOrBlank() }
            .joinToString("") { (k, v) -> "&$k=" + URLEncoder.encode(v, "UTF-8").replace("+", "%20") }
}
