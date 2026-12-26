package com.ivor.openstream.data.streaming

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.ChunkIndex
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.SubtitleParser
import java.io.EOFException
import java.io.IOException
import java.math.BigInteger
import java.util.Locale

@UnstableApi
class MatroskaSeekExtractorsFactory(
    private val dataSourceFactory: DataSource.Factory,
    private val upstream: ExtractorsFactory = DefaultExtractorsFactory()
) : ExtractorsFactory {

    override fun createExtractors(): Array<Extractor> =
        wrap(upstream.createExtractors(), null)

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> = wrap(upstream.createExtractors(uri, responseHeaders), uri)

    override fun experimentalSetTextTrackTranscodingEnabled(
        textTrackTranscodingEnabled: Boolean
    ): ExtractorsFactory {
        upstream.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled)
        return this
    }

    override fun setSubtitleParserFactory(
        subtitleParserFactory: SubtitleParser.Factory
    ): ExtractorsFactory {
        upstream.setSubtitleParserFactory(subtitleParserFactory)
        return this
    }

    private fun wrap(extractors: Array<Extractor>, uri: Uri?): Array<Extractor> =
        Array(extractors.size) { index ->
            val extractor = extractors[index]
            if (extractor is MatroskaExtractor) {
                MatroskaSeekRecoveringExtractor(extractor, uri, dataSourceFactory)
            } else {
                extractor
            }
        }
}

@UnstableApi
private class MatroskaSeekRecoveringExtractor(
    private val delegate: MatroskaExtractor,
    private val uri: Uri?,
    private val dataSourceFactory: DataSource.Factory
) : Extractor {

    private val capture = CaptureBuffer()

    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun init(output: ExtractorOutput) {
        delegate.init(RecoveringExtractorOutput(output, capture, uri, dataSourceFactory))
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        delegate.read(CapturingExtractorInput(input, capture), seekPosition)

    override fun seek(position: Long, timeUs: Long) {
        delegate.seek(position, timeUs)
    }

    override fun release() {
        delegate.release()
    }

    override fun getUnderlyingImplementation(): Extractor = delegate
}

@UnstableApi
private class RecoveringExtractorOutput(
    private val delegate: ExtractorOutput,
    private val capture: CaptureBuffer,
    private val uri: Uri?,
    private val dataSourceFactory: DataSource.Factory
) : ExtractorOutput {

    override fun track(id: Int, type: Int): TrackOutput =
        RecoveringTrackOutput(delegate.track(id, type), id, capture)

    override fun endTracks() {
        delegate.endTracks()
    }

    override fun seekMap(seekMap: SeekMap) {
        val recovered = if (uri != null && seekMap is SeekMap.Unseekable) {
            MatroskaSeekRecovery.recover(
                capture.buffer,
                capture.length,
                uri,
                dataSourceFactory,
                seekMap.durationUs
            )
        } else {
            null
        }
        delegate.seekMap(recovered ?: seekMap)
    }
}

@UnstableApi
private class RecoveringTrackOutput(
    private val delegate: TrackOutput,
    private val trackNumber: Int,
    private val capture: CaptureBuffer
) : TrackOutput {

    override fun format(format: Format) {
        delegate.format(MatroskaLanguageFix.fix(format, trackNumber, capture))
    }

    override fun sampleData(
        input: DataReader,
        length: Int,
        allowEndOfInput: Boolean,
        sampleDataPart: Int
    ): Int = delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean): Int =
        delegate.sampleData(input, length, allowEndOfInput)

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        delegate.sampleData(data, length, sampleDataPart)
    }

    override fun sampleData(data: ParsableByteArray, length: Int) {
        delegate.sampleData(data, length)
    }

    override fun sampleMetadata(
        timeUs: Long,
        flags: Int,
        size: Int,
        offset: Int,
        cryptoData: TrackOutput.CryptoData?
    ) {
        delegate.sampleMetadata(timeUs, flags, size, offset, cryptoData)
    }
}

