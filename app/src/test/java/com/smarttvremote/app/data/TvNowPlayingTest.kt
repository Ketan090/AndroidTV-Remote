package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvNowPlayingTest {

    private fun dump(vararg sessions: String, mediaButton: String? = null): String = buildString {
        appendLine("MEDIA SESSION SERVICE (dumpsys media_session)")
        appendLine()
        appendLine("7 sessions listeners.")
        appendLine("User Records:")
        appendLine("  Last MediaButtonReceiver: null")
        if (mediaButton != null) {
            appendLine("  Media button session is $mediaButton (userId=0)")
        }
        appendLine("  Sessions Stack - have ${sessions.size} sessions:")
        sessions.forEach { appendLine(it.trimIndent().prependIndent("    ")) }
        appendLine("Audio playback (lastly played comes first)")
    }

    private fun session(
        pkg: String,
        tag: String = pkg,
        active: Boolean = true,
        state: String = "PLAYING(3)",
        position: Long = 0,
        speed: Float = 1.0f,
        updated: Long = 8745669,
        metadata: String? = null,
        extraState: String = "",
    ): String = buildString {
        appendLine("$pkg $tag (userId=0)")
        appendLine("  ownerPid=10124, ownerUid=10124, userId=0")
        appendLine("  package=$pkg")
        appendLine("  launchIntent=null")
        appendLine("  mediaButtonReceiver=null")
        appendLine("  active=$active")
        appendLine("  flags=3")
        appendLine("  state=PlaybackState {state=$state, position=$position, buffered position=0, speed=$speed, updated=$updated, actions=2360191, custom actions=[], active item id=0, error=null$extraState}")
        appendLine("  audioAttrs=AudioAttributes: usage=USAGE_MEDIA content=CONTENT_TYPE_MUSIC")
        if (metadata == null) appendLine("  metadata: null") else appendLine("  metadata: size=10, description=$metadata")
        appendLine("  queueTitle=null, size=0")
    }

    @Test
    fun parsesVlcPlayingWithUnknownArtistAndAlbum() {
        val dump = dump(
            session(
                pkg = "org.videolan.vlc",
                tag = "org.videolan.vlc/VLC",
                metadata = "stvr_test, Unknown Artist, Unknown Album",
            ),
            mediaButton = "org.videolan.vlc/VLC",
        )

        val info = TvNowPlayingParser.parse(dump)
        assertNotNull(info)
        info!!
        assertEquals("org.videolan.vlc", info.packageName)
        assertEquals("stvr_test", info.title)
        assertNull(info.artist)
        assertNull(info.album)
        assertEquals(PlaybackStatus.PLAYING, info.status)
        assertEquals(0L, info.positionMs)
        assertNull(info.durationMs)
        assertFalse(info.hasProgress)
        assertNull(info.progress)
        assertEquals(1.0f, info.speed, 0.0001f)
        assertEquals(8745669L, info.updatedElapsedMs)
    }

    @Test
    fun parsesTitleContainingCommasAndUnicode() {
        val dump = dump(
            session(
                pkg = "org.smarttube.stable",
                metadata = "बाबा के अवतार में आए सुनील ग्रोवर, हाथ जोड़कर बैठ गए कपिल शर्मा | The Kapil Sharma Show S2, Kapil Comedy Darbar, null",
            ),
            mediaButton = "org.smarttube.stable/org.smarttube.stable",
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals(
            "बाबा के अवतार में आए सुनील ग्रोवर, हाथ जोड़कर बैठ गए कपिल शर्मा | The Kapil Sharma Show S2",
            info.title,
        )
        assertEquals("Kapil Comedy Darbar", info.artist)
        assertNull(info.album)
        assertEquals(PlaybackStatus.PLAYING, info.status)
    }

    @Test
    fun parsesSmartTubeMetadataWithPublishDate() {
        val dump = dump(
            session(
                pkg = "org.smarttube.stable",
                metadata = "I Bought - Amazon's Top Rated Gadgets !, " +
                    "Gyan Therapy • 902K views • Published on Jul 18, 2026, null",
            ),
            mediaButton = "org.smarttube.stable/org.smarttube.stable",
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals("I Bought - Amazon's Top Rated Gadgets !", info.title)
        assertEquals(
            "Gyan Therapy • 902K views • Published on Jul 18, 2026",
            info.artist,
        )
        assertNull(info.album)
    }

    @Test
    fun parsesPausedStateAndPositionWithoutDuration() {
        val dump = dump(
            session(
                pkg = "com.example.music",
                state = "PAUSED(2)",
                position = 45_000,
                speed = 0.0f,
                metadata = "Track One, Artist One, Album One",
            ),
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals(PlaybackStatus.PAUSED, info.status)
        assertTrue(info.status.isActive)
        assertEquals(45_000L, info.positionMs)
        assertEquals("Track One", info.title)
        assertEquals("Artist One", info.artist)
        assertEquals("Album One", info.album)
        assertNull(info.durationMs)
        assertFalse(info.hasProgress)
    }

    @Test
    fun usesDurationOnlyWhenTheTvReportsIt() {
        val dump = dump(
            session(
                pkg = "com.example.player",
                position = 30_000,
                metadata = "Episode 1, Show, Season 1",
                extraState = ", duration=120000",
            ),
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals(120_000L, info.durationMs)
        assertTrue(info.hasProgress)
        assertEquals(0.25f, info.progress ?: 0f, 0.0001f)
    }

    @Test
    fun ignoresStoppedAndInactiveSessions() {
        val dump = dump(
            session(pkg = "com.amazon.amazonvideo.livingroom", active = false, state = "NONE(0)", metadata = null),
            session(pkg = "com.android.bluetooth", active = false, state = "ERROR(7)", speed = 0.0f, metadata = null),
            session(pkg = "com.example.stopped", active = true, state = "STOPPED(1)", speed = 0.0f, metadata = "Old, Artist, Album"),
        )

        assertNull(TvNowPlayingParser.parse(dump))
    }

    @Test
    fun prefersMediaButtonSessionWhenSeveralAreActive() {
        val dump = dump(
            session(pkg = "com.other.app", state = "PLAYING(3)", metadata = "Other, Someone, Else"),
            session(pkg = "org.videolan.vlc", tag = "org.videolan.vlc/VLC", state = "PAUSED(2)", metadata = "Chosen, Unknown Artist, Unknown Album"),
            mediaButton = "org.videolan.vlc/VLC",
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals("org.videolan.vlc", info.packageName)
        assertEquals("Chosen", info.title)
        assertEquals(PlaybackStatus.PAUSED, info.status)
    }

    @Test
    fun returnsNullForEmptyOrUnrelatedDump() {
        assertNull(TvNowPlayingParser.parse(""))
        assertNull(TvNowPlayingParser.parse("MEDIA SESSION SERVICE\n  Sessions Stack - have 0 sessions:\n"))
        assertNull(TvNowPlayingParser.parse("garbage without a sessions stack"))
    }

    @Test
    fun extrapolatesPositionOnlyWhenTheTvReportsAMovingPosition() {
        val advancing = TvNowPlaying(
            packageName = "com.google.android.youtube.tv",
            title = "Me at the zoo",
            artist = null,
            album = null,
            status = PlaybackStatus.PLAYING,
            positionMs = 10_000,
            durationMs = null,
            speed = 1.0f,
            updatedElapsedMs = 0L,
            positionAdvancing = true,
        )
        assertEquals(10_000L, advancing.positionAt(1_000, 1_000))
        assertEquals(15_000L, advancing.positionAt(1_000, 6_000))
        assertNull(advancing.progressAt(1_000, 6_000))

        val stalled = advancing.copy(positionAdvancing = false)
        assertEquals(10_000L, stalled.positionAt(1_000, 6_000))

        val paused = advancing.copy(status = PlaybackStatus.PAUSED)
        assertEquals(10_000L, paused.positionAt(1_000, 6_000))

        val withDuration = advancing.copy(durationMs = 60_000)
        assertEquals(0.25f, withDuration.progressAt(1_000, 6_000)!!, 0.0001f)
    }

    @Test
    fun keepsSessionWithoutMetadataSoStateIsStillTruthful() {
        val dump = dump(
            session(pkg = "com.example.buffering", state = "BUFFERING(6)", speed = 0.0f, metadata = null),
        )

        val info = TvNowPlayingParser.parse(dump)!!
        assertEquals("com.example.buffering", info.packageName)
        assertNull(info.title)
        assertNull(info.artist)
        assertNull(info.album)
        assertEquals(PlaybackStatus.BUFFERING, info.status)
    }

    @Test
    fun seekKeyStepsConvertsClickTargetToApproximateKeyTaps() {
        // 600 s media, 10 s per key: clicking 30% ahead asks for 18 steps, capped at 12.
        assertEquals(12, seekKeySteps(0.1f, 0.4f, 600_000L))
        // 100 s media: from 10% to 50% is 40 s = 4 steps.
        assertEquals(4, seekKeySteps(0.1f, 0.5f, 100_000L))
        assertEquals(-3, seekKeySteps(0.5f, 0.2f, 100_000L))
        assertEquals(0, seekKeySteps(0.5f, 0.5f, 100_000L))
        // Clamps out-of-range fractions instead of overshooting.
        assertEquals(0, seekKeySteps(0f, -1f, 100_000L))
        assertEquals(0, seekKeySteps(1f, 2f, 100_000L))
        // Without a reported duration no honest target can be computed.
        assertNull(seekKeySteps(0.1f, 0.9f, null))
        assertNull(seekKeySteps(0.1f, 0.9f, 0L))
    }
}
