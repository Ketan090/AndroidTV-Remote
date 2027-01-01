package com.smarttvremote.app.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks down the tappable layout of the exact Tata Play remote photograph:
 * every mapped button must stay inside the 824 x 1464 image, regions must not
 * overlap, and only verified RC6 keys may send IR. The cutout keeps the
 * supplied photo's original 824 x 1464 canvas ratio with the white background
 * removed.
 */
class TataPlayExactRemoteTest {

    private val hotspots = TataPlayExactRemote.hotspots

    @Test
    fun idsAreUniqueAndEveryRegionIsInsideThePhoto() {
        assertEquals(hotspots.size, hotspots.map { it.id }.toSet().size)
        hotspots.forEach { spot ->
            assertTrue("${spot.id} positive size", spot.rx > 0f && spot.ry > 0f)
            assertTrue("${spot.id} left >= 0", spot.cx - spot.rx >= 0f)
            assertTrue("${spot.id} top >= 0", spot.cy - spot.ry >= 0f)
            assertTrue("${spot.id} right <= width", spot.cx + spot.rx <= TataPlayExactRemote.IMAGE_WIDTH)
            assertTrue("${spot.id} bottom <= height", spot.cy + spot.ry <= TataPlayExactRemote.IMAGE_HEIGHT)
        }
    }

    @Test
    fun hitRegionsDoNotOverlapEachOther() {
        for (i in hotspots.indices) {
            for (j in i + 1 until hotspots.size) {
                val a = hotspots[i]
                val b = hotspots[j]
                val overlapX = kotlin.math.abs(a.cx - b.cx) < a.rx + b.rx
                val overlapY = kotlin.math.abs(a.cy - b.cy) < a.ry + b.ry
                assertFalse("${a.id} overlaps ${b.id}", overlapX && overlapY)
            }
        }
    }

    @Test
    fun everyButtonOnThePhotoMapsToAVerifiedKeyUnlessHonestlyUnavailable() {
        val unavailable = hotspots.filterNot { it.isAvailable }
        assertEquals(setOf("tv_power", "av"), unavailable.map { it.id }.toSet())
        unavailable.forEach { spot ->
            assertNotNull("${spot.id} needs an explanation", spot.unavailableMessage)
            assertTrue("${spot.id} message not blank", !spot.unavailableMessage.isNullOrBlank())
        }

        // No key is wired twice.
        val keys = hotspots.mapNotNull { it.key }
        assertEquals("duplicate keys", keys.size, keys.toSet().size)
        // The four playback keys and Plan are not on the supplied photograph.
        assertEquals(
            setOf(
                TataPlayKey.PLAN,
                TataPlayKey.REWIND,
                TataPlayKey.PLAY_PAUSE,
                TataPlayKey.FAST_FORWARD,
                TataPlayKey.RECORD,
            ),
            TataPlayExactRemote.keysOnlyInList,
        )
        assertEquals(35, keys.size)
    }

    @Test
    fun everyDigitAndCoreTataPlayControlIsTappable() {
        val keys = hotspots.mapNotNull { it.key }.toSet()
        val required = setOf(
            TataPlayKey.POWER, TataPlayKey.MUTE,
            TataPlayKey.VOLUME_UP, TataPlayKey.VOLUME_DOWN,
            TataPlayKey.CHANNEL_UP, TataPlayKey.CHANNEL_DOWN,
            TataPlayKey.UP, TataPlayKey.DOWN, TataPlayKey.LEFT, TataPlayKey.RIGHT,
            TataPlayKey.OK, TataPlayKey.BACK, TataPlayKey.HOME,
            TataPlayKey.GUIDE, TataPlayKey.INFO, TataPlayKey.HELP,
            TataPlayKey.FAVOURITE, TataPlayKey.ON_DEMAND, TataPlayKey.TV,
            TataPlayKey.SETTINGS, TataPlayKey.APPS,
            TataPlayKey.RED, TataPlayKey.GREEN, TataPlayKey.YELLOW, TataPlayKey.BLUE,
            TataPlayKey.DIGIT_0, TataPlayKey.DIGIT_1, TataPlayKey.DIGIT_2,
            TataPlayKey.DIGIT_3, TataPlayKey.DIGIT_4, TataPlayKey.DIGIT_5,
            TataPlayKey.DIGIT_6, TataPlayKey.DIGIT_7, TataPlayKey.DIGIT_8,
            TataPlayKey.DIGIT_9,
        )
        assertEquals(required, keys)
    }

