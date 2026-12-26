package com.ivor.openstream.data.playback

import android.graphics.Bitmap
import android.graphics.Matrix
import android.opengl.GLES20
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import com.ivor.openstream.data.settings.VideoShaderCustomization
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Draws one still in any look, through the same program the player draws its frames with, so a
 * preview is what the video will really look like. Close it when done: it holds a GL context.
 */
@UnstableApi
class LookPainter(private val still: Bitmap) : AutoCloseable {
    // A GL context belongs to one thread, so everything here happens on this one.
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "LookPainter") }
    private val dispatcher = thread.asCoroutineDispatcher()
    private var stage: Stage? = null
    private var broken = false

    /** The still in [look], [timeUs] into a video, drawn over [into] if given. Null when this phone can't. */
    suspend fun paint(look: VideoShaderCustomization, timeUs: Long, into: Bitmap? = null): Bitmap? = withContext(dispatcher) {
        if (broken) return@withContext null
        try {
            val stage = stage ?: Stage(still).also { stage = it }
            stage.draw(look, timeUs, into ?: createBitmap(still.width, still.height))
        } catch (e: Exception) {
            Log.w("LookPainter", "No previews on this GPU: ${e.message}")
            broken = true
            null
        }
    }

    override fun close() {
        thread.execute {
            stage?.release()
            stage = null
        }
        thread.shutdown()
    }

    private class Stage(still: Bitmap) {
        private val width = still.width
        private val height = still.height
        private val gl = OffscreenGl.open() ?: throw IllegalStateException("no GL context")
        private val control = VideoShaderControl()
        private val program = VideoShaderProgram(control, useHdr = false)
        private val pixels = ByteBuffer.allocateDirect(width * height * 4)
        private val upright = ByteBuffer.allocateDirect(width * height * 4)
        private var frame = 0
        private var canvas = 0

        init {
            try {
                // GL counts rows from the bottom, as the player's frames do; a bitmap counts from the top.
                val flipped = Bitmap.createBitmap(still, 0, 0, width, height, Matrix().apply { setScale(1f, -1f) }, false)
                frame = GlUtil.createTexture(flipped)
                canvas = GlUtil.createFboForTexture(GlUtil.createTexture(width, height, false))
                program.configure(width, height)
            } catch (e: Exception) {
                gl.close()
                throw e
            }
        }

        fun draw(look: VideoShaderCustomization, timeUs: Long, into: Bitmap): Bitmap {
            control.settings = look.copy(masterEnabled = true)
            GlUtil.focusFramebufferUsingCurrentContext(canvas, width, height)
            program.drawFrame(frame, timeUs)
            pixels.clear()
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            GlUtil.checkGlError()
            upright.clear()
            val row = width * 4
            for (y in height - 1 downTo 0) {
                pixels.limit((y + 1) * row).position(y * row)
                upright.put(pixels)
            }
            upright.flip()
            into.copyPixelsFromBuffer(upright)
            return into
        }

        /** The textures go with the context. */
        fun release() {
            runCatching { program.release() }
            gl.close()
        }
    }
}
