package com.stashpaper.android

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import android.widget.Toast
import kotlin.concurrent.thread

object Sfw {
    fun set(context: Context, on: Boolean) {
        Store(context).edit { putBoolean("sfw", on) }
        PaperService.update()
        SfwWidget.refresh(context)
        TileService.requestListeningState(context, ComponentName(context, SfwTile::class.java))
    }

    /** Copy a picture in as the SFW wallpaper. [done] runs on the main thread. */
    fun setImage(activity: Activity, uri: Uri, done: () -> Unit = {}) {
        val app = activity.applicationContext
        thread {
            val store = Store(app)
            val message = try {
                Images.store(app, ImageDecoder.createSource(app.contentResolver, uri), store.sfwFile)
                store.edit { putLong("sfw_version", System.currentTimeMillis()) }
                "SFW wallpaper set"
            } catch (e: Exception) {
                "Couldn't read that image"
            }
            activity.runOnUiThread {
                PaperService.update()
                Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
                done()
            }
        }
    }
}

/** Share target: "Set as SFW wallpaper" from any gallery. */
class SetSfwActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        // Only content: URIs: a file: one could point at this app's own private files
        if (uri?.scheme == "content") Sfw.setImage(this, uri) { finish() } else finish()
    }
}

/** Quick Settings tile. SFW can be turned on from the lock screen; turning it off needs an unlock. */
class SfwTile : TileService() {
    override fun onStartListening() = show()

    override fun onClick() {
        if (Store(this).sfw) {
            if (isLocked) unlockAndRun { change(false) } else change(false)
        } else {
            change(true)
        }
    }

    private fun change(on: Boolean) {
        Sfw.set(this, on)
        show()
    }

    private fun show() {
        qsTile?.apply {
            state = if (Store(this@SfwTile).sfw) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}

/** 1x1 home screen button: green while SFW mode is on. */
class SfwWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TOGGLE) Sfw.set(context, !Store(context).sfw) else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private const val TOGGLE = "com.stashpaper.android.TOGGLE_SFW"

        fun refresh(context: Context) {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val on = Store(context).sfw
            views.setInt(R.id.label, "setBackgroundResource", if (on) R.drawable.widget_on else R.drawable.widget_off)
            views.setContentDescription(R.id.label, if (on) "SFW wallpaper on" else "SFW wallpaper off")
            views.setOnClickPendingIntent(
                R.id.label,
                PendingIntent.getBroadcast(
                    context, 0, Intent(context, SfwWidget::class.java).setAction(TOGGLE),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            AppWidgetManager.getInstance(context)
                .updateAppWidget(ComponentName(context, SfwWidget::class.java), views)
        }
    }
}
