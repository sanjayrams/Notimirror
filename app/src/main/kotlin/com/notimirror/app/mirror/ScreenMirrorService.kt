package com.notimirror.app.mirror

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.notimirror.app.MainActivity
import com.notimirror.app.NotiMirrorApp
import com.notimirror.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ServerSocket
import java.net.Socket

class ScreenMirrorService : Service() {

    companion object {
        private const val TAG = "ScreenMirrorService"
        private const val NOTIFICATION_ID = 1002
        const val ACTION_START = "com.notimirror.app.mirror.START"
        const val ACTION_STOP = "com.notimirror.app.mirror.STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _hasViewer = MutableStateFlow(false)
        val hasViewer: StateFlow<Boolean> = _hasViewer.asStateFlow()

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenMirrorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenMirrorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var encoder: MediaCodec? = null
    private var inputSurface: Surface? = null

    private var serverSocket: ServerSocket? = null
    @Volatile
    private var clientOutput: DataOutputStream? = null
    private var clientSocket: Socket? = null

    private var encodeJob: Job? = null
    private var serverJob: Job? = null

    private var videoWidth = 720
    private var videoHeight = 1280
    @Volatile
    private var codecConfigBytes: ByteArray? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cleanup()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("Live Screen Mirror ready on port ${ScreenMirrorProtocol.PORT}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startProjectionAndServer(resultCode, resultData)
        return START_NOT_STICKY
    }

    private fun startProjectionAndServer(resultCode: Int, resultData: Intent) {
        cleanup()
        try {
            val wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)

            val aspect = metrics.heightPixels.toFloat() / metrics.widthPixels.toFloat().coerceAtLeast(1f)
            videoWidth = 720
            videoHeight = ((720f * aspect).toInt() and 0xFFFE).coerceIn(480, 1600)

            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
            mediaProjection = projection

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoWidth, videoHeight).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()

            encoder = codec
            inputSurface = surface

            virtualDisplay = projection?.createVirtualDisplay(
                "NotiMirrorDisplay",
                videoWidth,
                videoHeight,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )

            _isRunning.value = true
            startEncoderLoop(codec)
            startTcpServer()
        } catch (e: Exception) {
            Log.e(TAG, "Failed starting screen mirror", e)
            cleanup()
            stopSelf()
        }
    }

    private fun startEncoderLoop(codec: MediaCodec) {
        encodeJob = scope.launch {
            val bufferInfo = MediaCodec.BufferInfo()
            while (isActive) {
                try {
                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val bytes = ByteArray(bufferInfo.size)
                            outBuf.get(bytes)

                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                codecConfigBytes = bytes
                            }

                            clientOutput?.let { out ->
                                try {
                                    ScreenMirrorProtocol.writeVideoFrame(
                                        out,
                                        bufferInfo.flags,
                                        bufferInfo.presentationTimeUs,
                                        bytes,
                                        bytes.size
                                    )
                                } catch (e: Exception) {
                                    Log.w(TAG, "Client write failed: ${e.message}")
                                    closeClient()
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                } catch (e: Exception) {
                    if (isActive) Log.w(TAG, "Encoder loop error: ${e.message}")
                    break
                }
            }
        }
    }

    private fun startTcpServer() {
        serverJob = scope.launch {
            try {
                val ss = ServerSocket(ScreenMirrorProtocol.PORT)
                serverSocket = ss
                while (isActive) {
                    val socket = ss.accept()
                    closeClient()
                    socket.tcpNoDelay = true
                    clientSocket = socket
                    val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))

                    ScreenMirrorProtocol.writeVideoConfig(out, videoWidth, videoHeight)
                    codecConfigBytes?.let { cfg ->
                        ScreenMirrorProtocol.writeVideoFrame(out, MediaCodec.BUFFER_FLAG_CODEC_CONFIG, 0L, cfg, cfg.size)
                    }
                    clientOutput = out
                    _hasViewer.value = true

                    // Request an immediate keyframe so the bike screen renders instantaneously
                    try {
                        val params = Bundle().apply {
                            putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                        }
                        encoder?.setParameters(params)
                    } catch (_: Exception) {
                    }

                    // Listen for touch gestures from Bike Phone
                    launch {
                        try {
                            while (isActive) {
                                val type = input.readByte()
                                if (type == ScreenMirrorProtocol.TYPE_TOUCH_GESTURE) {
                                    val g = ScreenMirrorProtocol.readTouchGesture(input)
                                    TouchForwardingService.instance?.performGesture(
                                        g.normX1, g.normY1, g.normX2, g.normY2, g.durationMs
                                    )
                                }
                            }
                        } catch (_: Exception) {
                            closeClient()
                        }
                    }
                }
            } catch (e: Exception) {
                if (isActive) Log.w(TAG, "ScreenMirror TCP server stopped: ${e.message}")
            }
        }
    }

    private fun closeClient() {
        _hasViewer.value = false
        clientOutput = null
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientSocket = null
    }

    private fun cleanup() {
        _isRunning.value = false
        closeClient()
        encodeJob?.cancel()
        serverJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            encoder?.stop()
            encoder?.release()
        } catch (_: Exception) {
        }
        encoder = null
        try {
            inputSurface?.release()
        } catch (_: Exception) {
        }
        inputSurface = null
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(this, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, NotiMirrorApp.CHANNEL_ID_SERVICE)
            .setContentTitle("NotiMirror Live Screen")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        cleanup()
        scope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
