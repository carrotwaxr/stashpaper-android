package com.stashpaper.android

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.graphics.ImageDecoder
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

object Sync {
    private val LOCK = Any()

    /**
     * Download a new set and switch to it. On any failure the old set stays.
     * [stopped] is polled between images. Returns the status line.
     */
    fun run(context: Context, stopped: () -> Boolean = { false }): String = synchronized(LOCK) {
        val store = Store(context)
        store.edit { putLong("last_attempt", System.currentTimeMillis()) }
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        val status = try {
            val got = pull(context, store, stopped)
            store.edit { putLong("last_sync", System.currentTimeMillis()) }
            "$got images synced $time"
        } catch (e: Exception) {
            Log.w("StashPaper", "Sync failed", e)
            "Sync failed $time: ${Stash.describe(e)}"
        }
        store.edit { putString("status", status) }
        Handler(Looper.getMainLooper()).post { PaperService.update() }
        status
    }

    private fun pull(context: Context, store: Store, stopped: () -> Boolean): Int {
        if (store.url.isEmpty()) throw PaperException("Set the server URL first")
        val stash = Stash(store.url, store.apiKey)
        val (query, min, want) = Triple(store.query, store.minResolution, store.setSize)
        val seen = store.seen()
        val candidates = Candidates(seen, store.currentIds(), store.seed(), Store::newSeed) { seed, page ->
            stash.findImages(Query.variables(query, min, 100, page, seed))
        }

        val folder = store.newSetFolder()
        try {
            val names = mutableListOf<String>()
            val tried = mutableSetOf<String>()
            val sinceWrap = mutableSetOf<String>()
            for (id in candidates.ids()) {
                if (stopped()) throw PaperException("stopped by Android, will retry")
                tried += id
                if (candidates.wrapped) sinceWrap += id
                val raw = File(folder, "raw")
                try {
                    stash.download(id, raw)
                    Images.store(context, ImageDecoder.createSource(raw), File(folder, "$id.jpg"))
                    names += "$id.jpg"
                } catch (e: UnusableImage) {
                    Log.i("StashPaper", "Skipping image $id: ${e.message}")
                } catch (e: ImageDecoder.DecodeException) {
                    Log.i("StashPaper", "Skipping image $id: damaged")
                }
                raw.delete()
                if (names.size >= want || tried.size >= want * 3) break
            }
            if (names.isEmpty()) {
                throw PaperException(if (tried.isEmpty()) "the query matches no images" else "no usable images")
            }
            store.commitSet(folder, names)
            store.saveSeen(if (candidates.wrapped) sinceWrap else seen + tried)
            store.edit { putInt("seed", candidates.finalSeed) }
            return names.size
        } finally {
            folder.deleteRecursively()
        }
    }

    /**
     * Whether the phone is on WiFi. This looks at every network, not the active one:
     * with Tailscale up the active network is the VPN.
     */
    @Suppress("DEPRECATION")
    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } ?: false
        }
    }
}

class SyncJob : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        val store = Store(this)
        // Android runs a new periodic job at once and later ones early or late by up to a
        // flex window, so "due" has some slack
        val age = System.currentTimeMillis() - store.lastSync
        if (age in 0 until store.syncHours * 3_600_000L * 3 / 4) return false
        if (store.url.isEmpty() || (store.wifiOnly && !Sync.onWifi(this))) return false
        thread {
            Sync.run(this) { stopped }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        return true
    }

    companion object {
        private const val PERIODIC = 1
        private const val ONCE = 2
        private const val RETRY_MS = 15 * 60_000L

        // No WiFi constraint here: Android can count a VPN over WiFi as metered, so the job checks itself
        fun schedule(context: Context, force: Boolean = false) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (!force && jobs.getPendingJob(PERIODIC) != null) return
            jobs.schedule(
                JobInfo.Builder(PERIODIC, ComponentName(context, SyncJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(Store(context).syncHours * 3_600_000L)
                    .setPersisted(true)
                    .build(),
            )
        }

        /** On unlock: catches coming home between two periodic runs. */
        fun runIfDue(context: Context) {
            val store = Store(context)
            val now = System.currentTimeMillis()
            if (now - store.lastSync < store.syncHours * 3_600_000L || now - store.lastAttempt < RETRY_MS) return
            if (store.wifiOnly && !Sync.onWifi(context)) return
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(ONCE, ComponentName(context, SyncJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build(),
            )
        }
    }
}
