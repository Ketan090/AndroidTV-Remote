package com.smarttvremote.app.connection

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaFormat
import com.smarttvremote.app.data.H264AccessUnitParser
import com.smarttvremote.app.data.YuvFrameConverter
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Decodes a raw H.264 Annex B stream on the phone with `MediaCodec`, without
 * any Surface or EGL, and delivers every decoded frame as an ARGB [Bitmap]
 * down-sampled to [targetWidth]. Frames come from the codec's own YUV output,
 * so the reported frame count is always the number of real decoded frames.
 *
 * [submit] is called from the ADB stream thread; decoding runs on its own
 * thread so pipe reads never wait for the decoder. If the codec rejects the
 * stream, [isFailed] becomes true and the viewer falls back to raw captures.
 */
class H264StreamDecoder(
    private val targetWidth: Int,
    private val onFrame: (Bitmap) -> Unit,
    private val widthHint: Int = 1280,
    private val heightHint: Int = 720,
) {
    private val parser = H264AccessUnitParser()
    private val queue = ArrayDeque<ByteArray>()
    private val lock = Object()
    private val frameCount = AtomicInteger(0)
    private val bufferInfo = MediaCodec.BufferInfo()

    @Volatile
    private var running = true

    @Volatile
    var isFailed: Boolean = false
        private set

    private var thread: Thread? = null
    private var codec: MediaCodec? = null
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var configKey: String? = null
    private var ptsUs = 0L

    fun start() {
        val worker = Thread({ runLoop() }, "TvH264Decoder")
        worker.isDaemon = true
        thread = worker
        worker.start()
    }

    fun frames(): Int = frameCount.get()

    fun submit(bytes: ByteArray) {
        val units = parser.feed(bytes)
        if (units.isNotEmpty()) {
            synchronized(lock) {
                queue.addAll(units)
                lock.notifyAll()
            }
        }
    }

    fun stop() {
        running = false
        synchronized(lock) { lock.notifyAll() }
        val worker = thread
        worker?.let { runCatching { it.join(1_500L) } }
        if (worker?.isAlive == true) runCatching { worker.interrupt() }
        thread = null
        releaseCodec()
    }

    private fun runLoop() {
        try {
            while (running) {
                var unit: ByteArray? = null
                synchronized(lock) {
                    if (queue.isEmpty()) {
                        try {
                            lock.wait(20L)
                        } catch (_: InterruptedException) {
                            return
                        }
                    }
                    if (queue.isNotEmpty()) unit = queue.removeFirst()
                }
                val au = unit
                if (au != null) decodeAccessUnit(au)
                drainOutput(0L)
            }
        } catch (_: Throwable) {
            if (running) isFailed = true
        } finally {
            releaseCodec()
        }
    }

    private fun decodeAccessUnit(unit: ByteArray) {
        val payload = ByteArrayOutputStream(unit.size)
        for (nal in H264AccessUnitParser.nalUnits(unit)) {
            if (nal.isEmpty()) continue
            val type = nal[0].toInt() and 0x1F
            when (type) {
                7 -> sps = nal
                8 -> pps = nal
                1, 5 -> {
                    payload.write(0)
                    payload.write(0)
                    payload.write(0)
                    payload.write(1)
                    payload.write(nal)
                }
                else -> {
                    payload.write(0)
                    payload.write(0)
                    payload.write(0)
                    payload.write(1)
                    payload.write(nal)
                }
            }
        }
        val data = payload.toByteArray()
        if (data.isEmpty()) return
        val decoder = ensureCodec() ?: return
        val inputIndex = decoder.dequeueInputBuffer(10_000L)
        if (inputIndex < 0) return
        val input = decoder.getInputBuffer(inputIndex) ?: return
        input.clear()
        if (data.size > input.capacity()) return
        input.put(data)
        decoder.queueInputBuffer(inputIndex, 0, data.size, ptsUs, 0)
        ptsUs += FRAME_INTERVAL_US
    }

    private fun ensureCodec(): MediaCodec? {
        val curSps = sps ?: return null
        val curPps = pps ?: return null
        val key = "${curSps.contentHashCode()}:${curPps.contentHashCode()}"
        codec?.let { if (configKey == key) return it }
        releaseCodec()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, widthHint, heightHint).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(curSps))
            setByteBuffer("csd-1", ByteBuffer.wrap(curPps))
        }
        val created = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        created.configure(format, null, null, 0)
        created.start()
        codec = created
        configKey = key
        ptsUs = 0L
        return created
    }

    private fun drainOutput(timeoutUs: Long) {
        val decoder = codec ?: return
        while (true) {
            val index = decoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) break
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (index < 0) continue
            try {
                if (bufferInfo.size > 0) {
                    val image = decoder.getOutputImage(index)
                    if (image != null) {
                        try {
                            val planes = image.planes
                            if (planes.size >= 3) {
                                val frame = YuvFrameConverter.convert(
                                    width = image.width,
                                    height = image.height,
                                    y = planes[0].buffer,
                                    yRowStride = planes[0].rowStride,
                                    u = planes[1].buffer,
                                    uRowStride = planes[1].rowStride,
                                    v = planes[2].buffer,
                                    vRowStride = planes[2].rowStride,
                                    uvPixelStride = planes[1].pixelStride,
                                    targetWidth = targetWidth,
                                )
                                if (frame != null) {
                                    val bitmap = Bitmap.createBitmap(
                                        frame.pixels,
                                        frame.width,
                                        frame.height,
                                        Bitmap.Config.ARGB_8888,
                                    )
                                    frameCount.incrementAndGet()
                                    onFrame(bitmap)
                                }
                            }
                        } finally {
                            image.close()
                        }
                    }
                }
            } finally {
                decoder.releaseOutputBuffer(index, false)
            }
        }
    }

    private fun releaseCodec() {
        val current = codec
        codec = null
        configKey = null
        if (current != null) {
            runCatching { current.stop() }
            runCatching { current.release() }
        }
    }

    private companion object {
        const val FRAME_INTERVAL_US = 33_333L
    }
}
