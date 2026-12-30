package fr.outilsmaison.ialocale

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class ChatMessage(val role: String, val content: String)

data class Conversation(
    val id: Long,
    val title: String,
    val messages: List<ChatMessage>
)

data class ModelFile(val name: String, val path: String, val sizeBytes: Long)

data class RecommendedModel(
    val title: String,
    val subtitle: String,
    val sizeLabel: String,
    val url: String,
    val level: String
)

val RECOMMENDED_MODELS = listOf(
    RecommendedModel(
        title = "Qwen2.5 3B Instruct (Q4_K_M)",
        subtitle = "Le choix conseillé sur 12 Go : rapide, bon en français, réponses fluides.",
        sizeLabel = "≈ 1,9 Go",
        url = "https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF/resolve/main/Qwen2.5-3B-Instruct-Q4_K_M.gguf",
        level = "Confortable"
    ),
    RecommendedModel(
        title = "Qwen2.5 1.5B Instruct (Q4_K_M)",
        subtitle = "Très léger et très rapide, parfait pour les petits coups de main.",
        sizeLabel = "≈ 1,0 Go",
        url = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
        level = "Confortable"
    ),
    RecommendedModel(
        title = "Llama 3.2 3B Instruct (Q4_K_M)",
        subtitle = "Autre très bon choix en 3B, écriture naturelle.",
        sizeLabel = "≈ 2,0 Go",
        url = "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
        level = "Confortable"
    ),
    RecommendedModel(
        title = "Qwen2.5 7B Instruct (Q4_K_M)",
        subtitle = "Plus intelligent, mais demande beaucoup de mémoire libre. À réserver aux questions courtes.",
        sizeLabel = "≈ 4,7 Go",
        url = "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf",
        level = "Serré"
    )
)

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes o"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.FRENCH, "%.0f Ko", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.FRENCH, "%.0f Mo", mb)
    return String.format(Locale.FRENCH, "%.1f Go", mb / 1024.0)
}

/**
 * Historique des discussions, enregistré sur le téléphone (historique.json).
 * Aucune discussion n'est effacée automatiquement. Si le fichier est abîmé,
 * il est copié de côté avant toute nouvelle écriture.
 */
class ChatStore(context: Context) {
    private val dir: File = context.filesDir
    private val file = File(dir, "historique.json")
    private val conversations = mutableListOf<Conversation>()

    var currentId: Long = 0L
        private set

    init {
        load()
        if (conversations.isEmpty()) {
            val c = Conversation(id = 1L, title = "Nouvelle discussion", messages = emptyList())
            conversations.add(c)
            currentId = c.id
        }
        if (conversations.none { it.id == currentId }) {
            currentId = conversations.last().id
        }
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val root = JSONObject(file.readText())
            currentId = root.optLong("courante", 0L)
            val arr = root.optJSONArray("conversations") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val msgs = mutableListOf<ChatMessage>()
                val ma = o.optJSONArray("messages") ?: JSONArray()
                for (j in 0 until ma.length()) {
                    val m = ma.getJSONObject(j)
                    msgs.add(ChatMessage(m.optString("role", "user"), m.optString("content", "")))
                }
                conversations.add(Conversation(o.optLong("id", i + 1L), o.optString("titre", "Discussion"), msgs))
            }
        } catch (_: Throwable) {
            // On garde une copie du fichier abîmé pour ne rien perdre.
            try {
                file.copyTo(File(dir, "historique_abime_${System.currentTimeMillis()}.json"), overwrite = false)
            } catch (_: Throwable) {
            }
        }
    }

    fun list(): List<Conversation> = conversations.toList()

    fun current(): Conversation = conversations.firstOrNull { it.id == currentId } ?: conversations.last()

    fun select(id: Long) {
        if (conversations.any { it.id == id }) {
            currentId = id
            save()
        }
    }

    /** Crée une nouvelle discussion ; l'ancienne reste dans l'historique. */
    fun newConversation(): Conversation {
        val cur = current()
        if (cur.messages.isEmpty()) return cur
        val nextId = (conversations.maxOfOrNull { it.id } ?: 0L) + 1L
        val c = Conversation(id = nextId, title = "Nouvelle discussion", messages = emptyList())
        conversations.add(c)
        currentId = c.id
        save()
        return c
    }

    fun updateCurrent(messages: List<ChatMessage>) {
        val idx = conversations.indexOfFirst { it.id == currentId }
        if (idx < 0) return
        val title = titleFor(messages)
        conversations[idx] = conversations[idx].copy(title = title, messages = messages.toList())
        save()
    }

    private fun titleFor(messages: List<ChatMessage>): String {
        val first = messages.firstOrNull { it.role == "user" && it.content.isNotBlank() } ?: return "Nouvelle discussion"
        val line = first.content.trim().lineSequence().firstOrNull().orEmpty().trim()
        val short = if (line.length > 42) line.take(42).trimEnd() + "…" else line
        return short.ifEmpty { "Nouvelle discussion" }
    }

    private fun save() {
        try {
            val arr = JSONArray()
            for (c in conversations) {
                val o = JSONObject()
                o.put("id", c.id)
                o.put("titre", c.title)
                val ma = JSONArray()
                for (m in c.messages) {
                    val mo = JSONObject()
                    mo.put("role", m.role)
                    mo.put("content", m.content)
                    ma.put(mo)
                }
                o.put("messages", ma)
                arr.put(o)
            }
            val root = JSONObject()
            root.put("courante", currentId)
            root.put("conversations", arr)
            val tmp = File(dir, "historique.json.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        } catch (_: Throwable) {
            // En cas de manque de place, on n'efface rien : l'historique en mémoire reste affiché.
        }
    }
}
