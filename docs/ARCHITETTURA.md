# Architettura di Chevino

## Moduli

```
app ──► core:domain ◄── core:data ──► core:model
 │          ▲    ▲          ▲
 │          │    └── core:sync, core:recognition, core:llm
 └──► core:common (dispatcher, scope, utilità immagini/hash)
```

| Modulo | Contenuto | Dipende da Android |
|---|---|---|
| `core:model` | Modelli di dominio immutabili, id tipizzati (value class), errori sigillati, `Outcome` | no |
| `core:domain` | Interfacce dei repository, `TransactionRunner`, casi d'uso transazionali | no |
| `core:common` | Qualificatori dei dispatcher, `@ApplicationScope`, `runCatchingCancellable`, `Images`, `Hashing` | sì |
| `core:data` | Room (entità, DAO), mapper entità↔dominio, implementazioni dei repository, backup, formato di sync (DTO) | sì |
| `core:sync` | Nearby Connections dietro `PeerSync` | sì |
| `core:recognition` | OCR, embedding, `WineLabelReader` | sì |
| `core:llm` | Modello locale (llama.cpp), download con WorkManager | sì |
| `app` | Compose, ViewModel, navigazione, DI di applicazione | sì |

Regola: la UI vede solo `core:model` e `core:domain`. Le entità Room non escono da `core:data`.

## Dati

- **Tre rappresentazioni**: entità Room (persistenza), modelli di dominio (logica e UI), DTO di
  sync/backup (`sync/wire`). Il formato sul filo è indipendente dalle entità ed è fissato da un
  file golden (`WireFormatTest`): cambiare lo schema Room non rompe sync né backup.
- **Errori tipizzati**: le operazioni che possono fallire per motivi di dominio restituiscono
  `Outcome<E, T>` con `E` sigillato (`CellarError`, `TastingError`, `BackupError`, …). Le eccezioni
  restano per i guasti veri (I/O, bug).
- **Transazioni**: i casi d'uso che toccano più tabelle (`SaveTasting`, `SaveWine`,
  `SaveScannedWine`, `AddPhoto`, …) usano `TransactionRunner.atomically`; un `Outcome.Failure`
  annulla tutta la transazione.
- **Unione di vini** (`DuplicatesRepository.merge`): resta sempre l'id minore, così due telefoni che uniscono la
  stessa coppia convergono; i dati della scheda sono quelli scelti dall'utente, completati con l'altra. L'altro vino
  resta come redirect (`mergedInto`) e `MergedWineRepair` sposta anche ciò che gli arriva dopo, col sync.
- **Cantine personali e condivise** (`CellarRepository.setShared`): da condivisa a personale solo senza altri membri
  (`CellarError.HasMembers`). Una cantina personale non esce dal telefono e non accetta dati da altri: all'amico tolto
  arriva solo la fine della sua partecipazione.

## Concorrenza

- Dispatcher iniettati (`@IoDispatcher`, `@DefaultDispatcher`), mai `Dispatchers.IO` scritto nel codice: i
  test li sostituiscono.
- Lavoro che deve sopravvivere alla schermata (backup, pulizia file, backfill degli embedding) in
  `@ApplicationScope`.
- Lettura delle etichette in background: `SaveScannedWine` mette il vino in coda (`label_reviews`, tabella solo
  locale) nella stessa transazione del salvataggio; `LabelReadingWorker` (WorkManager, in primo piano) smaltisce
  la coda una etichetta alla volta. Non modifica mai il vino: lascia le correzioni da confermare, solo nei campi
  che l'utente non ha cambiato, e avvisa con una notifica.
- Promemoria mensile del backup: la regola è in `BackupReminder` (dominio); `BackupReminderWorker` controlla una volta al
  giorno e manda la notifica ad app chiusa, ad app aperta compare il messaggio in Home.
- `runCatchingCancellable` al posto di `runCatching`: la `CancellationException` non viene mai
  inghiottita.
- Flussi di sola lettura con `stateIn(WhileSubscribed(5_000))`; i filtri che rilanciano un calcolo
  usano `flatMapLatest`, così un risultato vecchio non sovrascrive quello nuovo.

## UI

- **ViewModel** espongono `StateFlow<UiState>` immutabile e, per gli eventi una tantum, un
  `Flow` basato su `Channel` (`EventQueue`). Le schermate li raccolgono con `CollectEvents`, legato al
  ciclo di vita (`repeatOnLifecycle`).
- Le schermate ricevono **interfacce di azioni** (`CellarsActions`, `TastingActions`,
  `ScanActions`) o callback, mai il ViewModel: i composable restano anteprimabili e testabili.
- Id tipizzati fino alla navigazione; nelle chiavi di `LazyColumn` e in `rememberSaveable` si usa
  `.value`, perché una value class non entra nel `Bundle`.
- `compose-stability.conf` dichiara stabili i modelli di `core:model` (moduli senza compilatore
  Compose), evitando ricomposizioni inutili.
- Disegno: pennelli, paint e tessere del retino sono creati con `drawWithCache` o una volta per
  istanza, mai a ogni frame.
- Componenti condivisi in `ui/common`, divisi per tipo: `Modifiers`, `Decor`, `Buttons`,
  `Containers`, `Controls`, `Bars`, `CameraOverlay`, `Permissions`.

## Test

| Dove | Cosa | Strumenti |
|---|---|---|
| `core:model` | Logica pura (matcher, layout cantina) | JUnit |
| `core:domain` | Casi d'uso con repository finti e transazione che ripristina lo stato | coroutines-test |
| `core:data` | Repository su Room in memoria, sync, backup, formato sul filo (golden) | Robolectric, Turbine |
| `core:sync` | Protocollo e compatibilità tra versioni | JUnit |
| `app` | ViewModel con repository finti | Robolectric (SDK 35), coroutines-test, Turbine |

Comando: `./gradlew test assembleDebug`.
