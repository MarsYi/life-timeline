package com.chenghuang.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlTest {
    @Test
    fun normalizeAddsSchemeAndTrims() {
        assertEquals("http://192.168.1.10:9080", normalizeServerUrl("192.168.1.10:9080"))
        assertEquals("http://192.168.1.10:9080", normalizeServerUrl("  http://192.168.1.10:9080/  "))
        assertEquals("https://example.com", normalizeServerUrl("https://example.com/api/foo?x=1#top"))
        assertEquals("http://example.com", normalizeServerUrl("HTTP://example.com:80"))
    }

    @Test
    fun normalizeFoldsFullWidthPunctuation() {
        assertEquals("http://192.168.1.60:9080", normalizeServerUrl("http：//192.168.1.60：9080"))
        assertEquals("http://192.168.1.60:9080", normalizeServerUrl("　http：／／１９２．１６８．１．６０：９０８０　"))
    }

    @Test
    fun normalizeRejectsInvalid() {
        assertNull(normalizeServerUrl(""))
        assertNull(normalizeServerUrl("   "))
        assertNull(normalizeServerUrl("not a url"))
    }

    @Test
    fun resolveUrlJoinsRelative() {
        assertEquals("http://h:9080/api/attachments/1/thumb", resolveUrl("http://h:9080", "/api/attachments/1/thumb"))
        assertEquals("http://h:9080/api/attachments/1/thumb", resolveUrl("http://h:9080/", "api/attachments/1/thumb"))
        assertEquals("https://cdn.example.com/a.png", resolveUrl("http://h:9080", "https://cdn.example.com/a.png"))
        assertNull(resolveUrl(null, "/api/x"))
        assertNull(resolveUrl("http://h:9080", null))
        assertNull(resolveUrl("http://h:9080", " "))
    }
}
