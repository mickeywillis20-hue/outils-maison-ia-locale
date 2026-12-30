package fr.outilsmaison.ialocale

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.security.MessageDigest
import java.util.Locale

/**
 * Service au premier plan qui fait tourner le serveur d'accès à distance.
 * - N'écoute que sur l'adresse Tailscale, port fixe 8765.
 * - Jeton obligatoire sur chaque requête.
 * - Notification permanente avec un bouton « COUPER L'ACCÈS ».
 * - Démarre tout seul après un redémarrage si l'utilisateur l'avait activé.
 */
class RemoteAccessService : Service() {

    companion object {
        const val ACTION_STOP = "fr.outilsmaison.ialocale.action.STOP_REMOTE"
        const val ACTION_START = "fr.outilsmaison.ialocale.action.START_REMOTE"
        private const val CHANNEL_ID = "acces_distance"
        private const val NOTIF_ID = 41

        @Volatile
        var running: Boolean = false
            private set

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(
                    ctx,
                    Intent(ctx, RemoteAccessService::class.java).setAction(ACTION_START)
                )
            } catch (_: Throwable) {
            }
        }

        fun stop(ctx: Context) {
            RemoteAccess.setEnabled(ctx, false)
            try {
                ctx.stopService(Intent(ctx, RemoteAccessService::class.java))
            } catch (_: Throwable) {
            }
            running = false
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var server: RemoteHttpServer? = null
    private var boundIp: String? = null
    private var lastNotifyText: String = ""
    private var stopped = false

    private val watchdog = object : Runnable {
        override fun run() {
            if (stopped) return
            try {
                ensureServer()
            } catch (_: Throwable) {
            }
            handler.postDelayed(this, 5000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notif = buildNotification("Démarrage…")
        try {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notif,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            )
        } catch (_: Throwable) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            RemoteAccess.setEnabled(this, false)
            stopped = true
            shutdown()
            try {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
            } catch (_: Throwable) {
            }
            stopSelf()
            return START_NOT_STICKY
        }
        stopped = false
        running = true
        RemoteAccess.setEnabled(this, true)
        handler.removeCallbacks(watchdog)
        handler.post(watchdog)
        return START_STICKY
    }

    override fun onDestroy() {
        stopped = true
        running = false
        handler.removeCallbacks(watchdog)
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        try {
            server?.stop()
        } catch (_: Throwable) {
        }
        server = null
        boundIp = null
    }

    private fun ensureServer() {
        val ip = RemoteAccess.tailscaleIp()
        val current = server
        if (current != null && current.isActive && boundIp == ip && ip != null) return
        shutdown()
        if (ip == null) {
            updateNotification("En attente de Tailscale…")
            return
        }
        try {
            val addr = InetAddress.getByName(ip)
            val s = RemoteHttpServer(addr, RemoteAccess.PORT) { req -> handleRequest(req) }
            s.start()
            server = s
            boundIp = ip
            updateNotification("Adresse : $ip:${RemoteAccess.PORT}")
        } catch (_: Throwable) {
            updateNotification("Port ${RemoteAccess.PORT} indisponible ou Tailscale absent")
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(CHANNEL_ID, "Accès à distance", NotificationManager.IMPORTANCE_LOW)
                ch.description = "Serveur de contrôle à distance"
                ch.setShowBadge(false)
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, RemoteAccessService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_remote)
            .setContentTitle("Accès à distance actif")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, "COUPER L'ACCÈS", stop)
            .build()
    }

    private fun updateNotification(text: String) {
        if (text == lastNotifyText) return
        lastNotifyText = text
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, buildNotification(text))
        } catch (_: Throwable) {
        }
    }

    private fun authorized(req: RemoteHttpServer.Request): Boolean {
        val header = req.headers["authorization"] ?: return false
        if (!header.startsWith("Bearer ")) return false
        val given = header.substring(7).trim().toByteArray(Charsets.UTF_8)
        val expected = RemoteAccess.token(applicationContext).toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(given, expected)
    }

    private fun ok(): RemoteHttpServer.Response =
        RemoteHttpServer.Response.json(200, JSONObject().put("ok", true))

    private fun bodyJson(req: RemoteHttpServer.Request): JSONObject? =
        try {
            JSONObject(String(req.body, Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }

    private fun handleRequest(req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (!authorized(req)) {
            try {
                Thread.sleep(250)
            } catch (_: InterruptedException) {
            }
            return RemoteHttpServer.Response.error(401, "jeton invalide")
        }
        val a11y = ControlAccessibilityService.instance
        return try {
            when {
                req.method == "GET" && req.path == "/status" -> status()
                req.method == "GET" && req.path == "/screenshot" -> screenshot(a11y)
                req.method == "GET" && req.path == "/ui" -> ui(a11y)
                req.method == "GET" && req.path == "/apps" -> apps()
                req.method == "POST" && req.path == "/tap" -> tap(a11y, req)
                req.method == "POST" && req.path == "/swipe" -> swipe(a11y, req)
                req.method == "POST" && req.path == "/longpress" -> longPress(a11y, req)
                req.method == "POST" && req.path == "/text" -> typeText(a11y, req)
                req.method == "POST" && req.path == "/key" -> key(a11y, req)
                req.method == "POST" && req.path == "/open" -> open(a11y, req)
                else -> RemoteHttpServer.Response.error(404, "route inconnue")
            }
        } catch (t: Throwable) {
            RemoteHttpServer.Response.error(500, "erreur : ${t.message ?: "inconnue"}")
        }
    }

    private fun noAccessibility() =
        RemoteHttpServer.Response.error(503, "service d'accessibilité désactivé")

    private fun status(): RemoteHttpServer.Response {
        val a11y = ControlAccessibilityService.instance
        val o = JSONObject()
        o.put("ok", true)
        o.put("service", "ia-locale-controle")
        o.put("address", "${boundIp ?: ""}:${RemoteAccess.PORT}")
        o.put("tailscale", RemoteAccess.tailscaleIp() != null)
        o.put("accessibility", a11y != null)
        o.put("android", Build.VERSION.RELEASE)
        o.put("sdk", Build.VERSION.SDK_INT)
        o.put("model", Build.MODEL)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        o.put("screen_locked", km.isKeyguardLocked)
        val dm = resources.displayMetrics
        o.put("screen", JSONObject().put("w", dm.widthPixels).put("h", dm.heightPixels))
        return RemoteHttpServer.Response.json(200, o)
    }

    private fun screenshot(a11y: ControlAccessibilityService?): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val (png, error) = a11y.screenshotPng()
        if (png == null) return RemoteHttpServer.Response.error(500, error ?: "capture impossible")
        return RemoteHttpServer.Response(200, "image/png", png)
    }

    private fun ui(a11y: ControlAccessibilityService?): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val dump = a11y.uiDump()
            ?: return RemoteHttpServer.Response.error(503, "aucune fenêtre accessible (service d'accessibilité ou écran verrouillé)")
        return RemoteHttpServer.Response(200, "application/json; charset=utf-8", dump.toByteArray(Charsets.UTF_8))
    }

    private fun apps(): RemoteHttpServer.Response {
        val arr = JSONArray()
        try {
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            val res = packageManager.queryIntentActivities(intent, 0)
            val seen = HashSet<String>()
            val items = ArrayList<Pair<String, String>>()
            for (ri in res) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (!seen.add(pkg)) continue
                val label = try {
                    ri.loadLabel(packageManager).toString()
                } catch (_: Throwable) {
                    pkg
                }
                items.add(label to pkg)
            }
            items.sortBy { it.first.lowercase(Locale.FRENCH) }
            for (it in items) {
                arr.put(JSONObject().put("label", it.first).put("package", it.second))
            }
        } catch (_: Throwable) {
        }
        return RemoteHttpServer.Response.json(200, JSONObject().put("ok", true).put("apps", arr))
    }

    private fun tap(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        val x = j.optDouble("x", Double.NaN)
        val y = j.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) return RemoteHttpServer.Response.error(400, "x et y requis")
        return if (a11y.tap(x.toFloat(), y.toFloat())) ok()
        else RemoteHttpServer.Response.error(500, "le toucher n'a pas été exécuté")
    }

    private fun swipe(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        val x1 = j.optDouble("x1", Double.NaN)
        val y1 = j.optDouble("y1", Double.NaN)
        val x2 = j.optDouble("x2", Double.NaN)
        val y2 = j.optDouble("y2", Double.NaN)
        if (x1.isNaN() || y1.isNaN() || x2.isNaN() || y2.isNaN()) {
            return RemoteHttpServer.Response.error(400, "x1, y1, x2 et y2 requis")
        }
        val duration = j.optLong("duration", 300L)
        return if (a11y.swipe(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), duration)) ok()
        else RemoteHttpServer.Response.error(500, "le glissement n'a pas été exécuté")
    }

    private fun longPress(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        val x = j.optDouble("x", Double.NaN)
        val y = j.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) return RemoteHttpServer.Response.error(400, "x et y requis")
        val duration = j.optLong("duration", 700L)
        return if (a11y.longPress(x.toFloat(), y.toFloat(), duration)) ok()
        else RemoteHttpServer.Response.error(500, "l'appui long n'a pas été exécuté")
    }

    private fun typeText(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        if (!j.has("text")) return RemoteHttpServer.Response.error(400, "text requis")
        val text = j.optString("text", "")
        if (text.length > 8000) return RemoteHttpServer.Response.error(400, "texte trop long (8000 caractères max)")
        val err = a11y.setText(text)
        return if (err == null) ok() else RemoteHttpServer.Response.error(400, err)
    }

    private fun key(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        val name = j.optString("name", "")
        if (name == "volume_up" || name == "volume_down") {
            if (a11y == null) return noAccessibility()
            return if (a11y.volume(name == "volume_up")) ok()
            else RemoteHttpServer.Response.error(500, "volume indisponible")
        }
        if (a11y == null) return noAccessibility()
        val err = a11y.globalAction(name)
        return if (err == null) ok() else RemoteHttpServer.Response.error(400, err)
    }

    private fun open(a11y: ControlAccessibilityService?, req: RemoteHttpServer.Request): RemoteHttpServer.Response {
        if (a11y == null) return noAccessibility()
        val j = bodyJson(req) ?: return RemoteHttpServer.Response.error(400, "JSON attendu")
        val pkg = j.optString("package", "").trim()
        if (pkg.isEmpty()) return RemoteHttpServer.Response.error(400, "package requis")
        return if (a11y.openApp(pkg)) ok()
        else RemoteHttpServer.Response.error(404, "application introuvable ou lancement refusé")
    }
}
