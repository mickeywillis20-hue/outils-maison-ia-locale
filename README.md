# IA locale pour Julu (outils maison)

Discuter avec une intelligence artificielle **directement sur le téléphone**, sans compte, sans inscription et sans internet.
Le moteur libre **llama.cpp** est intégré à l'application ; les modèles sont des fichiers `.gguf` que tu importes depuis le stockage du téléphone.

- Application Android en français, pensée pour un téléphone.
- Thème clair / sombre / système, bulles de chat, bouton pour arrêter la génération, curseur de longueur de réponse.
- Affichage des jetons par seconde et de la mémoire libre.
- Import de fichiers `.gguf`, liste des modèles présents, choix du modèle.
- La discussion ne demande aucune connexion Internet : elle se fait entièrement sur le téléphone.
- Rien n'est effacé sans ton accord : l'historique est conservé, et un modèle n'est supprimé qu'après confirmation.
- Option **Accès à distance** (désactivée par défaut) : un petit serveur de contrôle dans l'application, sur l'adresse Tailscale et un port fixe, protégé par un jeton secret et un gros bouton « COUPER L'ACCÈS ».

## Le lien de l'APK

L'APK signé (clé de debug, pour une installation personnelle) est publié automatiquement par GitHub Actions :

**https://github.com/mickeywillis20-hue/outils-maison-ia-locale/releases/latest/download/ia-locale-julu.apk**

Le workflow [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) compile llama.cpp avec le NDK Android (arm64-v8a), construit l'APK avec Gradle, puis :
- vérifie que l'APK contient bien l'écran principal, l'interface, le moteur natif et le serveur d'accès à distance ;
- dépose l'APK en artifact du workflow (`ia-locale-apk`) ;
- publie l'APK dans la release `derniere-version`.

## Mode d'emploi (sur le téléphone)

1. **Installer l'application** : ouvre le lien de l'APK dans le navigateur du téléphone, télécharge le fichier `ia-locale-julu.apk`, puis touche-le.
   Si une version précédente est déjà installée, **désinstalle-la d'abord** : chaque compilation est signée avec une clé de debug différente. L'historique de discussion est alors perdu (les modèles sont à réimporter ou à retrouver dans « Téléchargements »).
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

## Accès à distance (optionnel, désactivé par défaut)

L'application peut devenir un petit serveur de contrôle, pour qu'un assistant distant (Buffy) puisse agir sur le téléphone.

