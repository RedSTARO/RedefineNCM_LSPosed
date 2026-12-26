package ji0

/** Mirrors the read-only service getters of the renamed 9.6.48 player singleton. */
interface h {
    var isPaused: Boolean
    var durationMs: Int
}

class s {
    private val player = object : h {
        override var isPaused = true
        override var durationMs = 65_000
    }

    fun d(): h = player

    companion object {
        @JvmField val a = s()
    }
}