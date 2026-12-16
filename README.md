# Vokki

[English version](README.en.md)

Vokki est une appli Android pour travailler l'anglais professionnel, du niveau B1 au C1. Elle s'adresse aux francophones : les consignes et les explications sont en français, les phrases à pratiquer en anglais.

L'appli fonctionne hors connexion. Elle n'a pas de compte et la progression reste sur le téléphone : elle ne suit pas dans les sauvegardes Android ni dans les transferts vers un nouveau téléphone. Pour changer de téléphone, utilisez « Exporter » puis « Restaurer » (dans « Sauvegarde et réglages »). Le micro est une option éteinte par défaut : si vous l'activez, votre voix est envoyée uniquement à votre propre machine, qui la transcrit (voir plus bas). Sans ce réglage, l'appli n'envoie rien.

![Accueil](docs/captures/1-accueil.png) ![Leçon](docs/captures/2-seance.png) ![Exercice](docs/captures/3-exercice.png) ![Parcours](docs/captures/4-parcours.png)

## Contenu

- 40 modules : 6 situations de travail, 16 de grammaire, 18 de vocabulaire.
- 570 phrases, chacune avec sa traduction, une explication, ses mots clés et les pièges courants, et 500 mots de vocabulaire en cartes.
- Une leçon courte avant chaque nouvelle règle, puis des exercices variés : écouter, répéter à voix haute, choisir, remettre dans l’ordre, compléter, trouver l’erreur, écrire.
- Révision espacée : les phrases ratées reviennent plus souvent, les erreurs sont gardées dans « Mes erreurs ».
- Les phrases peuvent être lues à voix haute par la synthèse vocale du téléphone, si elle est installée.
- Une mascotte, Vokki, grandit avec la pratique.

## Micro (optionnel)

Vous pouvez dire la phrase à voix haute et voir ce qui a été compris. La transcription ne se fait ni sur le téléphone ni chez un service en ligne : elle se fait sur **votre** ordinateur, avec [whisper.cpp](https://github.com/ggml-org/whisper.cpp), et le téléphone le joint par votre réseau privé (par exemple [Tailscale](https://tailscale.com)). Le son voyage chiffré jusqu'à votre ordinateur ; Tailscale s'appuie toutefois sur des serveurs de coordination et des relais en ligne pour mettre les appareils en relation, et son HTTPS inscrit le nom de l'ordinateur et celui de votre réseau Tailscale dans les journaux publics de transparence des certificats : choisissez un nom de machine qui ne dit rien de vous.

Il faut lancer `serveur/vokki_transcription.py` sur l'ordinateur, puis indiquer son adresse et un jeton dans « Sauvegarde et réglages ». Les étapes sont dans [INSTALL.md](INSTALL.md#micro-optionnel). Tant que l'adresse est vide, le bouton micro n'apparaît pas et l'appli ne se connecte à rien.

## Installer

Voir [INSTALL.md](INSTALL.md) : télécharger l'APK depuis la page Releases et vérifier son empreinte, ou construire l'appli soi-même.

## Organisation du code

- `web/` : l'appli elle-même, une page HTML avec du JavaScript sans dépendance, et les données en JSON.
- `coquille/` : l'activité Android (Kotlin) qui affiche cette page dans un WebView. Elle sert les fichiers embarqués et répond par un refus aux autres requêtes de la page, sauf l'envoi de la voix à l'adresse que vous avez réglée pour le micro. Ce filtre ne voit pas les WebSocket ni le WebRTC : ce qui les écarte, c'est que la page ne contient aucun code tiers.
- `serveur/` : le petit serveur de transcription à lancer sur votre machine si vous voulez le micro.
- `anglais/` : le module Gradle de l'appli (identifiant, version, icône).

Pour essayer la page sur un ordinateur, servez le dossier `web/` avec n'importe quel serveur statique, par exemple `python3 -m http.server --directory web`, puis ouvrez `http://localhost:8000`.

## Licence

Code et contenu sous licence MIT, voir [LICENSE](LICENSE). Les bibliothèques tierces et l'origine des images sont listées dans [NOTICE.md](NOTICE.md).