@UnstableApi
private object MatroskaLanguageFix {
    private val BCP47_REGEX = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*$")

    fun fix(format: Format, trackNumber: Int, capture: CaptureBuffer): Format {
        if (trackNumber <= 0 || capture.length == 0) return format
        val head = MatroskaEbml.parseHead(capture.buffer, capture.length) ?: return format
        val track = head.tracks.firstOrNull { it.number == trackNumber } ?: return format
        val rawLanguage = track.language
        val rawUnset = rawLanguage.isNullOrBlank() ||
            rawLanguage.equals("und", ignoreCase = true) ||
            rawLanguage.equals("unknown", ignoreCase = true)
        if (!rawUnset) return format
        val bcp47 = normalizeBcp47(track.languageBcp47) ?: return format
        if (format.language == bcp47) return format
        return runCatching { format.buildUpon().setLanguage(bcp47).build() }.getOrDefault(format)
    }

    private fun normalizeBcp47(value: String?): String? {
        val cleaned = value?.trim()?.replace('_', '-') ?: return null
        if (cleaned.isEmpty() || cleaned.equals("und", ignoreCase = true)) return null
        if (!BCP47_REGEX.matches(cleaned)) return null
        val tag = runCatching { Locale.forLanguageTag(cleaned).toLanguageTag() }.getOrNull() ?: return null
        if (tag.isEmpty() || tag.equals("und", ignoreCase = true)) return null
        if (!BCP47_REGEX.matches(tag)) return null
        return tag
    }
}

@UnstableApi
private object MatroskaSeekRecovery {
    private const val TAG = "MatroskaSeekRecovery"
    private const val HEADER_BYTES = 16
    private const val SEEK_HEAD_READ_BYTES = 4096
    private const val MAX_SEEK_HEAD_BYTES = 64 * 1024
    private const val MAX_CUES_BYTES = 4 * 1024 * 1024
    private const val MAX_SEEK_HOPS = 8

    fun recover(
        data: ByteArray,
        length: Int,
        uri: Uri,
        dataSourceFactory: DataSource.Factory,
        durationUs: Long
    ): ChunkIndex? {
        if (durationUs == C.TIME_UNSET || durationUs <= 0L) return null
        return try {
            recoverInternal(data, length, uri, dataSourceFactory, durationUs)
        } catch (e: Exception) {
            Log.d(TAG, "Could not read Matroska cues: ${e.message}")
            null
        }
    }

    private fun recoverInternal(
        data: ByteArray,
        length: Int,
        uri: Uri,
        dataSourceFactory: DataSource.Factory,
        durationUs: Long
    ): ChunkIndex? {
        val head = MatroskaEbml.parseHead(data, length) ?: return null
        if (head.segmentSize < 0L) return null
        val segmentStart = head.segmentStart
        val segmentEnd = segmentStart + head.segmentSize
        if (segmentEnd <= segmentStart) return null

        var cuesPosition: Long? = null
        head.seekEntries[MatroskaEbml.ID_CUES]?.let { offset ->
            val absolute = segmentStart + offset
            if (absolute >= segmentStart && absolute < segmentEnd) cuesPosition = absolute
        }
        var nextSeekHead: Long? = head.seekEntries[MatroskaEbml.ID_SEEK_HEAD]?.let {
            segmentStart + it
        }
        val visited = HashSet<Long>()
        var hops = 0
        while (cuesPosition == null && nextSeekHead != null && hops < MAX_SEEK_HOPS) {
            val position = nextSeekHead
            nextSeekHead = null
            hops++
            if (position < segmentStart || position >= segmentEnd) break
            if (!visited.add(position)) break
            val entries = readSeekHeadEntries(uri, position, dataSourceFactory) ?: break
            val cuesOffset = entries[MatroskaEbml.ID_CUES]
            if (cuesOffset != null) {
                val absolute = segmentStart + cuesOffset
                if (absolute >= segmentStart && absolute < segmentEnd) cuesPosition = absolute
                if (cuesPosition != null) break
            }
            val next = entries[MatroskaEbml.ID_SEEK_HEAD]?.let { segmentStart + it }
            if (next != null) nextSeekHead = next
        }
        val cuesAbsolute = cuesPosition ?: return null
        if (cuesAbsolute < segmentStart || cuesAbsolute >= segmentEnd) return null

        val headerBytes = readAt(uri, cuesAbsolute, HEADER_BYTES, dataSourceFactory) ?: return null
        val cuesHeader = MatroskaEbml.readHeader(headerBytes, 0, headerBytes.size) ?: return null
        if (cuesHeader.id != MatroskaEbml.ID_CUES) return null
        val cuesSize = cuesHeader.contentSize
        if (cuesSize <= 0L || cuesSize > MAX_CUES_BYTES) return null
        val payloadPosition = cuesAbsolute + cuesHeader.contentStart
        if (payloadPosition + cuesSize > segmentEnd) return null
        val payload = readAt(uri, payloadPosition, cuesSize.toInt(), dataSourceFactory) ?: return null
        if (payload.size != cuesSize.toInt()) return null
        val videoTrack = head.tracks.firstOrNull { it.type == MatroskaEbml.TRACK_TYPE_VIDEO }?.number
        val cues = MatroskaEbml.parseCues(payload, head.timecodeScale, videoTrack) ?: return null
        return buildSeekMap(cues, segmentStart, segmentEnd, durationUs)
    }

