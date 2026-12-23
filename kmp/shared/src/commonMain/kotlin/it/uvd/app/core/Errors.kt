package it.uvd.app.core

/** [message] is short, plain Italian and says what to do; [detail] is the technical text for "Mostra dettagli". */
data class UserError(
    val message: String,
    val detail: String,
    /** Only the subtitles failed (see [isSubtitleOnlyError]): the video can be fetched without them. */
    val subtitleOnly: Boolean = false,
    /** The site says "too many requests" about the video itself: waiting before a new try helps. */
    val rateLimited: Boolean = false,
    /** yt-dlp refused an unusual file extension (see [isUnsafeExtensionError]): the cover is the usual culprit, so try without it. */
    val unsafeExtension: Boolean = false,
    /** The browser's login could not be read at all. */
    val browserLogin: Boolean = false,
)

private class Rule(
    val message: String, val any: List<String> = emptyList(), val all: List<String> = emptyList(), val word: Regex? = null,
    val browserLogin: Boolean = false,
) {
    fun matches(lower: String) = (any.isEmpty() || any.any { it in lower }) && all.all { it in lower } && word?.containsMatchIn(lower) != false
}

// The video id in "[extractor] <id>: " and links are free text: they must never pick the message.
private val EXTRACTOR_ID = Regex("""(\[[^\]\n]+]) [^\s:]+:(?=\s)""")
private val LINK = Regex("""https?://[^\s'"<>]+""")

// Order matters: the first match wins.
private val RULES = listOf(
    Rule(
        "Non riesco a leggere l'accesso da questo browser (blocco di sicurezza di Windows). " +
            "Scegli Firefox in «Accesso con account», oppure carica un file cookies.txt.",
        any = listOf("dpapi", "could not decrypt", "failed to decrypt"), browserLogin = true,
    ),
    Rule(
        "Non trovo i dati di accesso del browser scelto. Controlla che sia installato, oppure scegli Firefox o un file cookies.txt.",
        all = listOf("could not find", "cookies database"), browserLogin = true,
    ),
    Rule(
        "Il browser aperto sta usando i suoi dati di accesso. Chiudilo e riprova, oppure scegli Firefox o un file cookies.txt.",
        any = listOf("database is locked", "could not copy chrome cookie database"), browserLogin = true,
    ),
    Rule(
        "Manca FFmpeg, il programma che unisce e converte i file. Installalo e riprova, oppure scegli una qualità che non ne ha bisogno.",
        any = listOf("ffmpeg not found", "ffmpeg is not installed", "ffprobe and ffmpeg not found", "ffmpeg: not found"),
    ),
    Rule(
        "Instagram chiede l'accesso per mostrare questo contenuto. Scegli un browser dove hai già fatto l'accesso a Instagram " +
            "in «Accesso con account», oppure carica un file cookies.txt.",
        any = listOf("empty media response", "csrf token"),
    ),
    Rule(
        "Non trovo nessun video in questo post di X (potrebbe avere solo testo o immagini, oppure richiedere l'accesso). " +
            "Se serve l'accesso, scegli il tuo browser in «Accesso con account».",
        any = listOf("no video could be found"),
    ),
    Rule(
        "Questo video è privato. Accedi con il tuo account nel browser, poi scegli quel browser in «Accesso con account» e riprova.",
        any = listOf("private video", "login required", "this video is only available for registered users"),
    ),
    Rule(
        "Il video richiede la verifica dell'età. Accedi nel tuo browser, poi scegli quel browser in «Accesso con account» e riprova.",
        any = listOf("confirm your age"),
    ),
    Rule(
        "Il sito chiede di verificare che non sei un robot. Apri il video nel browser, poi scegli quel browser in «Accesso con account» e riprova.",
        any = listOf("not a bot", "captcha"),
    ),
    // after the age and bot rules: their yt-dlp messages also suggest --cookies-from-browser
    Rule(
        "Non posso analizzare questo video: il sito lo mostra solo a chi ha fatto l'accesso. Accedi al sito nel tuo browser " +
            "(per esempio Firefox), poi scegli quel browser in «Accesso con account» e riprova. Se l'hai già scelto, " +
            "nel browser l'accesso a questo sito manca o è scaduto.",
        any = listOf("requiring login", "requires login", "login is required", "use --cookies-from-browser or --cookies for the authentication"),
    ),
    Rule(
        "Il video non è più disponibile o è stato rimosso. Controlla il link.",
        any = listOf("video unavailable"),
    ),
    Rule(
        "Questo video non è disponibile nel tuo paese (restrizioni geografiche). Prova con un altro link.",
        any = listOf("not available in your country", "geo restricted", "geographic", "geo-restricted"),
    ),
    Rule(
        "Il contenuto è protetto da DRM e non si può scaricare.",
        word = Regex("\\bdrm\\b"),
    ),
    // before "unsupported url": yt-dlp may follow the warning with the generic extractor's error
    Rule(
        "Telegram non mostra questo post fuori dalla sua app: aprilo in Telegram.",
        all = listOf("telegram", "returned nothing"),
    ),
    Rule(
        "Questo link non è supportato. Copia il link della pagina del video e riprova.",
        any = listOf("unsupported url"),
    ),
    Rule(
        "Il sito ha negato l'accesso (errore 403). Scegli il tuo browser in «Accesso con account» e riprova.",
        all = listOf("403", "forbidden"),
    ),
    Rule(
        "Contenuto non trovato (errore 404). Controlla che il link sia giusto.",
        all = listOf("404", "not found"),
    ),
    Rule(
        "Troppe richieste in poco tempo (errore 429). Aspetta qualche minuto e riprova.",
        any = listOf("http error 429", "too many requests"),
    ),
    Rule(
        "Il sito non risponde in tempo (Timeout di rete). Controlla la connessione a internet e riprova.",
        any = listOf("timed out", "timeout"),
    ),
    Rule(
        "Il sito ha rifiutato la connessione. Riprova tra qualche minuto.",
        any = listOf("connection refused"),
    ),
    Rule(
        "La connessione si è interrotta durante il trasferimento. Riprova.",
        any = listOf("connection reset"),
    ),
    Rule(
        "Non riesco a trovare il sito. Controlla il link e la connessione a internet.",
        any = listOf("name or service not known", "nodename nor servname provided", "getaddrinfo failed", "temporary failure in name resolution"),
    ),
    Rule(
        "Non riesco ad aprire la pagina del video. Controlla la connessione a internet e riprova.",
        any = listOf("unable to download webpage"),
    ),
    Rule(
        "Spazio sul disco insufficiente. Libera spazio o scegli un'altra cartella e riprova.",
        any = listOf("no space left on device", "not enough space"),
    ),
    Rule(
        "Il sito manda un file con un'estensione strana: per sicurezza non lo salvo. Prova un'altra qualità.",
        all = listOf("extracted extension", "unusual"),
    ),
    // last: a bad file name is only the cause when nothing more specific matched
    Rule(
        "Non riesco a creare il file: il nome non va bene per questo sistema. Riprova; se succede ancora apri «Mostra dettagli».",
        any = listOf("[errno 22]", "winerror 123", "syntax is incorrect", "invalid filename", "invalid file name"),
    ),
)

