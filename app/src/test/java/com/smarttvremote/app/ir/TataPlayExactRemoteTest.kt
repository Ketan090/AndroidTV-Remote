package com.smarttvremote.app.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks down the tappable layout of the exact Tata Play remote photograph:
 * every mapped button must stay inside the 450 x 800 image, regions must not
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
    fun portraitPhoneFillsTopEdgeToBottomEdgeAndStaysCentred() {
        // 1440 x 3120 px portrait phone.
        val p = TataPlayExactRemote.Placement.fillHeight(1440f, 3120f)
        assertEquals(3120f, p.height, 0.01f)
        assertEquals(0f, p.offsetY, 0.01f)
        assertEquals(3.9f, p.scale, 0.001f)
        // Same aspect ratio: width scales by the exact same factor, no stretch.
        assertEquals(1755f, p.width, 0.01f)
        assertEquals(450f / 800f, p.width / p.height, 0.0001f)
        // Wider than the screen, so the transparent side margins crop equally.
        assertEquals(-157.5f, p.offsetX, 0.01f)
        // Remote body (x 85..363 in the photo) is centred on the screen.
        val bodyCenter = (p.x(85f) + p.x(363f)) / 2f
        assertEquals(p.x(224f), bodyCenter, 0.01f)
        assertEquals(716.1f, bodyCenter, 0.5f)
        assertTrue("body centred", kotlin.math.abs(bodyCenter - 720f) < 5f)
        assertTrue("body left on screen", p.x(85f) >= 0f)
        assertTrue("body right on screen", p.x(363f) <= 1440f)
        // Red LED stays at the physical spot, top-centre above AV.
        assertEquals(720f, p.x(TataPlayExactRemote.LED_X), 0.01f)
        assertEquals(97.5f, p.y(TataPlayExactRemote.LED_Y), 0.01f)
    }

    @Test
    fun wideViewportKeepsWholeRemoteVisibleTopToBottomCentred() {
        val wide = TataPlayExactRemote.Placement.fillHeight(2000f, 1000f)
        assertEquals(1000f, wide.height, 0.01f)
        assertEquals(0f, wide.offsetY, 0.01f)
        assertEquals(1.25f, wide.scale, 0.001f)
        assertEquals(562.5f, wide.width, 0.01f)
        assertEquals(450f / 800f, wide.width / wide.height, 0.0001f)
        // Centred horizontally with side margins.
        assertEquals((2000f - 562.5f) / 2f, wide.offsetX, 0.01f)
        assertEquals(wide.offsetX + wide.width, wide.x(TataPlayExactRemote.IMAGE_WIDTH), 0.01f)
        assertEquals(1281.25f, wide.x(TataPlayExactRemote.IMAGE_WIDTH), 0.01f)
    }

    @Test
    fun indicatorLedSitsAtTheTopCentreAboveTheButtons() {
        val r = TataPlayExactRemote.LED_RADIUS
        val x = TataPlayExactRemote.LED_X
        val y = TataPlayExactRemote.LED_Y
        assertTrue(x - r >= 0f && x + r <= TataPlayExactRemote.IMAGE_WIDTH)
        assertTrue(y - r >= 0f && y + r <= TataPlayExactRemote.IMAGE_HEIGHT)
        // Centred above the AV key, between the TV power and red power keys.
        assertEquals(225f, x, 5f)
        assertTrue("LED above AV", y + r <= hotspots.first { it.id == "av" }.cy - hotspots.first { it.id == "av" }.ry + 1f)
        hotspots.forEach { spot ->
            val overlapX = kotlin.math.abs(x - spot.cx) < r + spot.rx
            val overlapY = kotlin.math.abs(y - spot.cy) < r + spot.ry
            assertFalse("LED overlaps ${spot.id}", overlapX && overlapY)
        }
    }
}
