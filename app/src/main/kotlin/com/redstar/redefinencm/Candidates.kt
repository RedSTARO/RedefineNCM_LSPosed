package com.redstar.redefinencm

import java.lang.reflect.Field
import java.lang.reflect.Method

// Host builds rename obfuscated classes and members between releases. A hook target may exist
// under the current or a previous name; resolve candidates in order and let each installer keep
// its own modifier and signature checks so the wrong candidate cannot pass silently.
internal fun ClassLoader.loadAny(vararg names: String): Class<*> {
    var failure: ClassNotFoundException? = null
    for (name in names) {
        try {
            return loadClass(name)
        } catch (error: ClassNotFoundException) {
            failure = error
        }
    }
    throw failure ?: ClassNotFoundException(names.firstOrNull() ?: "?")
}

internal fun Class<*>.anyDeclared(names: List<String>, vararg types: Class<*>): Method {
    var failure: NoSuchMethodException? = null
    for (name in names) {
        try {
            return getDeclaredMethod(name, *types)
        } catch (error: NoSuchMethodException) {
            failure = error
        }
    }
    throw failure ?: NoSuchMethodException(names.firstOrNull() ?: "?")
}

internal fun Class<*>.anyMethod(names: List<String>, vararg types: Class<*>): Method {
    var failure: NoSuchMethodException? = null
    for (name in names) {
        try {
            return getMethod(name, *types)
        } catch (error: NoSuchMethodException) {
            failure = error
        }
    }
    throw failure ?: NoSuchMethodException(names.firstOrNull() ?: "?")
}

internal fun Class<*>.anyField(names: List<String>): Field {
    var failure: NoSuchFieldException? = null
    for (name in names) {
        try {
            return getDeclaredField(name)
        } catch (error: NoSuchFieldException) {
            failure = error
        }
    }
    throw failure ?: NoSuchFieldException(names.firstOrNull() ?: "?")
}