# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Correggere il README su GitHub (la pagina di presentazione del progetto): aggiornarlo all'app nuova (PC Windows/Linux e telefono Android).
- [ ] Telefono: i video scaricati devono finire nella Galleria con la data del giorno in cui li hai scaricati (probabile causa: la data presa è quella di pubblicazione del video su YouTube, quindi finiscono in fondo alla Galleria).
- [ ] Telefono: quando un file esiste già, il pulsante «Tieni entrambi» va su due righe (si legge, ma è brutto).
- [ ] Telefono: i download non riprovano più a lungo come sul PC (sul PC: fino a 30 tentativi con pause). Portare la stessa tenacia su Android.
- [ ] Windows e Android: ricostruire gli installatori `.msi` e `.apk` con il nome nuovo «AllDown» (file `AllDown-…`).
- [ ] Linux: provare a mano il nuovo pacchetto `alldown_1.0.2_amd64.deb` (avvio, motore pronto in meno di un minuto, download, «Mostra nella cartella»).
- [ ] Linux: riprovare il tema chiaro/scuro che segue il sistema.
- [ ] Linux: trascinando un file sul Convertitore la finestra «si blocca un attimo»: chiedere all'utente se il file arriva comunque e quanto dura.
- [ ] Linux: controllo dell'app Python vecchia (manca `python3.14-venv`, lo installa l'utente).
- [ ] 13.4: ritirare l'app Python vecchia, solo quando l'utente dice sì.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

- [ ] Release su GitHub (versione con gli installatori allegati), meglio dopo il nuovo `.deb` per Linux.

## Progetto pubblico AllDown
Dal 2026-12-11 si lavora direttamente su https://github.com/NevermindiD/AllDown (pubblico). Il vecchio progetto
privato «video-download» resta solo come archivio. Niente dati personali nei file e nei commit.

## Fatte
- 2026-12-11 · L'app ora si chiama «AllDown» ovunque (menu, finestra, installatori, telefono, cartella dei download); cronologia e impostazioni restano dove sono. Nuovo pacchetto Linux `alldown_1.0.2_amd64.deb` (va provato a mano). Windows e Android prendono il nome nuovo alla prossima ricostruzione degli installatori.
- 2026-12-11 · Pulizia: cancellati «ISTRUZIONI WINDOWS.txt» e la cartella «claude» (copia doppia del progetto, niente di non salvato).
- 2026-12-11 · Il lavoro continua su AllDown (pubblico); il progetto vecchio resta archivio privato.
- 2026-12-11 · Creato il progetto pubblico AllDown (copia pulita, senza email personale).
- 2026-12-11 · PC: il primo avvio scarica FFmpeg da GitHub (prima più di 10 minuti, ora meno di uno).
- 2026-12-11 · PC: «Mostra nella cartella» apriva Documenti invece della cartella dei video.
- 2026-12-11 · PC: i download riprovano fino a 30 volte con pause quando YouTube manda pezzi troncati.
- 2026-12-11 · PC: versione 1.0.2, il nuovo installatore aggiorna quello vecchio senza disinstallare.
- 2026-12-11 · Telefono: dopo un download la riga in alto della lista si schiacciava in verticale; «Condividi» andava a capo.
