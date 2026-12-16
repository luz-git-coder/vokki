#!/usr/bin/env python3
"""Petit serveur de transcription pour le micro de Vokki, à lancer sur VOTRE machine.

Il reçoit un court enregistrement (WAV PCM mono 16 kHz 16 bits, envoyé par l'appli), le transcrit en local
avec whisper.cpp et renvoie le texte. Rien n'est conservé : le son est écrit dans un dossier privé, transcrit,
puis supprimé. Le journal ne contient que l'heure, le code de réponse, la durée et le nombre de caractères.

Sécurité :
- écoute par défaut sur 127.0.0.1 ; le HTTPS et l'accès depuis le téléphone passent par votre réseau privé
  (par exemple `tailscale serve --bg 8765`). Une adresse d'écoute publique ou 0.0.0.0 est refusée ;
- jeton partagé obligatoire (en-tête `Authorization: Bearer <jeton>`), lu dans un fichier ou dans la variable
  VOKKI_JETON, jamais en argument (il serait visible dans la liste des processus) ;
- une seule transcription à la fois, 1,2 Mo au plus (environ 37 s), 60 s de calcul au plus ;
- une requête doit arriver en entier (en-têtes et corps) en 30 s au plus, sinon la connexion est coupée ;
  16 connexions ouvertes au plus.

Bibliothèque standard Python 3.9+ seulement. Voir INSTALL.md, section « Micro (optionnel) ».
"""
import argparse
import hmac
import http.server
import ipaddress
import json
import os
import secrets
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time

