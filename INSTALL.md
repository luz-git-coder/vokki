# Installer Vokki

Vokki demande Android 7.0 ou plus récent.

## Installation simple (APK de la page Releases)

1. Sur le téléphone, ouvrez la page **Releases** du dépôt et téléchargez le fichier `vokki-<version>.apk` de la dernière version.
2. Vérifiez l'empreinte (conseillé, sur un ordinateur) : la page de la version affiche l'empreinte SHA-256 du fichier. Comparez-la avec celle du fichier téléchargé :
   - macOS ou Linux : `shasum -a 256 vokki-<version>.apk`
   - Windows (PowerShell) : `Get-FileHash vokki-<version>.apk -Algorithm SHA256`

   Si les deux valeurs diffèrent, n'installez pas le fichier.
3. Ouvrez le fichier APK sur le téléphone. Android demande d'autoriser l'installation d'applis depuis cette source (le navigateur ou le gestionnaire de fichiers) : acceptez pour cette source seulement. Vous pourrez retirer l'autorisation ensuite dans Paramètres > Applications > Accès spécial > Installer des applis inconnues.
4. Touchez « Installer ».

Les versions publiées sont signées avec un certificat dont l'empreinte SHA-256 est :

```
bf173fc0ce7909c7a9ccb9e4500dc9e764d02f915156d014cd175e97f163b583
```

Avec les outils Android, `apksigner verify --print-certs vokki-<version>.apk` affiche cette valeur. Une mise à jour ne s'installe par-dessus l'ancienne version que si elle porte le même certificat.

## Construire l'appli soi-même

Il faut :

- un JDK 17 ;
- le SDK Android avec la plateforme 36 et les build-tools 36.0.0 ;
- Gradle 9.6.1 (le dépôt ne contient pas de script `gradlew`).

Indiquez l'emplacement du SDK, soit par la variable `ANDROID_HOME`, soit dans un fichier `local.properties` à la racine (`sdk.dir=...`, à ne pas publier).

Le fichier `gradle/verification-metadata.xml` fixe les empreintes des dépendances : Gradle refuse un fichier téléchargé qui ne correspond pas. Si vous changez une version de dépendance, il faut le régénérer (`gradle --write-verification-metadata pgp,sha256 :anglais:assembleRelease`) et relire le résultat.

```
gradle :anglais:assembleRelease
```

L'APK non signé est écrit dans `anglais/build/outputs/apk/release/anglais-release-unsigned.apk`. Signez-le avec **votre propre clé** :

```
keytool -genkeypair -keystore ma-cle.p12 -storetype PKCS12 -alias vokki -keyalg RSA -keysize 4096 -validity 10000
zipalign -f -P 16 4 anglais-release-unsigned.apk vokki-aligne.apk
apksigner sign --ks ma-cle.p12 --ks-key-alias vokki --out vokki.apk vokki-aligne.apk
apksigner verify --print-certs vokki.apk
```

`zipalign` et `apksigner` sont dans le dossier `build-tools/36.0.0` du SDK. Gardez la clé et son mot de passe hors du dépôt.

Une appli signée avec votre clé ne peut pas mettre à jour celle de la page Releases (et inversement) : désinstallez d'abord l'une pour installer l'autre. La progression, stockée dans l'appli, est alors perdue.

## Micro (optionnel)

Le micro envoie votre voix à **votre** ordinateur, qui la transcrit et renvoie le texte. Aucun service de transcription en ligne n'intervient. Le son voyage chiffré ; avec Tailscale, des serveurs de coordination et des relais en ligne mettent toutefois les appareils en relation. Il faut :

