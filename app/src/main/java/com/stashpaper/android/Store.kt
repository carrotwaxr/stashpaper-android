package com.stashpaper.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import java.io.File
import kotlin.random.Random

/** Settings and rotation state, in the app's private storage. */
class Store(context: Context) {
    val prefs: SharedPreferences = context.getSharedPreferences("stashpaper", Context.MODE_PRIVATE)
    private val sets = File(context.filesDir, "sets")
    private val seenFile = File(context.filesDir, "seen.txt")
    val sfwFile = File(context.filesDir, "sfw.jpg")

    val url get() = prefs.getString("url", "")!!
    val apiKey get() = prefs.getString("api_key", "")!!
    val query get() = prefs.getString("query", null) ?: Query.DEFAULT
    val minResolution
        get() = MinResolution.entries.find { it.name == prefs.getString("min_resolution", null) }
            ?: MinResolution.FULL_HD1080
    val setSize get() = prefs.getInt("set_size", 20)
    val onUnlock get() = prefs.getBoolean("on_unlock", true)
    val timerMinutes get() = prefs.getInt("timer_minutes", 0)
    val wifiOnly get() = prefs.getBoolean("wifi_only", true)
    val syncHours get() = prefs.getInt("sync_hours", 6)

    val sfw get() = prefs.getBoolean("sfw", false)
    val lastChange get() = prefs.getLong("last_change", 0)
    val lastSync get() = prefs.getLong("last_sync", 0)
    val lastAttempt get() = prefs.getLong("last_attempt", 0)
    val status get() = prefs.getString("status", "")!!

    // Written before returning: the wallpaper reads the state back right away, and SFW mode
    // must survive the process being killed
    @SuppressLint("ApplySharedPref")
    fun edit(change: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(change).commit()
    }

    // Rotation. Paths are relative to the sets folder, as "<set>/<id>.jpg".

    /** What should be on screen: identifies the picture, and changes when it does. */
    fun wantedKey(): String? =
        if (sfw) "sfw:${prefs.getLong("sfw_version", 0)}" else prefs.getString("current", null)

    fun fileFor(key: String): File = if (key.startsWith("sfw:")) sfwFile else File(sets, key)

    private fun deck(): Deck {
        val json = JSONArray(prefs.getString("deck", "[]"))
        return Deck(List(json.length()) { json.getString(it) }, prefs.getInt("deck_index", 0))
    }

    private fun SharedPreferences.Editor.putDeck(deck: Deck) {
        putString("deck", JSONArray(deck.files).toString())
        putInt("deck_index", deck.index)
    }

    fun deckSize() = deck().files.size

    fun currentIds(): Set<String> = deck().files.map { File(it).nameWithoutExtension }.toSet()

    /** Move to the next picture. Does nothing in SFW mode or before the first sync. */
    fun advance() = synchronized(LOCK) {
        val deck = deck()
        if (sfw || deck.files.isEmpty()) return
        // A fresh set starts at its first picture rather than its second
        val next = if (prefs.getString("current", null) in deck.files) deck.next() else deck.copy(index = 0)
        edit {
            putDeck(next)
            putString("current", next.files[next.index])
            putLong("last_change", System.currentTimeMillis())
        }
        deleteOldSets()
    }

    fun newSetFolder(): File {
        sets.listFiles { f -> f.name.startsWith(STAGING) }?.forEach { it.deleteRecursively() }
        return File(sets, "$STAGING${System.currentTimeMillis()}").apply { mkdirs() }
    }

    /** Switch to a fully downloaded set. The picture on screen stays until the next change. */
    fun commitSet(staging: File, names: List<String>) = synchronized(LOCK) {
        val folder = File(sets, staging.name.removePrefix(STAGING))
        if (!staging.renameTo(folder)) throw PaperException("Couldn't store the new images")
        val files = names.map { "${folder.name}/$it" }
        edit {
            putDeck(Deck(files, 0))
            if (prefs.getString("current", null) == null) putString("current", files[0])
        }
        deleteOldSets()
    }

    private fun deleteOldSets() {
        val keep = (deck().files + listOfNotNull(prefs.getString("current", null)))
            .map { it.substringBefore('/') }.toSet()
        sets.listFiles()?.filter { it.name !in keep && !it.name.startsWith(STAGING) }
            ?.forEach { it.deleteRecursively() }
    }

    // What has been shown, so a sync brings new pictures

    fun seen(): Set<String> = if (seenFile.exists()) seenFile.readLines().toSet() else emptySet()

    fun saveSeen(ids: Set<String>) {
        val tmp = File(seenFile.path + ".tmp")
        tmp.writeText(ids.joinToString("\n"))
        tmp.renameTo(seenFile)
    }

    fun seed(): Int = prefs.getInt("seed", 0).takeIf { it != 0 } ?: newSeed()

    companion object {
        private const val STAGING = "new-"
        private val LOCK = Any()
        fun newSeed() = Random.nextInt(1, 100_000_000)
    }
}
