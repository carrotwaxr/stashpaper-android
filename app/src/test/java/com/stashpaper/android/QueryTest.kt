package com.stashpaper.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class QueryTest {
    private fun vars(raw: String, min: MinResolution = MinResolution.NONE) = Query.variables(raw, min, 100, 2, 42)

    @Test fun desktopFilterWorksUnchanged() {
        val v = vars("""{"filter":{"sort":"random","direction":"DESC"},"image_filter":{"orientation":{"value":["LANDSCAPE"]},"rating100":{"value":90,"modifier":"GREATER_THAN"}}}""")
        val filter = v.getJSONObject("filter")
        assertEquals("random_42", filter.getString("sort"))
        assertEquals("DESC", filter.getString("direction"))
        assertEquals(100, filter.getInt("per_page"))
        assertEquals(2, filter.getInt("page"))
        val images = v.getJSONObject("image_filter")
        assertEquals("LANDSCAPE", images.getJSONObject("orientation").getJSONArray("value").getString(0))
        assertEquals(90, images.getJSONObject("rating100").getInt("value"))
    }

    @Test fun defaultFilterParses() {
        assertEquals("PORTRAIT", Query.parse(Query.DEFAULT).second.getJSONObject("orientation").getJSONArray("value").getString(0))
    }

    @Test fun ownSortStaysAndOldSeedIsReplaced() {
        assertEquals("rating", vars("""{"filter":{"sort":"rating"}}""").getJSONObject("filter").getString("sort"))
        assertEquals("random_42", vars("""{"filter":{"sort":"random_7"}}""").getJSONObject("filter").getString("sort"))
        assertEquals("random_42", vars("").getJSONObject("filter").getString("sort"))
    }

    @Test fun minResolutionYieldsToOwnFilter() {
        val injected = vars("{}", MinResolution.FULL_HD1080).getJSONObject("image_filter").getJSONObject("resolution")
        assertEquals("STANDARD_HD", injected.getString("value"))
        assertEquals("GREATER_THAN", injected.getString("modifier"))
        val own = vars("""{"image_filter":{"resolution":{"value":"FOUR_K","modifier":"EQUALS"}}}""", MinResolution.HD720)
        assertEquals("FOUR_K", own.getJSONObject("image_filter").getJSONObject("resolution").getString("value"))
        assertFalse(vars("{}").getJSONObject("image_filter").has("resolution"))
    }

    @Test fun badFiltersAreErrors() {
        for (raw in listOf("{", "[]", "5", "nope", """{"images":{}}""", """{"filter":[]}""", """{"image_filter":null}""", """{"filter":{}} extra""")) {
            assertThrows(raw, PaperException::class.java) { Query.parse(raw) }
        }
    }

    @Test fun urls() {
        assertEquals("http://host:9999", Query.normalizeUrl(" http://host:9999/graphql/ "))
        assertEquals("https://example.com/stash", Query.normalizeUrl("https://example.com/stash/"))
        assertEquals("", Query.normalizeUrl(" "))
        for (raw in listOf("host:9999", "ftp://host", "http://", "http://host?x=1")) {
            assertThrows(raw, PaperException::class.java) { Query.normalizeUrl(raw) }
        }
    }
}