**Principe**
- **Adresse fixe** : l'adresse IPv4 Tailscale du téléphone (plage `100.64.0.0/10`). Elle ne change pas, même après une déconnexion, un redémarrage ou un changement de Wi-Fi.
- **Port fixe** : `8765`. Il ne change jamais.
- Le serveur n'écoute **que** sur cette adresse Tailscale : ni le Wi-Fi, ni Internet ne peuvent l'atteindre. Le trafic est chiffré par Tailscale (WireGuard).
- Chaque requête exige le **jeton secret** de 256 bits (affiché dans l'écran « Accès à distance », bouton « Copier » ; bouton « Nouveau jeton » pour l'invalider).
- Un service au premier plan (notification permanente avec le bouton **« COUPER L'ACCÈS »**) garde le serveur actif ; il redémarre tout seul après un redémarrage du téléphone si l'accès était activé. Le gros bouton rouge de l'écran « Accès à distance » coupe aussi tout immédiatement.
- Le service d'accessibilité Android (réglage manuel à activer une fois) sert à voir l'écran et à faire les gestes.

**Mise en place (une fois)**
1. Installe **Tailscale** sur le téléphone (Play Store ou https://pkgs.tailscale.com/stable/tailscale-android-universal-1.106.7.apk), connecte-toi et active le VPN.
2. Dans l'application : icône téléphone (écran « Accès à distance »). Vérifie les points de la liste :
   - Tailscale connecté (l'adresse `100.…:8765` s'affiche) ;
   - service d'accessibilité « Contrôle à distance (IA locale) » activé ;
   - batterie sans restriction ;
   - notifications autorisées.
3. Appuie sur **« Activer l'accès à distance »**, puis copie-moi le **jeton**.
4. Côté assistant : Tailscale connecté avec le même compte, puis appels HTTP avec l'en-tête `Authorization: Bearer <jeton>`.

**Points d'API** (JSON, sauf capture d'écran)

| Méthode | Chemin | Corps / effet |
|---|---|---|
| GET | `/status` | état : adresse, accessibilité, Android, écran verrouillé, taille d'écran |
| GET | `/screenshot` | image PNG de l'écran |
| GET | `/ui` | éléments visibles de l'écran (texte, description, bounds, cliquable, éditable…) |
| GET | `/apps` | applications lançables (nom + paquet) |
| POST | `/tap` | `{"x":..,"y":..}` |
| POST | `/swipe` | `{"x1":..,"y1":..,"x2":..,"y2":..,"duration":300}` |
| POST | `/longpress` | `{"x":..,"y":..,"duration":700}` |
| POST | `/text` | `{"text":".."}` dans le champ qui a le focus |
| POST | `/key` | `{"name":"back"\|"home"\|"recents"\|"notifications"\|"lock"\|"volume_up"\|"volume_down"}` |
| POST | `/open` | `{"package":".."}` |

**Limites**
- Android 11 ou plus pour la capture d'écran (service d'accessibilité).
- Impossible de déverrouiller le code, le schéma ou l'empreinte : l'assistant n'agit que sur le téléphone déverrouillé.
- Certaines applis bloquent la capture d'écran (écran noir).
- Pas de shell ni de root : uniquement ce que l'application sait faire (écran, gestes, saisie, applis).
- Le téléphone doit rester allumé, avec Tailscale connecté et l'appli non « forcée à l'arrêt ». Après un redémarrage, il faut un premier déverrouillage pour que Tailscale et le service repartent. Certains fabricants (Xiaomi, Samsung, Huawei…) coupent les applis en arrière-plan malgré l'autorisation de batterie.

**Risques**
- Qui obtient le compte Tailscale **et** le jeton peut voir l'écran, toucher, taper et ouvrir des applis : c'est le but de la fonction.
- Pour couper : gros bouton rouge « COUPER L'ACCÈS », notification, désactivation du service d'accessibilité, ou Tailscale déconnecté.
- Le jeton doit rester secret ; en cas de doute, « Nouveau jeton ».

**Autorisations ajoutées pour cette option** : `INTERNET` (uniquement pour ce serveur local sur Tailscale ; la discussion IA n'utilise pas Internet), `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

## Comment ça marche

- **Moteur** : llama.cpp version `b4870` (https://github.com/ggml-org/llama.cpp), compilé en bibliothèque native pour `arm64-v8a` par le NDK Android.
- **Calcul** : processeur du téléphone, avec tous ses cœurs (`availableProcessors`, limité à 8). Le GPU Vulkan n'est pas activé dans cette version : le rendu CPU est plus simple et fonctionne sur tous les téléphones arm64.
- **Bridge JNI** : `app/src/main/cpp/llama_jni.cpp` (chargement du modèle, découpage en jetons, génération, arrêt demandé par l'interface).
- **Application** : Kotlin + Jetpack Compose (`app/src/main/java/fr/outilsmaison/ialocale/`).
- **Accès à distance** : `RemoteAccess.kt` (jeton, adresse Tailscale), `RemoteAccessService.kt` (service + notification), `RemoteHttpServer.kt` (serveur HTTP minimal), `ControlAccessibilityService.kt` (écran, gestes, saisie), `RemoteAccessUi.kt` (écran de réglage), `BootReceiver.kt` (redémarrage).
- **Stockage** : les modèles importés et l'historique (`historique.json`) sont dans le dossier privé de l'application. Aucune donnée ne sort du téléphone, sauf les réponses aux requêtes que tu autorises via l'accès à distance.

## Recompiler soi-même

Le plus simple est de pousser une modification sur la branche `main` : GitHub Actions recompile l'APK et met à jour la release.
En local, avec le SDK Android, le NDK et CMake installés :

```bash
git clone --depth 1 --branch b4870 https://github.com/ggml-org/llama.cpp.git app/src/main/cpp/llama.cpp
gradle assembleDebug
```

L'APK se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.
