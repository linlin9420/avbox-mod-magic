package com.github.tvbox.osc.ui.music

import com.github.tvbox.osc.music.MusicRequestScope
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicRequestScopeTest {

    @Test
    fun tagForFormatsRound() {
        assertEquals("music-round-0", MusicRequestScope.tagFor(0))
        assertEquals("music-round-3", MusicRequestScope.tagFor(3))
    }

    @Test
    fun requestTagFallsBackToCurrentRound() {
        MusicRequestScope.unbind()
        assertEquals(MusicRequestScope.currentTag(), MusicRequestScope.requestTag())
    }

    @Test
    fun bindOverridesCurrentTagAndUnbindRestores() {
        MusicRequestScope.bind("music-round-99")
        try {
            assertEquals("music-round-99", MusicRequestScope.requestTag())
        } finally {
            MusicRequestScope.unbind()
        }
        assertEquals(MusicRequestScope.currentTag(), MusicRequestScope.requestTag())
    }

    @Test
    fun bindNullClearsBinding() {
        MusicRequestScope.bind("music-round-99")
        MusicRequestScope.bind(null)
        assertEquals(MusicRequestScope.currentTag(), MusicRequestScope.requestTag())
    }
}
