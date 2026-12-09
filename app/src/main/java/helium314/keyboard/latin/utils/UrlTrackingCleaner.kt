// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin.utils

import java.io.ByteArrayOutputStream
import java.util.Locale

/**
 * Removes tracking from a copied web link.
 *
 * The object is pure Kotlin (no Android classes) so it can be unit tested on the JVM.
 * It only touches text that is a single http or https link. Everything that is not known
 * to be tracking is kept exactly as it was, including the case and the encoding of the
 * remaining query parameters. The query is never cut as a whole.
 */
object UrlTrackingCleaner {
    private const val MAX_UNWRAP_DEPTH = 3

    private val singleUrlRegex = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

    /** Names that are tracking on every site (lower case). Prefixes are in [trackingPrefixes]. */
    private val globalTrackingParams = setOf(
        "fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "mc_cid", "mc_eid",
        "igsh", "igshid", "yclid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_id",
        "ref", "ref_src", "ref_url", "spm", "share_id", "_ga", "_gl", "srsltid",
    )
    private val trackingPrefixes = listOf("utm_", "pk_", "mtm_")

    // "ref" is a real parameter (a branch or tag) on code hosting sites, so it is kept there
    private val refIsContentHosts = listOf("github.com", "gitlab.com", "bitbucket.org", "codeberg.org")

    private val siHosts = listOf("youtube.com", "youtu.be", "open.spotify.com")
    private val youtubeHosts = listOf("youtube.com", "youtu.be")
    private val twitterHosts = listOf("x.com", "twitter.com")
    private val linkedinHosts = listOf("linkedin.com")

    // tracking and navigation parameters of Amazon pages that are not canonicalized to /dp/<ASIN>
    private val amazonOtherTrackingParams = setOf(
        "ref", "ref_", "_encoding", "linkcode", "linkid", "tag", "qid", "sr", "sprefix", "crid",
        "content-id", "psc", "pd_rd_i", "pd_rd_r", "pd_rd_w", "pd_rd_wg",
    )
    private val amazonOtherTrackingPrefixes = listOf("pf_rd_", "pd_rd_")

    private val amazonHostRegex = Regex("^(?:(?:www|smile|m)\\.)?amazon\\.((?:com?\\.)?[a-z]{2,3})$")
    private val asinRegex = Regex(
        "/(?:dp|gp/product|gp/aw/d|product|exec/obidos/ASIN|gp/offer-listing)/([A-Za-z0-9]{10})(?:[/?#]|$)"
    )

    private class Parts(
        val scheme: String,
        val authority: String,
        val host: String,
        val path: String,
        val query: String?,
        val fragment: String?,
    ) {
        fun build(): String = buildString {
            append(scheme).append("://").append(authority).append(path)
            if (query != null) append('?').append(query)
            if (fragment != null) append('#').append(fragment)
        }
    }

    /**
     * Returns the cleaned link if [text] is a single http or https link (surrounding white space is
     * ignored) and cleaning changed it. Returns null if [text] is not a single link or nothing needs
     * to be removed. White space alone never counts as a change.
     */
    @JvmStatic
    fun clean(text: String?): String? {
        if (text == null) return null
        val trimmed = text.trim()
        if (!singleUrlRegex.matches(trimmed)) return null
        val cleaned = cleanUrl(trimmed, 0) ?: return null
        return if (cleaned == trimmed) null else cleaned
    }

    private fun cleanUrl(url: String, depth: Int): String? {
        var parts = parse(url) ?: return null
        unwrapRedirect(parts)?.let { target ->
            if (parse(target) != null) return if (depth < MAX_UNWRAP_DEPTH) cleanUrl(target, depth + 1) else target
        }
        amazonCanonical(parts)?.let { return it }
        parts = Parts(
            parts.scheme, parts.authority, parts.host,
            if (isAmazon(parts.host)) removeAmazonRefSegment(parts.path) else parts.path,
            parts.query?.let { cleanParams(it, parts.host, '&', isAmazon(parts.host)) },
            parts.fragment?.let { cleanFragment(it, parts.host) },
        )
        return parts.build()
    }

