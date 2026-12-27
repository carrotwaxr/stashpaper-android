package com.stashpaper.android

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A file Stash served that can't be a wallpaper: skip it and try another. */
class UnusableImage(message: String) : Exception(message)

class Stash(private val baseUrl: String, private val apiKey: String) {
    fun findImages(variables: JSONObject): Page {
        val body = JSONObject().put("query", Query.FIND_IMAGES).put("variables", variables).toString()
        val conn = open("$baseUrl/graphql")
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val status = conn.responseCode
            checkAccess(conn, status)
            // Stash reports a bad filter as HTTP 422 with a JSON body
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().decodeToString() }.orEmpty()
            val json = try {
                JSONObject(text)
            } catch (e: JSONException) {
                throw PaperException("That address isn't Stash (HTTP $status)")
            }
            json.optJSONArray("errors")?.optJSONObject(0)?.let {
                throw PaperException("Stash: ${it.optString("message")}")
            }
            val found = json.optJSONObject("data")?.optJSONObject("findImages")
                ?: throw PaperException("Stash returned no data (HTTP $status)")
            val images = found.getJSONArray("images")
            return Page(found.getInt("count"), List(images.length()) { images.getJSONObject(it).getString("id") })
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Download one image. The URL is built from the configured server rather than taken
     * from Stash's answer, so the API key only ever goes to that server.
     */
    fun download(id: String, to: File) {
        val conn = open("$baseUrl/image/$id/image")
        try {
            val status = conn.responseCode
            checkAccess(conn, status)
            if (status !in 200..299) throw UnusableImage("HTTP $status")
            // An image clip arrives as a video
            val type = conn.contentType
            if (type != null && !type.lowercase().startsWith("image/")) throw UnusableImage(type)
            conn.inputStream.use { input ->
                to.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw UnusableImage("too large")
                        output.write(buffer, 0, n)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            // Followed redirects could hand the API key to another server
            instanceFollowRedirects = false
            if (apiKey.isNotBlank()) setRequestProperty("ApiKey", apiKey.trim())
        }

    private fun checkAccess(conn: HttpURLConnection, status: Int) {
        if (status == 401 || status == 403) {
            throw PaperException("Stash wants a valid API key (Settings > Security in Stash)")
        }
        if (status in 300..399) {
            throw PaperException("The server redirects to ${conn.getHeaderField("Location")}: use that address")
        }
    }

    companion object {
        private const val MAX_BYTES = 100L * 1024 * 1024

        fun describe(e: Exception): String = when (e) {
            is PaperException -> e.message!!
            is IOException -> "Can't reach Stash (${e.message ?: e.javaClass.simpleName})"
            else -> e.toString()
        }
    }
}
