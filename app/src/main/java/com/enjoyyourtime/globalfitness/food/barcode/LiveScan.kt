package com.enjoyyourtime.globalfitness.food.barcode

import java.nio.ByteBuffer

/**
 * The live barcode scanner's parts that need no camera: the camera's grey frame made upright and
 * cropped to the framing guide, the rule that accepts a code, and the scanner page's states.
 */
object LiveFrame {
    /**
     * Fraction of the upright frame's width and height that is analysed, around the centre. The framing
     * guide drawn on the preview sits inside it; a barcode at the edge of the picture (another product
     * on the shelf) is left out, and fewer pixels are read per frame.
     */
    const val CROP_WIDTH = 0.85f
    const val CROP_HEIGHT = 0.7f

    /** A packed grey image, one byte per pixel, [width] bytes per row. */
    class Grey(val data: ByteArray, val width: Int, val height: Int)

    /**
     * The camera's luminance plane (the Y plane of YUV_420_888) as an upright packed image: [plane] holds
     * [width]×[height] pixels from its index 0, [rowStride] bytes from one row to the next (rows may be
     * padded) and [pixelStride] bytes from one pixel to the next; [rotationDegrees] (0, 90, 180, 270) is
     * how far the frame turns clockwise to stand upright, as CameraX reports it. Only the centre
     * [cropWidth]×[cropHeight] fraction of the upright image is read, straight from [plane] (absolute
     * reads: its position is left as it is). [into] is reused when it has the crop's size (frame after
     * frame of one camera session), else a new array is made.
     */
    fun upright(
        plane: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        rotationDegrees: Int,
        cropWidth: Float = CROP_WIDTH,
        cropHeight: Float = CROP_HEIGHT,
        into: ByteArray? = null,
    ): Grey {
        require(width > 0 && height > 0 && pixelStride >= 1 && rowStride >= (width - 1) * pixelStride + 1)
        require(plane.limit() >= (height - 1) * rowStride + (width - 1) * pixelStride + 1) { "The plane is smaller than its frame" }
        val rotation = ((rotationDegrees % 360) + 360) % 360
        require(rotation % 90 == 0) { "Rotation $rotationDegrees is not a multiple of 90" }
        val turned = rotation == 90 || rotation == 270
        val uprightWidth = if (turned) height else width
        val uprightHeight = if (turned) width else height
        val outWidth = (uprightWidth * cropWidth.coerceIn(0f, 1f)).toInt().coerceIn(1, uprightWidth)
        val outHeight = (uprightHeight * cropHeight.coerceIn(0f, 1f)).toInt().coerceIn(1, uprightHeight)
        val left = (uprightWidth - outWidth) / 2
        val top = (uprightHeight - outHeight) / 2
        val out = into?.takeIf { it.size == outWidth * outHeight } ?: ByteArray(outWidth * outHeight)
        var i = 0
        for (oy in 0 until outHeight) {
            val uy = top + oy
            for (ox in 0 until outWidth) {
                val ux = left + ox
                // The source pixel that lands at (ux, uy) once the frame is turned clockwise by [rotation].
                val sx: Int
                val sy: Int
                when (rotation) {
                    90 -> { sx = uy; sy = height - 1 - ux }
                    180 -> { sx = width - 1 - ux; sy = height - 1 - uy }
                    270 -> { sx = width - 1 - uy; sy = ux }
                    else -> { sx = ux; sy = uy }
                }
                out[i++] = plane.get(sy * rowStride + sx * pixelStride)
            }
        }
        return Grey(out, outWidth, outHeight)
    }

    /** [upright] of a plane held in an array. */
    fun upright(
        plane: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        rotationDegrees: Int,
        cropWidth: Float = CROP_WIDTH,
        cropHeight: Float = CROP_HEIGHT,
        into: ByteArray? = null,
    ): Grey = upright(ByteBuffer.wrap(plane), width, height, rowStride, pixelStride, rotationDegrees, cropWidth, cropHeight, into)
}

