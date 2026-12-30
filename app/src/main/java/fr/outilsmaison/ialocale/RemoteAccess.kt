package fr.outilsmaison.ialocale

import android.content.ComponentName
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/**
 * Réglages et outils de l'accès à distance.
 *
 * Sécurité :
 * - le serveur n'écoute que sur l'adresse Tailscale (100.64.0.0/10), jamais sur le Wi-Fi ;
 * - un jeton aléatoire de 256 bits est exigé à chaque requête ;
 * - rien n'est actif tant que l'utilisateur n'a pas appuyé sur « Activer l'accès à distance ».
 */
object RemoteAccess {
    const val PORT = 8765

    private const val PREFS = "acces_distance"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_TOKEN = "jeton"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ENABLED, false)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    @Synchronized
    fun token(ctx: Context): String {
        val p = prefs(ctx)
        val existing = p.getString(KEY_TOKEN, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = newToken()
        p.edit().putString(KEY_TOKEN, generated).apply()
        return generated
    }

    @Synchronized
    fun rotateToken(ctx: Context): String {
        val generated = newToken()
        prefs(ctx).edit().putString(KEY_TOKEN, generated).apply()
        return generated
    }

    private fun newToken(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    /** Adresse IPv4 Tailscale (100.64.0.0/10), ou null si Tailscale n'est pas actif. */
    fun tailscaleIp(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (nif in interfaces) {
                if (!nif.isUp) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address) {
                        val b = addr.address
                        val first = b[0].toInt() and 0xFF
                        val second = b[1].toInt() and 0xFF
                        if (first == 100 && second in 64..127) {
                            return addr.hostAddress
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return null
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        if (ControlAccessibilityService.instance != null) return true
        return try {
            val expected = ComponentName(ctx, ControlAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                ctx.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == expected }
        } catch (_: Throwable) {
            false
        }
    }

    fun isIgnoringBatteryOptimizations(ctx: Context): Boolean {
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (_: Throwable) {
            false
        }
    }

    fun isTailscaleInstalled(ctx: Context): Boolean {
        return try {
            ctx.packageManager.getLaunchIntentForPackage("com.tailscale.ipn") != null
        } catch (_: Throwable) {
            false
        }
    }
}