    private fun readSeekHeadEntries(
        uri: Uri,
        position: Long,
        dataSourceFactory: DataSource.Factory
    ): Map<Long, Long>? {
        val prefix = readAt(uri, position, SEEK_HEAD_READ_BYTES, dataSourceFactory) ?: return null
        val header = MatroskaEbml.readHeader(prefix, 0, prefix.size) ?: return null
        if (header.id != MatroskaEbml.ID_SEEK_HEAD) return null
        if (header.contentSize < 0L || header.contentSize > MAX_SEEK_HEAD_BYTES) return null
        val total = header.contentStart + header.contentSize.toInt()
        if (total < header.contentStart) return null
        val whole: ByteArray
        if (prefix.size >= total) {
            whole = prefix
        } else {
            val rest = readAt(
                uri,
                position + prefix.size,
                total - prefix.size,
                dataSourceFactory
            ) ?: return null
            if (rest.size != total - prefix.size) return null
            whole = prefix.copyOf(total)
            System.arraycopy(rest, 0, whole, prefix.size, rest.size)
        }
        val entries = LinkedHashMap<Long, Long>()
        MatroskaEbml.parseSeekHeadEntries(whole, header.contentStart, total, entries)
        return entries
    }

    private fun buildSeekMap(
        cues: MatroskaEbml.Cues,
        segmentStart: Long,
        segmentEnd: Long,
        durationUs: Long
    ): ChunkIndex? {
        val count = cues.timesUs.size
        if (count == 0 || cues.clusterPositions.size != count) return null
        var times = cues.timesUs.copyOf()
        var offsets = LongArray(count)
        for (i in 0 until count) {
            val position = cues.clusterPositions[i]
            if (position < 0L) return null
            val offset = segmentStart + position
            if (offset < segmentStart || offset >= segmentEnd) return null
            offsets[i] = offset
        }
        for (i in 0 until count) {
            if (times[i] < 0L) return null
            if (i > 0) {
                if (times[i] < times[i - 1]) return null
                if (offsets[i] <= offsets[i - 1]) return null
            }
        }
        var sizes = IntArray(count)
        var durations = LongArray(count)
        for (i in 0 until count - 1) {
            val delta = offsets[i + 1] - offsets[i]
            if (delta <= 0L) return null
            sizes[i] = if (delta > Int.MAX_VALUE.toLong()) Int.MAX_VALUE else delta.toInt()
            durations[i] = times[i + 1] - times[i]
        }
        val lastSize = segmentEnd - offsets[count - 1]
        if (lastSize <= 0L) return null
        sizes[count - 1] = if (lastSize > Int.MAX_VALUE.toLong()) Int.MAX_VALUE else lastSize.toInt()
        durations[count - 1] = durationUs - times[count - 1]
        if (durations[count - 1] <= 0L) {
            if (count == 1) return null
            sizes = sizes.copyOf(count - 1)
            offsets = offsets.copyOf(count - 1)
            durations = durations.copyOf(count - 1)
            times = times.copyOf(count - 1)
        }
        if (sizes.isEmpty()) return null
        if (times[times.size - 1] >= durationUs) return null
        return ChunkIndex(sizes, offsets, durations, times)
    }

