package com.notimirror.app.mirror

import java.io.DataInputStream
import java.io.DataOutputStream

object ScreenMirrorProtocol {
    const val PORT = 45457
    const val TYPE_VIDEO_FRAME: Byte = 0x01
    const val TYPE_VIDEO_CONFIG: Byte = 0x02
    const val TYPE_TOUCH_GESTURE: Byte = 0x10

    fun writeVideoConfig(out: DataOutputStream, width: Int, height: Int) {
        synchronized(out) {
            out.writeByte(TYPE_VIDEO_CONFIG.toInt())
            out.writeInt(width)
            out.writeInt(height)
            out.flush()
        }
    }

    fun writeVideoFrame(out: DataOutputStream, flags: Int, ptsUs: Long, data: ByteArray, length: Int) {
        synchronized(out) {
            out.writeByte(TYPE_VIDEO_FRAME.toInt())
            out.writeInt(length)
            out.writeInt(flags)
            out.writeLong(ptsUs)
            out.write(data, 0, length)
            out.flush()
        }
    }

    fun writeTouchGesture(
        out: DataOutputStream,
        normX1: Float,
        normY1: Float,
        normX2: Float,
        normY2: Float,
        durationMs: Long
    ) {
        synchronized(out) {
            out.writeByte(TYPE_TOUCH_GESTURE.toInt())
            out.writeFloat(normX1.coerceIn(0f, 1f))
            out.writeFloat(normY1.coerceIn(0f, 1f))
            out.writeFloat(normX2.coerceIn(0f, 1f))
            out.writeFloat(normY2.coerceIn(0f, 1f))
            out.writeLong(durationMs.coerceIn(30L, 2000L))
            out.flush()
        }
    }

    data class TouchGesture(
        val normX1: Float,
        val normY1: Float,
        val normX2: Float,
        val normY2: Float,
        val durationMs: Long
    )

    fun readTouchGesture(input: DataInputStream): TouchGesture {
        val x1 = input.readFloat()
        val y1 = input.readFloat()
        val x2 = input.readFloat()
        val y2 = input.readFloat()
        val dur = input.readLong()
        return TouchGesture(x1, y1, x2, y2, dur)
    }
}