/**
 * Accepts a code read live only when its check digit is valid and the same code was read in
 * [REQUIRED] consecutive analysed frames; a frame with no code or another code starts over, and so
 * does an accepted code (it needs [REQUIRED] new frames to be offered again). Which accepted code counts
 * is the page's decision ([LiveScan.reduce] keeps the first one taken while scanning, and drops those
 * that come while the camera is still opening): nothing here locks. Used from the analysis thread only.
 */
class LiveScanConfirmer(private val required: Int = REQUIRED) {
    init {
        require(required >= 1)
    }

    private var candidate: String? = null
    private var count = 0

    /** The [code] read in one frame (null: none); returns the code when this frame makes it accepted. */
    fun offer(code: String?): String? {
        if (code == null || !BarcodeReader.isValidCode(code)) {
            candidate = null
            count = 0
            return null
        }
        if (code == candidate) count++ else {
            candidate = code
            count = 1
        }
        if (count < required) return null
        candidate = null
        count = 0
        return code
    }

    companion object {
        /**
         * Two frames: ZXing already checks the EAN/UPC check digit, so a misread that passes is rare, and
         * one that repeats in the next frame (a different picture of the same bars) rarer still. A third
         * frame would add another ~100-200 ms with nothing left to catch.
         */
        const val REQUIRED = 2
    }
}

/** What the scanner page shows. */
sealed interface LiveScanState {
    /** The camera permission is being asked (the page explains why behind the system dialog). */
    data object Asking : LiveScanState

    /** The permission was refused; [forever]: Android no longer shows its dialog ("don't ask again"). */
    data class Denied(val forever: Boolean) : LiveScanState

    /** The camera is opening. */
    data object Starting : LiveScanState

    /** The preview shows and frames are read. */
    data object Scanning : LiveScanState

    /** The camera did not open or stopped with an error (it may still recover by itself). */
    data object Failed : LiveScanState

    /** A code was accepted: the look-up follows. Final. */
    data class Read(val code: String) : LiveScanState
}

sealed interface LiveScanEvent {
    /** The permission's answer; [canAskAgain]: Android would show its dialog again. */
    data class Permission(val granted: Boolean, val canAskAgain: Boolean) : LiveScanEvent

    data object CameraOpen : LiveScanEvent

    data object CameraError : LiveScanEvent

    /** The screen is no longer resumed: the camera is released, and opens again on resume. */
    data object Paused : LiveScanEvent

    data object Retry : LiveScanEvent

    data class Accepted(val code: String) : LiveScanEvent
}

object LiveScan {
    /** The state a scanner page starts in (again after a configuration change, from what was saved). */
    fun initial(granted: Boolean, asked: Boolean, deniedForever: Boolean, read: String? = null): LiveScanState = when {
        // A code taken just before the activity was recreated (a rotation): its look-up still follows.
        read != null -> LiveScanState.Read(read)
        granted -> LiveScanState.Starting
        asked -> LiveScanState.Denied(deniedForever)
        else -> LiveScanState.Asking
    }

    /** Whether the camera should be bound in [state] (while the screen is resumed). */
    fun wantsCamera(state: LiveScanState): Boolean =
        state == LiveScanState.Starting || state == LiveScanState.Scanning || state == LiveScanState.Failed

    fun reduce(state: LiveScanState, event: LiveScanEvent): LiveScanState {
        if (state is LiveScanState.Read) return state
        return when (event) {
            // Refused, or taken away while the page showed (from the system settings): nothing to read with.
            is LiveScanEvent.Permission -> when {
                !event.granted -> LiveScanState.Denied(forever = !event.canAskAgain)
                state == LiveScanState.Asking || state is LiveScanState.Denied -> LiveScanState.Starting
                else -> state
            }
            LiveScanEvent.CameraOpen -> if (state == LiveScanState.Starting || state == LiveScanState.Failed) LiveScanState.Scanning else state
            LiveScanEvent.CameraError -> if (state == LiveScanState.Starting || state == LiveScanState.Scanning) LiveScanState.Failed else state
            LiveScanEvent.Paused -> if (state == LiveScanState.Scanning) LiveScanState.Starting else state
            LiveScanEvent.Retry -> if (state == LiveScanState.Failed) LiveScanState.Starting else state
            is LiveScanEvent.Accepted -> if (state == LiveScanState.Scanning) LiveScanState.Read(event.code) else state
        }
    }
}
