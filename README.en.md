# Vokki

[Version française](README.md)

Vokki is an Android app for practising professional English, from B1 to C1 level. It is written for French speakers: instructions and explanations are in French, the sentences you practise are in English.

The app works offline. There is no account and your progress stays on the phone: it is not carried over by Android backups or by transfers to a new phone. To switch phones, use « Exporter » then « Restaurer » (in « Sauvegarde et réglages »). The microphone is an optional feature, off by default: if you turn it on, your voice is sent only to your own computer, which transcribes it (see below). Without that setting, the app sends nothing.

![Home](docs/captures/1-accueil.png) ![Lesson](docs/captures/2-seance.png) ![Exercise](docs/captures/3-exercice.png) ![Course](docs/captures/4-parcours.png)

## Content

- 40 modules: 6 workplace situations, 16 grammar topics, 18 vocabulary sets.
- 570 sentences, each with a translation, an explanation, key words and common pitfalls, plus 500 vocabulary flashcards.
- A short lesson before each new rule, then several kinds of exercise: listening, repeat aloud, multiple choice, word order, fill in the blank, spot the mistake, free typing.
- Spaced review: sentences you miss come back more often, and mistakes are kept in a dedicated list.
- Sentences can be read aloud by the phone's text-to-speech, when it is available.
- A mascot, Vokki, grows as you practise.

## Microphone (optional)

You can say the sentence out loud and see what was understood. Transcription does not happen on the phone or on an online service: it runs on **your** computer, with [whisper.cpp](https://github.com/ggml-org/whisper.cpp), and the phone reaches it over your private network (for example [Tailscale](https://tailscale.com)). The audio travels encrypted to your computer; Tailscale does rely on online coordination servers and relays to connect your devices, and its HTTPS records your computer's name and your Tailscale network's name in the public Certificate Transparency logs: pick a machine name that says nothing about you.

Run `serveur/vokki_transcription.py` on the computer, then enter its address and a token in "Sauvegarde et réglages". The steps are in [INSTALL.md](INSTALL.md#micro-optionnel). While the address is empty, the microphone button is hidden and the app connects to nothing.

## Install

See [INSTALL.md](INSTALL.md) (in French): download the APK from the Releases page and check its fingerprint, or build the app yourself.

## Code layout

- `web/`: the app itself, one HTML page with dependency-free JavaScript and JSON data.
- `coquille/`: the Android activity (Kotlin) that shows this page in a WebView. It serves the bundled files and answers the page's other requests with a refusal, except sending your voice to the address you set for the microphone. This filter does not see WebSockets or WebRTC: what keeps them out is that the page contains no third-party code.
- `serveur/`: the small transcription server to run on your own computer if you want the microphone.
- `anglais/`: the app's Gradle module (application id, version, icon).

To try the page on a computer, serve the `web/` folder with any static server, for example `python3 -m http.server --directory web`, then open `http://localhost:8000`.

## License

Code and content are under the MIT license, see [LICENSE](LICENSE). Third-party libraries and the origin of the images are listed in [NOTICE.md](NOTICE.md).
