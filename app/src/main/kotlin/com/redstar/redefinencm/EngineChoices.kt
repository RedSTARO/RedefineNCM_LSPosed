package com.redstar.redefinencm

import java.lang.reflect.Modifier

/** Gate new sessions at their feature owners, never the shared mic factory or JNI. */
internal fun installEngineChoices(loader: ClassLoader, gates: SlimGates) {
    fun bind(name: String, install: (Class<*>) -> Unit) {
        try {
            install(loader.loadClass(name))
        } catch (_: ReflectiveOperationException) {
            // A missing optional scene does not affect other scenes.
        } catch (_: SecurityException) { } catch (_: LinkageError) { }
    }
    fun Class<*>.entry(name: String, vararg types: Class<*>, result: Class<*> = Void.TYPE,
                       hidden: Boolean = false) = getDeclaredMethod(name, *types).also {
        val flags = it.modifiers
        if (it.returnType != result || Modifier.isStatic(flags) || Modifier.isNative(flags) ||
            Modifier.isAbstract(flags) || !(if (hidden) Modifier.isPrivate(flags) else Modifier.isPublic(flags))) {
            throw NoSuchMethodException(name)
        }
    }

    // classes17: both views start with neModelEnable=false. The camera prepares the model
    // separately; the image editor copies the assets and starts the engine in checkNeLicence.
    // Decline initialization; never forge success, touch global flags or interrupt a render.
    val widgets = "$HOST_CODE.media.record.widget"
    bind("$widgets.MediaCameraView") { camera ->
        camera.entry("setNeBeautyEnable", java.lang.Boolean.TYPE)
        gates.before(camera.entry("startNeEngine")) { _, _ -> gates.off(52) }
    }
    bind("$widgets.MediaImageView") { image ->
        image.entry("setNeBeautyEnable", java.lang.Boolean.TYPE)
        gates.override(image.entry("checkNeLicence", result = java.lang.Boolean.TYPE)) { _, _ ->
            if (gates.off(52)) false else null
        }
    }

    // classes11: only the typed live RTC player start, not its bridge overload or stop/release.
    val agora = "com.netease.play.player.agora"
    bind("$agora.AgoraPlayer") { player ->
        player.entry("stop")
        player.entry("release", java.lang.Boolean.TYPE)
        gates.before(player.entry("start", loader.loadClass("$agora.b"))) { _, _ -> gates.off(53) }
    }
    bind("com.netease.play.rnlive.module.LookRTCPushPlayerModule") { push ->
        val text = String::class.java
        push.entry("cleanupSession", text)
        val create = push.entry("createSession", text, text, text, Integer.TYPE)
        val setup = push.entry("setupSession", text, text, text, text)
        val join = push.entry("joinChannel", text, text)
        for (method in listOf(create, setup, join)) gates.before(method) { _, _ -> gates.off(53) }
    }
    // PK room setup and the private startRtc method moved together. The old w still
    // exists in 9.6.48, but is an unrelated data source.
    val pk = "com.netease.play.livepage.multiplepk"
    fun pkStart(owner: String, configure: String, start: String) = slimSignature {
        val manager = loader.loadClass("$pk.$owner")
        manager.entry(configure, loader.loadClass("$pk.RtcRoomConfig"), hidden = true)
        manager.entry(start, loader.loadClass("$pk.MultipleRtcToken"), hidden = true)
    }
    val start = pkStart("u", "o1", "S1") ?: pkStart("w", "M1", "x2")
    if (start != null) gates.before(start) { _, _ -> gates.off(53) }

    // Only 9.6.43 has this engine switch. Do not substitute the 9.6.48 push/teardown
    // methods: they are not equivalent to the two RTC branches in n0.
    bind("wm3.g") { manager ->
        val listener = loader.loadClass("fv.s")
        val channel = loader.loadClass("fv.c")
        manager.entry("E", listener, loader.loadClass("fv.f"), channel)
        val switch = manager.entry("n0", Integer.TYPE, listener, channel)
        gates.before(switch) { _, args ->
            args.size == 3 && (args[0] == 2 || args[0] == 3) && gates.off(53)
        }
    }
}
