package fr.outilsmaison.ialocale

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Service d'accessibilité : c'est lui qui voit l'écran et fait les gestes.
 * Il n'agit que sur demande du serveur d'accès à distance (jeton obligatoire).
 * L'utilisateur peut le désactiver à tout moment dans les réglages Android.
 */
class ControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ControlAccessibilityService? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val shotExecutor = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    private fun <T> onMain(timeoutMs: Long = 6000, block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return try {
                block()
            } catch (_: Throwable) {
                null
            }
        }
        val result = AtomicReference<T?>()
        val latch = CountDownLatch(1)
        main.post {
            try {
                result.set(block())
            } catch (_: Throwable) {
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) return null
        return result.get()
    }

    /** Capture l'écran. Retourne (png, null) ou (null, message d'erreur). */
    @Suppress("NewApi")
    fun screenshotPng(): Pair<ByteArray?, String?> {
        if (Build.VERSION.SDK_INT < 30) {
            return null to "capture d'écran : Android 11 ou plus requis"
        }
        val latch = CountDownLatch(1)
        val bitmapRef = AtomicReference<Bitmap?>()
        val errorRef = AtomicReference<String?>()
        main.post {
            try {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    shotExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            try {
                                val hb = result.hardwareBuffer
                                val wrapped = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                                val copy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                hb.close()
                                if (copy != null) bitmapRef.set(copy) else errorRef.set("capture vide")
                            } catch (t: Throwable) {
                                errorRef.set("capture impossible : ${t.message ?: "erreur"}")
                            } finally {
                                latch.countDown()
                            }
                        }

                        override fun onFailure(reason: Int) {
                            errorRef.set("capture refusée par Android (code $reason)")
                            latch.countDown()
                        }
                    }
                )
            } catch (t: Throwable) {
                errorRef.set("capture impossible : ${t.message ?: "erreur"}")
                latch.countDown()
            }
        }
        if (!latch.await(6500, TimeUnit.MILLISECONDS)) {
            return null to "la capture d'écran n'a pas répondu"
        }
        val bmp = bitmapRef.get() ?: return null to (errorRef.get() ?: "capture impossible")
        return try {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            bmp.recycle()
            out.toByteArray() to null
        } catch (_: Throwable) {
            null to "encodage de l'image impossible"
        }
    }

    private fun gesture(build: (GestureDescription.Builder) -> Unit, durationMs: Long): Boolean {
        val latch = CountDownLatch(1)
        val ok = AtomicReference(false)
        main.post {
            try {
                val builder = GestureDescription.Builder()
                build(builder)
                val sent = dispatchGesture(
                    builder.build(),
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            ok.set(true)
                            latch.countDown()
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            latch.countDown()
                        }
                    },
                    null
                )
                if (!sent) latch.countDown()
            } catch (_: Throwable) {
                latch.countDown()
            }
        }
        latch.await(durationMs + 3000, TimeUnit.MILLISECONDS)
        return ok.get()
    }

    private fun pointPath(x: Float, y: Float): Path =
        Path().apply {
            moveTo(x, y)
            lineTo(x + 1f, y + 1f)
        }

    fun tap(x: Float, y: Float): Boolean = gesture({ b ->
        b.addStroke(GestureDescription.StrokeDescription(pointPath(x, y), 0, 60))
    }, 60)

    fun longPress(x: Float, y: Float, durationMs: Long): Boolean {
        val d = durationMs.coerceIn(300, 5000)
        return gesture({ b ->
            b.addStroke(GestureDescription.StrokeDescription(pointPath(x, y), 0, d))
        }, d)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val d = durationMs.coerceIn(50, 5000)
        return gesture({ b ->
            val p = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            b.addStroke(GestureDescription.StrokeDescription(p, 0, d))
        }, d)
    }

    /** Décrit les éléments visibles de l'écran (texte, description, position, cliquable…). */
    fun uiDump(): String? = onMain {
        val root = rootInActiveWindow ?: return@onMain null
        val nodes = JSONArray()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 80 || nodes.length() >= 1200) return
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            val editable = node.isEditable
            val clickable = node.isClickable
            val scrollable = node.isScrollable
            val interesting = text.isNotEmpty() || desc.isNotEmpty() || editable || clickable ||
                node.isFocused || scrollable
            if (interesting) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val o = JSONObject()
                o.put("i", nodes.length())
                if (text.isNotEmpty()) o.put("text", text.take(400))
                if (desc.isNotEmpty()) o.put("desc", desc.take(250))
                node.viewIdResourceName?.let { o.put("id", it.substringAfterLast('/')) }
                node.className?.toString()?.substringAfterLast('.')?.let { o.put("cls", it) }
                o.put("bounds", JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom))
                if (clickable) o.put("click", true)
                if (node.isLongClickable) o.put("longClick", true)
                if (editable) o.put("edit", true)
                if (node.isFocused) o.put("focused", true)
                if (scrollable) o.put("scroll", true)
                if (node.isCheckable) o.put("checked", node.isChecked)
                if (!node.isEnabled) o.put("disabled", true)
                nodes.put(o)
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        val out = JSONObject()
        out.put("ok", true)
        out.put("package", root.packageName?.toString().orEmpty())
        out.put("nodes", nodes)
        out.toString()
    }

    /** Écrit dans le champ de texte qui a le focus. Retourne null si ça a marché. */
    fun setText(text: String): String? = onMain {
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return@onMain "aucun champ de texte n'a le focus"
        if (!focused.isEditable) {
            return@onMain "le champ sélectionné n'accepte pas de texte"
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) null else "Android a refusé la saisie dans ce champ"
    }

    /** Action système : back, home, recents, notifications, lock. Retourne null si ça a marché. */
    fun globalAction(name: String): String? = onMain {
        val action = when (name) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "lock" -> if (Build.VERSION.SDK_INT >= 28) AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN else -1
            else -> -2
        }
        if (action == -2) return@onMain "action inconnue (back, home, recents, notifications, lock, volume_up, volume_down)"
        if (action == -1) return@onMain "verrouillage : Android 9 ou plus requis"
        if (performGlobalAction(action)) null else "Android a refusé l'action"
    }

    fun volume(up: Boolean): Boolean = onMain {
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            true
        } catch (_: Throwable) {
            false
        }
    } ?: false

    /** Lance une application par son nom de paquet. */
    fun openApp(pkg: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
