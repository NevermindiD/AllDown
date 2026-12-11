# Modifiche da fare all'app

Elenco delle cose da sistemare o migliorare. Si aggiunge una riga ogni volta che ne salta fuori una;
quando è fatta si sposta in «Fatte» con la data.
L'agente lo legge all'inizio di ogni sessione (vedi `CLAUDE.md`).

## Da fare
- [ ] Correggere il README su GitHub (la pagina di presentazione del progetto): aggiornarlo all'app nuova (PC Windows/Linux e telefono Android).
- [ ] Telefono: i video scaricati devono finire nella Galleria con la data del giorno in cui li hai scaricati (probabile causa: la data presa è quella di pubblicazione del video su YouTube, quindi finiscono in fondo alla Galleria).
- [ ] Telefono: quando un file esiste già, il pulsante «Tieni entrambi» va su due righe (si legge, ma è brutto).
- [ ] Telefono: i download non riprovano più a lungo come sul PC (sul PC: fino a 30 tentativi con pause). Portare la stessa tenacia su Android.
- [ ] Linux: rifare il pacchetto `.deb` con le novità della versione 1.0.2 (FFmpeg da GitHub, «Mostra nella cartella», download più tenaci). Si fa da Linux.
- [ ] Linux: riprovare il tema chiaro/scuro che segue il sistema.
- [ ] Linux: trascinando un file sul Convertitore la finestra «si blocca un attimo»: chiedere all'utente se il file arriva comunque e quanto dura.
- [ ] Linux: controllo dell'app Python vecchia (manca `python3.14-venv`, lo installa l'utente).
- [ ] Pulizia: nella cartella del progetto ci sono «ISTRUZIONI WINDOWS.txt» e la cartella «claude» lasciate dalla sessione su Linux; chiedere all'utente se cancellarle.
- [ ] 13.4: ritirare l'app Python vecchia, solo quando l'utente dice sì.
- [ ] iPhone: provare la guida `docs/iphone.md` su un iPhone vero.

- [ ] Release su GitHub (versione con gli installatori allegati), meglio dopo il nuovo `.deb` per Linux.
- [ ] Tenere aggiornato il progetto pubblico AllDown quando l'utente lo chiede (sempre copia pulita, vedi sotto).

## Progetto pubblico AllDown
https://github.com/NevermindiD/AllDown è una copia pulita di questo progetto privato, senza la storia vecchia.
Per aggiornarlo: copia del codice attuale (`git archive HEAD`), togliere nome utente del PC e seriale del telefono
dai documenti, un salvataggio con l'email anonima di GitHub (`336485757+NevermindiD@users.noreply.github.com`),
mai con l'email personale. Il progetto privato resta la copia di lavoro.

## Fatte
- 2026-12-11 · Creato il progetto pubblico AllDown (copia pulita, senza email personale).
- 2026-12-11 · PC: il primo avvio scarica FFmpeg da GitHub (prima più di 10 minuti, ora meno di uno).
- 2026-12-11 · PC: «Mostra nella cartella» apriva Documenti invece della cartella dei video.
- 2026-12-11 · PC: i download riprovano fino a 30 volte con pause quando YouTube manda pezzi troncati.
- 2026-12-11 · PC: versione 1.0.2, il nuovo installatore aggiorna quello vecchio senza disinstallare.
- 2026-12-11 · Telefono: dopo un download la riga in alto della lista si schiacciava in verticale; «Condividi» andava a capo.
