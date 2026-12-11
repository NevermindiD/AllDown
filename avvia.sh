#!/usr/bin/env bash
# Avvio su Linux: crea .venv-linux al primo giro, poi lancia l'app.
set -euo pipefail
cd "$(dirname "$0")"
if [ ! -x .venv-linux/bin/python ]; then
  echo "[!] Ambiente virtuale non trovato. Creazione in corso..."
  python3 -m venv .venv-linux
  if ! .venv-linux/bin/pip install -r requirements.txt; then
    rm -rf .venv-linux
    echo "[X] Installazione fallita: ambiente virtuale rimosso." >&2
    exit 1
  fi
fi
exec .venv-linux/bin/python app.py
