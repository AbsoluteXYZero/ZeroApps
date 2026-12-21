package zeroapps.zerolabs.fyi.play

import android.accounts.Account
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import java.io.IOException
import java.util.concurrent.TimeUnit

/* [ZeroLabs] 2026-12-20 11:07 PM - added: own error for the translated text */
class TokenMissing : IOException("Google returned no token for this account")

/** Google wants the user to approve the access first: open [intent], then try again. */
class ApprovalNeeded(val intent: Intent) : IOException("Google asks for approval")

/** The chosen Google account and the device identity that Play gave this app. The account stays on the phone. */
class PlayAccount(private val ctx: Context) {
    companion object {
        const val TYPE = "com.google"
        private const val TOKEN_TYPE = "androidmarket"
        private const val TIMEOUT_SECONDS = 60L

        /** Android's own account picker. Choosing an account there also lets this app use it. */
        fun pickerIntent(): Intent =
            AccountManager.newChooseAccountIntent(null, null, arrayOf(TYPE), null, null, null, null)
    }

    private val prefs = ctx.applicationContext.getSharedPreferences("play", Context.MODE_PRIVATE)
    private val manager = AccountManager.get(ctx.applicationContext)

    val name: String get() = prefs.getString("account", "").orEmpty()

    /** Device id from the check-in, as hexadecimal text. Empty before the first sign-in. */
    val deviceId: String get() = prefs.getString("device_id", "").orEmpty()
    val consistencyToken: String get() = prefs.getString("consistency_token", "").orEmpty()
    val configToken: String get() = prefs.getString("config_token", "").orEmpty()

    /** Change the account. The device identity belongs to the phone, so it stays. */
    fun choose(newName: String) = prefs.edit().putString("account", newName).apply()

    fun signOut() = prefs.edit().remove("account").remove("last_sync").apply()

    /** Time of the last complete library sync; 0 means never. */
    var lastSync: Long
        get() = prefs.getLong("last_sync", 0)
        set(v) = prefs.edit().putLong("last_sync", v).apply()

    fun saveDevice(id: String, consistency: String) = prefs.edit()
        .putString("device_id", id)
        .putString("consistency_token", consistency)
        .remove("config_token")
        .apply()

    fun saveConfigToken(token: String) = prefs.edit().putString("config_token", token).apply()

    /** A token for the Play servers. Waits for Google Play services, so never call it on the main thread. */
    fun token(): String {
        // With a time limit: a lost answer must not stop the sync for ever.
        val result = manager.getAuthToken(Account(name, TYPE), TOKEN_TYPE, null, false, null, null)
            .getResult(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        val token = result.getString(AccountManager.KEY_AUTHTOKEN).orEmpty()
        if (token.isNotEmpty()) return token
        val approval = approvalIntent(result)
        if (approval != null) throw ApprovalNeeded(approval)
        throw TokenMissing()
    }

    fun invalidate(token: String) = manager.invalidateAuthToken(TYPE, token)

    private fun approvalIntent(result: Bundle): Intent? {
        if (Build.VERSION.SDK_INT >= 33) return result.getParcelable(AccountManager.KEY_INTENT, Intent::class.java)
        @Suppress("DEPRECATION")
        return result.getParcelable(AccountManager.KEY_INTENT)
    }
}