    private fun readAt(
        uri: Uri,
        position: Long,
        length: Int,
        dataSourceFactory: DataSource.Factory
    ): ByteArray? {
        if (position < 0L || length <= 0) return null
        val spec = DataSpec.Builder()
            .setUri(uri)
            .setPosition(position)
            .setLength(length.toLong())
            .build()
        val source = dataSourceFactory.createDataSource()
        try {
            source.open(spec)
            val output = ByteArray(length)
            var total = 0
            while (total < length) {
                val read = source.read(output, total, length - total)
                if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                total += read
            }
            return if (total == length) output else output.copyOf(total)
        } catch (e: IOException) {
            return null
        } finally {
            try {
                source.close()
            } catch (_: IOException) {
            }
        }
    }
}

@UnstableApi
private class CapturingExtractorInput(
    private val input: ExtractorInput,
    private val capture: CaptureBuffer
) : ExtractorInput {

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val position = input.position
        val read = input.read(buffer, offset, length)
        if (read > 0) capture.append(position, buffer, offset, read)
        return read
    }

    override fun readFully(
        target: ByteArray,
        offset: Int,
        length: Int,
        allowEndOfInput: Boolean
    ): Boolean {
        val position = input.position
        val complete = input.readFully(target, offset, length, allowEndOfInput)
        val read = (input.position - position).toInt()
        if (read > 0) capture.append(position, target, offset, read)
        return complete
    }

    override fun readFully(target: ByteArray, offset: Int, length: Int) {
        val position = input.position
        input.readFully(target, offset, length)
        capture.append(position, target, offset, length)
    }

    override fun skip(length: Int): Int {
        val position = input.position
        if (length > 0 && !capture.sealed && capture.free > 0 &&
            position == capture.length.toLong()
        ) {
            val want = minOf(length, capture.free)
            var read = 0
            while (read < want) {
                val n = input.read(capture.buffer, capture.length, want - read)
                if (n <= 0) break
                read += n
            }
            capture.advance(read)
            if (read < want) return if (read > 0) read else C.RESULT_END_OF_INPUT
            if (read == length) return read
            capture.seal()
            val rest = input.skip(length - read)
            return if (rest == C.RESULT_END_OF_INPUT) read else read + rest
        }
        if (length > 0) capture.seal()
        return input.skip(length)
    }

    override fun skipFully(length: Int, allowEndOfInput: Boolean): Boolean {
        val position = input.position
        if (length > 0 && !capture.sealed && capture.free > 0 &&
            position == capture.length.toLong()
        ) {
            val want = minOf(length, capture.free)
            var read = 0
            while (read < want) {
                val n = input.read(capture.buffer, capture.length, want - read)
                if (n <= 0) {
                    if (read == 0 && allowEndOfInput) return false
                    throw EOFException()
                }
                read += n
            }
            capture.advance(read)
            if (read == length) return true
            capture.seal()
            return input.skipFully(length - read, allowEndOfInput)
        }
        if (length > 0) capture.seal()
        return input.skipFully(length, allowEndOfInput)
    }

    override fun skipFully(length: Int) {
        skipFully(length, false)
    }

    override fun peek(target: ByteArray, offset: Int, length: Int): Int =
        input.peek(target, offset, length)

    override fun peekFully(
        target: ByteArray,
        offset: Int,
        length: Int,
        allowEndOfInput: Boolean
    ): Boolean = input.peekFully(target, offset, length, allowEndOfInput)

    override fun peekFully(target: ByteArray, offset: Int, length: Int) {
        input.peekFully(target, offset, length)
    }

    override fun advancePeekPosition(length: Int, allowEndOfInput: Boolean): Boolean =
        input.advancePeekPosition(length, allowEndOfInput)

    override fun advancePeekPosition(length: Int) {
        input.advancePeekPosition(length)
    }

    override fun resetPeekPosition() {
        input.resetPeekPosition()
    }

    override fun getPeekPosition(): Long = input.peekPosition

    override fun getPosition(): Long = input.position

    override fun getLength(): Long = input.length

    override fun <E : Throwable> setRetryPosition(position: Long, e: E) {
        input.setRetryPosition(position, e)
    }
}

