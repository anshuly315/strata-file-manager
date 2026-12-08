package app.strata.elevated

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process

/**
 * Where the helper started through wireless debugging hands over its binder. Only the shell
 * user or root may call: the manifest asks for a permission ordinary apps can't hold, and
 * the caller's uid is checked again here.
 */
class HelperProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_ATTACH) return null
        val uid = Binder.getCallingUid()
        if (uid != Process.ROOT_UID && uid != Process.SHELL_UID) throw SecurityException("Only the adb shell may attach a helper")
        val binder = extras?.getBinder(KEY_HELPER) ?: return null
        val context = context ?: return null
        Elevated.init(context)
        Elevated.attachFromAdb(binder)
        return Bundle()
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        const val AUTHORITY_SUFFIX = "helper"
        const val METHOD_ATTACH = "attach"
        const val KEY_HELPER = "helper"
    }
}