- un ordinateur (macOS, Linux ou Windows avec WSL) qui reste allumé pendant que vous pratiquez ;
- Python 3.9 ou plus récent ;
- [whisper.cpp](https://github.com/ggml-org/whisper.cpp) et un modèle Whisper au format ggml, par exemple `ggml-small.bin`. Ni l'un ni l'autre n'est inclus dans ce dépôt : vérifiez leurs licences à la source avant de les utiliser ;
- un réseau privé entre le téléphone et l'ordinateur qui fournit une adresse **https**. Le plus simple est [Tailscale](https://tailscale.com) avec HTTPS activé dans la console d'administration de votre réseau Tailscale. À savoir : pour délivrer ce certificat, le nom de l'ordinateur et celui de votre réseau Tailscale sont inscrits dans les journaux publics de transparence des certificats (Certificate Transparency). Choisissez un nom de machine qui ne dit rien de vous.

L'appli exige une adresse en `https://` : Android refuse le http depuis l'appli. Elle accepte un nom en `.ts.net` (Tailscale) ou une adresse IPv4 privée (`10.x`, `172.16-31.x`, `192.168.x`, `100.64-127.x`). Avec une adresse IPv4 privée, le certificat doit être reconnu par le téléphone, ce qui demande une configuration à part. Tailscale règle ce point.

### 1. Installer whisper.cpp et un modèle

Suivez le README de whisper.cpp : construire `whisper-cli` puis télécharger un modèle (`models/download-ggml-model.sh small`). Essayez-le une fois seul sur un fichier WAV avant de continuer.

### 2. Créer le jeton

Le jeton empêche un autre appareil de votre réseau d'utiliser le serveur.

```
python3 serveur/vokki_transcription.py --creer-jeton jeton.txt
```

Le fichier est créé directement en lecture-écriture pour vous seul (600) ; s'il existe déjà, le serveur refuse de l'écraser. Gardez `jeton.txt` hors du dépôt. Le serveur refuse de démarrer si le fichier est lisible par d'autres comptes.

### 3. Lancer le serveur

```
python3 serveur/vokki_transcription.py \
  --whisper /chemin/vers/whisper.cpp/build/bin/whisper-cli \
  --modele /chemin/vers/whisper.cpp/models/ggml-small.bin \
  --jeton-fichier jeton.txt
```

Il écoute sur `127.0.0.1:8765`, donc uniquement sur l'ordinateur lui-même. Il refuse `0.0.0.0` et toute adresse publique. Il ne garde rien : chaque enregistrement est supprimé juste après sa transcription, et le journal ne contient que l'heure, le code de réponse, la durée et le nombre de caractères.

### 4. Le rendre joignable depuis le téléphone

Avec Tailscale, sur l'ordinateur :

```
tailscale serve --bg 8765
```

Tailscale fournit alors l'adresse `https://<nom-de-l-ordinateur>.<votre-réseau>.ts.net`, joignable seulement par les appareils de votre réseau Tailscale. `tailscale serve status` l'affiche. N'utilisez pas `tailscale funnel`, qui ouvrirait le serveur à tout Internet.

### 5. Régler l'appli

Le téléphone doit être connecté au même réseau Tailscale. Dans Vokki, ouvrez « Sauvegarde et réglages », puis « Micro (optionnel) » :

- **Adresse de ma machine** : l'adresse `https://…ts.net` de l'étape 4, sans chemin ;
- **Jeton** : le contenu de `jeton.txt`.

Touchez « Enregistrer ». Au premier appui sur « Dire », Android demande l'accès au micro. Le jeton reste sur le téléphone et n'est pas inclus dans les sauvegardes exportées. « Effacer » coupe le micro et retire l'adresse : l'appli ne se connecte plus à rien.

### Ce que l'appli autorise

L'appli déclare les permissions `INTERNET`, `RECORD_AUDIO` et `MODIFY_AUDIO_SETTINGS` pour cette seule option. Tant que l'adresse est vide, le réseau de l'appli reste bloqué et le micro est refusé. Une fois l'adresse réglée, seules les requêtes vers `https://<votre adresse>/transcrire` sont transmises ; les autres requêtes de la page (pages, images, `fetch`) reçoivent un refus, et une redirection de votre machine fait échouer l'envoi. Ce filtre d'Android ne voit pas les WebSocket ni le WebRTC : ce qui les écarte, c'est que la page ne contient aucun code tiers et n'en charge aucun. L'appli demande à Android de ne pas inclure ses données (adresse, jeton, progression) dans les sauvegardes ni dans les transferts vers un nouveau téléphone : pour changer de téléphone, utilisez l'export.
