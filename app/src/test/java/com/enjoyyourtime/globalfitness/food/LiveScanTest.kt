package com.enjoyyourtime.globalfitness.food

import com.enjoyyourtime.globalfitness.food.barcode.BarcodeReader
import com.enjoyyourtime.globalfitness.food.barcode.LiveFrame
import com.enjoyyourtime.globalfitness.food.barcode.LiveScan
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanConfirmer
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanEvent
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanState
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.oned.UPCEReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class LiveScanTest {
    // ---- frames -------------------------------------------------------------------------------------

    /** An upright grey picture (light background, slight noise) with the barcode drawn by ZXing in its centre. */
    private fun scene(code: String, format: BarcodeFormat, width: Int = 480, height: Int = 640): ByteArray {
        val bars = MultiFormatWriter().encode(code, format, width * 6 / 10, height / 5)
        val out = ByteArray(width * height) { i -> (215 + (i * 31) % 20).toByte() }
        val left = (width - bars.width) / 2
        val top = (height - bars.height) / 2
        for (y in 0 until bars.height) for (x in 0 until bars.width) {
            if (bars.get(x, y)) out[(top + y) * width + left + x] = (25 + (x + y) % 15).toByte()
        }
        return out
    }

    /** [src] ([w]×[h]) turned 90° counter-clockwise: [h]×[w]. Written apart from [LiveFrame] on purpose. */
    private fun counterClockwise(src: ByteArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[(w - 1 - x) * h + y] = src[y * w + x]
        return out
    }

    /** What the camera delivers for an upright scene: the picture before it is turned [rotation]° clockwise. */
    private class Camera(val pixels: ByteArray, val width: Int, val height: Int)

    private fun cameraFrame(upright: ByteArray, w: Int, h: Int, rotation: Int): Camera {
        var data = upright
        var cw = w
        var ch = h
        repeat(rotation / 90) {
            data = counterClockwise(data, cw, ch)
            cw = ch.also { ch = cw }
        }
        return Camera(data, cw, ch)
    }

    /**
     * The Y plane as a camera buffer: [rowStride] bytes per row ([padding] after each row's pixels),
     * [pixelStride] bytes per pixel; the last row has no padding (as many devices deliver it).
     */
    private fun plane(frame: Camera, padding: Int, pixelStride: Int = 1): Triple<ByteArray, Int, Int> {
        val rowStride = frame.width * pixelStride + padding
        val size = (frame.height - 1) * rowStride + (frame.width - 1) * pixelStride + 1
        val out = ByteArray(size) { 0x7F }
        for (y in 0 until frame.height) for (x in 0 until frame.width) out[y * rowStride + x * pixelStride] = frame.pixels[y * frame.width + x]
        return Triple(out, rowStride, pixelStride)
    }

    @Test
    fun theWholeFrameComesBackUprightForEveryRotationStrideAndPadding() {
        val w = 120
        val h = 80
        val upright = ByteArray(w * h) { i -> (i * 7 + i / w).toByte() }
        for (rotation in listOf(0, 90, 180, 270)) {
            for ((padding, pixelStride) in listOf(0 to 1, 64 to 1, 13 to 1, 8 to 2)) {
                val frame = cameraFrame(upright, w, h, rotation)
                val (bytes, rowStride, ps) = plane(frame, padding, pixelStride)
                val out = LiveFrame.upright(bytes, frame.width, frame.height, rowStride, ps, rotation, cropWidth = 1f, cropHeight = 1f)
                assertEquals("width at $rotation°", w, out.width)
                assertEquals("height at $rotation°", h, out.height)
                assertArrayEquals("pixels at $rotation°, padding $padding, pixel stride $pixelStride", upright, out.data)
            }
        }
    }

    @Test
    fun theCropKeepsTheCentreOfTheUprightFrame() {
        val w = 100
        val h = 200
        val upright = ByteArray(w * h) { i -> (i % w + i / w).toByte() }
        val frame = cameraFrame(upright, w, h, 90)
        val (bytes, rowStride, ps) = plane(frame, padding = 16)
        val out = LiveFrame.upright(bytes, frame.width, frame.height, rowStride, ps, 90, cropWidth = 0.5f, cropHeight = 0.5f)
        assertEquals(50, out.width)
        assertEquals(100, out.height)
        // Its first pixel is the upright frame's (25, 50).
        assertEquals(upright[50 * w + 25], out.data[0])
        assertEquals(upright[(50 + 99) * w + 25 + 49], out.data.last())
    }

    @Test
    fun aRenderedBarcodeIsReadFromTheCameraPlaneInEveryOrientation() {
        val cases = listOf(
            Triple("4006381333931", BarcodeFormat.EAN_13, "4006381333931"),
            Triple("96385074", BarcodeFormat.EAN_8, "96385074"),
            Triple("036000291452", BarcodeFormat.UPC_A, "036000291452"),
        )
        val w = 480
        val h = 640
        for ((code, format, expected) in cases) {
            val upright = scene(code, format, w, h)
            for (rotation in listOf(0, 90, 180, 270)) {
                val frame = cameraFrame(upright, w, h, rotation)
                val (bytes, rowStride, ps) = plane(frame, padding = 32)
                val grey = LiveFrame.upright(bytes, frame.width, frame.height, rowStride, ps, rotation)
                assertEquals("$format at $rotation°", expected, BarcodeReader.decode(grey.data, grey.width, grey.height))
            }
        }
    }

    @Test
    fun aUpcEFromTheCameraGivesThePhotosTwelveDigitCode() {
        val w = 480
        val h = 640
        val upright = scene("01234565", BarcodeFormat.UPC_E, w, h)
        val fromPhoto = BarcodeReader.decode(upright, w, h)
        assertEquals(UPCEReader.convertUPCEtoUPCA("01234565"), fromPhoto)
        assertEquals("012345000065", fromPhoto)
        for (rotation in listOf(0, 90, 180, 270)) {
            val frame = cameraFrame(upright, w, h, rotation)
            val (bytes, rowStride, ps) = plane(frame, padding = 16)
            val grey = LiveFrame.upright(bytes, frame.width, frame.height, rowStride, ps, rotation)
            assertEquals("UPC-E at $rotation°", fromPhoto, BarcodeReader.decode(grey.data, grey.width, grey.height))
        }
    }

    @Test
    fun successiveFramesWithTheReusedBuffersAndReaderReadEachTheirOwnCode() {
        val w = 480
        val h = 640
        val frames = listOf(
            scene("4006381333931", BarcodeFormat.EAN_13, w, h) to "4006381333931",
            scene("036000291452", BarcodeFormat.UPC_A, w, h) to "036000291452",
            ByteArray(w * h) { 205.toByte() } to null,
            scene("96385074", BarcodeFormat.EAN_8, w, h) to "96385074",
            scene("4006381333931", BarcodeFormat.EAN_13, w, h) to "4006381333931",
        )
        val session = BarcodeReader.Session()
        var into: ByteArray? = null
        for ((pixels, expected) in frames) {
            val camera = cameraFrame(pixels, w, h, 90)
            val (bytes, rowStride, ps) = plane(camera, padding = 32)
            // A direct buffer, as the camera gives (read in place, absolute reads).
            val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.position(it.limit()) }
            val grey = LiveFrame.upright(buffer, camera.width, camera.height, rowStride, ps, 90, into = into)
            if (into != null) assertSame("the crop buffer is reused", into, grey.data)
            into = grey.data
            assertEquals(expected, session.decode(grey.data, grey.width, grey.height))
        }
    }

    @Test
    fun barsTurnedSidewaysOnTheUprightFrameAreStillRead() {
        // The pack held across the frame: its bars run along the width of the upright picture.
        val upright = counterClockwise(scene("4006381333931", BarcodeFormat.EAN_13, 640, 480), 640, 480)
        val (bytes, rowStride, ps) = plane(Camera(upright, 480, 640), padding = 0)
        val grey = LiveFrame.upright(bytes, 480, 640, rowStride, ps, 0)
        assertEquals("4006381333931", BarcodeReader.decode(grey.data, grey.width, grey.height))
    }

    @Test
    fun anEmptyFrameReadsNothing() {
        val blank = ByteArray(480 * 640) { 200.toByte() }
        val grey = LiveFrame.upright(blank, 480, 640, 480, 1, 90)
        assertNull(BarcodeReader.decode(grey.data, grey.width, grey.height))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aPlaneShorterThanItsFrameIsRefused() {
        LiveFrame.upright(ByteArray(100), 20, 10, 20, 1, 0)
    }

    // ---- acceptance -----------------------------------------------------------------------------------

    @Test
    fun aCodeIsAcceptedOnTheSecondConsecutiveFrame() {
        val confirmer = LiveScanConfirmer()
        assertNull(confirmer.offer("4006381333931"))
        assertEquals("4006381333931", confirmer.offer("4006381333931"))
    }

    @Test
    fun anotherCodeOrAFrameWithoutOneStartsOver() {
        val confirmer = LiveScanConfirmer()
        assertNull(confirmer.offer("4006381333931"))
        assertNull(confirmer.offer("96385074"))
        assertNull(confirmer.offer("4006381333931"))
        assertNull(confirmer.offer(null))
        assertNull(confirmer.offer("4006381333931"))
        assertEquals("4006381333931", confirmer.offer("4006381333931"))
    }

    @Test
    fun aWrongCheckDigitIsNeverAccepted() {
        val confirmer = LiveScanConfirmer()
        repeat(5) { assertNull(confirmer.offer("4006381333932")) }
        // Nor anything that is not 8, 12 or 13 digits.
        repeat(3) { assertNull(confirmer.offer("12345")) }
        // And a bad read in between breaks a run of good ones.
        assertNull(confirmer.offer("96385074"))
        assertNull(confirmer.offer("96385075"))
        assertNull(confirmer.offer("96385074"))
        assertEquals("96385074", confirmer.offer("96385074"))
    }

    @Test
    fun anAcceptedCodeStartsOverAndNothingLocks() {
        val confirmer = LiveScanConfirmer()
        confirmer.offer("036000291452")
        assertEquals("036000291452", confirmer.offer("036000291452"))
        // Offered again only after two new frames.
        assertNull(confirmer.offer("036000291452"))
        assertEquals("036000291452", confirmer.offer("036000291452"))
        assertNull(confirmer.offer("4006381333931"))
        assertEquals("4006381333931", confirmer.offer("4006381333931"))
    }

    @Test
    fun aCodeDroppedWhileTheCameraOpensDoesNotStopTheNextOne() {
        // The page drops a code that comes before the camera reports it is open; the confirmer goes on,
        // and the next acceptance, once scanning, is the one the page takes (and keeps: Read is final).
        val confirmer = LiveScanConfirmer()
        var state: LiveScanState = LiveScanState.Starting
        fun frame(code: String?) {
            confirmer.offer(code)?.let { state = LiveScan.reduce(state, LiveScanEvent.Accepted(it)) }
        }
        frame("96385074")
        frame("96385074")
        assertEquals(LiveScanState.Starting, state)
        state = LiveScan.reduce(state, LiveScanEvent.CameraOpen)
        frame("96385074")
        frame("96385074")
        assertEquals(LiveScanState.Read("96385074"), state)
        frame("4006381333931")
        frame("4006381333931")
        assertEquals(LiveScanState.Read("96385074"), state)
    }

    @Test
    fun aReadCodeSurvivesTheActivityBeingRecreated() {
        assertEquals(LiveScanState.Read("96385074"), LiveScan.initial(granted = true, asked = true, deniedForever = false, read = "96385074"))
    }

    @Test
    fun framesFromTheCameraGoThroughTheDecoderAndTheRule() {
        val upright = scene("4006381333931", BarcodeFormat.EAN_13)
        val blank = ByteArray(480 * 640) { 210.toByte() }
        val confirmer = LiveScanConfirmer()
        fun frame(pixels: ByteArray): String? {
            val camera = cameraFrame(pixels, 480, 640, 90)
            val (bytes, rowStride, ps) = plane(camera, padding = 24)
            val grey = LiveFrame.upright(bytes, camera.width, camera.height, rowStride, ps, 90)
            return confirmer.offer(BarcodeReader.decode(grey.data, grey.width, grey.height))
        }
        assertNull(frame(upright))
        assertNull(frame(blank))
        assertNull(frame(upright))
        assertEquals("4006381333931", frame(upright))
    }

    // ---- the page's states ------------------------------------------------------------------------------

    @Test
    fun thePageStartsFromThePermission() {
        assertEquals(LiveScanState.Starting, LiveScan.initial(granted = true, asked = true, deniedForever = true))
        assertEquals(LiveScanState.Asking, LiveScan.initial(granted = false, asked = false, deniedForever = false))
        assertEquals(LiveScanState.Denied(forever = false), LiveScan.initial(granted = false, asked = true, deniedForever = false))
        assertEquals(LiveScanState.Denied(forever = true), LiveScan.initial(granted = false, asked = true, deniedForever = true))
    }

    @Test
    fun thePermissionsAnswer() {
        val asking = LiveScanState.Asking
        assertEquals(LiveScanState.Starting, LiveScan.reduce(asking, LiveScanEvent.Permission(granted = true, canAskAgain = false)))
        assertEquals(LiveScanState.Denied(forever = false), LiveScan.reduce(asking, LiveScanEvent.Permission(granted = false, canAskAgain = true)))
        assertEquals(LiveScanState.Denied(forever = true), LiveScan.reduce(asking, LiveScanEvent.Permission(granted = false, canAskAgain = false)))
        // Allowed later in the system settings (seen when the page resumes).
        assertEquals(LiveScanState.Starting, LiveScan.reduce(LiveScanState.Denied(forever = true), LiveScanEvent.Permission(granted = true, canAskAgain = false)))
        // Taken away while scanning.
        assertEquals(LiveScanState.Denied(forever = false), LiveScan.reduce(LiveScanState.Scanning, LiveScanEvent.Permission(granted = false, canAskAgain = true)))
        // Still granted on resume: nothing changes.
        assertEquals(LiveScanState.Scanning, LiveScan.reduce(LiveScanState.Scanning, LiveScanEvent.Permission(granted = true, canAskAgain = true)))
    }

    @Test
    fun theCameraOpensFailsAndRecovers() {
        var s: LiveScanState = LiveScanState.Starting
        s = LiveScan.reduce(s, LiveScanEvent.CameraOpen)
        assertEquals(LiveScanState.Scanning, s)
        s = LiveScan.reduce(s, LiveScanEvent.CameraError)
        assertEquals(LiveScanState.Failed, s)
        // A recoverable error that clears by itself (another app let the camera go).
        assertEquals(LiveScanState.Scanning, LiveScan.reduce(s, LiveScanEvent.CameraOpen))
        s = LiveScan.reduce(s, LiveScanEvent.Retry)
        assertEquals(LiveScanState.Starting, s)
        assertEquals(LiveScanState.Starting, LiveScan.reduce(LiveScanState.Scanning, LiveScanEvent.Paused))
        assertEquals(LiveScanState.Starting, LiveScan.reduce(LiveScanState.Starting, LiveScanEvent.Retry))
    }

    @Test
    fun aCodeCountsOnlyWhileScanningAndIsFinal() {
        assertEquals(LiveScanState.Starting, LiveScan.reduce(LiveScanState.Starting, LiveScanEvent.Accepted("96385074")))
        assertEquals(LiveScanState.Asking, LiveScan.reduce(LiveScanState.Asking, LiveScanEvent.Accepted("96385074")))
        val read = LiveScan.reduce(LiveScanState.Scanning, LiveScanEvent.Accepted("96385074"))
        assertEquals(LiveScanState.Read("96385074"), read)
        for (e in listOf(LiveScanEvent.CameraError, LiveScanEvent.Paused, LiveScanEvent.Retry, LiveScanEvent.CameraOpen, LiveScanEvent.Accepted("4006381333931"), LiveScanEvent.Permission(false, false))) {
            assertEquals(read, LiveScan.reduce(read, e))
        }
    }

    @Test
    fun theCameraIsBoundOnlyWhenItCanRead() {
        assertTrue(LiveScan.wantsCamera(LiveScanState.Starting))
        assertTrue(LiveScan.wantsCamera(LiveScanState.Scanning))
        assertTrue(LiveScan.wantsCamera(LiveScanState.Failed))
        assertFalse(LiveScan.wantsCamera(LiveScanState.Asking))
        assertFalse(LiveScan.wantsCamera(LiveScanState.Denied(forever = false)))
        assertFalse(LiveScan.wantsCamera(LiveScanState.Read("96385074")))
    }
}
