package fr.luzconseils.vokki

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat

/**
 * Coquille de l’appli : un WebView qui sert la page web embarquée (assets)
 * par WebViewAssetLoader, sous l'origine https://appassets.androidplatform.net.
 * - Par défaut, aucune requête ne sort de l'appli : tout ce que le chargeur ne sert pas reçoit un 403 vide,
 *   et le réseau du WebView est bloqué.
 * - Micro (option) : si l'utilisateur règle l'adresse de sa propre machine, seule la requête
 *   https://<cette adresse>/transcrire peut sortir. Les autres requêtes vues ici gardent le 403.
 *   WebSocket et WebRTC ne passent pas par shouldInterceptRequest : la page n'embarque aucun code tiers.
 * - Un lien http(s) vers un autre site s'ouvre dans le navigateur du téléphone (c'est lui qui va sur le réseau).
 * - Console JavaScript renvoyée vers logcat (étiquette « coquille ») pour les contrôles.
 */
class MainActivity : ComponentActivity() {
    private lateinit var vue: WebView

    // Adresse de la machine de transcription, déjà validée (« https://hote[:port] »), ou null : micro éteint.
    @Volatile private var machine: String? = null
    private var demandeMicro: PermissionRequest? = null

    private val permissionMicro = registerForActivityResult(ActivityResultContracts.RequestPermission()) { accorde ->
        val d = demandeMicro ?: return@registerForActivityResult
        demandeMicro = null
        if (accorde && machine != null) d.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) else d.deny()
    }

    /** Seul pont exposé à la page : lire et régler l'adresse. Kotlin refait la validation. */
    inner class PontMicro {
        @JavascriptInterface
        fun adresse(): String = machine ?: ""

        @JavascriptInterface
        fun regler(texte: String): Boolean {
            val adresse = if (texte.isBlank()) null else (normaliserAdresse(texte) ?: return false)
            machine = adresse
            getSharedPreferences("micro", MODE_PRIVATE).edit().apply {
                if (adresse == null) remove("adresse") else putString("adresse", adresse)
            }.apply()
            runOnUiThread {
                vue.settings.blockNetworkLoads = adresse == null
                ServiceWorkerController.getInstance().serviceWorkerWebSettings.blockNetworkLoads = adresse == null
            }
            return true
        }
    }

    private fun versLaMachine(demande: Uri, methode: String): Boolean {
        val m = machine ?: return false
        if (methode != "POST" && methode != "OPTIONS") return false
        if (demande.scheme != "https" || demande.path != "/transcrire" || demande.query != null || demande.userInfo != null) return false
        val hote = demande.host?.lowercase() ?: return false
        val autorite = if (demande.port == -1 || demande.port == 443) hote else "$hote:${demande.port}"
        return "https://$autorite" == m
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(etat: Bundle?) {
        super.onCreate(etat)
        machine = getSharedPreferences("micro", MODE_PRIVATE).getString("adresse", null)?.let { normaliserAdresse(it) }
        val chargeur = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        fun servir(demande: Uri, methode: String): WebResourceResponse? {
            if (versLaMachine(demande, methode)) return null      // null = le WebView fait lui-même la requête
            // « ./ » (liste du service worker, start_url) = la page d'accueil, pas un dossier vide.
            val url = if (demande.path == "/assets/" || demande.path == "/assets") demande.buildUpon().path("/assets/index.html").build() else demande
            return chargeur.shouldInterceptRequest(url)
                ?: WebResourceResponse("text/plain", "utf-8", 403, "Interdit", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
        }

        // Le service worker d'une page passe par le même chargeur (mêmes fichiers, même refus)
        // et reçoit les mêmes réglages que la page.
        ServiceWorkerController.getInstance().apply {
            serviceWorkerWebSettings.apply {
                allowFileAccess = false
                allowContentAccess = false
                blockNetworkLoads = machine == null
            }
            setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? = servir(request.url, request.method)
            })
        }

        vue = WebView(this)
        vue.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true          // l'état (progression, listes) vit dans localStorage
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            textZoom = 100
            blockNetworkLoads = machine == null
        }
        vue.addJavascriptInterface(PontMicro(), "vokkiMicro")
        vue.overScrollMode = View.OVER_SCROLL_NEVER
        vue.webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                servir(request.url, request.method)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "https" && url.host == ORIGINE) return false      // page embarquée : on la charge
                if (url.scheme == "https" || url.scheme == "http") {                  // autre site : navigateur du téléphone
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (e: ActivityNotFoundException) {
                        Log.w("coquille", "aucun navigateur pour $url")
                    }
                }
                return true                                                          // tout le reste : refusé
            }
        }
        vue.webChromeClient = object : WebChromeClient() {
            // Micro : accordé seulement à la page embarquée, seulement pour l'audio, seulement si une adresse est réglée.
            override fun onPermissionRequest(request: PermissionRequest) {
                val audioSeul = request.resources.isNotEmpty() && request.resources.all { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                if (!audioSeul || machine == null || request.origin.scheme != "https" || request.origin.host != ORIGINE) {
                    request.deny(); return
                }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    demandeMicro?.deny()
                    demandeMicro = request
                    permissionMicro.launch(Manifest.permission.RECORD_AUDIO)
                }
            }


            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                Log.i("coquille", "${m.messageLevel()} ${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                return true
            }
        }

        // Le WebView ignore son propre padding : on décale un CONTENEUR sous les barres système (affichage bord à bord).
        val cadre = FrameLayout(this)
        // Fond derrière les barres système = fond de la page ; icônes sombres sur fond clair, claires sur fond sombre.
        cadre.setBackgroundColor(resources.getColor(R.color.fond_barres, theme))
        if (Build.VERSION.SDK_INT >= 29) {   // pas de voile gris imposé par le système derrière les barres
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val claires = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (resources.getBoolean(R.bool.page_claire)) claires else 0, claires)
        }
        cadre.addView(vue, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (Build.VERSION.SDK_INT >= 30) {
            cadre.setOnApplyWindowInsetsListener { v, insets ->
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                WindowInsets.CONSUMED
            }
        }
        // Retour : la page ferme d'abord sa fenêtre ouverte (dés, calcul, menu) si elle sait le faire (window.coquilleRetour),
        // sinon page précédente, sinon on quitte.
        onBackPressedDispatcher.addCallback(this) {
            vue.evaluateJavascript("(function(){try{return !!(window.coquilleRetour&&window.coquilleRetour())}catch(e){return false}})()") { gere ->
                if (gere != "true") { if (vue.canGoBack()) vue.goBack() else finish() }
            }
        }

        setContentView(cadre)
        if (etat == null) vue.loadUrl("https://$ORIGINE/assets/index.html") else vue.restoreState(etat)
    }

    override fun onSaveInstanceState(sortie: Bundle) {
        super.onSaveInstanceState(sortie)
        vue.saveState(sortie)
    }

    companion object {
        private const val ORIGINE = "appassets.androidplatform.net"
        private val NOM_TS_NET = Regex("^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+ts\\.net$")
        // Chiffres ASCII seulement, sans zéro de tête (« 010 » serait lu en octal par l'analyseur d'URL).
        private val OCTET = Regex("^(0|[1-9][0-9]{0,2})$")
        private val PORT = Regex("^[0-9]{1,5}$")

        private fun ipv4Privee(hote: String): Boolean {
            val p = hote.split(".")
            if (p.size != 4 || p.any { !OCTET.matches(it) }) return false
            val o = p.map { it.toInt() }
            if (o.any { it > 255 }) return false
            return o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168) ||
                (o[0] == 100 && o[1] in 64..127)
        }

        /**
         * Adresse de la machine de l'utilisateur : https seulement, nom en .ts.net ou IPv4 privée, port facultatif,
         * ni identifiant, ni chemin, ni requête. Rend « https://hote[:port] » ou null. Même règle que dans index.html.
         */
        fun normaliserAdresse(texte: String): String? {
            val t = texte.trim().removeSuffix("/")
            if (!t.startsWith("https://", ignoreCase = true)) return null
            val autorite = t.substring(8).lowercase()
            if (autorite.isEmpty() || autorite.any { it in "/?#@\\[] " }) return null
            val morceaux = autorite.split(":")
            if (morceaux.size > 2) return null
            val hote = morceaux[0]
            var port = ""
            if (morceaux.size == 2) {
                val n = morceaux[1].takeIf { PORT.matches(it) }?.toInt() ?: return null
                if (n !in 1..65535) return null
                if (n != 443) port = ":$n"
            }
            if (!NOM_TS_NET.matches(hote) && !ipv4Privee(hote)) return null
            return "https://$hote$port"
        }
    }
}
