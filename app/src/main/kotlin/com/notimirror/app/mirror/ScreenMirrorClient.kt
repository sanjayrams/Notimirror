package com.notimirror.app.mirror

import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

enum class MirrorClientState {
    DISCONNECTED,
    CONNECTING,
    STREAMING
}

class ScreenMirrorClient {

    companion object {
        private const val TAG = "ScreenMirrorClient"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(MirrorClientState.DISCONNECTED)
    val state: StateFlow<MirrorClientState> = _state.asStateFlow()

    private val _videoAspect = MutableStateFlow(9f / 16f)
    val videoAspect: StateFlow<Float> = _videoAspect.asStateFlow()

    private var connectionJob: Job? = null
    private var socket: Socket? = null
    @Volatile
    private var output: DataOutputStream? = null
    private var decoder: MediaCodec? = null

    fun connect(hostIp: String, surface: Surface) {
        disconnect()
        val cleanIp = hostIp.trim()
        if (cleanIp.isBlank()) return

        connectionJob = scope.launch {
            while (isActive) {
                try {
                    _state.value = MirrorClientState.CONNECTING
                    val sock = Socket()
                    sock.tcpNoDelay = true
                    sock.soTimeout = 10_000
                    sock.connect(InetSocketAddress(cleanIp, ScreenMirrorProtocol.PORT), 4000)
                    socket = sock

                    val input = DataInputStream(BufferedInputStream(sock.getInputStream()))
                    output = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))

                    val bufferInfo = MediaCodec.BufferInfo()
                    while (isActive) {
                        val type = input.readByte()
                        when (type) {
                            ScreenMirrorProtocol.TYPE_VIDEO_CONFIG -> {
                                val w = input.readInt()
                                val h = input.readInt()
                                _videoAspect.value = w.toFloat() / h.toFloat().coerceAtLeast(1f)
                                initDecoder(w, h, surface)
                                _state.value = MirrorClientState.STREAMING
                            }
                            ScreenMirrorProtocol.TYPE_VIDEO_FRAME -> {
                                val length = input.readInt()
                                val flags = input.readInt()
                                val pts = input.readLong()
                                val data = ByteArray(length)
                                input.readFully(data)

                                val codec = decoder ?: continue
                                val inIdx = codec.dequeueInputBuffer(10_000L)
                                if (inIdx >= 0) {
                                    val buf = codec.getInputBuffer(inIdx)
                                    buf?.clear()
                                    buf?.put(data)
                                    codec.queueInputBuffer(inIdx, 0, length, pts, flags)
                                }

                                var outIdx = codec.dequeueOutputBuffer(bufferInfo, 0L)
                                while (outIdx >= 0) {
                                    codec.releaseOutputBuffer(outIdx, true)
                                    outIdx = codec.dequeueOutputBuffer(bufferInfo, 0L)
                                }
                            }
                        }
                    }
                } catch (_: CancellationException) {
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "Mirror stream interrupted: ${e.message}. Reconnecting...")
                    _state.value = MirrorClientState.CONNECTING
                    releaseDecoder()
                    closeSocket()
                    delay(2000L)
                }
            }
        }
    }

    private fun initDecoder(width: Int, height: Int, surface: Surface) {
        releaseDecoder()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, surface, null, 0)
        codec.start()
        decoder = codec
    }

    fun sendGesture(normX1: Float, normY1: Float, normX2: Float, normY2: Float, durationMs: Long) {
        scope.launch {
            try {
                output?.let { out ->
                    ScreenMirrorProtocol.writeTouchGesture(out, normX1, normY1, normX2, normY2, durationMs)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed sending touch gesture: ${e.message}")
            }
        }
    }

    private fun releaseDecoder() {
        try {
            decoder?.stop()
            decoder?.release()
        } catch (_: Exception) {
        }
        decoder = null
    }

    private fun closeSocket() {
        output = null
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
    }

    fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        closeSocket()
        releaseDecoder()
        _state.value = MirrorClientState.DISCONNECTED
    }
}
