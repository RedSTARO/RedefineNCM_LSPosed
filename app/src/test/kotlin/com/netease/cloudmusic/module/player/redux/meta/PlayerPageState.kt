package com.netease.cloudmusic.module.player.redux.meta

/** The activity and the observed store both expose this exact JVM return type. */
class PlayerPageState {
    val musicInfoState = MusicInfoState()
    val playerOperatorState = PlayerOperatorState()
    val playerControlState = PlayerControlState()
}

class MusicInfoState(var musicId: Long = 53L, var matchedMusicId: Long = 0L)
class PlayerOperatorState(var isStar: Boolean = false, var hideLikeAndCountView: Boolean = false)
class PlayerControlState(var playMode: Int = 1)
