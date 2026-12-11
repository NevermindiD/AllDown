import shutil
import subprocess

import pytest

pytestmark = pytest.mark.skipif(shutil.which("git") is None, reason="git not installed")


def tracked():
    res = subprocess.run(["git", "ls-files"], stdout=subprocess.PIPE, text=True)
    if res.returncode != 0:
        pytest.skip("not a git repository")
    return res.stdout.splitlines()


def test_no_generated_or_personal_files_are_tracked():
    bad = [f for f in tracked() if "__pycache__" in f or f.endswith(".pyc") or f.startswith((".venv", "downloads/", "logs/"))
           or f == "comando chat.txt"]
    assert bad == []


def test_only_scripts_are_executable():
    res = subprocess.run(["git", "ls-files", "-s"], stdout=subprocess.PIPE, text=True)
    executable = {line.split("\t")[1] for line in res.stdout.splitlines() if line.startswith("100755")}
    assert all(f.endswith(".sh") or f == "kmp/gradlew" for f in executable), executable


def test_avvia_bat_does_not_fall_into_subroutine():
    text = open("avvia.bat", encoding="utf-8", errors="replace").read()
    end = text.index("\n:crea_venv")
    assert "exit /b 0" in text[text.rindex("pause", 0, end):end]
