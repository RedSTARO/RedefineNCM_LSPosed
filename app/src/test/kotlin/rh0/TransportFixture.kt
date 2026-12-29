package rh0

/** 9.6.50 removed getDurationMs from the play control interface. */
interface h {
    var isPaused: Boolean
}

class s {
    private val player = object : h { override var isPaused = true }
    fun d(): h = player

    companion object {
        @JvmField val a = s()
    }
}