    @Test
    fun portraitPhoneScalesRemoteLengthToFullScreenHeightCentred() {
        // 1440 x 3120 px portrait phone.
        val viewportW = 1440f
        val viewportH = 3120f
        val p = TataPlayExactRemote.Placement.fitLengthCentered(viewportW, viewportH)
        val contentWidth = TataPlayExactRemote.CONTENT_RIGHT - TataPlayExactRemote.CONTENT_LEFT
        val contentHeight = TataPlayExactRemote.CONTENT_BOTTOM - TataPlayExactRemote.CONTENT_TOP
        // Length (visible body height) fills the screen height exactly.
        assertEquals(viewportH / contentHeight, p.scale, 0.0001f)
        // Original aspect ratio: image scales uniformly, no stretch.
        assertEquals(824f / 1464f, p.width / p.height, 0.0001f)
        val bodyLeft = p.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = p.x(TataPlayExactRemote.CONTENT_RIGHT)
        val bodyTop = p.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = p.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertEquals(0f, bodyTop, 0.05f)
        assertEquals(viewportH, bodyBottom, 0.05f)
        // Centred horizontally with equal left and right margins.
        assertEquals(viewportW / 2f, (bodyLeft + bodyRight) / 2f, 0.05f)
        assertEquals(bodyLeft, viewportW - bodyRight, 0.05f)
        assertEquals(contentWidth / contentHeight, (bodyRight - bodyLeft) / (bodyBottom - bodyTop), 0.0001f)
        assertTrue("body fully visible horizontally", bodyLeft > 0f && bodyRight < viewportW)
        // Red LED stays at the physical spot, top-centre above AV.
        val bodyCenterX = (TataPlayExactRemote.CONTENT_LEFT + TataPlayExactRemote.CONTENT_RIGHT) / 2f
        val bodyCenterY = (TataPlayExactRemote.CONTENT_TOP + TataPlayExactRemote.CONTENT_BOTTOM) / 2f
        assertEquals(viewportW / 2f + (TataPlayExactRemote.LED_X - bodyCenterX) * p.scale, p.x(TataPlayExactRemote.LED_X), 0.05f)
        assertEquals(viewportH / 2f + (TataPlayExactRemote.LED_Y - bodyCenterY) * p.scale, p.y(TataPlayExactRemote.LED_Y), 0.05f)
    }

    @Test
    fun wideViewportStillFitsRemoteLengthToFullScreenHeightCentred() {
        val viewportW = 2000f
        val viewportH = 1000f
        val wide = TataPlayExactRemote.Placement.fitLengthCentered(viewportW, viewportH)
        val contentHeight = TataPlayExactRemote.CONTENT_BOTTOM - TataPlayExactRemote.CONTENT_TOP
        assertEquals(viewportH / contentHeight, wide.scale, 0.0001f)
        assertEquals(824f / 1464f, wide.width / wide.height, 0.0001f)
        val bodyTop = wide.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = wide.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertEquals(0f, bodyTop, 0.05f)
        assertEquals(viewportH, bodyBottom, 0.05f)
        val bodyLeft = wide.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = wide.x(TataPlayExactRemote.CONTENT_RIGHT)
        assertEquals(viewportW / 2f, (bodyLeft + bodyRight) / 2f, 0.05f)
        assertEquals(wide.offsetX + wide.width, wide.x(TataPlayExactRemote.IMAGE_WIDTH), 0.01f)
    }

