package com.example.protection

/**
 * Recognises short-video screens (YouTube Shorts, Instagram Reels, Facebook Reels) from the
 * view IDs / descriptions on screen. Pure Kotlin so it can be unit-tested; update the
 * signature lists when the apps change their layouts.
 */
object ShortFormDetector {
    const val YOUTUBE = "com.google.android.youtube"
    const val INSTAGRAM = "com.instagram.android"
    const val FACEBOOK = "com.facebook.katana"
    val PACKAGES = setOf(YOUTUBE, INSTAGRAM, FACEBOOK)

    /** View-ID name parts (after ":id/") that only appear on short-video players. */
    val ID_SIGNATURES: Map<String, Set<String>> = mapOf(
        YOUTUBE to setOf(
            "reel_recycler", "reel_player_page_container", "reel_watch_player",
            "shorts_container", "reel_player_overlay_container", "shorts_player"
        ),
        INSTAGRAM to setOf(
            "clips_viewer_view_pager", "clips_video_container", "clips_viewer_container",
            "clips_viewer_fragment_container"
        ),
        FACEBOOK to setOf("reels_viewer", "reel_viewer_container", "video_reels")
    )

    /** Facebook hides most IDs; its Reels player is labelled for screen readers instead. */
    private val FACEBOOK_DESC_SIGNATURES = listOf("reels viewer", "reel by", "reels video")

    fun isShortForm(pkg: String?, viewIds: Collection<String>, descriptions: Collection<String> = emptyList()): Boolean {
        val signatures = ID_SIGNATURES[pkg] ?: return false
        if (viewIds.any { id -> id.substringAfter(":id/") in signatures }) return true
        if (pkg == FACEBOOK) {
            return descriptions.any { d -> FACEBOOK_DESC_SIGNATURES.any { d.lowercase().contains(it) } }
        }
        return false
    }
}