@UnstableApi
private class CaptureBuffer {
    val buffer = ByteArray(CAPTURE_CAPACITY)
    var length = 0
        private set
    var sealed = false
        private set

    val free: Int get() = if (sealed) 0 else buffer.size - length

    fun append(position: Long, source: ByteArray, offset: Int, count: Int) {
        if (sealed || count <= 0) return
        if (position < 0L || position > length.toLong()) {
            sealed = true
            return
        }
        if (position + count <= length.toLong()) return
        val skip = (length - position).toInt()
        val dest = length
        val copy = minOf(count - skip, buffer.size - dest)
        if (copy <= 0) {
            sealed = true
            return
        }
        System.arraycopy(source, offset + skip, buffer, dest, copy)
        length += copy
        if (copy < count - skip || length == buffer.size) sealed = true
    }

    fun advance(count: Int) {
        if (count <= 0) return
        length = (length + count).coerceAtMost(buffer.size)
        if (length == buffer.size) sealed = true
    }

    fun seal() {
        sealed = true
    }

    private companion object {
        const val CAPTURE_CAPACITY = 512 * 1024
    }
}

internal class EbmlHeader(
    val id: Long,
    val contentStart: Int,
    val contentSize: Long
)

internal object MatroskaEbml {
    const val ID_EBML = 0x1A45DFA3L
    const val ID_SEGMENT = 0x18538067L
    const val ID_SEEK_HEAD = 0x114D9B74L
    const val ID_SEEK = 0x4DBBL
    const val ID_SEEK_ID = 0x53ABL
    const val ID_SEEK_POSITION = 0x53ACL
    const val ID_INFO = 0x1549A966L
    const val ID_TIMECODE_SCALE = 0x2AD7B1L
    const val ID_TRACKS = 0x1654AE6BL
    const val ID_TRACK_ENTRY = 0xAEL
    const val ID_TRACK_NUMBER = 0xD7L
    const val ID_TRACK_TYPE = 0x83L
    const val ID_LANGUAGE = 0x22B59CL
    const val ID_LANGUAGE_BCP47 = 0x22B59DL
    const val ID_CLUSTER = 0x1F43B675L
    const val ID_CUES = 0x1C53BB6BL
    const val ID_CUE_POINT = 0xBBL
    const val ID_CUE_TIME = 0xB3L
    const val ID_CUE_TRACK_POSITIONS = 0xB7L
    const val ID_CUE_TRACK = 0xF7L
    const val ID_CUE_CLUSTER_POSITION = 0xF1L
    const val TRACK_TYPE_VIDEO = 1L

    internal class Track(
        val number: Int,
        val type: Long?,
        val language: String?,
        val languageBcp47: String?
    )

    internal class Head(
        val segmentStart: Long,
        val segmentSize: Long,
        val seekEntries: Map<Long, Long>,
        val timecodeScale: Long,
        val tracks: List<Track>
    )

    internal class Cues(
        val timesUs: LongArray,
        val clusterPositions: LongArray
    )

    fun readHeader(data: ByteArray, position: Int, limit: Int): EbmlHeader? {
        if (position < 0 || position >= limit) return null
        val (id, afterId) = readElementId(data, position, limit) ?: return null
        val (size, afterSize) = readVintSize(data, afterId, limit) ?: return null
        return EbmlHeader(id, afterSize, size)
    }

