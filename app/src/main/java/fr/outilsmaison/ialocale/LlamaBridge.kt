package fr.outilsmaison.ialocale

/**
 * Accès au moteur llama.cpp compilé en natif (arm64-v8a).
 * Toutes les chaînes passent en octets UTF-8 pour gérer correctement les emojis.
 */
object LlamaBridge {
    init {
        System.loadLibrary("julullama")
    }

    interface TokenCallback {
        /** Reçoit un morceau de texte (UTF-8 complet) dès qu'il est prêt. */
        fun onToken(piece: ByteArray)

        /** Appelé avant chaque jeton : renvoyer true pour arrêter la génération. */
        fun isStopRequested(): Boolean
    }

    /** Charge un modèle GGUF. Renvoie un pointeur (0 en cas d'échec). */
    external fun loadModel(path: ByteArray, nThreads: Int, nCtx: Int, nGpuLayers: Int): Long

    /** Libère le modèle et la mémoire associée. */
    external fun freeModel(handle: Long)

    /** Modèle de conversation intégré au fichier GGUF (vide si absent). */
    external fun getChatTemplate(handle: Long): ByteArray

    /** Applique le modèle de conversation aux messages (rôle + contenu). */
    external fun applyTemplate(template: ByteArray, roles: Array<ByteArray>, contents: Array<ByteArray>): ByteArray

    /**
     * Génère une réponse. Renvoie le nombre de jetons produits, ou un nombre négatif en cas d'erreur.
     * Le résultat est envoyé morceau par morceau à [callback].
     */
    external fun generate(
        handle: Long,
        prompt: ByteArray,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        seed: Int,
        callback: TokenCallback
    ): Int
}
