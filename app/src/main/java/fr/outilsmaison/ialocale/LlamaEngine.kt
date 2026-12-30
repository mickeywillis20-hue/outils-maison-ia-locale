package fr.outilsmaison.ialocale

/**
 * Garde le modèle chargé entre deux réponses et prépare les invites de discussion.
 */
class LlamaEngine {
    private var handle: Long = 0L
    private var loadedPath: String? = null
    private var chatTemplate: String = ""

    @Synchronized
    fun ensureLoaded(path: String, threads: Int, nCtx: Int) {
        if (handle != 0L && loadedPath == path) return
        close()
        val h = LlamaBridge.loadModel(path.toByteArray(Charsets.UTF_8), threads, nCtx, 0)
        if (h == 0L) {
            throw IllegalStateException(
                "Impossible de charger le modèle. Le fichier est peut-être incomplet, " +
                    "ou trop lourd pour la mémoire libre du téléphone."
            )
        }
        handle = h
        loadedPath = path
        chatTemplate = try {
            String(LlamaBridge.getChatTemplate(h), Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }

    @Synchronized
    fun buildPrompt(messages: List<ChatMessage>): String {
        if (handle == 0L) return ""
        val roles = Array(messages.size) { messages[it].role.toByteArray(Charsets.UTF_8) }
        val contents = Array(messages.size) { messages[it].content.toByteArray(Charsets.UTF_8) }

        var prompt = ""
        if (chatTemplate.isNotEmpty()) {
            prompt = String(LlamaBridge.applyTemplate(chatTemplate.toByteArray(Charsets.UTF_8), roles, contents), Charsets.UTF_8)
        }
        if (prompt.isEmpty()) {
            prompt = String(LlamaBridge.applyTemplate("chatml".toByteArray(Charsets.UTF_8), roles, contents), Charsets.UTF_8)
        }
        if (prompt.isEmpty()) {
            // Secours si le modèle de conversation n'est pas reconnu par le moteur.
            val sb = StringBuilder()
            for (m in messages) {
                val role = when (m.role) {
                    "assistant" -> "assistant"
                    "system" -> "system"
                    else -> "user"
                }
                sb.append("<|im_start|>").append(role).append("\n")
                    .append(m.content).append("<|im_end|>\n")
            }
            sb.append("<|im_start|>assistant\n")
            prompt = sb.toString()
        }
        return prompt
    }

    @Synchronized
    fun generate(prompt: String, maxTokens: Int, temperature: Float, callback: LlamaBridge.TokenCallback): Int {
        if (handle == 0L) throw IllegalStateException("Aucun modèle chargé.")
        val seed = (System.currentTimeMillis() and 0x7fffffff).toInt()
        return LlamaBridge.generate(
            handle,
            prompt.toByteArray(Charsets.UTF_8),
            maxTokens,
            temperature,
            0.9f,
            seed,
            callback
        )
    }

    @Synchronized
    fun close() {
        if (handle != 0L) {
            try {
                LlamaBridge.freeModel(handle)
            } catch (_: Throwable) {
            }
        }
        handle = 0L
        loadedPath = null
        chatTemplate = ""
    }
}
