package com.ivor.openstream.data.streaming

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatroskaCuesTest {

    private fun element(id: Int, content: ByteArray): ByteArray {
        val idBytes = if (id > 0xFF) byteArrayOf((id shr 8).toByte(), id.toByte()) else byteArrayOf(id.toByte())
        return idBytes + (0x80 or content.size).toByte() + content
    }

    private fun number(id: Int, value: Int) =
        element(id, byteArrayOf((value shr 16).toByte(), (value shr 8).toByte(), value.toByte()))

    private fun cue(timeMs: Int, track: Int, cluster: Int) =
        element(0xBB, number(0xB3, timeMs) + element(0xB7, number(0xF7, track) + number(0xF1, cluster)))

    private val scale = 1_000_000L

    @Test
    fun `subtitle entries sharing a cluster do not spoil the video's index`() {
        val data = cue(0, 1, 100) + cue(500, 4, 100) + cue(9_000, 4, 700) +
            cue(10_000, 1, 900) + cue(10_400, 1, 900) + cue(20_000, 1, 1_500)

        val cues = MatroskaEbml.parseCues(data, scale, videoTrack = 1)!!

        assertArrayEquals(longArrayOf(0, 10_000_000, 20_000_000), cues.timesUs)
        assertArrayEquals(longArrayOf(100, 900, 1_500), cues.clusterPositions)
    }

    @Test
    fun `every entry is used when the video has none`() {
        val data = cue(0, 2, 100) + cue(5_000, 2, 400)

        assertEquals(2, MatroskaEbml.parseCues(data, scale, videoTrack = 1)!!.timesUs.size)
        assertEquals(2, MatroskaEbml.parseCues(data, scale, videoTrack = null)!!.timesUs.size)
        assertNull(MatroskaEbml.parseCues(ByteArray(0), scale, videoTrack = 1))
    }
}
