package com.vignesh.applock.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.biometric.BiometricManager
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The four ways to lock an app. */
enum class LockType(val label: String) {
    PIN("PIN"),
    PATTERN("Pattern"),
    PASSWORD("Password"),
    BIOMETRIC("Fingerprint / Face");
}

/**
 * Lock settings for one app.
 * @param custom a code only for this app (hashed). null = use the main code of that type.
 * @param fakeCrash show a fake "app keeps stopping" box before the lock.
 */
data class AppConfig(
    val pkg: String,
    val type: LockType,
    val custom: String? = null,
    val fakeCrash: Boolean = false
)

/** Saves codes as salted hashes (PBKDF2). The real PIN / pattern / password is never stored. */
object Secret {
    private const val ITERATIONS = 12000

    fun make(input: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(input, salt)
        return "v1:${b64(salt)}:${b64(hash)}:${input.length}"
    }

    fun verify(input: String, stored: String?): Boolean {
        if (stored == null) return false
        val p = stored.split(":")
        if (p.size < 4) return false
        return try {
            val salt = Base64.decode(p[1], Base64.NO_WRAP)
            val expected = Base64.decode(p[2], Base64.NO_WRAP)
            MessageDigest.isEqual(expected, pbkdf2(input, salt))
        } catch (e: Exception) {
            false
        }
    }

    /** Length of the saved code (used so the PIN pad can check automatically). */
    fun length(stored: String?): Int = stored?.split(":")?.getOrNull(3)?.toIntOrNull() ?: 0

    private fun pbkdf2(input: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(input.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}

object Prefs {
    private const val NAME = "applock"
    @Volatile private var cache: Map<String, AppConfig>? = null

    private fun sp(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    // ---------- locked apps ----------
    fun apps(c: Context): Map<String, AppConfig> {
        cache?.let { return it }
        val map = HashMap<String, AppConfig>()
        try {
            val json = JSONObject(sp(c).getString("apps", "{}") ?: "{}")
            json.keys().forEach { pkg ->
                val o = json.getJSONObject(pkg)
                val type = runCatching { LockType.valueOf(o.optString("type", "PIN")) }.getOrDefault(LockType.PIN)
                val custom = if (o.has("custom") && !o.isNull("custom")) o.getString("custom") else null
                map[pkg] = AppConfig(pkg, type, custom, o.optBoolean("fake", false))
            }
        } catch (_: Exception) { }
        cache = map
        return map
    }

    fun appConfig(c: Context, pkg: String): AppConfig? = apps(c)[pkg]

    fun saveApp(c: Context, cfg: AppConfig) {
        val m = HashMap(apps(c)); m[cfg.pkg] = cfg; persist(c, m)
    }

    fun removeApp(c: Context, pkg: String) {
        val m = HashMap(apps(c)); m.remove(pkg); persist(c, m)
    }

    private fun persist(c: Context, m: Map<String, AppConfig>) {
        val json = JSONObject()
        m.values.forEach { a ->
            json.put(a.pkg, JSONObject().apply {
                put("type", a.type.name)
                put("custom", a.custom ?: JSONObject.NULL)
                put("fake", a.fakeCrash)
            })
        }
        sp(c).edit().putString("apps", json.toString()).apply()
        cache = m
    }

    // ---------- main codes ----------
    fun master(c: Context, type: LockType): String? = sp(c).getString("master_${type.name}", null)
    fun setMaster(c: Context, type: LockType, secret: String?) =
        sp(c).edit().putString("master_${type.name}", secret).apply()

    fun biometricAvailable(c: Context): Boolean =
        BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** Is this lock type ready to use? */
    fun isReady(c: Context, type: LockType): Boolean = when (type) {
        LockType.BIOMETRIC -> biometricEnabled(c) && biometricAvailable(c)
        else -> master(c, type) != null
    }

    fun biometricEnabled(c: Context) = sp(c).getBoolean("bio_enabled", false)
    fun setBiometricEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("bio_enabled", v).apply()

    /** Show the fingerprint button on PIN / pattern / password locks too. */
    fun bioEverywhere(c: Context) = sp(c).getBoolean("bio_everywhere", true)
    fun setBioEverywhere(c: Context, v: Boolean) = sp(c).edit().putBoolean("bio_everywhere", v).apply()

    /** Lock type used to open AppLock itself (and for uninstall protection). */
    fun masterType(c: Context): LockType =
        runCatching { LockType.valueOf(sp(c).getString("master_type", "PIN")!!) }.getOrDefault(LockType.PIN)
    fun setMasterType(c: Context, t: LockType) = sp(c).edit().putString("master_type", t.name).apply()

    /** Lock type given to an app when you switch its lock on. */
    fun defaultType(c: Context): LockType =
        runCatching { LockType.valueOf(sp(c).getString("default_type", "PIN")!!) }.getOrDefault(LockType.PIN)
    fun setDefaultType(c: Context, t: LockType) = sp(c).edit().putString("default_type", t.name).apply()

    // ---------- extras ----------
    fun intruderEnabled(c: Context) = sp(c).getBoolean("intruder", true)
    fun setIntruderEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("intruder", v).apply()

    fun intruderAttempts(c: Context) = sp(c).getInt("intruder_attempts", 2)
    fun setIntruderAttempts(c: Context, v: Int) = sp(c).edit().putInt("intruder_attempts", v).apply()

    fun uninstallProtect(c: Context) = sp(c).getBoolean("uninstall_protect", false)
    fun setUninstallProtect(c: Context, v: Boolean) = sp(c).edit().putBoolean("uninstall_protect", v).apply()

    fun newAppPrompt(c: Context) = sp(c).getBoolean("new_app_prompt", true)
    fun setNewAppPrompt(c: Context, v: Boolean) = sp(c).edit().putBoolean("new_app_prompt", v).apply()

    fun setupDone(c: Context) = sp(c).getBoolean("setup_done", false)
    fun setSetupDone(c: Context, v: Boolean) = sp(c).edit().putBoolean("setup_done", v).apply()

    fun knownPkgs(c: Context): Set<String> = sp(c).getStringSet("known_pkgs", emptySet()) ?: emptySet()
    fun setKnownPkgs(c: Context, s: Set<String>) = sp(c).edit().putStringSet("known_pkgs", HashSet(s)).apply()
}