    @Test
    fun ultraNarrowViewportClampsToWidthSoButtonsStayReachable() {
        // Narrower than the remote body's own 494:1462 ratio.
        val viewportW = 300f
        val viewportH = 2000f
        val narrow = TataPlayExactRemote.Placement.fitLengthCentered(viewportW, viewportH)
        val bodyLeft = narrow.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = narrow.x(TataPlayExactRemote.CONTENT_RIGHT)
        assertEquals(0f, bodyLeft, 0.05f)
        assertEquals(viewportW, bodyRight, 0.05f)
        val bodyTop = narrow.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = narrow.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertEquals(viewportH / 2f, (bodyTop + bodyBottom) / 2f, 0.05f)
        assertEquals(824f / 1464f, narrow.width / narrow.height, 0.0001f)
    }

    @Test
    fun topBezelClearanceKeepsRemoteFlushWithBottom() {
        // Redmi Note 11S: 1080 x 2400 px, 409 ppi -> ~422.5 x 939 dp.
        val viewportW = 422.5f
        val viewportH = 939f
        val inset = 41f // ~6.5 mm bottom bezel left as space above the remote
        val p = TataPlayExactRemote.Placement.fitLengthCentered(viewportW, viewportH, inset)
        val contentWidth = TataPlayExactRemote.CONTENT_RIGHT - TataPlayExactRemote.CONTENT_LEFT
        val contentHeight = TataPlayExactRemote.CONTENT_BOTTOM - TataPlayExactRemote.CONTENT_TOP
        val bodyLeft = p.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = p.x(TataPlayExactRemote.CONTENT_RIGHT)
        val bodyTop = p.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = p.y(TataPlayExactRemote.CONTENT_BOTTOM)
        // Length fits the height below the top clearance and reaches the bottom.
        assertEquals((viewportH - inset) / contentHeight, p.scale, 0.0001f)
        assertEquals(inset, bodyTop, 0.05f)
        assertEquals(viewportH, bodyBottom, 0.05f)
        // Original aspect ratio and horizontal centring are preserved.
        assertEquals(824f / 1464f, p.width / p.height, 0.0001f)
        assertEquals(viewportW / 2f, (bodyLeft + bodyRight) / 2f, 0.05f)
        assertEquals(contentWidth / contentHeight, (bodyRight - bodyLeft) / (bodyBottom - bodyTop), 0.0001f)
    }

    @Test
    fun ultraNarrowWithTopClearanceStaysCentredBelowTheClearance() {
        val viewportW = 300f
        val viewportH = 2000f
        val inset = 41f
        val narrow = TataPlayExactRemote.Placement.fitLengthCentered(viewportW, viewportH, inset)
        val bodyTop = narrow.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = narrow.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertTrue("top clearance respected", bodyTop >= inset - 0.05f)
        assertEquals(inset + (viewportH - inset) / 2f, (bodyTop + bodyBottom) / 2f, 0.05f)
    }

    @Test
    fun indicatorLedSitsAtTheTopCentreAboveTheButtons() {
        val r = TataPlayExactRemote.LED_RADIUS
        val x = TataPlayExactRemote.LED_X
        val y = TataPlayExactRemote.LED_Y
        assertTrue(x - r >= 0f && x + r <= TataPlayExactRemote.IMAGE_WIDTH)
        assertTrue(y - r >= 0f && y + r <= TataPlayExactRemote.IMAGE_HEIGHT)
        // Above the AV key, between the TV power and red power keys.
        assertEquals(406f, x, 1f)
        assertTrue("LED above AV", y + r <= hotspots.first { it.id == "av" }.cy - hotspots.first { it.id == "av" }.ry + 1f)
        hotspots.forEach { spot ->
            val overlapX = kotlin.math.abs(x - spot.cx) < r + spot.rx
            val overlapY = kotlin.math.abs(y - spot.cy) < r + spot.ry
            assertFalse("LED overlaps ${spot.id}", overlapX && overlapY)
        }
    }
}