    fun isComplete(header: EbmlHeader, limit: Int): Boolean =
        header.contentSize >= 0L &&
            header.contentSize <= (limit - header.contentStart).toLong()

    fun parseHead(data: ByteArray, length: Int): Head? {
        if (length <= 0) return null
        val limit = minOf(length, data.size)
        val ebml = readHeader(data, 0, limit) ?: return null
        if (ebml.id != ID_EBML || !isComplete(ebml, limit)) return null
        val segmentOffset = ebml.contentStart + ebml.contentSize.toInt()
        if (segmentOffset >= limit) return null
        val segment = readHeader(data, segmentOffset, limit) ?: return null
        if (segment.id != ID_SEGMENT) return null
        val segmentStart = segment.contentStart.toLong()
        val segmentSize = segment.contentSize
        val declaredEnd = if (segmentSize >= 0L && segmentSize <= Long.MAX_VALUE - segmentStart) {
            segmentStart + segmentSize
        } else {
            Long.MAX_VALUE
        }
        val scanEnd = minOf(limit.toLong(), declaredEnd).toInt()
        val seekEntries = LinkedHashMap<Long, Long>()
        var timecodeScale = 1_000_000L
        val tracks = ArrayList<Track>()
        var position = segment.contentStart
        while (position < scanEnd) {
            val header = readHeader(data, position, scanEnd) ?: break
            if (header.id == ID_CLUSTER) break
            val declared = if (header.contentSize >= 0L) {
                header.contentStart.toLong() + header.contentSize
            } else {
                Long.MAX_VALUE
            }
            val fullyCaptured = header.contentSize >= 0L && declared <= scanEnd.toLong()
            val childEnd = minOf(scanEnd.toLong(), declared).toInt()
            when (header.id) {
                ID_SEEK_HEAD -> parseSeekHeadEntries(data, header.contentStart, childEnd, seekEntries)
                ID_INFO -> parseInfo(data, header.contentStart, childEnd) { timecodeScale = it }
                ID_TRACKS -> parseTracks(data, header.contentStart, childEnd, tracks)
            }
            if (!fullyCaptured) break
            position = childEnd
        }
        return Head(segmentStart, segmentSize, seekEntries, timecodeScale, tracks)
    }

    fun parseSeekHeadEntries(
        data: ByteArray,
        start: Int,
        end: Int,
        out: MutableMap<Long, Long>
    ) {
        var position = start
        while (position < end) {
            val seek = readHeader(data, position, end) ?: return
            if (!isComplete(seek, end)) return
            val seekEnd = (seek.contentStart + seek.contentSize).toInt()
            if (seek.id == ID_SEEK) {
                var seekId: Long? = null
                var seekPosition: Long? = null
                var valid = true
                var childPosition = seek.contentStart
                while (childPosition < seekEnd) {
                    val child = readHeader(data, childPosition, seekEnd)
                    if (child == null || !isComplete(child, seekEnd)) {
                        valid = false
                        break
                    }
                    val childEnd = (child.contentStart + child.contentSize).toInt()
                    when (child.id) {
                        ID_SEEK_ID -> seekId = readElementIdValue(data, child.contentStart, childEnd)
                        ID_SEEK_POSITION -> seekPosition = readUnsigned(data, child.contentStart, childEnd)
                    }
                    childPosition = childEnd
                }
                if (valid && seekId != null && seekPosition != null && seekPosition >= 0L) {
                    out.putIfAbsent(seekId, seekPosition)
                }
            }
            position = seekEnd
        }
    }

    /**
     * The places a seek can start from, one per cluster. Many files index their subtitles as well,
     * so several entries share a cluster, and a subtitle's cluster need not hold a video keyframe.
     * Only [videoTrack]'s entries are used, or every entry when it is unknown or has none.
     */
    fun parseCues(data: ByteArray, timecodeScale: Long, videoTrack: Int?): Cues? =
        videoTrack?.let { readCues(data, timecodeScale, it) } ?: readCues(data, timecodeScale, null)

