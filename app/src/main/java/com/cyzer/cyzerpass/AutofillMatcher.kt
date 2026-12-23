package com.cyzer.cyzerpass

/**
 * Decides which saved logins may be offered to an autofill request.
 *
 * Matching is anchored to the per-entry [PasswordEntry.website] (a domain such as `example.com`,
 * or an Android package id such as `com.example.app`), never to the free-text title or to an app's
 * display label, both of which an attacker can choose. A web request matches when its host equals
 * the entry's domain or is a true subdomain of it (`login.example.com` for `example.com`, but
 * neither `notexample.com` nor `example.com.evil.net`). An app request matches only when the
 * package id is identical.
 */
object AutofillMatcher {

    private val SCHEME = Regex("^[a-z][a-z0-9+.-]*://")
    private val DOMAIN = Regex("^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$")
    private val PACKAGE = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")

    /** Lower-cased host (or package id) from user input or a request; empty when unusable. */
    fun normalizeSite(raw: String?): String {
        var s = raw?.trim()?.lowercase().orEmpty()
        if (s.isEmpty() || s.any { it.isWhitespace() }) return ""
        s = s.replace(SCHEME, "")
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfter('@')
        s = s.replace(Regex(":\\d+$"), "")
        s = s.removePrefix("www.").trimEnd('.')
        return s
    }

    private fun isDomain(site: String) = DOMAIN.matches(site)

    private fun isPackageId(site: String) = PACKAGE.matches(site)

    /** True when [site] (already normalized) is something this matcher can compare against. */
    fun isUsableSite(site: String): Boolean = isDomain(site) || isPackageId(site)

    /**
     * Schema-3 migration helper: titles of pre-3 entries that are plainly a domain (for example
     * "github.com") become their website. Anything else stays empty, so it no longer autofills until
     * the user adds a website.
     */
    fun inferWebsiteFromTitle(title: String): String {
        val site = normalizeSite(title)
        return if (isDomain(site)) site else ""
    }

    /** The website to store for an entry created from an autofill save request. */
    fun siteForRequest(webDomain: String?, appPackage: String?): String {
        val web = normalizeSite(webDomain)
        if (web.isNotEmpty() && isDomain(web)) return web
        val pkg = normalizeSite(appPackage)
        return if (isPackageId(pkg)) pkg else ""
    }

    fun matches(entry: PasswordEntry, webDomain: String?, appPackage: String?): Boolean {
        if (!entry.isLogin) return false
        val site = normalizeSite(entry.website)
        if (site.isEmpty() || !isUsableSite(site)) return false

        val host = normalizeSite(webDomain)
        if (host.isNotEmpty()) {
            if (!isDomain(site)) return false
            return host == site || host.endsWith(".$site")
        }

        val pkg = normalizeSite(appPackage)
        return pkg.isNotEmpty() && pkg == site
    }
}
