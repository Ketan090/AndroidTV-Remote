package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPlayerUiTest {

    private val smartTubeDump = """
        <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
        <hierarchy rotation="0">
        <node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="org.smarttube.stable" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[0,0][1920,1080]">
        <node index="2" text="" resource-id="org.smarttube.stable:id/playback_progress" class="com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.SeekBar" package="org.smarttube.stable" checkable="false" checked="false" clickable="true" enabled="true" focusable="true" focused="true" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[134,794][1786,861]" />
        <node index="0" text="Remaining: 10:16" resource-id="org.smarttube.stable:id/ending_time" class="android.widget.TextView" package="org.smarttube.stable" bounds="[1497,861][1786,913]" />
        <node index="0" text="1:00" resource-id="org.smarttube.stable:id/current_time" class="android.widget.TextView" package="org.smarttube.stable" bounds="[1567,913][1639,965]" />
        <node index="2" text="11:16" resource-id="org.smarttube.stable:id/total_time" class="android.widget.TextView" package="org.smarttube.stable" bounds="[1693,913][1786,965]" />
        </node>
        </hierarchy>
    """.trimIndent()

    @Test
    fun parsesSmartTubeSeekBarTimesAndBounds() {
        val ui = TvPlayerUiParser.parse(smartTubeDump)!!
        assertEquals("org.smarttube.stable", ui.packageName)
        assertEquals(60_000L, ui.currentMs)
        assertEquals(676_000L, ui.totalMs)
        assertTrue(ui.hasSeekBar)
        assertEquals(134, ui.seekLeft)
        assertEquals(1786, ui.seekRight)
        assertEquals(827, ui.seekY)
        assertEquals(134, ui.seekX(0f))
        assertEquals(1786, ui.seekX(1f))
        assertEquals(960, ui.seekX(0.5f))
        assertEquals(1373, ui.seekX(0.75f))
    }

    @Test
    fun derivesTotalFromRemainingWhenTotalLabelIsMissing() {
        val xml = """
            <hierarchy>
            <node package="org.smarttube.stable" text="Remaining: 10:16" resource-id="org.smarttube.stable:id/ending_time" bounds="[0,0][10,10]" />
            <node package="org.smarttube.stable" text="1:00" resource-id="org.smarttube.stable:id/current_time" bounds="[0,0][10,10]" />
            <node package="org.smarttube.stable" class="android.widget.SeekBar" resource-id="org.smarttube.stable:id/playback_progress" bounds="[100,700][1800,760]" />
            </hierarchy>
        """.trimIndent()
        val ui = TvPlayerUiParser.parse(xml)!!
        assertEquals(676_000L, ui.totalMs)
        assertEquals(950, ui.seekX(0.5f))
    }

    @Test
    fun returnsNullWhenControlsAreHidden() {
        val xml = """
            <hierarchy rotation="0">
            <node index="0" text="" resource-id="org.smarttube.stable:id/video_surface" class="android.view.View" package="org.smarttube.stable" bounds="[0,0][1920,1080]" />
            </hierarchy>
        """.trimIndent()
        assertNull(TvPlayerUiParser.parse(xml))
        assertNull(TvPlayerUiParser.parse(""))
    }

    @Test
    fun parsesHoursAndMinutesAndSeconds() {
        assertEquals(3_723_000L, TvPlayerUiParser.parseTime("1:02:03"))
        assertEquals(676_000L, TvPlayerUiParser.parseTime("11:16"))
        assertEquals(616_000L, TvPlayerUiParser.parseTime("Remaining: 10:16"))
        assertNull(TvPlayerUiParser.parseTime("Title without time"))
        assertFalse(TvPlayerUi("pkg", 0, 0, 0, 0, 0, 0).hasSeekBar)
    }
}
