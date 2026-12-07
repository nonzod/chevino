# TODO — Portabottiglie nelle cantine

Obiettivo: una cantina può avere **uno o più portabottiglie** a griglia (righe × colonne).
Quando si aggiunge una bottiglia si sceglie la cantina e poi, graficamente, la **casella libera**
toccandola su un disegno del portabottiglie della dimensione impostata.

Decisioni prese:
- più portabottiglie per cantina;
- griglia **opzionale**: una cantina senza portabottiglie funziona come oggi (solo quantità);
- quando si toglie o si beve una bottiglia, la casella si libera **in automatico**.

Punto di partenza: le cantine esistono già (`CellarEntity`); la giacenza è la somma dei `delta`
di `CellarMovementEntity`. Il campo `location: String?` è predisposto ma inutilizzato
(segnaposto in `WineDetailScreen.kt`, "Qui in futuro: posizione in cantina").

---

## 1. Modello dati (`core/data`)

- [x] Nuova entità `RackEntity` (tabella `racks`): `id`, `cellarId`, `name`, `rows`, `cols`,
      `position` (ordine), `updatedAt`, `deleted`. Limiti: 1–30 righe/colonne, nome max 40.
- [x] `CellarMovementEntity`: nuove colonne nullable `rackId`, `slotRow`, `slotCol`.
  - un carico in griglia = un movimento `delta = +1` per bottiglia, con la sua casella;
  - la rimozione = `delta = -1` sulla stessa casella;
  - casella occupata = `SUM(delta) > 0` per (`rackId`, riga, colonna).
  Resta un modello a eventi: il merge per unione continua a funzionare.
- [x] Il campo testuale `location` resta com'è (non viene riusato).
- [x] DB v6 con `AutoMigration(5 → 6)` in `ChevinoDatabase.kt`; esportare lo schema `6.json`.
- [x] `CellarDao`:
  - [x] portabottiglie di una cantina (Flow);
  - [x] occupazione delle caselle di un portabottiglie (annata, vino, colore per la grafica);
  - [x] bottiglie senza casella per cantina/annata.

## 2. Repository (`CellarRepository.kt`)

- [x] `createRack` / `updateRack` / `deleteRack` con HLC (`clock.next()`).
- [x] Ridimensionamento: vietato ridurre sotto la riga/colonna occupata più esterna.
- [x] Eliminazione di un portabottiglie con bottiglie: le bottiglie restano in cantina ma
      diventano "senza posizione" (la giacenza per cantina ignora `rackId`, nessun dato perso).
      Conferma in UI.
- [x] `addToSlots(cellarId, vintageId, slots: List<Slot>, unitPriceCents)`: un movimento per
      casella, in una transazione, verificando che ogni casella sia libera.
- [x] Rimozione automatica (rimozione manuale e `setTastingBottle`): prima una bottiglia senza
      posizione di quell'annata, altrimenti la casella occupata più di recente; il movimento
      `-1` porta la stessa casella.
- [x] (Più avanti) `moveBottle(from, to)`: coppia di movimenti `-1` / `+1` con
      `MovementReason.SPOSTAMENTO`.

## 3. Sync e backup

- [x] `SyncBundle`: aggiungere `racks` (default `emptyList()` per compatibilità con peer vecchi);
      conteggio nelle statistiche di merge.
- [x] `MergeEngine`: esportare i portabottiglie delle cantine condivise col peer (stessa regola
      delle cantine), accettarli last-writer-wins su `updatedAt`, scartare quelli di cantine
      sconosciute.
- [x] Conflitto da sync: due telefoni che occupano la stessa casella → occupazione > 1; la griglia
      la mostra come "casella in conflitto" e propone di spostare una bottiglia.
- [x] `BackupRepository`: includere la tabella `racks`.

## 4. UI

- [x] **Gestione cantine** (`CellarsScreen.kt`): per ogni cantina, sezione "Portabottiglie" con
      aggiungi / rinomina / ridimensiona (stepper righe e colonne + anteprima griglia) / elimina.
- [x] **Componente `RackGrid`** (nuovo, in `ui/cellar/`):
  - [x] griglia disegnata in Compose, coerente con i due temi (`PixelStyle.kt`, `ClassicStyle.kt`);
  - [x] caselle libere tappabili, occupate colorate secondo il colore del vino
        (rosso/bianco/rosato…), selezionate evidenziate;
  - [x] zoom/scroll per griglie grandi;
  - [x] tap lungo su una casella occupata → nome del vino.
- [x] **Aggiunta bottiglie** (dialog di carico in `WineDetailScreen.kt`): dopo cantina e quantità,
      se la cantina ha portabottiglie → passo "Scegli posizione":
  - [x] una tab per portabottiglie, tap su N caselle libere (contatore "3 di 6 collocate");
  - [x] opzione "lascia senza posizione" per le restanti;
  - [x] cantina senza portabottiglie → flusso attuale invariato.
- [x] **Tab Cantina** (`CellarTab.kt`): con una cantina selezionata che ha portabottiglie, vista
      "Griglia" alternativa alla lista; tap su casella → dettaglio vino. Badge "N senza posizione"
      con la possibilità di collocarle.
- [x] **Dettaglio vino**: accanto alla quantità per cantina, le caselle (es. "A · R2 C5").
- [x] Stringhe in `values/` e `values-it/`.

## 5. Fasi

1. [x] Modello + migrazione + repository + test unitari (occupazione, rimozione automatica, resize).
2. [x] Gestione portabottiglie in `CellarsScreen` + `RackGrid`.
3. [x] Scelta della casella nel carico bottiglie.
4. [x] Vista griglia nel tab Cantina + collocamento delle bottiglie "senza posizione".
5. [x] Sync/backup dei portabottiglie + gestione conflitti.
6. [x] Spostamento bottiglie tra caselle (drag o tap-tap).

## 6. Verifica

- [x] Test unitari in `core/data` su repository e `MergeEngine` (due bundle con la stessa casella).
- [x] `./gradlew :core:data:test assembleDebug`.
- [x] Prova su device: cantina con 2 portabottiglie, carico di 3 bottiglie, bevuta → casella
      liberata, sync tra due telefoni su una cantina condivisa.
