package com.example

import com.example.protection.ShortFormDetector
import com.example.protection.ShortFormDetector.FACEBOOK
import com.example.protection.ShortFormDetector.INSTAGRAM
import com.example.protection.ShortFormDetector.YOUTUBE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortFormDetectorTest {
    private fun ids(pkg: String, vararg names: String) = names.map { "$pkg:id/$it" }

    @Test
    fun youtubeShortsDetected() {
        assertTrue(ShortFormDetector.isShortForm(YOUTUBE, ids(YOUTUBE, "toolbar", "reel_recycler")))
        assertTrue(ShortFormDetector.isShortForm(YOUTUBE, ids(YOUTUBE, "reel_player_page_container")))
    }

    @Test
    fun normalYoutubeNotBlocked() {
        assertFalse(ShortFormDetector.isShortForm(YOUTUBE, ids(YOUTUBE, "watch_player", "results", "toolbar")))
        assertFalse(ShortFormDetector.isShortForm(YOUTUBE, emptyList(), listOf("Shorts")))
    }

    @Test
    fun instagramReelsVsFeed() {
        assertTrue(ShortFormDetector.isShortForm(INSTAGRAM, ids(INSTAGRAM, "clips_viewer_view_pager")))
        assertFalse(ShortFormDetector.isShortForm(INSTAGRAM, ids(INSTAGRAM, "feed_tab", "row_feed_photo_imageview")))
    }

    @Test
    fun facebookReelsByDescription() {
        assertTrue(ShortFormDetector.isShortForm(FACEBOOK, emptyList(), listOf("Reels viewer")))
        assertFalse(ShortFormDetector.isShortForm(FACEBOOK, emptyList(), listOf("News Feed", "Reels")))
    }

    @Test
    fun otherAppsIgnoredEvenWithSameIds() {
        assertFalse(ShortFormDetector.isShortForm("com.whatsapp", listOf("com.whatsapp:id/reel_recycler")))
        assertFalse(ShortFormDetector.isShortForm(null, listOf("x:id/reel_recycler")))
    }
}
