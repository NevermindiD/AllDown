' Launcher silenzioso per Universal Video Downloader
' Avvia l'applicazione direttamente senza aprire alcuna finestra di terminale / prompt comandi
Set FSO = CreateObject("Scripting.FileSystemObject")
ScriptDir = FSO.GetParentFolderName(WScript.ScriptFullName)

PythonPath = ScriptDir & "\.venv\Scripts\python.exe"
AppPath = ScriptDir & "\app.py"

Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = ScriptDir

If Not FSO.FileExists(PythonPath) Then
    ' Se l'ambiente virtuale non esiste, avvia avvia.bat in finestra visibile per configurarlo
    WshShell.Run """" & ScriptDir & "\avvia.bat""", 1, False
Else
    ' 0 = Finestra completamente nascosta (nessun terminale visibile)
    On Error Resume Next
    WshShell.Run """" & PythonPath & """ """ & AppPath & """", 0, False
    If Err.Number <> 0 Then
        ' Avvio fallito: mostra avvia.bat in finestra visibile per vedere l'errore
        Err.Clear
        WshShell.Run """" & ScriptDir & "\avvia.bat""", 1, False
    End If
End If