    private fun readCues(data: ByteArray, timecodeScale: Long, track: Int?): Cues? {
        val limit = data.size
        val times = LongList()
        val positions = LongList()
        var lastCluster = -1L
        var position = 0
        while (position < limit) {
            val header = readHeader(data, position, limit) ?: return null
            if (!isComplete(header, limit)) return null
            val childEnd = (header.contentStart + header.contentSize).toInt()
            if (header.id == ID_CUE_POINT) {
                val point = parseCuePoint(data, header.contentStart, childEnd, timecodeScale, track)
                if (point != null && point.second != lastCluster) {
                    times.add(point.first)
                    positions.add(point.second)
                    lastCluster = point.second
                }
            }
            position = childEnd
        }
        if (times.size == 0) return null
        return Cues(times.toArray(), positions.toArray())
    }

    private fun parseInfo(
        data: ByteArray,
        start: Int,
        end: Int,
        onTimecodeScale: (Long) -> Unit
    ) {
        var position = start
        while (position < end) {
            val header = readHeader(data, position, end) ?: return
            if (!isComplete(header, end)) return
            val childEnd = (header.contentStart + header.contentSize).toInt()
            if (header.id == ID_TIMECODE_SCALE) {
                val scale = readUnsigned(data, header.contentStart, childEnd)
                if (scale != null && scale > 0L) onTimecodeScale(scale)
            }
            position = childEnd
        }
    }

    private fun parseTracks(data: ByteArray, start: Int, end: Int, out: MutableList<Track>) {
        var position = start
        while (position < end) {
            val header = readHeader(data, position, end) ?: return
            if (!isComplete(header, end)) return
            val childEnd = (header.contentStart + header.contentSize).toInt()
            if (header.id == ID_TRACK_ENTRY) {
                parseTrackEntry(data, header.contentStart, childEnd, out)
            }
            position = childEnd
        }
    }

    private fun parseTrackEntry(data: ByteArray, start: Int, end: Int, out: MutableList<Track>) {
        var number: Long? = null
        var type: Long? = null
        var language: String? = null
        var languageBcp47: String? = null
        var position = start
        while (position < end) {
            val header = readHeader(data, position, end) ?: return
            if (!isComplete(header, end)) return
            val childEnd = (header.contentStart + header.contentSize).toInt()
            when (header.id) {
                ID_TRACK_NUMBER -> number = readUnsigned(data, header.contentStart, childEnd)
                ID_TRACK_TYPE -> type = readUnsigned(data, header.contentStart, childEnd)
                ID_LANGUAGE -> language = readString(data, header.contentStart, childEnd)
                ID_LANGUAGE_BCP47 -> languageBcp47 = readString(data, header.contentStart, childEnd)
            }
            position = childEnd
        }
        val trackNumber = number
        if (trackNumber != null && trackNumber in 1..Int.MAX_VALUE.toLong()) {
            out += Track(trackNumber.toInt(), type, language, languageBcp47)
        }
    }

    private fun parseCuePoint(
        data: ByteArray,
        start: Int,
        end: Int,
        timecodeScale: Long,
        track: Int?
    ): Pair<Long, Long>? {
        var timeUs: Long? = null
        var clusterPosition: Long? = null
        var position = start
        while (position < end) {
            val header = readHeader(data, position, end) ?: return null
            if (!isComplete(header, end)) return null
            val childEnd = (header.contentStart + header.contentSize).toInt()
            when (header.id) {
                ID_CUE_TIME -> {
                    if (timeUs == null) {
                        val raw = readUnsigned(data, header.contentStart, childEnd) ?: return null
                        timeUs = scaleTimecode(raw, timecodeScale)
                    }
                }
                ID_CUE_TRACK_POSITIONS -> {
                    if (clusterPosition == null) {
                        clusterPosition = clusterPositionFor(track, data, header.contentStart, childEnd)
                    }
                }
            }
            position = childEnd
        }
        val time = timeUs
        val cluster = clusterPosition
        return if (time != null && cluster != null) time to cluster else null
    }

