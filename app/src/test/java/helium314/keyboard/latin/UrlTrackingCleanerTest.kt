// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.UrlTrackingCleaner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UrlTrackingCleanerTest {
    /** [expected] null means the link must be left alone */
    private fun check(expected: String?, input: String) = assertEquals(expected, UrlTrackingCleaner.clean(input), input)

    private fun unchanged(input: String) = check(null, input)

    @Test fun notALink() {
        unchanged("")
        unchanged("   ")
        unchanged("hello world")
        unchanged("example.com/?utm_source=x")
        unchanged("ftp://example.com/?utm_source=x")
        unchanged("see https://example.com/?utm_source=x for details")
        unchanged("https://example.com/?utm_source=x https://example.org/?utm_source=y")
        unchanged("https://example.com/?utm_source=x\nhttps://example.org/")
        unchanged("https://")
        unchanged("https:///path?utm_source=x")
        assertNull(UrlTrackingCleaner.clean(null))
    }

    @Test fun surroundingWhitespaceIsIgnored() {
        check("https://example.com/a", "  https://example.com/a?utm_source=x \n")
        unchanged("  https://example.com/a  ")
        unchanged("\thttps://example.com/a\n")
    }

    @Test fun cleanLinksAreUntouched() {
        unchanged("https://example.com")
        unchanged("https://example.com/")
        unchanged("https://example.com/path/to/page.html")
        unchanged("https://example.com/search?q=cats&page=2")
        unchanged("http://example.com:8080/a?b=c#d")
        unchanged("https://user:pw@example.com/a?b=c")
        unchanged("https://example.com/a?flag")
        unchanged("https://example.com/a?x=1&y=%20%C3%A4+b")
    }

    @Test fun utmParametersAnyCaseAndSuffix() {
        check("https://example.com/a", "https://example.com/a?utm_source=news&utm_medium=email&utm_campaign=x")
        check("https://example.com/a", "https://example.com/a?UTM_Source=news&Utm_Whatever_Else=1")
        check("https://example.com/a?id=5", "https://example.com/a?utm_source=news&id=5&utm_term=t")
        check("HTTPS://example.com/a?id=5", "HTTPS://example.com/a?id=5&utm_content=c")
        // a parameter that merely contains utm_ is not tracking
        unchanged("https://example.com/a?my_utm_source=1")
        unchanged("https://example.com/a?utm=1")
    }

    @Test fun commonClickIds() {
        for (name in listOf("fbclid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "msclkid", "mc_cid", "mc_eid",
            "igsh", "igshid", "yclid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id", "vero_id",
            "ref_src", "ref_url", "spm", "share_id", "_ga", "_gl", "srsltid")) {
            check("https://example.com/a?keep=1", "https://example.com/a?$name=abc123&keep=1")
            check("https://example.com/a?keep=1", "https://example.com/a?keep=1&${name.uppercase()}=abc123")
            check("https://example.com/a", "https://example.com/a?$name=abc123")
        }
    }

    @Test fun prefixesPkAndMtm() {
        check("https://example.com/a?id=1", "https://example.com/a?pk_campaign=x&pk_kwd=y&id=1&mtm_source=z&MTM_cid=1")
        unchanged("https://example.com/a?pk=1&mtm=2")
    }

    @Test fun refParameter() {
        check("https://example.com/a?id=1", "https://example.com/a?ref=homepage&id=1")
        check("https://example.com/a", "https://example.com/a?REF=x")
        // on code hosts ref names a branch or tag
        unchanged("https://github.com/o/r/compare?ref=main")
        unchanged("https://gitlab.com/o/r/-/raw?ref=v1")
        // but the other tracking parameters are still removed there
        check("https://github.com/o/r?ref=main", "https://github.com/o/r?ref=main&utm_source=x")
    }

    @Test fun siOnlyOnKnownHosts() {
        check("https://youtu.be/abc123", "https://youtu.be/abc123?si=XyZ")
        check("https://www.youtube.com/watch?v=abc123", "https://www.youtube.com/watch?v=abc123&si=XyZ")
        check("https://music.youtube.com/watch?v=abc123", "https://music.youtube.com/watch?si=q&v=abc123")
        check("https://m.youtube.com/watch?v=abc123", "https://m.youtube.com/watch?v=abc123&SI=q")
        check("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC", "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=0123456789abcdef")
        unchanged("https://example.com/a?si=1")
        unchanged("https://notyoutube.com/a?si=1")
        unchanged("https://youtube.com.evil.example/a?si=1")
    }

    @Test fun youtubeFeatureShare() {
        check("https://www.youtube.com/watch?v=abc123", "https://www.youtube.com/watch?v=abc123&feature=share")
        check("https://youtu.be/abc123", "https://youtu.be/abc123?feature=Share")
        unchanged("https://www.youtube.com/watch?v=abc123&feature=emb_title")
        unchanged("https://example.com/a?feature=share")
    }

    @Test fun youtubeWatchAndSearchSurvive() {
        check("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=43s",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=43s&si=abc&feature=share&utm_source=x")
        check("https://www.youtube.com/results?search_query=cat+videos", "https://www.youtube.com/results?search_query=cat+videos&si=1")
        check("https://www.youtube.com/playlist?list=PL123", "https://www.youtube.com/playlist?list=PL123&si=1")
        unchanged("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
    }

    @Test fun twitterSAndT() {
        check("https://x.com/user/status/123", "https://x.com/user/status/123?s=20&t=AbCdEf")
        check("https://twitter.com/user/status/123", "https://twitter.com/user/status/123?t=AbCdEf&s=19")
        check("https://x.com/user/status/123?lang=en", "https://x.com/user/status/123?s=46&lang=en&t=q&ref_src=twsrc%5Etfw")
        check("https://mobile.twitter.com/user", "https://mobile.twitter.com/user?s=09")
        unchanged("https://example.com/a?s=1&t=2")
        unchanged("https://example.org/search?s=cats&t=week")
        unchanged("https://notx.com/a?s=1")
    }

    @Test fun linkedin() {
        check("https://www.linkedin.com/posts/abc", "https://www.linkedin.com/posts/abc?trk=public_post&trkCampaign=x&rcm=ACoAAA")
        check("https://www.linkedin.com/jobs/view/123?x=1", "https://www.linkedin.com/jobs/view/123?TRK=a&x=1&rcm=b")
        unchanged("https://example.com/a?other=1")
        check("https://example.com/a?trk=1&rcm=2&trkCampaign=3", "https://example.com/a?trk=1&rcm=2&trkCampaign=3&utm_source=x")
    }

    @Test fun amazonProductIsCanonicalized() {
        check("https://www.amazon.com/dp/B08N5WRWNW",
            "https://www.amazon.com/Some-Product-Name/dp/B08N5WRWNW/ref=sr_1_3?crid=1ABC&keywords=x&qid=1&sprefix=y&sr=8-3")
        check("https://www.amazon.com/dp/B08N5WRWNW", "https://www.amazon.com/dp/B08N5WRWNW?th=1&psc=1")
        check("https://www.amazon.com/dp/B08N5WRWNW", "https://amazon.com/dp/B08N5WRWNW/")
        check("https://www.amazon.co.uk/dp/B08N5WRWNW", "http://www.amazon.co.uk/gp/product/B08N5WRWNW/ref=ox_sc_act_title_1?smid=A1&psc=1")
        check("https://www.amazon.de/dp/B08N5WRWNW", "https://www.amazon.de/-/en/Name/dp/B08N5WRWNW?pd_rd_w=a&pf_rd_p=b&tag=x-21")
        check("https://www.amazon.com.au/dp/B08N5WRWNW", "https://www.amazon.com.au/dp/B08N5WRWNW/ref=cm_sw_r_cp_ud_dp_X?_encoding=UTF8")
        check("https://www.amazon.com/dp/B08N5WRWNW", "https://smile.amazon.com/dp/B08N5WRWNW?ref_=nav_x#customerReviews")
        check("https://www.amazon.com/dp/B08N5WRWNW", "https://m.amazon.com/gp/aw/d/B08N5WRWNW")
    }

    @Test fun amazonCanonicalFormIsStable() {
        unchanged("https://www.amazon.com/dp/B08N5WRWNW")
        unchanged("https://www.amazon.co.uk/dp/B08N5WRWNW")
    }

    @Test fun amazonWithoutAsin() {
        check("https://www.amazon.com/s?k=usb+cable", "https://www.amazon.com/s?k=usb+cable&crid=1&sprefix=usb&ref=nb_sb_noss_1&qid=2&pd_rd_r=x")
        check("https://www.amazon.com/gp/css/order-history", "https://www.amazon.com/gp/css/order-history/ref=nav_orders_first")
        check("https://www.amazon.com/deals?node=123", "https://www.amazon.com/deals?node=123&pf_rd_p=1&pf_rd_r=2&ref_=x")
        unchanged("https://www.amazon.com/s?k=usb+cable")
        // other hosts that merely contain "amazon"
        unchanged("https://amazonaws.com/bucket/dp/B08N5WRWNW?x=1")
        unchanged("https://www.notamazon.com/dp/B08N5WRWNW?x=1")
        unchanged("https://amazon.com.evil.example/dp/B08N5WRWNW?x=1")
        unchanged("https://amzn.to/3abc")
    }

    @Test fun redirectWrappers() {
        check("https://example.com/page?id=1",
            "https://www.google.com/url?sa=t&rct=j&q=&esrc=s&source=web&cd=1&url=https%3A%2F%2Fexample.com%2Fpage%3Fid%3D1%26utm_source%3Dx&ved=0")
        check("https://example.com/page", "https://www.google.com/url?q=https://example.com/page&sa=U&usg=AOvVaw")
        check("https://example.com/page", "https://google.co.uk/url?q=https%3A%2F%2Fexample.com%2Fpage")
        check("https://example.com/a?b=c", "https://l.facebook.com/l.php?u=https%3A%2F%2Fexample.com%2Fa%3Fb%3Dc%26fbclid%3DIwAR1&h=AT0")
        check("https://example.com/a", "https://lm.facebook.com/l.php?u=https%3A%2F%2Fexample.com%2Fa&h=x")
        check("https://example.com/a", "https://l.instagram.com/?u=https%3A%2F%2Fexample.com%2Fa%3Figshid%3D1&e=AT1")
        check("https://example.com/a", "https://www.youtube.com/redirect?event=video_description&redir_token=QUFF&q=https%3A%2F%2Fexample.com%2Fa&v=abc")
        check("https://example.com/a", "https://youtube.com/redirect?q=https%3A%2F%2Fexample.com%2Fa%3Futm_source%3Dyt")
    }

    @Test fun redirectOnlyWhenTargetIsAWebLink() {
        // no usable target: the wrapper itself is just cleaned
        unchanged("https://www.google.com/url?q=not a link&x=1".replace(" ", "%20"))
        unchanged("https://www.google.com/url?sa=t")
        unchanged("https://l.facebook.com/l.php?u=javascript%3Aalert(1)")
        unchanged("https://l.facebook.com/l.php?u=%ZZ")
        // normal google urls are not wrappers
        unchanged("https://www.google.com/search?q=cats&hl=en")
        unchanged("https://www.google.com/search?q=https%3A%2F%2Fexample.com")
        unchanged("https://example.com/redirect?q=https%3A%2F%2Fexample.org")
    }

    @Test fun nestedRedirectsAreUnwrappedButBounded() {
        val inner = "https://example.com/a?utm_source=x"
        fun wrap(u: String) = "https://www.google.com/url?q=" + u.replace(":", "%3A").replace("/", "%2F").replace("?", "%3F").replace("=", "%3D")
        check("https://example.com/a", wrap(wrap(inner)))
        val deep = wrap(wrap(wrap(wrap(wrap(inner)))))
        val result = UrlTrackingCleaner.clean(deep)!!
        // bounded: never loops forever and always ends in a web link
        assert(result.startsWith("https://")) { result }
    }

    @Test fun emptyLeftoversAreDropped() {
        check("https://example.com/a", "https://example.com/a?")
        check("https://example.com/a", "https://example.com/a?&")
        check("https://example.com/a?b=1", "https://example.com/a?&b=1&&")
        check("https://example.com/a?b=1&c=2", "https://example.com/a?b=1&utm_source=x&&c=2&")
        check("https://example.com/a?b=1", "https://example.com/a?utm_source=x&b=1")
        check("https://example.com/", "https://example.com/?utm_source=x")
        check("https://example.com", "https://example.com?utm_source=x")
    }

    @Test fun fragments() {
        check("https://example.com/a#section", "https://example.com/a?utm_source=x#section")
        check("https://example.com/a", "https://example.com/a#utm_source=x&utm_medium=y")
        check("https://example.com/a#id=5", "https://example.com/a#utm_source=x&id=5")
        check("https://example.com/a", "https://example.com/a?fbclid=1#")
        unchanged("https://example.com/a#:~:text=hello%20world")
        unchanged("https://example.com/a?b=1#:~:text=utm_source=x")
        check("https://example.com/a?b=1#:~:text=hello", "https://example.com/a?b=1&gclid=1#:~:text=hello")
        unchanged("https://example.com/a#section-2")
        unchanged("https://example.com/#!/route?x=1")
    }

    @Test fun neverCutsTheWholeQuery() {
        unchanged("https://www.google.com/search?q=utm_source")
        unchanged("https://example.com/search?q=cats&sort=new")
        unchanged("https://example.com/watch?v=abc123")
        unchanged("https://example.com/a?token=abc&session=1&id=2&page=3")
        check("https://example.com/search?q=cats&sort=new", "https://example.com/search?q=cats&utm_source=a&sort=new&fbclid=b")
        // value text that looks like a tracking parameter is not touched
        unchanged("https://example.com/a?q=gclid%3D1")
        unchanged("https://example.com/a?next=%2Fpage%3Futm_source%3Dx")
    }

    @Test fun remainingPartsKeepTheirExactForm() {
        check("https://Example.COM/A/B?Q=Hello%20World&x=a+b", "https://Example.COM/A/B?Q=Hello%20World&utm_source=1&x=a+b")
        check("https://user@example.com:8443/p?a=1", "https://user@example.com:8443/p?a=1&gclid=2")
        check("http://example.com/p?a=1", "http://example.com/p?a=1&gclid=2")
    }

    @Test fun encodedParameterNames() {
        check("https://example.com/a", "https://example.com/a?utm%5Fsource=x")
    }

    @Test fun cleaningIsIdempotent() {
        val inputs = listOf(
            "https://example.com/a?utm_source=x&b=1&fbclid=2#frag",
            "https://www.amazon.com/Name/dp/B08N5WRWNW/ref=sr_1_3?qid=1",
            "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2F%3Futm_source%3Dx",
            "https://www.youtube.com/watch?v=abc&si=x&feature=share",
            "https://x.com/u/status/1?s=20&t=a",
        )
        for (input in inputs) {
            val once = UrlTrackingCleaner.clean(input)!!
            assertNull(UrlTrackingCleaner.clean(once), once)
        }
    }

    @Test fun hostCaseDoesNotMatter() {
        check("https://WWW.YouTube.com/watch?v=abc", "https://WWW.YouTube.com/watch?v=abc&si=1")
        check("https://www.amazon.com/dp/B08N5WRWNW", "https://WWW.AMAZON.COM/dp/B08N5WRWNW?x=1")
    }
}
