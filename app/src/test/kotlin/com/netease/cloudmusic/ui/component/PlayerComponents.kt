package com.netease.cloudmusic.ui.component

import android.widget.ImageView

class PlayerStarComponent(val likeBtn: ImageView, var isLikeAnimFinished: Boolean = true)
class PlayerCommentComponent(val commentBtn: ImageView)

// Unlike the cover, the lyrics component has no public button getter.
class LyricCommentComponent(private val image: ImageView)
