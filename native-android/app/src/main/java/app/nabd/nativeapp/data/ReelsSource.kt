package app.nabd.nativeapp.data

/**
 * Where the reels tab takes its clips from. The tab runs one source at a time
 * while each source is being tested on its own, and the other source's code stays
 * in place behind this switch: flipping the value is the whole change.
 */
enum class ReelsSource { INSTAGRAM, TIKTOK }

/**
 * The source this build of the reels tab uses. Instagram is the one being tested
 * now; TikTok stays wired and untouched behind the switch.
 */
val REELS_SOURCE: ReelsSource = ReelsSource.INSTAGRAM
