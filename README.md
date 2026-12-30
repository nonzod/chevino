<div align="center">

<img src="store/icon-512.png" alt="Chevino" width="128" />

# Chevino

**Il quaderno dei vini che bevi, in stile pixel art.**

Scatta l'etichetta, vota le bevute e tieni d'occhio la cantina. Tutto offline.

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Offline](https://img.shields.io/badge/offline-100%25-8B1E3F)
![Privacy](https://img.shields.io/badge/account-nessuno-8B1E3F)
[![License: PolyForm Noncommercial](https://img.shields.io/badge/licenza-PolyForm%20Noncommercial-blue)](LICENSE.md)

<img src="store/feature-graphic-1024x500.png" alt="Chevino" width="720" />

</div>

---

## 🧪 Cerco tester!

> [!IMPORTANT]
> Chevino è in fase di test e per pubblicarla sul Play Store mi servono tester per due settimane. Mi daresti una mano? Ci vogliono due minuti:
>
> 1. **Iscriviti al gruppo dei tester** (con l'account Google che usi sul telefono): https://groups.google.com/g/chevino-tester
> 2. **Apri questo link e tocca "Diventa un tester"**: https://play.google.com/apps/testing/it.nicolatomassoni.chevino
> 3. **Installa Chevino dal Play Store** (dallo stesso link, oppure cercandola).
>
> L'unica cosa importante: **resta iscritto e tieni l'app installata per almeno 14 giorni**, altrimenti per Google il test non conta. Se ogni tanto la apri e ci registri qualche vino, ancora meglio! 🍷

## ✨ Cosa fa

| | |
|---|---|
| 📷 **Scatta l'etichetta** | Chevino legge produttore, nome, annata e denominazione direttamente sul telefono. |
| ⭐ **Vota e racconta** | Mezze stelle, odori, sapori, recensione e luogo di ogni bevuta. |
| 🍷 **Ogni annata, la sua storia** | Foto, bevute e media dei voti per annata. |
| 🏠 **La tua cantina** | Quante bottiglie hai, dove e a che prezzo, in cantine personali o condivise. |
| 🔍 **Cerca inquadrando** | Punta la fotocamera su una bottiglia e scopri se l'hai già bevuta. |
| 📊 **Statistiche** | Bevute per mese, voti, vini preferiti. |
| 🤝 **Con gli amici** | Sincronizza vini e bevute con un telefono vicino, senza internet, e unisci i vini doppi. |
| 🔒 **Privato** | Nessun account, nessun server. Tutto resta sul telefono; backup in un file `.zip`, con un promemoria al mese. |

## 📱 Screenshot

<div align="center">
<img src="store/screenshot-01-vini.png" width="200" alt="Elenco vini" />
<img src="store/screenshot-02-scan.png" width="200" alt="Scansione etichetta" />
<img src="store/screenshot-03-dettaglio.png" width="200" alt="Dettaglio vino" />
<br/>
<img src="store/screenshot-04-bevuta.png" width="200" alt="Nuova bevuta" />
<img src="store/screenshot-05-cantina.png" width="200" alt="Cantina" />
<img src="store/screenshot-06-altro.png" width="200" alt="Altro" />
</div>

## 🧠 Come riconosce le etichette

Tutto il riconoscimento avviene **sul dispositivo**: le foto non vengono mai caricate.

1. **OCR**: ML Kit Text Recognition legge il testo dell'etichetta.
2. **Parser**: euristiche e dizionari (denominazioni, vitigni, forme societarie, circa 7.000 produttori) estraggono produttore, nome, annata e denominazione.
3. **Somiglianza visiva**: un embedder MobileNet V3 (MediaPipe) confronta la bottiglia inquadrata con quelle già in archivio, per la ricerca dalla fotocamera.
4. **AI locale (opzionale)**: per leggere molto meglio le etichette si può scaricare un modello visivo
   [Qwen3‑VL](https://huggingface.co/Qwen) (2B o 4B, quantizzato a 4 bit) eseguito con
   [llama.cpp](https://github.com/ggml-org/llama.cpp) direttamente sul telefono.
   I file sono scaricati da Hugging Face a una revisione fissata e verificati con SHA‑256.
   Si può salvare il vino senza aspettare: l'AI continua in background, avvisa con una notifica e lascia
   le correzioni da confermare sulla scheda del vino.

Il produttore ha due aiuti in più: un dizionario dei produttori noti e un piccolo modello che trova sull'etichetta il riquadro del produttore e dell'annata.
Come funzionano, quanto sono affidabili e come rigenerarli: [docs/PRODUTTORI-E-CAMPI.md](docs/PRODUTTORI-E-CAMPI.md).

## 🏗️ Architettura

Progetto Android multi‑modulo, Kotlin + Jetpack Compose, Hilt per la dependency injection.

```
app/               UI Compose, navigazione, schermate (vini, cantine, scansione, statistiche, sync…)
core/model         Modelli di dominio
core/data          Room (FTS per la ricerca), DataStore, foto, backup/ripristino
core/recognition   OCR, parser delle etichette, embedder visivo
core/sync          Sincronizzazione tra telefoni con Nearby Connections
core/llm           Modello visivo locale: download (WorkManager), JNI verso llama.cpp
```

**Stack:** Compose · Material 3 · Navigation · Hilt · Room · DataStore · CameraX · ML Kit · MediaPipe · Nearby Connections · WorkManager · Coil · llama.cpp (NDK/CMake)

## 🛠️ Compilare

Requisiti: Android Studio recente (AGP 8.11), JDK 17, Android SDK 36, NDK 27.0.12077973 e CMake 3.22.1.

```bash
# 1. Scarica llama.cpp al commit testato (finisce in third_party/, ignorato da git)
./scripts/fetch-llama.sh

# 2. Compila e installa la build di debug
./gradlew installDebug

# Test
./gradlew test
```

La build di release richiede un `key.properties` con i dati del keystore (non incluso nel repository).

## 🔐 Privacy

Chevino non raccoglie dati: niente account, analytics, pubblicità o telemetria.
Le uniche comunicazioni di rete sono il download facoltativo del modello AI e la sync diretta con un telefono vicino.
Dettagli completi nella [privacy policy](POLICY.md).

## 🙏 Crediti

- [llama.cpp](https://github.com/ggml-org/llama.cpp) — inferenza del modello locale
- [Qwen3‑VL](https://huggingface.co/Qwen) — modello visivo (Apache 2.0)
- [Open Food Facts](https://world.openfoodfacts.org) e [Wikidata](https://www.wikidata.org) — elenco dei produttori di vino usato per riconoscere le etichette (`producers.json`, [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/); i dati Wikidata sono CC0)
- [Wine Label Detection](https://universe.roboflow.com/wine-label/wine-label-detection) di Wine Label (Roboflow Universe) — dataset usato per addestrare il riconoscimento dei campi dell'etichetta (`label_fields.tflite`), [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Font [Pixelify Sans](https://fonts.google.com/specimen/Pixelify+Sans), [Silkscreen](https://fonts.google.com/specimen/Silkscreen) e [Lora](https://fonts.google.com/specimen/Lora) — SIL Open Font License

## 📄 Licenza

Chevino è distribuito con licenza [PolyForm Noncommercial 1.0.0](LICENSE.md).

Puoi usare, studiare, modificare e ridistribuire il codice liberamente **per scopi non commerciali**: uso personale, studio, ricerca, hobby, enti no‑profit e istituzioni pubbliche.
**Non è consentito l'uso commerciale.** Per altri utilizzi contattami.

I componenti di terze parti (llama.cpp, Qwen3‑VL, ML Kit, MediaPipe, font, elenco dei produttori, dataset delle etichette) restano soggetti alle rispettive licenze.

<div align="center">
<sub>Fatto con 🍷 in Italia</sub>
</div>
