package com.github.tvbox.osc.ui.music

import com.github.tvbox.osc.music.MusicSong
import com.github.tvbox.osc.music.MusicToggleMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicToggleMatchTest {

    private fun song(
        title: String,
        artist: String = "Beyond",
        durationSec: Int = 326,
        platform: String = "kg",
    ) = MusicSong(id = title + platform, title = title, artist = artist, durationSec = durationSec, platform = platform)

    @Test
    fun pickExactTitleAndArtist() {
        val origin = song("海阔天空")
        val candidates = listOf(
            song("海阔天空", artist = "Beyond", durationSec = 326, platform = "kw"),
            song("海阔天空", artist = "黄家驹", durationSec = 326, platform = "tx"),
        )
        assertEquals("kw", MusicToggleMatch.pick(origin, candidates)?.platform)
    }

    @Test
    fun pickToleratesSuffixAndPunctuation() {
        val origin = song("海阔天空")
        val match = MusicToggleMatch.pick(
            origin,
            listOf(song("海阔天空 (Live)", artist = "Beyond", durationSec = 330, platform = "wy")),
        )
        assertEquals("wy", match?.platform)
    }

    @Test
    fun pickRejectsDifferentArtist() {
        val origin = song("海阔天空", artist = "Beyond")
        assertNull(
            MusicToggleMatch.pick(
                origin,
                listOf(song("海阔天空", artist = "张学友", durationSec = 326, platform = "kw")),
            ),
        )
    }

    @Test
    fun pickSkipsEmptyArtistCheck() {
        val origin = song("海阔天空", artist = "")
        val match = MusicToggleMatch.pick(
            origin,
            listOf(song("海阔天空", artist = "Beyond", durationSec = 326, platform = "kw")),
        )
        assertEquals("kw", match?.platform)
    }

    @Test
    fun pickRejectsDurationBeyondTolerance() {
        val origin = song("海阔天空", durationSec = 326)
        assertNull(
            MusicToggleMatch.pick(
                origin,
                listOf(song("海阔天空", durationSec = 300, platform = "kw")),
            ),
        )
    }

    @Test
    fun pickPrefersSmallestDurationDiff() {
        val origin = song("海阔天空", durationSec = 326)
        val match = MusicToggleMatch.pick(
            origin,
            listOf(
                song("海阔天空", durationSec = 330, platform = "kw"),
                song("海阔天空", durationSec = 325, platform = "tx"),
            ),
        )
        assertEquals("tx", match?.platform)
    }

    @Test
    fun pickIgnoresTooShortContain() {
        val origin = song("爱")
        assertNull(
            MusicToggleMatch.pick(
                origin,
                listOf(song("爱情", artist = "Beyond", durationSec = 326, platform = "kw")),
            ),
        )
    }

    @Test
    fun pickReturnsNullWhenNoCandidate() {
        assertNull(MusicToggleMatch.pick(song("海阔天空"), emptyList()))
        assertNull(MusicToggleMatch.pick(song(""), listOf(song("海阔天空"))))
    }
}
