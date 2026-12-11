"""Friendly Italian messages for yt-dlp and network errors."""
from __future__ import annotations

from src.utils.redact import redact_text


def translate_error(error_msg: str) -> str:
    """Translates common yt-dlp and network error messages into friendly Italian."""
    msg = str(error_msg)
    lower = msg.lower()

    if "dpapi" in lower or "could not decrypt" in lower:
        return "Impossibile leggere i cookie da questo browser (blocco di sicurezza di Windows/DPAPI). Seleziona Mozilla Firefox oppure carica un file cookies.txt."
    if "empty media response" in lower or "csrf token" in lower:
        return "Instagram richiede l'accesso per visualizzare questo contenuto. Seleziona 'Mozilla Firefox' con l'accesso a Instagram attivo, oppure carica un file cookies.txt."
    if "no video could be found in this tweet" in lower or "no video could be found" in lower:
        return "Nessun video trovato in questo post di X/Twitter (il post potrebbe contenere solo testo/immagini, oppure richiedere l'accesso/cookie)."
    if "could not find" in lower and "cookies database" in lower:
        return "Nessun database di cookie trovato per il browser selezionato. Verifica che il browser sia installato oppure usa Mozilla Firefox o un file cookies.txt."
    if "database is locked" in lower:
        return "Il database dei cookie è momentaneamente bloccato dal browser aperto. Chiudi il browser oppure usa Mozilla Firefox / un file cookies.txt."
    if "private video" in lower:
        return "Il video è privato e non può essere visualizzato senza autorizzazione."
    if "sign in to confirm your age" in lower or "confirm your age" in lower:
        return "Il video richiede la verifica dell'età. Seleziona il tuo browser aperto nel menu 'Sessione browser' per autenticarti."
    if "confirm you're not a bot" in lower or ("bot" in lower and "captcha" in lower):
        return "La piattaforma richiede una verifica captcha/anti-bot. Apri il video nel browser e seleziona il browser aperto nel programma."
    if "video unavailable" in lower:
        return "Il video non è più disponibile o è stato rimosso dalla piattaforma."
    if "not available in your country" in lower or "geo restricted" in lower or "geographic" in lower:
        return "Il video presenta restrizioni geografiche e non è visibile dal tuo paese."
    if "drm" in lower or ("protected" in lower and "content" in lower):
        return "Il contenuto è protetto da crittografia DRM (Widevine) e non può essere scaricato."
    if "unsupported url" in lower:
        return "Questo indirizzo web non è supportato dal motore di download."
    if "403" in lower and "forbidden" in lower:
        return "Accesso negato dal server (Errore 403 - Forbidden). Prova a selezionare la sessione del browser aperto."
    if "404" in lower and "not found" in lower:
        return "Contenuto non trovato sul server (Errore 404 - Not Found). Verifica che il link sia corretto."
    if "429" in lower or "too many requests" in lower:
        return "Troppe richieste inviate al server in breve tempo (Errore 429). Attendi qualche minuto prima di riprovare."
    if "timed out" in lower or "timeout" in lower:
        return "Tempo di attesa connessione scaduto (Timeout di rete). Verifica la connessione internet."
    if "connection refused" in lower:
        return "Connessione rifiutata dal server. Il sito potrebbe essere temporaneamente non raggiungibile."
    if "connection reset" in lower:
        return "La connessione è stata interrotta dal server durante il trasferimento."
    if "name or service not known" in lower or "nodename nor servname provided" in lower or "getaddrinfo failed" in lower:
        return "Impossibile risolvere il nome del dominio. Verifica che l'URL sia corretto e che la connessione sia attiva."
    if "unable to download webpage" in lower:
        return "Impossibile scaricare la pagina web del video. Controlla il collegamento internet o le impostazioni DNS."
    if "no space left on device" in lower:
        return "Spazio su disco insufficiente per completare il salvataggio del file."

    # Strip tech noise if not matched
    clean = msg.replace("ERROR: ", "").split("; please report")[0].strip()
    return f"Errore: {redact_text(clean)}"


_NETWORK_MARKERS = (
    "timed out", "timeout", "connection reset", "connection refused", "connection aborted",
    "connection broken", "temporary failure in name resolution", "name or service not known",
    "network is unreachable", "incomplete read", "incompleteread", "remote end closed", "unable to download",
    "http error 5", "read error", "ssl", "eof occurred",
)


_PERMANENT_MARKERS = (
    "http error 400", "http error 401", "http error 403", "http error 404", "http error 410", "forbidden",
    "not found", "private", "video unavailable", "unsupported url", "drm", "sign in", "no space left",
)


def is_network_error(error_msg: str) -> bool:
    """True for errors that a new attempt may fix (the connection dropped, a server hiccup).

    A message that also names a permanent cause (404, private video, ...) is not retryable.
    """
    lower = str(error_msg).lower()
    if any(marker in lower for marker in _PERMANENT_MARKERS):
        return False
    return any(marker in lower for marker in _NETWORK_MARKERS)
