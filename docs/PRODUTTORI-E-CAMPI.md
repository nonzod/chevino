# Produttori noti e campi dell'etichetta

Due aiuti al parser per trovare il **produttore**, il campo che sbaglia più spesso (scambiato con il nome del vino o mancante). Tutti e due funzionano sul telefono, senza rete, come il resto del riconoscimento.

| | Cosa fa | File nell'app | Fonte dei dati |
|---|---|---|---|
| Dizionario dei produttori | Riconosce i produttori noti e ne corregge la grafia | `core/recognition/src/main/assets/producers.json` (0,2 MB) | Open Food Facts (ODbL 1.0) e Wikidata (CC0) |
| Detector dei campi | Trova sull'etichetta il riquadro del produttore e dell'annata | `core/recognition/src/main/assets/label_fields.tflite` (7 MB) | [Wine Label Detection](https://universe.roboflow.com/wine-label/wine-label-detection) v7 di Wine Label, Roboflow Universe (CC BY 4.0) |

Se uno dei due file manca, il parser funziona come prima.

## Fonti valutate e scartate

Il punto di partenza era un elenco di dataset e API di etichette di vino.

- **API in cloud** (TinEye WineEngine, API4AI, Vivino/Vuforia): scartate, perché la foto dovrebbe uscire dal telefono.
- **WineSensed**: immagini e dati presi da Vivino, con licenza incerta. Non usato.
- **Wine Label Detection v7**: era stato scelto per ritagliare l'etichetta dalla foto della bottiglia. Guardando i dati si è visto che le foto sono etichette già ritagliate, con i riquadri dei singoli campi e non dell'etichetta intera. Per questo è stato usato per riconoscere i campi.

## Dizionario dei produttori

### Contenuto

- Circa 7.000 produttori: 5.243 da Open Food Facts (campo `brands` dei prodotti nella categoria vini) e 1.820 aziende del vino da Wikidata.
- **Copertura italiana bassa**: solo 416 produttori. Open Food Facts ha circa 20.000 vini in tutto e Wikidata solo 94 cantine italiane.
- Lo script toglie dal file:
  - catene di supermercati e loro marchi;
  - parole generiche e forme societarie;
  - nomi uguali a una denominazione o a un vitigno (anche una sola parola: "Amarone", "Valdobbiadene");
  - voci di Wikidata che descrivono un territorio o un settore ("Viticoltura in Toscana").
- Resta un po' di rumore, per esempio "Procecco" o "Italy-D".

### Come lo usa il parser

In `LabelParser.withKnownProducer`:

1. **Nessun produttore trovato dalle regole**: vale il produttore noto scritto più in grande sull'etichetta. Un nome di una sola parola ("Gaja", "Masi") conta solo se occupa quasi tutta la riga, così una parola comune in una frase non diventa il produttore.
2. **Le regole ne hanno trovato uno che contiene un nome noto**: resta quello delle regole, e la lettura è più affidabile (+0,1 di confidenza). Se le regole hanno preso una frase intera ("prodotto da Tenuta X in Toscana"), basta il nome noto.
3. **Il nome trovato è quasi uguale a uno noto**: si prende la grafia del dizionario ("Mascarelo" diventa "Mascarello"). La somiglianza si misura con Jaro-Winkler e deve essere almeno 0,92, con al massimo 1 lettera diversa (2 da 8 lettere in su); si confrontano solo nomi con la stessa iniziale e lunghi almeno 6 lettere. Senza il limite di lettere, "Poderi Castellare" diventava "Podere ristella".
4. **Un nome noto scritto altrove sull'etichetta non sostituisce quello delle regole**, perché in Open Food Facts il marchio a volte è il nome del vino.

La correzione della grafia (punto 3) si applica anche al produttore restituito dall'AI (`AiMerger.normalize`).

Le funzioni `Similarity.jaroWinkler` e `Similarity.levenshtein` sono in `core:common`. La usa anche la ricerca dei doppioni dopo una sincronizzazione.

### Rigenerare il file

```bash
uv run --with duckdb scripts/producers/build_producers.py --dry-run     # solo i numeri e un campione
uv run --with duckdb scripts/producers/build_producers.py               # scrive producers.json
```

Senza `--parquet`, lo script legge da remoto l'export di Open Food Facts (7,8 GB su Hugging Face). Se le letture remote vanno in timeout, conviene scaricare prima il file e passarlo con `--parquet`.

## Detector dei campi

### Il modello

- **Architettura**: MobileNet multi-avg con ingresso da 384 px, addestrato con MediaPipe Model Maker.
- **Addestramento**: 40 epoche su una RTX 4070 Ti, circa 2,5 minuti per epoca.
- **Esportazione**: in float16. L'int8 con QAT non è supportato da questa architettura.
- **Classi** (nome nel modello: `LabelField` in `LabelFieldDetector.kt`): `producer`, `vintage`, `appellation`, `quality`, `type`, `alcohol`, `country`, `established`, `logo`.

**Risultati sul set di prova** (631 immagini, soglia 0,35, riquadro giusto se IoU ≥ 0,5):

| Campo | Trovati | Giusti quando segnati |
|---|---|---|
| Produttore | 42% | 83% |
| Annata | 59% | 88% |
| Denominazione | 6% | 54% |
| Tipo di vino | 5% | 42% |

Nel complesso: mAP 0,214, AP50 0,352.

Il modello trova il produttore in meno della metà delle etichette, ma quando lo segna ha quasi sempre ragione: per questo è usato come suggerimento, non come verità. Denominazione e tipo di vino non sono usati, perché per quei campi i dizionari vanno meglio.

I numeri sono misurati su etichette dritte e già ritagliate: sulle foto di bottiglie fatte con il telefono vanno verificati.

### Come lo usa l'app

1. L'OCR (`OcrEngine`) salva la posizione completa di ogni riga e le dimensioni dell'immagine.
2. `LabelFieldDetector.tag`, solo sulla foto del fronte:
   - ritaglia la foto attorno al testo letto, con un margine dell'8%, così l'immagine assomiglia alle etichette viste in addestramento;
   - cerca i campi nel ritaglio;
   - assegna a ogni riga OCR il campo del riquadro più sicuro che ne contiene il centro.
3. `LabelParser.producerFromFields`: le righe segnate come produttore hanno la precedenza sulle regole, ma solo se:
   - sono scritte abbastanza in grande (almeno il 25% dell'altezza della scritta più grande);
   - non sono rumore, annata o tipo di vino;
   - non nominano una denominazione o una regione ("Crémant de Bourgogne", "Valle d'Aosta"), a meno che contengano un produttore noto;
   - non sono letture OCR rovinate, cioè con simboli strani o maiuscole e minuscole mescolate dentro una parola ("(AsTELAR").

   Alla riga più grande si unisce solo quella subito sopra, se segnata anche lei: "CHATEAU" sopra "FLEUR CARDINALE" diventa "Chateau Fleur Cardinale". La riga sotto no, perché di solito è la zona ("LES CRÊTES" sopra "VALLE D'AOSTA").
4. Il risultato passa poi dal dizionario dei produttori, come sopra.

Il detector si disattiva da solo, lasciando le righe senza campo, se:
- il modello manca;
- MediaPipe non si carica;
- le proporzioni dell'immagine dell'OCR e della foto decodificata non coincidono.

### Riaddestrare

Model Maker vuole Python 3.11 e versioni precise delle librerie: la ricetta completa è in cima allo script.

```bash
uv venv --python 3.11 mpmm
uv pip install --python mpmm/bin/python mediapipe-model-maker "mediapipe==0.10.21" "setuptools<70" \
    "tensorflow[and-cuda]==2.15.1" "tensorflow-metadata==1.14.0" "tensorflow-datasets==4.9.4" "protobuf<4.26"
mpmm/bin/python scripts/label-fields/train.py --data "/percorso/Wine Label Detection.v7-5th-run.coco" --work /percorso/lavoro
```

- Lo script converte l'export COCO di Roboflow nel formato di Model Maker, addestra, stampa la precisione sul set di prova e scrive `label_fields.tflite` negli asset.
- Con `--qat-only` riparte dal checkpoint già addestrato in `--work` ed esporta solo il modello quantizzato.
- `--quant qat` prova l'int8, per le architetture che lo supportano.

## Prova sul telefono

Pixel 8a, 13 foto del fronte di bottiglie scattate con la fotocamera (dicembre 2026), produttore letto con OCR e parser, senza AI:

| Bottiglia | Senza detector | Con detector |
|---|---|---|
| Francone, Barbaresco Starderi | Antichi Poderi dei Gallina di Francone Marco ✓ | Franco One (il marchio, letto spezzato) ~ |
| Castellare di Castellina, Chianti Classico | Poderi Castellare ✓ | Poderi Castellare ✓ |
| Cascina Fonda, Langhe Nebbiolo | — | — |
| Chartron et Trébuchet, Crémant de Bourgogne | — | — |
| Cantina Valpantena, Torre del Falasco | Cantina Cambero Ross0 ✗ (il bollino del Gambero Rosso) | Valpantena ✓ |
| Tenimenti Spinsanti, Sassòne | — | — |
| Les Crêtes, Torrette Superiore | — | Les Crêtes ✓ |
| Les Crêtes, Chambave Moscato | Les Crêtes ✓ | Les Crêtes ✓ |
| Lungarotti, Rubesco Vigna Monticchio | Lungarotti ✓ | Lungarotti ✓ |
| Gilles Guerrin, Saint-Véran | Par ✗ | Par ✗ |
| F.lli Cigliuti, Barbaresco Serraboella | — | — |
| Les Crêtes, Chambave Moscato (altra foto) | — | Les Crêtes ✓ (dal dizionario: l'OCR legge "Lescrête") |
| Lungarotti, Rubesco | — | — |

- **Produttore giusto: 7 bottiglie su 13 con il detector, 4 su 13 senza.** Il detector non peggiora nessuna lettura; nel caso Francone dà il marchio invece della ragione sociale.
- **Tempo** della ricerca dei campi sul Pixel 8a: 300–550 ms per foto, sulla CPU.
- Restano senza produttore le etichette in cui l'OCR legge male il nome in corsivo (Cascina Fonda, Cigliuti) o lo scrive piccolo in fondo (Lungarotti, Spinsanti). Per queste resta l'AI locale.

Il confronto si rifà con `FieldDetectorDeviceTest`, in `core/recognition/src/androidTest`:

```bash
adb push foto*.jpg /sdcard/Download/chevino-fields/
./gradlew :core:recognition:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=app.chevino.core.recognition.FieldDetectorDeviceTest
adb logcat -d -s FieldDetectorDeviceTest:I
```

## Test

- `KnownProducerTest`, `SingleWordProducerTest`, `LabelFieldTest`, `FieldPhotoCasesTest` in `core/recognition/src/test`. Gli ultimi riproducono i casi sbagliati trovati sul telefono.
- I test di `LabelParserTest` già esistenti girano con il `producers.json` vero.
- Con il dizionario, "BOLLINGER" su un'etichetta Champagne viene riconosciuto come produttore e "Special Cuvée" diventa il nome del vino (prima "Bollinger" finiva nel nome).

## Prova completa con l'AI

Stesse 13 foto, tutti i campi, risposte controllate a mano (30 dicembre 2026). "Tutto giusto" = produttore, nome, denominazione e annata.

| Lettura | Produttore | Nome | Denominazione | Annata | Tutto giusto | Tempo sul Pixel 8a |
|---|---|---|---|---|---|---|
| Solo OCR, detector e regole | 6 | 2 | 4 | 12 | 0 | 2 s |
| Con Qwen3-VL 2B | 12 | 9 | 12 | 13 | 9 | 43–63 s |

Le letture del 2B sono quelle fatte dal telefono, ripassate nel codice definitivo di lettura del JSON e unione. Il 4B è stato provato sul telefono solo su 2 foto (113 e 126 s, tutte e due giuste).

- **L'AI si usa sempre, se installata.** La confidenza dell'OCR non dice se la lettura è giusta: un nome storpiato vale quanto uno esatto. L'OCR si mostra subito e l'AI aggiorna poi i campi che l'utente non ha toccato (`ScanViewModel.refineWithAi`).
- **Unione** (`AiMerger`): denominazione del dizionario prima di tutto; senza un nome proprio il vino si chiama come la denominazione; i vitigni che non sono scritti sull'etichetta si scartano; un anno che le regole hanno scartato (premi) non torna come annata.
- **Thread** (`chevino_llm.cpp`): sono fissi, uno per core veloce. Lasciati ad Android finivano sullo stesso core e la risposta usciva a oltre un secondo per token.
- **Istruzioni prima della foto**: sono uguali per tutte le etichette, quindi il loro stato resta in cache (64 MB col 2B) e si rileggono solo la prima volta.
- Ritagliare la foto attorno al testo dell'OCR peggiora la lettura: taglia le scritte che l'OCR non ha visto. Dare più dettaglio all'immagine (768 token invece di 256) aiuta poco e solo il 4B.

Per rifare la prova: `LabelBenchmarkDeviceTest` (solo OCR, in `core/recognition`) e `LabelAiDeviceTest` (con l'AI, in `core/llm`; il modello va copiato nella cartella del pacchetto di test).
