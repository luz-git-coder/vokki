// Service worker : réseau d’abord pour les fichiers de l’appli, cache en secours hors connexion.
const VERSION = "anglais-v1-19";
const FICHIERS = ["./", "index.html", "phrases.json", "modules.json", "parcours.json", "vocabulaire.json", "manifest.webmanifest", "icon.svg", "icon-192.png", "icon-512.png", "pip/concentration.png", "pip/encouragement.png", "pip/etape-1.png", "pip/etape-2.png", "pip/etape-3.png", "pip/etape-4.png", "pip/etape-5.png", "pip/fierte.png", "pip/joie.png", "pip/sommeil.png", "pip/surprise.png"];
self.addEventListener("install", e => { e.waitUntil(caches.open(VERSION).then(c => c.addAll(FICHIERS)).then(() => self.skipWaiting())); });
self.addEventListener("activate", e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== VERSION).map(k => caches.delete(k)))).then(() => self.clients.claim()));
});
self.addEventListener("fetch", e => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  e.respondWith(
    fetch(e.request, { cache: "no-store" })
      .then(r => { if (r.ok) { const copie = r.clone(); caches.open(VERSION).then(c => c.put(e.request, copie)); } return r; })
      .catch(() => caches.match(e.request, { ignoreSearch: true }).then(r => r || caches.match("index.html")))
  );
});
