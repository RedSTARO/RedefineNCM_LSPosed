package com.redstar.redefinencm

import android.app.Activity
import android.os.Looper
import com.netease.cloudmusic.meta.MusicInfo
import com.netease.cloudmusic.module.player.redux.meta.PlayerPageState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerStoreTest {
    class Player : Activity() {
        val currentMusic = MusicInfo()
        @JvmField val page = PlayerPageState()
        fun e0() = page
    }

    @Test fun laterStoreCommitsBothModeAndFavoriteAfterTheCommandReturns() {
        val owner = Robolectric.buildActivity(Player::class.java).setup()
        val player = owner.get()
        val page = player.page
        val listeners = mutableListOf<(Any) -> Unit>()
        dm0.c.store = object : pa2.l {
            override fun a(listener: (Any) -> Unit) { listeners += listener }
            override fun b(listener: (Any) -> Unit) { listeners.remove(listener) }
            override fun e0(): Any = page
        }
        try {
            val changes = mutableListOf<Pair<Int, Boolean>>()
            val observer = checkNotNull(HostPlayerButtons(player).observeMode {
                changes += page.playerControlState.playMode to page.playerOperatorState.isStar
            })
            val main = shadowOf(Looper.getMainLooper())
            page.playerControlState.playMode = PlayMode.SHUFFLE.value
            listeners.single()(page)
            assertTrue(changes.isEmpty())
            main.idle()
            page.playerOperatorState.isStar = true
            repeat(2) { listeners.single()(page) }
            main.idle()
            assertEquals(listOf(2 to false, 2 to true), changes)
            page.playerOperatorState.isStar = false
            listeners.single()(page)
            observer.close()
            main.idle()
            assertEquals(2, changes.size)
            assertTrue(listeners.isEmpty())
        } finally {
            dm0.c.store = null
            owner.pause().stop().destroy()
        }
    }
}
