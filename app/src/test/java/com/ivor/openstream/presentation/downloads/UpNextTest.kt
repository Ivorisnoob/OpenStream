package com.ivor.openstream.presentation.downloads

import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class UpNextTest {
    private val episodes = (1..4).map {
        DownloadEntity(downloadId = "$it", tmdbId = 1, title = "Show", posterPath = null, mediaType = "tv", episode = it, uri = "", status = 8, progress = 100)
    }

    private fun seen(at: Long) = WatchProgress(1, "tv", 1, 0, "Show", positionMs = 100, durationMs = 100, completed = true, updatedAt = at)
    private fun half(at: Long) = WatchProgress(1, "tv", 1, 0, "Show", positionMs = 50, durationMs = 100, updatedAt = at)

    private fun next(vararg progress: Pair<Int, WatchProgress>): Int {
        val known = progress.toMap()
        return upNext(episodes) { known[it.episode] }.episode
    }

    @Test
    fun `starts at the first when nothing was watched`() = assertEquals(1, next())

    @Test
    fun `goes back to the one left half way`() = assertEquals(2, next(1 to seen(1), 2 to half(2)))

    @Test
    fun `goes on after the one just finished, not back to an older half`() =
        assertEquals(4, next(1 to half(1), 3 to seen(5)))

    @Test
    fun `finds one that was skipped once the last is seen`() = assertEquals(2, next(1 to seen(1), 3 to seen(2), 4 to seen(3)))

    @Test
    fun `starts over when all are seen`() =
        assertEquals(1, next(1 to seen(1), 2 to seen(2), 3 to seen(3), 4 to seen(4)))
}
