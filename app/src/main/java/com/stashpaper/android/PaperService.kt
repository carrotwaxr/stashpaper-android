package com.stashpaper.android

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceHolder
import java.util.concurrent.Executors
import kotlin.math.max

/** The live wallpaper. Everything here runs on the main thread except decoding. */
class PaperService : WallpaperService() {
    private class Frame(val key: String, val bitmap: Bitmap)

    private lateinit var store: Store
    private val engines = mutableSetOf<PaperEngine>()
    private val main = Handler(Looper.getMainLooper())
    private val decoder = Executors.newSingleThreadExecutor()
    private val tick = Runnable { checkTimer() }
    private var frame: Frame? = null
    private var loading: String? = null
    private var unlocked = true

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> {
                    unlocked = true
                    SyncJob.runIfDue(context)
                }
                // Woken before the lock kicked in (or with no lock at all): no unlock event follows
                Intent.ACTION_SCREEN_ON ->
                    if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) unlocked = true
                // Change while the screen is off, so the next unlock already shows the new picture
                Intent.ACTION_SCREEN_OFF -> if (unlocked) {
                    unlocked = false
                    if (store.onUnlock) next()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        instance = this
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        // Exported because SystemUI, not the system itself, sends USER_PRESENT; not exported
        // drops it silently. Only the system can send these three, so nothing can fake them.
        registerReceiver(screen, filter, RECEIVER_EXPORTED)
        SyncJob.schedule(this)
    }

    override fun onDestroy() {
        unregisterReceiver(screen)
        main.removeCallbacksAndMessages(null)
        decoder.shutdown()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onCreateEngine(): Engine = PaperEngine()

    private fun next() {
        store.advance()
        refresh()
    }

    private fun checkTimer() {
        main.removeCallbacks(tick)
        val minutes = store.timerMinutes
        if (minutes <= 0 || engines.none { it.isVisible }) return
        val interval = minutes * 60_000L
        // A clock set back would otherwise stall the timer
        val elapsed = (System.currentTimeMillis() - store.lastChange).let { if (it < 0) interval else it }
        if (elapsed >= interval) next()
        main.postDelayed(tick, if (elapsed >= interval) interval else interval - elapsed)
    }

    /** Bring the screen in line with the stored state, decoding the picture if needed. */
    private fun refresh() {
        engines.forEach { it.draw() }
        val key = store.wantedKey() ?: return
        if (frame?.key == key || loading == key) return
        loading = key
        val file = store.fileFor(key)
        decoder.execute {
            val bitmap = try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file))
            } catch (e: Exception) {
                Log.w("StashPaper", "Can't show a stored image", e)
                null
            }
            main.post {
                if (loading == key) loading = null
                // The mode or picture may have changed while decoding
                if (bitmap != null && store.wantedKey() == key) {
                    frame = Frame(key, bitmap)
                    engines.forEach { it.draw() }
                }
            }
        }
    }

    inner class PaperEngine : Engine() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val gestures = GestureDetector(
            this@PaperService,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    next()
                    return true
                }
            },
        )

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            setTouchEventsEnabled(true)
            setOffsetNotificationsEnabled(false)
            engines += this
        }

        override fun onDestroy() {
            engines -= this
            super.onDestroy()
        }

        override fun onTouchEvent(event: MotionEvent) {
            gestures.onTouchEvent(event)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) refresh()
            checkTimer()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = refresh()

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) = draw()

        fun draw() {
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            val canvas = try {
                holder.lockHardwareCanvas()
            } catch (e: IllegalStateException) {
                null
            } ?: return
            try {
                paint(canvas)
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun paint(canvas: Canvas) {
            canvas.drawColor(BACKGROUND)
            // In SFW mode only the SFW picture may appear: until it's decoded, or if it
            // is missing or damaged, the plain background stands in.
            val shown = frame?.takeIf { !store.sfw || it.key == store.wantedKey() } ?: return
            val (w, h) = shown.bitmap.width.toFloat() to shown.bitmap.height.toFloat()
            val scale = max(canvas.width / w, canvas.height / h)
            val left = (canvas.width - w * scale) / 2
            val top = (canvas.height - h * scale) / 2
            canvas.drawBitmap(shown.bitmap, null, RectF(left, top, left + w * scale, top + h * scale), paint)
        }
    }

    companion object {
        private val BACKGROUND = Color.rgb(24, 28, 38)
        private var instance: PaperService? = null

        /** Call on the main thread after changing the state. */
        fun update() {
            instance?.run {
                refresh()
                checkTimer()
            }
        }
    }
}
