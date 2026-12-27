package com.stashpaper.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.view.Display
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

object Images {
    fun screen(context: Context): Point {
        val mode = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY).mode
        return Point(mode.physicalWidth, mode.physicalHeight)
    }

    /** Decode, shrunk to just cover the screen, and store as JPEG. Throws if it isn't an image. */
    fun store(context: Context, source: ImageDecoder.Source, to: File) {
        val screen = screen(context)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val (w, h) = info.size.width to info.size.height
            val scale = max(screen.x.toDouble() / w, screen.y.toDouble() / h)
            if (scale < 1) decoder.setTargetSize(ceil(w * scale).toInt(), ceil(h * scale).toInt())
        }
        try {
            val tmp = File(to.path + ".tmp")
            tmp.outputStream().use {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) throw UnusableImage("can't encode")
            }
            if (!tmp.renameTo(to)) throw UnusableImage("can't store")
        } finally {
            bitmap.recycle()
        }
    }
}
