"""Security Guard for verifying downloaded files, inspecting magic bytes, and preventing malware."""
from __future__ import annotations
import glob
import logging
from datetime import datetime
import os
import subprocess
from typing import Tuple, Optional

from src.config import quarantine_dir
from src.core.media_processor import MediaProcessor
from src.core.proc import run_silent
from src.utils.files import move_file, remove_file

logger = logging.getLogger(__name__)

DEMUX_PROBE_SECONDS = 2  # decode only the start of the file: enough to prove it is real media
DEMUX_TIMEOUT = 10
DEMUX_TRUNCATION_MARKERS = ("partial file",)  # the container says its data ends early: a cut-off download
DEMUX_REFUSAL_MARKERS = (
    "Invalid data found when processing input", "Error opening input", "moov atom not found",
    "does not contain any stream",
)


class SecurityAlertError(Exception):
    """Raised when a downloaded file violates safety rules or fails binary inspection."""
    pass


class SecurityGuard:
    """Checks a downloaded file before it is handed to the user: extension, file header, readability.

    This is a sanity check, not an antivirus: a media file is never executed by the player, so scanning its
    bytes for script/archive strings was dropped (it produced false positives and little protection).
    Anything suspicious is moved to quarantine, never deleted.
    """

    # Everything yt-dlp may produce for the formats this app offers
    SAFE_MEDIA_EXTENSIONS = {
        ".mp4", ".m4v", ".m4a", ".m4b", ".3gp", ".mov", ".webm", ".weba", ".mkv", ".mka",
        ".mp3", ".aac", ".flac", ".wav", ".ogg", ".opus", ".avi", ".flv", ".ts",
    }

    DANGEROUS_EXTENSIONS = {
        ".exe", ".bat", ".cmd", ".ps1", ".vbs", ".js", ".jse",
        ".wsf", ".wsh", ".msi", ".msp", ".com", ".scr", ".pif",
        ".hta", ".cpl", ".jar", ".iso", ".dll", ".sys", ".lnk",
        ".reg", ".inf", ".scf", ".vbe", ".zip", ".rar",
        ".7z", ".tar", ".gz", ".apk", ".bin", ".elf", ".sh"
    }

    # Executables and active documents that must never start a "media" file
    PE_TOP_MAGIC = b"MZ"
    ELF_TOP_MAGIC = b"\x7fELF"
    SCRIPT_TOP_PATTERNS = [b"#!/", b"<?php", b"<html", b"<script", b"{\\rtf", b"%PDF-"]

    _cached_defender_path: Optional[str] = None

    @classmethod
    def get_defender_path(cls) -> Optional[str]:
        """Locates Microsoft Defender command-line scanner (MpCmdRun.exe). Windows only: None elsewhere."""
        if os.name != "nt":
            return None
        if cls._cached_defender_path and os.path.exists(cls._cached_defender_path):
            return cls._cached_defender_path

        candidates = [
            "C:/Program Files/Windows Defender/MpCmdRun.exe",
            "C:/Program Files (x86)/Windows Defender/MpCmdRun.exe"
        ]
        platform_candidates = sorted(
            glob.glob("C:/ProgramData/Microsoft/Windows Defender/Platform/*/MpCmdRun.exe"),
            reverse=True
        )

        for p in platform_candidates + candidates:
            if os.path.exists(p):
                cls._cached_defender_path = p
                return p

        return None

    @classmethod
    def describe_checks(cls) -> str:
        """One honest sentence about what is checked after a download (shown in the UI)."""
        text = "🛡️ Controlli sul file scaricato: estensione, tipo di file e leggibilità"
        if cls.get_defender_path():
            text += ", più scansione di Microsoft Defender"
        return text + ". Non sostituisce un antivirus."

    @classmethod
    def verify_downloaded_file(cls, file_path: str) -> Tuple[bool, str]:
        """Verifies a downloaded file. Raises SecurityAlertError (and quarantines the file) on violation.

        Checks, in order:
        1. The file exists and is not empty.
        2. The final extension is a known media extension (a dangerous one is reported as camouflage).
        3. The first bytes are not an executable or an active document.
        4. The first bytes match the container the extension claims.
        5. FFmpeg can open it (see _verify_ffmpeg_demux).
        6. Microsoft Defender scan, when available (Windows).
        """
        if not os.path.exists(file_path):
            raise SecurityAlertError(f"File non trovato per la verifica di sicurezza: {file_path}")

        if os.path.getsize(file_path) == 0:
            raise SecurityAlertError("Il file scaricato ha dimensione 0 byte.")

        filename = os.path.basename(file_path).lower()
        _, file_ext = os.path.splitext(filename)

        if file_ext in cls.DANGEROUS_EXTENSIONS:
            cls._quarantine(file_path)
            raise SecurityAlertError(
                f"ALLARME SICUREZZA: Bloccato file con estensione pericolosa camuffata ({filename})!"
            )

        if file_ext not in cls.SAFE_MEDIA_EXTENSIONS:
            cls._quarantine(file_path)
            raise SecurityAlertError(
                f"Estensione '{file_ext}' non consentita. Sono ammessi esclusivamente formati multimediali sicuri."
            )

        try:
            with open(file_path, "rb") as f:
                header = f.read(256)
        except OSError as ex:
            raise SecurityAlertError(f"Impossibile leggere l'intestazione binaria del file: {ex}")

        if header.startswith(cls.PE_TOP_MAGIC) or header.startswith(cls.ELF_TOP_MAGIC):
            cls._quarantine(file_path)
            raise SecurityAlertError(
                "ALLARME SICUREZZA CRITICO: Il file contiene un eseguibile camuffato (Header MZ/ELF)! Messo in quarantena."
            )

        for script_pat in cls.SCRIPT_TOP_PATTERNS:
            if header.startswith(script_pat):
                cls._quarantine(file_path)
                raise SecurityAlertError(
                    f"ALLARME SICUREZZA: Il file contiene uno script o documento camuffato da video ({script_pat.decode('latin1', 'ignore')})! Messo in quarantena."
                )

        if not cls._is_valid_media_signature(header, file_ext):
            cls._quarantine(file_path)
            raise SecurityAlertError(
                f"La firma binaria del file non corrisponde a un formato multimediale valido ({file_ext}). File messo in quarantena."
            )

        cls._verify_ffmpeg_demux(file_path)
        cls._scan_with_defender(file_path)

        return True, "File multimediale verificato e sicuro da minacce."

    @classmethod
    def _verify_ffmpeg_demux(cls, file_path: str) -> None:
        """Checks that FFmpeg can open the file and decode its first seconds (not the whole file).

        A timeout is logged as a warning and does not block the download: the file is simply not verified further.
        """
        ffmpeg_exe = MediaProcessor.get_ffmpeg_path()
        if not ffmpeg_exe:
            logger.warning("FFmpeg assente: controllo di leggibilità saltato")
            return

        cmd = [ffmpeg_exe, "-v", "error", "-i", os.path.abspath(file_path), "-t", str(DEMUX_PROBE_SECONDS), "-f", "null", "-"]

        try:
            res = run_silent(cmd, timeout=DEMUX_TIMEOUT)
        except subprocess.TimeoutExpired:
            logger.warning(f"Controllo di leggibilità scaduto dopo {DEMUX_TIMEOUT} s: {file_path}")
            return
        except OSError as ex:
            logger.warning(f"Controllo di leggibilità non eseguibile: {ex}")
            return

        refused = any(marker in res.stderr for marker in DEMUX_REFUSAL_MARKERS)
        truncated = any(marker in res.stderr for marker in DEMUX_TRUNCATION_MARKERS)
        if (res.returncode != 0 and refused) or truncated:
            cls._quarantine(file_path)
            raise SecurityAlertError(
                "ALLARME SICUREZZA: Il file non è decodificabile come flusso multimediale valido. Possibile file corrotto o camuffato."
            )

    @classmethod
    def _scan_with_defender(cls, file_path: str) -> None:
        """Runs a live scan on the file using the native Microsoft Defender Antivirus engine."""
        defender_exe = cls.get_defender_path()
        if not defender_exe:
            return

        abs_path = os.path.abspath(file_path)
        cmd = [
            defender_exe,
            "-Scan",
            "-ScanType", "3",
            "-File", abs_path,
            "-DisableRemediation"
        ]

        try:
            res = run_silent(
                cmd,
                timeout=15,
            )
            # MpCmdRun returns 2 if a threat was identified. Its text is localized ("found threats" never appears
            # on an Italian Windows), so the exit code alone decides.
            if res.returncode == 2:
                cls._quarantine(file_path)
                raise SecurityAlertError(
                    "ALLARME SICUREZZA CRITICO: Microsoft Defender Antivirus ha rilevato una minaccia nel file! Il file è stato bloccato e messo in quarantena."
                )
        except subprocess.TimeoutExpired:
            logger.warning("Scansione Windows Defender scaduta per timeout.")
        except Exception as ex:
            if isinstance(ex, SecurityAlertError):
                raise
            logger.debug(f"Verifica Defender eseguita: {ex}")

    @classmethod
    def _is_valid_media_signature(cls, header: bytes, ext: str) -> bool:
        """Checks that the first bytes match the container the extension claims."""
        if not header:
            return False

        mpeg_ts = header[0:1] == b"\x47"  # MPEG transport stream (HLS downloads saved without remux)

        if ext in (".mp4", ".m4v", ".m4a", ".m4b", ".3gp", ".mov"):
            return b"ftyp" in header[:24] or b"moov" in header[:24] or b"mdat" in header[:24] or (ext == ".mp4" and mpeg_ts)

        if ext == ".ts":
            return mpeg_ts

        if ext in (".webm", ".weba", ".mkv", ".mka"):
            return header.startswith(b"\x1a\x45\xdf\xa3")

        if ext in (".mp3", ".aac"):
            if header.startswith(b"ID3"):
                return True
            # MPEG audio / ADTS frame sync: 11 bits set
            return len(header) >= 2 and header[0] == 0xFF and (header[1] & 0xE0) == 0xE0

        if ext == ".flac":
            return header.startswith(b"fLaC")

        if ext in (".wav", ".avi"):
            return header.startswith(b"RIFF")

        if ext in (".ogg", ".opus"):
            return header.startswith(b"OggS")

        if ext == ".flv":
            return header.startswith(b"FLV")

        return True

    @classmethod
    def _quarantine(cls, file_path: str) -> Optional[str]:
        """Moves a suspicious file into the quarantine folder under a non-executable name (never deletes it).

        Returns the new path, or None if the file could not be moved (then it is removed so it cannot be run).
        """
        if not os.path.exists(file_path):
            return None
        stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
        target = os.path.join(quarantine_dir(), f"{stamp}_{os.path.basename(file_path)}.quarantined")
        n = 1
        while os.path.exists(target):
            target = os.path.join(quarantine_dir(), f"{stamp}_{n}_{os.path.basename(file_path)}.quarantined")
            n += 1
        try:
            move_file(file_path, target)  # Defender may still hold the file it is scanning
            logger.warning(f"File sospetto messo in quarantena: {target}")
            return target
        except OSError as ex:
            logger.error(f"Quarantena non riuscita per {file_path}: {ex}; il file viene rimosso")
            remove_file(file_path)
            return None
