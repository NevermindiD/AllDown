# Tokens visivi: C + sobrieta di A

Specifica per l'implementazione (Qt desktop e Material 3 Android). Mockup di riferimento: `finale.html` / `finale.png`.
Il tema segue il sistema (chiaro/scuro). Un solo livello di superficie (`sf`) sopra lo sfondo (`bg`); sezioni separate da linee `bd`, mai card dentro card.

## Colori

| Token | Uso | Chiaro | Scuro |
|---|---|---|---|
| `bg` | Sfondo finestra | #F3F3F3 | #1C1C1C |
| `sf` | Superficie (form, liste) | #FFFFFF | #262626 |
| `tx` | Testo | #1A1A1A | #F2F2F2 |
| `mu` | Testo secondario | #5C5C5C | #B3B3B3 |
| `bd` | Linee di separazione | #E0E0E0 | #3A3A3A |
| `bi` | Bordo di campi e pulsanti | #8A8A8A | #8E8E8E |
| `ac` | Accento (blu) | #0F6CBD | #60CDFF |
| `on` | Testo su accento | #FFFFFF | #00243A |
| `pc` | Selezione / pulsante tonale | #E5EFF9 | #1E3A4D |
| `ok` | Successo | #0E700E | #6CCB5F |
| `er` | Errore | #B3261E | #FF9A92 |
| `ec` | Sfondo riga in errore | #FCEBEA | #3E2321 |
| `tr` | Binario barra progresso | #DADADA | #474747 |

Focus: anello 2 px colore `ac`, distanza 2 px, sempre visibile da tastiera.

## Contrasti (WCAG 2.2)

| Coppia | Chiaro | Scuro | Soglia |
|---|---|---|---|
| Testo `tx` su `bg` | 15.68:1 | 15.22:1 | >= 4.5:1 |
| Testo `tx` su `sf` | 17.4:1 | 13.52:1 | >= 4.5:1 |
| Secondario `mu` su `sf` | 6.69:1 | 7.22:1 | >= 4.5:1 |
| Secondario `mu` su `bg` | 6.03:1 | 8.13:1 | >= 4.5:1 |
| Secondario `mu` su `pc` | 5.75:1 | 5.67:1 | >= 4.5:1 |
| Testo `on` su `ac` (pulsante Scarica) | 5.38:1 | 8.89:1 | >= 4.5:1 |
| Accento `ac` come testo su `sf` | 5.38:1 | 8.41:1 | >= 4.5:1 |
| Accento `ac` come testo su `bg` | 4.85:1 | 9.47:1 | >= 4.5:1 |
| Successo `ok` su `sf` | 6.28:1 | 7.46:1 | >= 4.5:1 |
| Errore `er` su `ec` | 5.67:1 | 7.01:1 | >= 4.5:1 |
| Bordo `bi` su `sf` (componenti) | 3.45:1 | 4.62:1 | >= 3:1 |
| Accento `ac` su `sf` (focus, icone) | 5.38:1 | 8.41:1 | >= 3:1 |
| Accento `ac` su `tr` (barra) | 3.85:1 | 5.16:1 | >= 3:1 |

Tutte le coppie rispettano la soglia AA (testo 4.5:1, componenti 3:1).

## Tipografia (Roboto su Android, Segoe UI/system-ui su Windows)

| Ruolo | Dimensione | Peso |
|---|---|---|
| Titolo schermata | 26 px desktop / 24 sp Android | 500 |
| Titolo lista ("Download") | 18 px | 500 |
| Testo base | 14 px desktop / 15 sp Android | 400 |
| Titolo elemento / riga | 14-15 | 600 |
| Pulsante | 14 (Scarica/Converti: 17) | 600 (Scarica 700) |
| Etichetta campo, intestazioni tabella, nav | 12 | 600 |
| Testo secondario, stato, hint | 13 | 400-600 |

Interlinea 1.35. Titoli dei video: fino a 2 righe, poi puntini.

## Spaziatura (scala 4)

4 / 6 / 8 / 12 / 16 / 24. Padding sezione form 12x16 (Android 8x12); margine pagina 24 desktop (Android 14); colonne desktop: form 420 px + lista a larghezza piena, spazio 24.

## Raggi

| Elemento | Raggio |
|---|---|
| Pannelli (form, liste, tabella) | 12 px |
| Campi, pulsanti, segmenti | 10 px |
| Indicatore navigazione, riga selezionata | 12 / 8 px |
| Miniatura | 8 px |
| Solo pulsante principale (Scarica, Converti) | pillola (999) |

## Altezze dei controlli

| Controllo | Desktop | Android |
|---|---|---|
| Pulsante | 36 px (minimo 32) | 48 dp |
| Pulsante icona | 36x36 | 48x48 |
| Campo / ricerca | 40 px | 48 dp |
| Scarica / Converti | 48 px | 56 dp |
| Riga qualita | 36 px | 48 dp |
| Riga "Accesso con account" | 44 px | 48 dp |
| Barra download (Android, sopra la navigazione) | - | 52 dp |
| Navigazione | rail 84 px, icona 22 | barra in basso, voce 48 dp, icona 22 |

Icone: SVG monocromatiche, tratto 2 px, `currentColor`; 14-16 px nei pulsanti, 18 nei campi, 22 nella navigazione.
