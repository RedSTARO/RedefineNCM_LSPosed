package com.redstar.redefinencm

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle

internal val settingsUri: Uri = Uri.parse("content://${BuildConfig.APPLICATION_ID}.host/settings")
internal const val READ_SETTINGS = Intent.FLAG_GRANT_READ_URI_PERMISSION

// Same official certificate as tools/pack_entry.py, verified for both 9.6.43 and 9.6.48.
private val officialSigner = "54254d2be09daef48dedc2b4a4f497d153e14ed9d70814fc9c360ee9240827f7"
    .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

private fun PackageManager.officialHost() = hasSigningCertificate(HOST_CODE, officialSigner, PackageManager.CERT_INPUT_SHA256)

/** A URI grant makes the module visible to the unmodified target on Android 11+. Only the
 * provider's exact /settings path can be granted, never the manager's separate write API. */
internal fun grantHostAccess(context: Context): Boolean = try {
    if (!context.packageManager.officialHost()) false else {
        context.grantUriPermission(HOST_CODE, settingsUri, READ_SETTINGS or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        context.checkUriPermission(settingsUri, -1, context.packageManager.getPackageUid(HOST_CODE, 0),
            READ_SETTINGS) == PackageManager.PERMISSION_GRANTED
    }
} catch (_: PackageManager.NameNotFoundException) { false } catch (_: RuntimeException) { false }

/** Non-exported. call() does not enforce URI permissions on its own. Check the real caller
 * before clearing its identity, including when a third app obtained a forwarded URI grant. */
class HostSettingsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val app = requireNotNull(context)
        val uid = Binder.getCallingUid()
        val pm = app.packageManager
        if (callingPackage != HOST_CODE || app.checkCallingUriPermission(settingsUri, READ_SETTINGS) !=
            PackageManager.PERMISSION_GRANTED || pm.getPackageUid(HOST_CODE, 0) != uid || !pm.officialHost()) {
            throw SecurityException("Untrusted host")
        }
        val token = Binder.clearCallingIdentity()
        return try {
            synchronized(SettingsSnapshot::class.java) {
                val snapshot = SettingsSnapshot(app)
                when (method) {
                    "read" -> snapshot.read()
                    "report" -> {
                        snapshot.acceptReport(requireNotNull(extras))
                        Bundle.EMPTY
                    }
                    else -> throw IllegalArgumentException("Unsupported host method")
                }
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
