# Notice

Vokki est distribué sous licence MIT (voir `LICENSE`). Ce fichier liste ce qui vient d'ailleurs.

## Bibliothèques incluses dans l'APK

Déclarées dans `anglais/build.gradle.kts`, avec leurs dépendances transitives (versions fixées dans `gradle/verification-metadata.xml`) :

| Bibliothèque | Version | Licence |
|---|---|---|
| androidx.webkit:webkit | 1.18.0 | Apache License 2.0 |
| androidx.activity:activity | 1.13.0 | Apache License 2.0 |
| AndroidX, tirées par les deux précédentes : core 1.18.0, core-ktx 1.18.0, core-viewtree 1.0.0, annotation-experimental 1.4.1, arch core-runtime, lifecycle (livedata-core, runtime, viewmodel, viewmodel-savedstate), savedstate 1.2.1, startup-runtime 1.1.1, tracing 1.2.0, profileinstaller 1.4.0, interpolator 1.0.0, versionedparcelable 1.1.1, navigationevent 1.0.0, compose runtime-annotation 1.9.0 | versions des lignes sans numéro : voir le fichier de vérification | Apache License 2.0 |
| Kotlin standard library (org.jetbrains.kotlin) | voir le fichier de vérification | Apache License 2.0 |
| kotlinx-coroutines-core et kotlinx-coroutines-android | 1.9.0 | Apache License 2.0 |

Outils de construction, non inclus dans l'APK : Android Gradle Plugin 9.5.0 et Gradle 9.6.1 (Apache License 2.0).

## Page web (`web/`)

Aucune bibliothèque, aucune police téléchargée, aucun fichier son : la page utilise les polices et la synthèse vocale du système.

## Images

- `web/pip/*.png` (la mascotte Vokki) et `anglais/res/mipmap-xxxhdpi/*.png` (icône de l'appli) : illustrations originales créées pour ce projet avec un outil de génération d'images, puis découpées et retouchées. Publiées sous la même licence MIT que le reste du dépôt.
- `web/icon.svg`, `web/icon-192.png`, `web/icon-512.png` : icônes simples dessinées pour ce projet (MIT).
- `docs/captures/*.png` : captures d'écran de l'appli (MIT).

## Textes

Phrases, leçons, explications, vocabulaire et histoire de la mascotte ont été écrits pour ce projet (MIT).
