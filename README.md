# IA locale pour Julu (outils maison)

Discuter avec une intelligence artificielle **directement sur le téléphone**, sans compte, sans inscription et sans internet.
Le moteur libre **llama.cpp** est intégré à l'application ; les modèles sont des fichiers `.gguf` que tu importes depuis le stockage du téléphone.

- Application Android en français, pensée pour un téléphone.
- Thème clair / sombre / système, bulles de chat, bouton pour arrêter la génération, curseur de longueur de réponse.
- Affichage des jetons par seconde et de la mémoire libre.
- Import de fichiers `.gguf`, liste des modèles présents, choix du modèle.
- Aucune permission Internet, aucun compte, aucun jeton dans le code.
- Rien n'est effacé sans ton accord : l'historique est conservé, et un modèle n'est supprimé qu'après confirmation.

## Le lien de l'APK

L'APK signé (clé de debug, pour une installation personnelle) est publié automatiquement par GitHub Actions :

**https://github.com/mickeywillis20-hue/outils-maison-ia-locale/releases/latest/download/ia-locale-julu.apk**

Le workflow [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) compile llama.cpp avec le NDK Android (arm64-v8a), construit l'APK avec Gradle, puis :
- dépose l'APK en artifact du workflow (`ia-locale-apk`) ;
- publie l'APK dans la release `derniere-version`.

## Mode d'emploi (sur le téléphone)

1. **Installer l'application** : ouvre le lien de l'APK dans le navigateur du téléphone, télécharge le fichier `ia-locale-julu.apk`, puis touche-le.
2. **Autoriser les sources inconnues** : Android affiche un message car l'application ne vient pas du Play Store. Touche « Paramètres », active l'autorisation pour le navigateur (ou le gestionnaire de fichiers), reviens en arrière et touche « Installer ». Android peut aussi demander de confirmer avec le code du téléphone.
3. **Télécharger le modèle** : ouvre l'application, va dans « Modèles » et touche « Télécharger sur Hugging Face » pour **Qwen2.5 3B Instruct Q4_K_M** (environ 1,9 Go). Attends la fin du téléchargement (le Wi-Fi est conseillé). Le fichier arrive dans le dossier « Téléchargements ».
4. **Importer le modèle** : dans « Modèles », touche « Importer un fichier .gguf » et choisis le fichier téléchargé. L'application en fait une copie ; le fichier d'origine reste dans « Téléchargements ».
5. **Première discussion** : reviens dans « IA locale », écris un message et touche l'avion en papier. La réponse s'affiche petit à petit ; le bouton rouge arrête la génération. Le curseur « Longueur » règle la taille maximale de la réponse (en jetons).

La discussion ne demande aucune connexion : une fois le modèle importé, tu peux activer le mode avion.

## Le modèle conseillé

**Qwen2.5 3B Instruct, quantification Q4_K_M** (environ 1,9 Go) :
https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF/resolve/main/Qwen2.5-3B-Instruct-Q4_K_M.gguf

C'est le bon équilibre sur 12 Go de RAM : bon en français, réponses fluides, mémoire tranquille.

## Les trois paliers avec 12 Go de RAM

Android garde une partie des 12 Go pour lui (souvent 3 à 4 Go). Il reste donc environ 7 à 8 Go pour les applications. Le modèle a aussi besoin de mémoire pour la conversation en cours.

| Palier | Taille du modèle | Modèles typiques | Ce que ça donne |
|---|---|---|---|
| **Confortable : 3 à 4B en Q4** | 2 à 2,5 Go | Qwen2.5 3B Instruct, Llama 3.2 3B Instruct, Gemma 2 2B | Le choix conseillé au quotidien. Rapide, mémoire tranquille (environ 3 Go utilisés). |
| **Très confortable : 1 à 2B en Q4** | 1 à 1,5 Go | Qwen2.5 1.5B Instruct | Le plus rapide. Parfait pour les questions simples et les petits résumés. |
| **Serré : 7 à 8B en Q4** | 4,5 à 5 Go | Qwen2.5 7B Instruct | Passe sur 12 Go, mais Android garde moins de marge. Ferme les autres applis, évite les très longues conversations, réduis la longueur de réponse. |

Liens de téléchargement (Hugging Face) :

- Qwen2.5 1.5B Instruct Q4_K_M (≈ 1,0 Go) : https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf
- Qwen2.5 3B Instruct Q4_K_M (≈ 1,9 Go, conseillé) : https://huggingface.co/bartowski/Qwen2.5-3B-Instruct-GGUF/resolve/main/Qwen2.5-3B-Instruct-Q4_K_M.gguf
- Llama 3.2 3B Instruct Q4_K_M (≈ 2,0 Go) : https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf
- Qwen2.5 7B Instruct Q4_K_M (≈ 4,7 Go, serré) : https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf

Ces mêmes liens et ces explications sont aussi dans l'écran « Aide » de l'application.

## Comment ça marche

- **Moteur** : llama.cpp version `b4870` (https://github.com/ggml-org/llama.cpp), compilé en bibliothèque native pour `arm64-v8a` par le NDK Android.
- **Calcul** : processeur du téléphone, avec tous ses cœurs (`availableProcessors`, limité à 8). Le GPU Vulkan n'est pas activé dans cette version : le rendu CPU est plus simple et fonctionne sur tous les téléphones arm64.
- **Bridge JNI** : `app/src/main/cpp/llama_jni.cpp` (chargement du modèle, découpage en jetons, génération, arrêt demandé par l'interface).
- **Application** : Kotlin + Jetpack Compose (`app/src/main/java/fr/outilsmaison/ialocale/`).
- **Stockage** : les modèles importés et l'historique (`historique.json`) sont dans le dossier privé de l'application. Aucune donnée ne sort du téléphone.

## Recompiler soi-même

Le plus simple est de pousser une modification sur la branche `main` : GitHub Actions recompile l'APK et met à jour la release.
En local, avec le SDK Android, le NDK et CMake installés :

```bash
git clone --depth 1 --branch b4870 https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/llama.cpp
gradle assembleDebug
```

L'APK se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.
