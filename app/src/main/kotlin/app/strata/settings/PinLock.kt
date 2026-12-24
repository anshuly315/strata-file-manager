package app.strata.settings

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** A PIN turned into something it can't be read back from. */
internal object PinHash {
    fun of(pin: String, salt: ByteArray): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded

    /** How long to wait after [wrong] wrong tries in a row: nothing for the first four, then half a minute, doubling up to an hour. */
    fun wait(wrong: Int): Long = if (wrong < 5) 0 else (30_000L shl (wrong - 5).coerceAtMost(7)).coerceAtMost(3_600_000L)
}

/** Strata's own PIN for the app lock. Kept in a file of its own that the settings backup leaves out. */
object PinLock {
    private fun prefs(context: Context) = context.getSharedPreferences("applock", Context.MODE_PRIVATE)

    fun isSet(context: Context): Boolean = prefs(context).contains("hash")

    fun set(context: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(context).edit().putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).putString("hash", Base64.encodeToString(PinHash.of(pin, salt), Base64.NO_WRAP))
            .remove("wrong").remove("until").apply()
    }

    fun clear(context: Context) = prefs(context).edit().clear().apply()

    /** Milliseconds before another try is taken. A clock set back can't make it longer than it was. */
    fun waiting(context: Context): Long {
        val p = prefs(context)
        return (p.getLong("until", 0) - System.currentTimeMillis()).coerceIn(0, PinHash.wait(p.getInt("wrong", 0)))
    }

    /** Slow on purpose; not for the main thread. */
    fun check(context: Context, pin: String): Boolean {
        val p = prefs(context)
        if (waiting(context) > 0) return false
        val salt = Base64.decode(p.getString("salt", null) ?: return false, Base64.NO_WRAP)
        val right = MessageDigest.isEqual(Base64.decode(p.getString("hash", null) ?: return false, Base64.NO_WRAP), PinHash.of(pin, salt))
        if (right) p.edit().remove("wrong").remove("until").commit()
        else (p.getInt("wrong", 0) + 1).let { p.edit().putInt("wrong", it).putLong("until", System.currentTimeMillis() + PinHash.wait(it)).commit() }
        return right
    }
}
