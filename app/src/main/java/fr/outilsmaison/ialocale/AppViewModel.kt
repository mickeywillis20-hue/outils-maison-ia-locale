package fr.outilsmaison.ialocale

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class UiState(
    val messages: List<ChatMessage> = emptyList(),
    val generating: Boolean = false,
    val loading: Boolean = false,
    val status: String = "",
    val tokensPerSec: Double = 0.0,
    val lastTokens: Int = 0,
    val error: String? = null,
    val maxTokens: Int = 512,
    val temperature: Float = 0.7f,
    val themeMode: Int = 0,
    val models: List<ModelFile> = emptyList(),
    val currentModel: String? = null,
    val importing: Boolean = false,
    val conversations: List<Conversation> = emptyList(),
    val currentConversationId: Long = 0L
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        const val SYSTEM_PROMPT =
            "Tu es un assistant utile et sympathique installé sur le téléphone de la famille. " +
                "Réponds toujours en français, avec des phrases simples et claires."
        const val CONTEXT_SIZE = 4096
    }

    private val prefs = app.getSharedPreferences("reglages", Context.MODE_PRIVATE)
    private val store = ChatStore(app)
    private val engine = LlamaEngine()
    private val modelsDir = File(app.filesDir, "modeles").apply { mkdirs() }
    private val stopFlag = AtomicBoolean(false)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        val models = scanModels()
        val saved = prefs.getString("modele", null)
        val current = models.firstOrNull { it.path == saved }?.path ?: models.firstOrNull()?.path
        val conv = store.current()
        _ui.value = UiState(
            messages = conv.messages,
            maxTokens = prefs.getInt("longueur", 512),
            temperature = prefs.getFloat("temperature", 0.7f),
            themeMode = prefs.getInt("theme", 0),
            models = models,
            currentModel = current,
            conversations = store.list(),
            currentConversationId = conv.id
        )
    }

    override fun onCleared() {
        try {
            engine.close()
        } catch (_: Throwable) {
        }
        super.onCleared()
    }

    private fun scanModels(): List<ModelFile> =
        modelsDir.listFiles { f -> f.isFile && f.name.lowercase().endsWith(".gguf") }
            ?.sortedBy { it.name.lowercase() }
            ?.map { ModelFile(it.name, it.absolutePath, it.length()) }
            ?: emptyList()

    private fun queryDisplayName(ctx: Context, uri: Uri): String? {
        var name: String? = null
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = c.getString(idx)
                }
            }
        } catch (_: Throwable) {
        }
        return name
    }

    fun importModel(uri: Uri) {
        if (_ui.value.importing) return
        _ui.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val path = withContext(Dispatchers.IO) {
                    val display = queryDisplayName(app, uri) ?: "modele.gguf"
                    val base = display.substringAfterLast('/').ifBlank { "modele.gguf" }
                    val finalName = if (base.lowercase().endsWith(".gguf")) base else "$base.gguf"
                    var target = File(modelsDir, finalName)
                    var i = 1
                    while (target.exists()) {
                        target = File(modelsDir, finalName.removeSuffix(".gguf") + "_$i.gguf")
                        i++
                    }
                    val tmp = File(modelsDir, target.name + ".part")
                    try {
                        val input = app.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Impossible de lire le fichier choisi.")
                        input.use { ins -> tmp.outputStream().use { out -> ins.copyTo(out, 1 shl 20) } }
                        if (!tmp.renameTo(target)) {
                            throw IllegalStateException("Impossible d'enregistrer le modèle dans l'application.")
                        }
                    } finally {
                        if (tmp.exists()) tmp.delete()
                    }
                    target.absolutePath
                }
                val models = scanModels()
                prefs.edit().putString("modele", path).apply()
                _ui.update { it.copy(importing = false, models = models, currentModel = path) }
            } catch (t: Throwable) {
                _ui.update { it.copy(importing = false, error = "Import impossible : ${t.message ?: "erreur inconnue"}") }
            }
        }
    }

    fun selectModel(path: String) {
        prefs.edit().putString("modele", path).apply()
        _ui.update { it.copy(currentModel = path, error = null) }
    }

    /** Supprime un modèle UNIQUEMENT après confirmation dans l'interface. L'historique n'est pas touché. */
    fun deleteModel(model: ModelFile) {
        if (_ui.value.generating) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try {
                    engine.close()
                } catch (_: Throwable) {
                }
                File(model.path).delete()
            }
            val models = scanModels()
            val current = _ui.value.currentModel.takeIf { p -> models.any { it.path == p } } ?: models.firstOrNull()?.path
            prefs.edit().putString("modele", current).apply()
            _ui.update { it.copy(models = models, currentModel = current) }
        }
    }

    fun send(text: String) {
        val promptText = text.trim()
        val state = _ui.value
        if (promptText.isEmpty() || state.generating) return
        val modelPath = state.currentModel
        if (modelPath == null) {
            _ui.update { it.copy(error = "Importe d'abord un modèle .gguf dans l'écran « Modèles ».") }
            return
        }
        val userMsg = ChatMessage("user", promptText)
        val history = state.messages + userMsg + ChatMessage("assistant", "")
        stopFlag.set(false)
        _ui.update {
            it.copy(
                messages = history,
                generating = true,
                loading = true,
                status = "Chargement du modèle…",
                error = null,
                tokensPerSec = 0.0,
                lastTokens = 0
            )
        }
        val maxTokens = state.maxTokens
        val temperature = state.temperature
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
        val systemMsg = ChatMessage("system", SYSTEM_PROMPT)

        viewModelScope.launch {
            val answer = StringBuilder()
            var count = 0
            var firstTokenMs = 0L
            var errorMsg: String? = null
            try {
                withContext(Dispatchers.IO) {
                    engine.ensureLoaded(modelPath, threads, CONTEXT_SIZE)
                    _ui.update { it.copy(loading = false, status = "Réflexion…") }
                    val promptMessages = listOf(systemMsg) + history.filter { it.content.isNotEmpty() }
                    val prompt = engine.buildPrompt(promptMessages)
                    val cb = object : LlamaBridge.TokenCallback {
                        override fun onToken(piece: ByteArray) {
                            if (count == 0) firstTokenMs = System.currentTimeMillis()
                            count++
                            answer.append(String(piece, Charsets.UTF_8))
                            val now = System.currentTimeMillis()
                            val elapsed = (now - firstTokenMs).coerceAtLeast(1)
                            val tps = if (count > 1) (count - 1) * 1000.0 / elapsed else 0.0
                            val snapshot = answer.toString()
                            _ui.update { st ->
                                val msgs = st.messages.toMutableList()
                                if (msgs.isNotEmpty() && msgs.last().role == "assistant") {
                                    msgs[msgs.size - 1] = ChatMessage("assistant", snapshot)
                                }
                                st.copy(messages = msgs, tokensPerSec = tps, lastTokens = count, status = "Réponse en cours…")
                            }
                        }

                        override fun isStopRequested(): Boolean = stopFlag.get()
                    }
                    val result = engine.generate(prompt, maxTokens, temperature, cb)
                    if (result < 0 && !stopFlag.get()) {
                        throw IllegalStateException("Le moteur n'a pas pu générer la réponse (code $result).")
                    }
                }
            } catch (t: Throwable) {
                errorMsg = "Erreur : ${t.message ?: "le moteur s'est arrêté."}"
            }

            val finalText = answer.toString()
            val cleaned = _ui.value.messages.toMutableList()
            if (cleaned.isNotEmpty() && cleaned.last().role == "assistant") {
                if (finalText.isBlank()) {
                    cleaned.removeAt(cleaned.size - 1)
                    if (errorMsg == null && !stopFlag.get()) {
                        errorMsg = "Le modèle n'a rien répondu. Réessaie avec une autre longueur de réponse."
                    }
                } else {
                    cleaned[cleaned.size - 1] = ChatMessage("assistant", finalText)
                }
            }
            val tps = if (count > 1 && firstTokenMs > 0) {
                (count - 1) * 1000.0 / (System.currentTimeMillis() - firstTokenMs).coerceAtLeast(1)
            } else 0.0
            _ui.update {
                it.copy(
                    messages = cleaned,
                    generating = false,
                    loading = false,
                    status = "",
                    tokensPerSec = tps,
                    lastTokens = count,
                    error = errorMsg
                )
            }
            if (cleaned.isNotEmpty()) {
                withContext(Dispatchers.IO) { store.updateCurrent(cleaned) }
                _ui.update { it.copy(conversations = store.list()) }
            }
        }
    }

    fun stop() {
        stopFlag.set(true)
    }

    fun clearError() {
        _ui.update { it.copy(error = null) }
    }

    fun newConversation() {
        if (_ui.value.generating) return
        val c = store.newConversation()
        _ui.update {
            it.copy(
                messages = c.messages,
                conversations = store.list(),
                currentConversationId = c.id,
                error = null,
                tokensPerSec = 0.0,
                lastTokens = 0
            )
        }
    }

    fun selectConversation(id: Long) {
        if (_ui.value.generating) return
        store.select(id)
        _ui.update {
            it.copy(
                messages = store.current().messages,
                conversations = store.list(),
                currentConversationId = id,
                error = null,
                tokensPerSec = 0.0,
                lastTokens = 0
            )
        }
    }

    fun setMaxTokens(value: Int) {
        val v = value.coerceIn(64, 2048)
        prefs.edit().putInt("longueur", v).apply()
        _ui.update { it.copy(maxTokens = v) }
    }

    fun setTemperature(value: Float) {
        val v = value.coerceIn(0f, 1.2f)
        prefs.edit().putFloat("temperature", v).apply()
        _ui.update { it.copy(temperature = v) }
    }

    fun setThemeMode(value: Int) {
        prefs.edit().putInt("theme", value).apply()
        _ui.update { it.copy(themeMode = value) }
    }
}
