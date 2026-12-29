package com.smarttvremote.app.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks down the tappable layout of the exact Tata Play remote photograph:
 * every mapped button must stay inside the 824 x 1464 image, regions must not
 * overlap, and only verified RC6 keys may send IR.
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
    fun portraitPhoneCentresRemoteVerticallyAndHorizontally() {
        // 1440 x 3120 px portrait phone.
        val viewportW = 1440f
        val viewportH = 3120f
        val p = TataPlayExactRemote.Placement.fitCentered(viewportW, viewportH)
        val contentWidth = TataPlayExactRemote.CONTENT_RIGHT - TataPlayExactRemote.CONTENT_LEFT
        val contentHeight = TataPlayExactRemote.CONTENT_BOTTOM - TataPlayExactRemote.CONTENT_TOP
        val expectedScale = minOf(
            viewportW * (1f - 2f * TataPlayExactRemote.FIT_MARGIN_FRACTION) / contentWidth,
            viewportH * (1f - 2f * TataPlayExactRemote.FIT_MARGIN_FRACTION) / contentHeight,
        )
        assertEquals(expectedScale, p.scale, 0.0001f)
        // Same aspect ratio: image scales uniformly, no stretch.
        assertEquals(824f / 1464f, p.width / p.height, 0.0001f)
        // Visible remote body is centred in both axes.
        val bodyLeft = p.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = p.x(TataPlayExactRemote.CONTENT_RIGHT)
        val bodyTop = p.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = p.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertEquals(viewportW / 2f, (bodyLeft + bodyRight) / 2f, 0.05f)
        assertEquals(viewportH / 2f, (bodyTop + bodyBottom) / 2f, 0.05f)
        // Equal top and bottom margins, and equal left and right margins.
        assertEquals(bodyTop, viewportH - bodyBottom, 0.05f)
        assertEquals(bodyLeft, viewportW - bodyRight, 0.05f)
        assertEquals(viewportH * TataPlayExactRemote.FIT_MARGIN_FRACTION, bodyTop, 0.05f)
        assertTrue("body fully visible horizontally", bodyLeft > 0f && bodyRight < viewportW)
        assertTrue("body fully visible vertically", bodyTop > 0f && bodyBottom < viewportH)
        // Red LED stays at the physical spot, top-centre above AV.
        assertEquals(720f + 1.5f * p.scale, p.x(TataPlayExactRemote.LED_X), 0.05f)
        assertEquals(1560f - 633f * p.scale, p.y(TataPlayExactRemote.LED_Y), 0.05f)
    }

    @Test
    fun wideViewportCentresWholeRemoteWithEqualMargins() {
        val viewportW = 2000f
        val viewportH = 1000f
        val wide = TataPlayExactRemote.Placement.fitCentered(viewportW, viewportH)
        val contentWidth = TataPlayExactRemote.CONTENT_RIGHT - TataPlayExactRemote.CONTENT_LEFT
        val contentHeight = TataPlayExactRemote.CONTENT_BOTTOM - TataPlayExactRemote.CONTENT_TOP
        val expectedScale = minOf(
            viewportW * (1f - 2f * TataPlayExactRemote.FIT_MARGIN_FRACTION) / contentWidth,
            viewportH * (1f - 2f * TataPlayExactRemote.FIT_MARGIN_FRACTION) / contentHeight,
        )
        assertEquals(expectedScale, wide.scale, 0.0001f)
        assertEquals(824f / 1464f, wide.width / wide.height, 0.0001f)
        // Height-limited on a wide viewport: top and bottom margins match.
        val bodyTop = wide.y(TataPlayExactRemote.CONTENT_TOP)
        val bodyBottom = wide.y(TataPlayExactRemote.CONTENT_BOTTOM)
        assertEquals(viewportH * TataPlayExactRemote.FIT_MARGIN_FRACTION, bodyTop, 0.05f)
        assertEquals(viewportH * TataPlayExactRemote.FIT_MARGIN_FRACTION, viewportH - bodyBottom, 0.05f)
        assertEquals(viewportH / 2f, (bodyTop + bodyBottom) / 2f, 0.05f)
        val bodyLeft = wide.x(TataPlayExactRemote.CONTENT_LEFT)
        val bodyRight = wide.x(TataPlayExactRemote.CONTENT_RIGHT)
        assertEquals(viewportW / 2f, (bodyLeft + bodyRight) / 2f, 0.05f)
        assertEquals(wide.offsetX + wide.width, wide.x(TataPlayExactRemote.IMAGE_WIDTH), 0.01f)
    }

    @Test
    fun indicatorLedSitsAtTheTopCentreAboveTheButtons() {
        val r = TataPlayExactRemote.LED_RADIUS
        val x = TataPlayExactRemote.LED_X
        val y = TataPlayExactRemote.LED_Y
        assertTrue(x - r >= 0f && x + r <= TataPlayExactRemote.IMAGE_WIDTH)
        assertTrue(y - r >= 0f && y + r <= TataPlayExactRemote.IMAGE_HEIGHT)
        // Centred above the AV key, between the TV power and red power keys.
        assertEquals(414f, x, 1.5f)
        assertTrue("LED above AV", y + r <= hotspots.first { it.id == "av" }.cy - hotspots.first { it.id == "av" }.ry + 1f)
        hotspots.forEach { spot ->
            val overlapX = kotlin.math.abs(x - spot.cx) < r + spot.rx
            val overlapY = kotlin.math.abs(y - spot.cy) < r + spot.ry
            assertFalse("LED overlaps ${spot.id}", overlapX && overlapY)
        }
    }
}
