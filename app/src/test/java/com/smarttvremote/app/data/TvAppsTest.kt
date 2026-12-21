package com.smarttvremote.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAppsTest {

    private val leanback = """
        44 activities found:
          Activity #0:
            priority=3 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false
            com.android.tv.settings/.MainSettings
          Activity #1:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.netflix.ninja/.MainActivity
          Activity #2:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            org.smarttube.stable/com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity
          Activity #3:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.acme.super_player/.MainActivity
    """.trimIndent()

    private val launcher = """
        44 activities found:
          Activity #0:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.netflix.ninja/.MainActivity
          Activity #1:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.google.android.apps.nbu.files/.home.HomeActivity
          Activity #2:
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.netflix.ninja/.OtherActivity
    """.trimIndent()

    @Test
    fun parsesComponentsAndPrefersTvLauncherActivity() {
        val apps = TvAppParser.parse(leanback, launcher)
        assertEquals(5, apps.size)

        val netflix = apps.first { it.packageName == "com.netflix.ninja" }
        assertEquals("Netflix", netflix.label)
        assertEquals("com.netflix.ninja/.MainActivity", netflix.component)

        val files = apps.first { it.packageName == "com.google.android.apps.nbu.files" }
        assertEquals("Files by Google", files.label)
        assertEquals("com.google.android.apps.nbu.files/.home.HomeActivity", files.component)

        val smartTube = apps.first { it.packageName == "org.smarttube.stable" }
        assertEquals("SmartTube", smartTube.label)
        assertEquals(
            "org.smarttube.stable/com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity",
            smartTube.component,
        )
    }

    @Test
    fun sortsAppsByDisplayNameIgnoringCase() {
        val labels = TvAppParser.parse(leanback, launcher).map { it.label }
        assertEquals(labels.sortedWith(String.CASE_INSENSITIVE_ORDER), labels)
        assertEquals("Acme Super Player", labels.first())
    }

    @Test
    fun unknownPackagesGetReadableNamesInsteadOfBeingDropped() {
        val apps = TvAppParser.parse("    com.vendor.awesomeplayer/.MainActivity")
        assertEquals(1, apps.size)
        assertEquals("com.vendor.awesomeplayer", apps[0].packageName)
        assertEquals("Vendor Awesomeplayer", apps[0].label)
    }

    @Test
    fun ignoresNonComponentLinesAndEmptyOutput() {
        assertTrue(TvAppParser.parse("").isEmpty())
        assertTrue(TvAppParser.parse("44 activities found:\n  Activity #0:\n    priority=0").isEmpty())
        assertTrue(TvAppParser.parse("garbage without slash").isEmpty())
    }

    @Test
    fun labelMapCoversCommonTvApps() {
        assertEquals("YouTube", TvAppLabels.labelFor("com.google.android.youtube.tv"))
        assertEquals("Prime Video", TvAppLabels.labelFor("com.amazon.amazonvideo.livingroom"))
        assertEquals("JioHotstar", TvAppLabels.labelFor("in.startv.hotstar"))
        assertEquals("Play Store", TvAppLabels.labelFor("com.android.vending"))
        assertEquals("VLC", TvAppLabels.labelFor("org.videolan.vlc"))
    }

    @Test
    fun prettifierHandlesGenericSegmentsAcronymsAndSeparators() {
        assertEquals("Acme Super Player", TvAppLabels.prettify("com.acme.super_player"))
        assertEquals("Foo USB", TvAppLabels.prettify("com.foo.usb"))
        assertEquals("Example My TV App", TvAppLabels.prettify("org.example.my_tv_app"))
        assertEquals("Vendor App", TvAppLabels.prettify("com.vendor.app"))
        assertEquals("Plain", TvAppLabels.prettify("plain"))
    }
}
