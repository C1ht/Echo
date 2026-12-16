package dev.echo.playback

/** Session-only loop markers, in media time. */
data class SectionLoop(val start: Long, val end: Long? = null) {
    fun closeAt(position: Long): SectionLoop =
        if (position - start >= 500) copy(end = position) else this

    fun restartAt(position: Long): Long? = if (end != null && position >= end) start else null
}