    private fun parse(url: String): Parts? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = url.substring(0, schemeEnd)
        if (!scheme.equals("http", true) && !scheme.equals("https", true)) return null
        val rest = url.substring(schemeEnd + 3)
        val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) rest.length else it }
        val authority = rest.substring(0, authorityEnd)
        if (authority.isEmpty()) return null
        val host = authority.substringAfterLast('@').substringBefore(':').trimEnd('.').lowercase(Locale.ROOT)
        if (host.isEmpty()) return null
        var remainder = rest.substring(authorityEnd)
        var fragment: String? = null
        remainder.indexOf('#').let {
            if (it >= 0) {
                fragment = remainder.substring(it + 1)
                remainder = remainder.substring(0, it)
            }
        }
        var query: String? = null
        remainder.indexOf('?').let {
            if (it >= 0) {
                query = remainder.substring(it + 1)
                remainder = remainder.substring(0, it)
            }
        }
        return Parts(scheme, authority, host, remainder, query, fragment)
    }

    private fun hostIs(host: String, domain: String) = host == domain || host.endsWith(".$domain")
    private fun hostIsAny(host: String, domains: List<String>) = domains.any { hostIs(host, it) }

    // ---- redirect wrappers ----

    private fun unwrapRedirect(parts: Parts): String? {
        val host = parts.host
        val path = parts.path.trimEnd('/')
        val names: List<String> = when {
            Regex("^(?:www\\.)?google\\.[a-z.]{2,6}$").matches(host) && path == "/url" -> listOf("url", "q")
            (host == "l.facebook.com" || host == "lm.facebook.com") && path == "/l.php" -> listOf("u")
            host == "l.instagram.com" && path.isEmpty() -> listOf("u")
            (host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com") && path == "/redirect" ->
                listOf("q")
            else -> return null
        }
        val query = parts.query ?: return null
        val pairs = query.split('&')
        for (name in names) {
            for (pair in pairs) {
                if (decodeLenient(pair.substringBefore('=')).lowercase(Locale.ROOT) != name) continue
                val value = percentDecode(pair.substringAfter('=', "")) ?: continue
                val target = value.trim()
                if (singleUrlRegex.matches(target)) return target
            }
        }
        return null
    }

    // ---- Amazon ----

    private fun amazonTld(host: String) = amazonHostRegex.find(host)?.groupValues?.get(1)

    private fun isAmazon(host: String) = amazonTld(host) != null

    /** https://www.amazon.<tld>/dp/<ASIN> if the link points to a product, otherwise null */
    private fun amazonCanonical(parts: Parts): String? {
        val tld = amazonTld(parts.host) ?: return null
        val asin = asinRegex.find(parts.path)?.groupValues?.get(1) ?: return null
        return "https://www.amazon.$tld/dp/$asin"
    }

    private fun removeAmazonRefSegment(path: String): String {
        val segments = path.split('/')
        if (segments.none { it.startsWith("ref=", true) }) return path
        return segments.filterNot { it.startsWith("ref=", true) }.joinToString("/")
            .let { if (it.isEmpty()) "/" else it }
    }

    // ---- parameters ----

    private fun cleanFragment(fragment: String, host: String): String? {
        // text fragments (#:~:text=) and anchors are kept; only a fragment that looks like
        // key=value pairs is checked for tracking
        if (fragment.isEmpty()) return null
        if (fragment.startsWith(":~:") || !fragment.contains('=')) return fragment
        return cleanParams(fragment, host, '&', false)
    }

    /** Removes tracking parameters, empty parts and returns null if nothing is left. */
    private fun cleanParams(query: String, host: String, separator: Char, amazonOther: Boolean): String? {
        val kept = query.split(separator).filter { pair ->
            val value = if (pair.contains('=')) pair.substringAfter('=') else null
            pair.isNotEmpty() && !isTrackingParam(decodeLenient(pair.substringBefore('=')), value, host, amazonOther)
        }
        return if (kept.isEmpty()) null else kept.joinToString(separator.toString())
    }

    private fun isTrackingParam(rawName: String, value: String?, host: String, amazonOther: Boolean): Boolean {
        val name = rawName.lowercase(Locale.ROOT)
        if (name.isEmpty()) return false
        if (trackingPrefixes.any { name.startsWith(it) }) return true
        if (name == "ref" && hostIsAny(host, refIsContentHosts)) return false
        if (name in globalTrackingParams) return true
        if (name == "si" && hostIsAny(host, siHosts)) return true
        if ((name == "s" || name == "t") && hostIsAny(host, twitterHosts)) return true
        if (name == "feature" && value.equals("share", true) && hostIsAny(host, youtubeHosts)) return true
        if ((name == "trk" || name == "trkcampaign" || name == "rcm") && hostIsAny(host, linkedinHosts)) return true
        if (amazonOther && isAmazon(host) &&
            (name in amazonOtherTrackingParams || amazonOtherTrackingPrefixes.any { name.startsWith(it) })) return true
        return false
    }

    // ---- decoding ----

    /** Decodes %XX sequences as UTF-8 (a plus sign stays a plus sign). Returns null if malformed. */
    private fun percentDecode(s: String): String? {
        if (!s.contains('%')) return s
        val out = ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            if (s[i] == '%') {
                if (i + 3 > s.length) return null
                val hi = Character.digit(s[i + 1], 16)
                val lo = Character.digit(s[i + 2], 16)
                if (hi < 0 || lo < 0) return null
                out.write(hi * 16 + lo)
                i += 3
            } else {
                val cp = s.codePointAt(i)
                out.write(String(Character.toChars(cp)).toByteArray(Charsets.UTF_8))
                i += Character.charCount(cp)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun decodeLenient(s: String) = percentDecode(s) ?: s
}