private const val FALLBACK = "Qualcosa è andato storto. Riprova; se succede ancora apri «Mostra dettagli»."

fun translateError(raw: String): UserError {
    val matchable = EXTRACTOR_ID.replace(LINK.replace(raw.lowercase(), ""), "$1")
    val detail = redactText(raw.replace("ERROR: ", "").split("; please report")[0].trim())
    val rule = RULES.firstOrNull { it.matches(matchable) }
    val subOnly = isSubtitleOnlyError(raw)
    return UserError(rule?.message ?: FALLBACK, detail, subOnly, !subOnly && isRateLimitError(raw), isUnsafeExtensionError(raw), rule?.browserLogin == true)
}

/** True when every "ERROR" line of yt-dlp's stderr is about subtitles (and there is at least one). */
fun isSubtitleOnlyError(raw: String): Boolean {
    val errors = raw.lowercase().lines().map { it.trim() }.filter { it.startsWith("error") }
    return errors.isNotEmpty() && errors.all { "subtitle" in it }
}

/** yt-dlp skipped a file because its extension (e.g. from a thumbnail URL ending in ".v1626879180") looks unsafe. */
fun isUnsafeExtensionError(raw: String): Boolean = raw.lowercase().let { "extracted extension" in it && "unusual" in it }

/** HTTP 429 / "Too Many Requests" anywhere in [raw]; callers exclude the subtitle-only case with [isSubtitleOnlyError]. */
fun isRateLimitError(raw: String): Boolean = raw.lowercase().let { "http error 429" in it || "too many requests" in it }

/** Pauses before the 1st, 2nd and 3rd new try after a 429. */
val RATE_LIMIT_WAITS_SECONDS = listOf(30, 60, 120)

/** Row text shown while waiting after a 429; the wording follows the site. */
fun rateLimitWaitText(youtube: Boolean, seconds: Int): String {
    val t = if (seconds < 60) "$seconds secondi" else if (seconds == 60) "1 minuto" else "${seconds / 60} minuti"
    return (if (youtube) "YouTube chiede di rallentare" else "Il sito chiede di rallentare") + ": riprovo tra $t"
}

const val MSG_NO_THUMBNAIL = "Scaricato senza copertina: il sito la manda in un formato non sicuro."

const val MSG_NO_SUBTITLES = "Scaricato senza sottotitoli: YouTube li ha bloccati, riprova più tardi se ti servono"

/** Like [translateError] for a process that exited with [exitCode]; a blank stderr still leaves a readable detail. */
fun translateError(raw: String, exitCode: Int): UserError {
    val e = translateError(raw)
    return if (e.detail.isBlank()) e.copy(detail = "Il programma si è fermato con il codice $exitCode senza spiegare il motivo.") else e
}

private val NETWORK_MARKERS = listOf(
    "timed out", "timeout", "connection reset", "connection refused", "connection aborted",
    "connection broken", "temporary failure in name resolution", "name or service not known",
    "network is unreachable", "incomplete read", "incompleteread", "remote end closed", "unable to download",
    "http error 5", "read error", "ssl", "eof occurred",
)

private val PERMANENT_MARKERS = listOf(
    "http error 400", "http error 401", "http error 403", "http error 404", "http error 410", "forbidden",
    "not found", "private", "video unavailable", "unsupported url", "drm", "sign in", "no space left",
)

/** True for errors a new attempt may fix; a message that also names a permanent cause is not retryable. */
fun isNetworkError(raw: String): Boolean {
    val lower = raw.lowercase()
    if (PERMANENT_MARKERS.any { it in lower }) return false
    return NETWORK_MARKERS.any { it in lower }
}