    /** The cluster this entry points at, or null when it is about a track other than [track]. */
    private fun clusterPositionFor(track: Int?, data: ByteArray, start: Int, end: Int): Long? {
        var position = start
        var cluster: Long? = null
        var cueTrack: Long? = null
        while (position < end) {
            val header = readHeader(data, position, end) ?: break
            if (!isComplete(header, end)) break
            val childEnd = (header.contentStart + header.contentSize).toInt()
            when (header.id) {
                ID_CUE_TRACK -> cueTrack = readUnsigned(data, header.contentStart, childEnd)
                ID_CUE_CLUSTER_POSITION ->
                    if (cluster == null) cluster = readUnsigned(data, header.contentStart, childEnd)
            }
            position = childEnd
        }
        return cluster.takeIf { track == null || cueTrack == track.toLong() }
    }

    private fun readElementId(data: ByteArray, start: Int, limit: Int): Pair<Long, Int>? {
        if (start >= limit) return null
        val first = data[start].toInt() and 0xFF
        if (first == 0) return null
        var length = 1
        var mask = 0x80
        while (length <= 4 && (first and mask) == 0) {
            length++
            mask = mask shr 1
        }
        if (length > 4 || start + length > limit) return null
        var value = 0L
        for (index in 0 until length) {
            value = (value shl 8) or (data[start + index].toLong() and 0xFF)
        }
        return value to (start + length)
    }

    private fun readVintSize(data: ByteArray, start: Int, limit: Int): Pair<Long, Int>? {
        if (start >= limit) return null
        val first = data[start].toInt() and 0xFF
        if (first == 0) return null
        var length = 1
        var mask = 0x80
        while (length <= 8 && (first and mask) == 0) {
            length++
            mask = mask shr 1
        }
        if (length > 8 || start + length > limit) return null
        var value = (first and (mask - 1)).toLong()
        for (index in 1 until length) {
            value = (value shl 8) or (data[start + index].toLong() and 0xFF)
        }
        val maxValue = (1L shl (7 * length)) - 1L
        return (if (value == maxValue) -1L else value) to (start + length)
    }

    private fun readUnsigned(data: ByteArray, start: Int, end: Int): Long? {
        val size = end - start
        if (size <= 0 || size > 8) return null
        var value = 0L
        for (index in start until end) {
            value = (value shl 8) or (data[index].toLong() and 0xFF)
        }
        return if (value < 0L) null else value
    }

    private fun readElementIdValue(data: ByteArray, start: Int, end: Int): Long? {
        val size = end - start
        if (size <= 0 || size > 4) return null
        var value = 0L
        for (index in start until end) {
            value = (value shl 8) or (data[index].toLong() and 0xFF)
        }
        return value
    }

    private fun readString(data: ByteArray, start: Int, end: Int): String? {
        val size = end - start
        if (size <= 0 || size > 128) return null
        val text = String(data, start, size, Charsets.UTF_8)
            .trim { it == '\u0000' || it.isWhitespace() }
        return text.ifEmpty { null }
    }

    private fun scaleTimecode(timecode: Long, timecodeScale: Long): Long {
        if (timecode <= 0L || timecodeScale <= 0L) return 0L
        return if (timecode <= Long.MAX_VALUE / timecodeScale) {
            timecode * timecodeScale / 1000L
        } else {
            BigInteger.valueOf(timecode)
                .multiply(BigInteger.valueOf(timecodeScale))
                .divide(BigInteger.valueOf(1000L))
                .toLong()
        }
    }

    private class LongList {
        private var values = LongArray(64)
        var size = 0
            private set

        fun add(value: Long) {
            if (size == values.size) values = values.copyOf(values.size * 2)
            values[size++] = value
        }

        fun toArray(): LongArray = values.copyOf(size)
    }
}
