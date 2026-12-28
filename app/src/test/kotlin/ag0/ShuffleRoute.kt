package ag0

import com.redstar.redefinencm.HostPlayerCompatibilityTest.ModernShuffleHost

object b {
    @JvmStatic fun k(action: String, vararg args: Any) {
        val host = args[0] as ModernShuffleHost
        check(action == "showRandomPlayerlistSettingBottomSheet" && args.size == 3)
        check(args[1] === host.supportFragmentManager)
        host.settings += args[2] as lz0.b
        check(!host.failRoute)
    }
}
