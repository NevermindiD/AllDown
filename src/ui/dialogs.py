"""Dialogs shared by several panels."""
from __future__ import annotations
from PySide6.QtWidgets import QMessageBox, QWidget


def ask_existing_file(parent: QWidget | None, path: str) -> str:
    """Asks what to do when a file with this name already exists. Returns 'replace', 'rename' or 'cancel'."""
    box = QMessageBox(parent)
    box.setWindowTitle("File già esistente")
    box.setIcon(QMessageBox.Question)
    box.setText(f"Esiste già un file con questo nome:\n\n{path}\n\nCosa vuoi fare?")
    btn_replace = box.addButton("Sostituisci", QMessageBox.DestructiveRole)
    btn_rename = box.addButton("Mantieni entrambi (rinomina)", QMessageBox.AcceptRole)
    btn_cancel = box.addButton("Annulla", QMessageBox.RejectRole)
    box.setDefaultButton(btn_rename)
    box.exec()
    clicked = box.clickedButton()
    if clicked == btn_replace:
        return "replace"
    if clicked == btn_rename:
        return "rename"
    return "cancel"
