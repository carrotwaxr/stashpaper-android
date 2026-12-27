package com.stashpaper.android

import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI

/** An error whose message is meant for the user. */
class PaperException(message: String) : Exception(message)

/** Same buckets as desktop StashPaper: "greater than the bucket below". */
enum class MinResolution(val label: String, val bucket: String?) {
    NONE("Any size", null),
    HD720("At least 720p", "WEB_HD"),
    FULL_HD1080("At least 1080p", "STANDARD_HD"),
    QHD1440("At least 1440p", "FULL_HD"),
    UHD4K("At least 4K", "QUAD_HD"),
}

/** The query filter, kept in step with build_variables() in desktop StashPaper's stash.rs. */
object Query {
    const val DEFAULT = """{
  "filter": { "sort": "random", "direction": "DESC" },
  "image_filter": {
    "orientation": { "value": ["PORTRAIT"] },
    "rating100": { "value": 90, "modifier": "GREATER_THAN" }
  }
}"""

    const val FIND_IMAGES =
        "query FindImages(\$filter: FindFilterType, \$image_filter: ImageFilterType) { " +
            "findImages(filter: \$filter, image_filter: \$image_filter) { count images { id } } }"

    /**
     * Fails closed: anything that can't be applied as written is an error, never an
     * empty filter, because that would rotate through the whole library.
     */
    fun parse(raw: String): Pair<JSONObject, JSONObject> {
        val text = raw.trim { it.isWhitespace() || it == '\uFEFF' }
        if (text.isEmpty()) return JSONObject() to JSONObject()
        val top = try {
            val tokener = JSONTokener(text)
            val value = tokener.nextValue()
            if (tokener.nextClean() != '\u0000') throw PaperException("The query has text after the JSON")
            value as? JSONObject
        } catch (e: JSONException) {
            throw PaperException("The query isn't valid JSON (${e.message})")
        } ?: throw PaperException("The query must be a JSON object with filter and/or image_filter")
        for (key in top.keys()) {
            if (key != "filter" && key != "image_filter") {
                throw PaperException("Unknown key \"$key\" in the query: use filter and/or image_filter")
            }
            if (top.get(key) !is JSONObject) throw PaperException("\"$key\" must be a JSON object")
        }
        return (top.optJSONObject("filter") ?: JSONObject()) to
            (top.optJSONObject("image_filter") ?: JSONObject())
    }

    fun variables(raw: String, min: MinResolution, perPage: Int, page: Int, seed: Int): JSONObject {
        val (filter, imageFilter) = parse(raw)
        if (min.bucket != null && !imageFilter.has("resolution")) {
            imageFilter.put(
                "resolution",
                JSONObject().put("value", min.bucket).put("modifier", "GREATER_THAN"),
            )
        }
        filter.put("per_page", perPage).put("page", page)
        // A seeded sort keeps pages consistent. A non-random sort is the user's choice and stays.
        val sort = filter.opt("sort") as? String
        if (sort == null || sort == "random" || sort.startsWith("random_")) filter.put("sort", "random_$seed")
        return JSONObject().put("filter", filter).put("image_filter", imageFilter)
    }

    fun normalizeUrl(raw: String): String {
        var url = raw.trim().trimEnd('/')
        if (url.lowercase().endsWith("/graphql")) url = url.dropLast("/graphql".length).trimEnd('/')
        if (url.isEmpty()) return url
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri?.host == null || uri.scheme?.lowercase() !in setOf("http", "https")) {
            throw PaperException("The server URL must look like http://host:9999")
        }
        if (uri.query != null || uri.fragment != null) {
            throw PaperException("The server URL can't have a ?query or #fragment")
        }
        return url
    }
}