ORIGINE_APPLI = "https://appassets.androidplatform.net"
MAX_OCTETS = 1_200_000
JETON_MIN = 16
DELAI_RECEPTION = 30  # secondes pour recevoir toute la requête
CONNEXIONS_MAX = 16
RESEAUX_PRIVES = [ipaddress.ip_network(n) for n in
                  ("127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "100.64.0.0/10")]


def journal(texte):
    sys.stderr.write("%s %s\n" % (time.strftime("%H:%M:%S"), texte))


def adresse_privee(texte):
    try:
        ip = ipaddress.ip_address(texte)
    except ValueError:
        return False
    return any(ip in r for r in RESEAUX_PRIVES)


def wav_valide(b):
    if len(b) < 44 or b[0:4] != b"RIFF" or b[8:12] != b"WAVE" or b[12:16] != b"fmt ":
        return "pas un fichier WAV"
    fmt, canaux, freq = struct.unpack("<HHI", b[20:28])
    bits = struct.unpack("<H", b[34:36])[0]
    if (fmt, canaux, freq, bits) != (1, 1, 16000, 16):
        return "format refusé : WAV PCM mono 16 kHz 16 bits attendu"
    return None


def lire_jeton(chemin):
    if chemin:
        if os.name == "posix" and os.stat(chemin).st_mode & 0o077:
            sys.exit(f"{chemin} est lisible par d'autres comptes : chmod 600 {chemin}")
        with open(chemin, encoding="utf-8") as f:
            jeton = f.read().strip()
    else:
        jeton = os.environ.get("VOKKI_JETON", "").strip()
    if len(jeton) < JETON_MIN:
        sys.exit(f"jeton absent ou trop court ({JETON_MIN} caractères au moins). "
                 "Créez-en un avec : python3 vokki_transcription.py --creer-jeton jeton.txt")
    return jeton


def creer_jeton(chemin):
    # Création atomique en 600 : le fichier n'existe jamais lisible par d'autres comptes, et rien n'est écrasé.
    try:
        fd = os.open(chemin, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        sys.exit(f"{chemin} existe déjà : supprimez-le d'abord si vous voulez un nouveau jeton")
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        f.write(secrets.token_urlsafe(32) + "\n")
    journal(f"jeton créé dans {chemin} (600)")


class Serveur(http.server.ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, *args, **kwargs):
        self.places = threading.BoundedSemaphore(CONNEXIONS_MAX)
        super().__init__(*args, **kwargs)

    def process_request(self, request, client_address):
        if not self.places.acquire(blocking=False):
            self.shutdown_request(request)  # trop de connexions ouvertes : refus immédiat
            return
        super().process_request(request, client_address)

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.places.release()

    def handle_error(self, request, client_address):
        pass  # pas de trace de pile dans le journal (connexion coupée par le client ou par le délai)


def fabriquer_gestion(cfg):
    verrou = threading.Lock()
    jeton_attendu = cfg["jeton"].encode()

    class Gestion(http.server.BaseHTTPRequestHandler):
        timeout = 20
        server_version = "vokki-transcription"
        sys_version = ""

        def setup(self):
            super().setup()
            # Délai TOTAL de réception : au-delà, la connexion est coupée, même si le client envoie un octet de temps en temps.
            self.minuteur = threading.Timer(cfg["delai"], self.couper)
            self.minuteur.daemon = True
            self.minuteur.start()

        def couper(self):
            try:
                self.connection.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass

        def finish(self):
            self.minuteur.cancel()
            try:
                super().finish()
            except OSError:
                pass

        def log_message(self, fmt, *args):
            pass  # pas de journal des requêtes (ni adresse, ni chemin) ; voir fin() pour le résumé

        def fin(self, code, t0, n=0):
            journal("%s %.1f s %d car." % (code, time.time() - t0, n))

        def entetes_cors(self):
            if self.headers.get("Origin") == cfg["origine"]:
                self.send_header("Access-Control-Allow-Origin", cfg["origine"])
                self.send_header("Vary", "Origin")

        def repondre(self, code, obj):
            corps = json.dumps(obj, ensure_ascii=False).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(corps)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Connection", "close")
            self.entetes_cors()
            self.end_headers()
            self.wfile.write(corps)

        def do_OPTIONS(self):
            if self.path != "/transcrire" or self.headers.get("Origin") != cfg["origine"]:
                return self.repondre(403, {"erreur": "refusé"})
            self.send_response(204)
            self.entetes_cors()
            self.send_header("Access-Control-Allow-Methods", "POST")
            self.send_header("Access-Control-Allow-Headers", "Authorization, Content-Type")
            self.send_header("Access-Control-Max-Age", "600")
            self.send_header("Content-Length", "0")
            self.send_header("Connection", "close")
            self.end_headers()

        def do_GET(self):
            return self.repondre(404, {"erreur": "inconnu"})

        def do_POST(self):
            t0 = time.time()
            if self.path != "/transcrire":
                self.fin(404, t0)
                return self.repondre(404, {"erreur": "inconnu"})
            fourni = self.headers.get("Authorization", "")
            if not (fourni.startswith("Bearer ") and hmac.compare_digest(fourni[7:].strip().encode(), jeton_attendu)):
                self.close_connection = True
                self.fin(401, t0)
                return self.repondre(401, {"erreur": "jeton refusé"})
            if self.headers.get("Content-Type", "").split(";")[0].strip() != "audio/wav":
                self.close_connection = True
                self.fin(415, t0)
                return self.repondre(415, {"erreur": "audio/wav attendu"})
            try:
                n = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                n = -1
            if n <= 0 or n > MAX_OCTETS:
                self.close_connection = True
                self.fin(413, t0)
                return self.repondre(413, {"erreur": f"taille refusée (maximum {MAX_OCTETS} octets)"})
            try:
                corps = self.rfile.read(n)
            except OSError:
                corps = b""
            if len(corps) != n:
                self.close_connection = True
                self.fin("coupé", t0)
                return
            self.minuteur.cancel()  # requête reçue en entier : la transcription a son propre délai (60 s)
            motif = wav_valide(corps)
            if motif:
                self.fin(400, t0)
                return self.repondre(400, {"erreur": motif})
            if not verrou.acquire(blocking=False):
                self.fin(429, t0)
                return self.repondre(429, {"erreur": "une transcription est déjà en cours"})
            chemin = os.path.join(cfg["prive"], "voix.wav")
            try:
                fd = os.open(chemin, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
                with os.fdopen(fd, "wb") as f:
                    f.write(corps)
                r = subprocess.run([cfg["whisper"], "-m", cfg["modele"], "-l", cfg["langue"], "-nt", "-np", "-f", chemin],
                                   capture_output=True, text=True, timeout=60)
                texte = " ".join(l.strip() for l in r.stdout.splitlines() if l.strip())
                if r.returncode != 0:
                    self.fin(500, t0)
                    return self.repondre(500, {"erreur": "transcription en échec"})
                self.fin(200, t0, len(texte))
                return self.repondre(200, {"texte": texte})
            except subprocess.TimeoutExpired:
                self.fin(504, t0)
                return self.repondre(504, {"erreur": "transcription trop longue"})
            finally:
                try:
                    os.remove(chemin)
                except OSError:
                    pass
                verrou.release()

    return Gestion


def main():
    p = argparse.ArgumentParser(description="Serveur de transcription local pour le micro de Vokki.")
    p.add_argument("--whisper", help="chemin de whisper-cli (whisper.cpp)")
    p.add_argument("--modele", help="chemin du modèle ggml (par exemple ggml-small.bin)")
    p.add_argument("--jeton-fichier", help="fichier (chmod 600) qui contient le jeton ; sinon variable VOKKI_JETON")
    p.add_argument("--ecoute", default="127.0.0.1", help="adresse d'écoute, privée seulement (défaut 127.0.0.1)")
    p.add_argument("--port", type=int, default=8765)
    p.add_argument("--langue", default="en")
    p.add_argument("--origine", default=ORIGINE_APPLI, help="origine autorisée (défaut : l'appli Android)")
    p.add_argument("--creer-jeton", metavar="FICHIER", help="crée FICHIER (600, jamais écrasé) avec un jeton aléatoire et quitte")
    p.add_argument("--delai", type=int, default=DELAI_RECEPTION, help=argparse.SUPPRESS)  # pour les essais
    a = p.parse_args()

    if a.creer_jeton:
        creer_jeton(a.creer_jeton)
        return
    if not 1 <= a.delai <= 300:
        sys.exit("--delai : entre 1 et 300 secondes")
    if not adresse_privee(a.ecoute):
        sys.exit(f"adresse d'écoute refusée : {a.ecoute} (127.0.0.1 ou adresse privée seulement)")
    for nom, chemin in (("--whisper", a.whisper), ("--modele", a.modele)):
        if not chemin or not os.path.isfile(chemin):
            sys.exit(f"{nom} : fichier introuvable ({chemin})")
    prive = tempfile.mkdtemp(prefix="vokki-")
    os.chmod(prive, 0o700)
    cfg = {"jeton": lire_jeton(a.jeton_fichier), "whisper": a.whisper, "modele": a.modele,
           "langue": a.langue, "origine": a.origine, "prive": prive, "delai": a.delai}
    srv = Serveur((a.ecoute, a.port), fabriquer_gestion(cfg))
    journal(f"transcription prête sur http://{a.ecoute}:{a.port}/transcrire (origine acceptée : {a.origine})")
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        try:
            os.rmdir(prive)
        except OSError:
            pass


if __name__ == "__main__":
    main()
