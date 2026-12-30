# Privacy Policy

**Chevino**
Last updated: 2026-12-30

## Introduction

Chevino is an Android application for keeping a personal journal of the wines you drink: label photos, tastings, ratings and your cellar. This privacy policy explains how the app handles your data.

## Data Collection

Chevino does **not** collect, store, or transmit any personal data to the developer or to external servers. There is no account and no backend: everything you enter stays on your device.

### What the app stores on your device

- **Wines, tastings and cellar data**: producers, names, vintages, ratings, notes, the optional place of a tasting (free text that you type), bottle quantities and prices.
- **Photos**: label and bottle photos you take with the camera. They are processed on the device and stored in the app's private storage.
- **AI model files** (optional): if you enable the on-device AI, the model files are downloaded and stored on your device.
- **Label examples** (optional): if you enable example collection, label photos and the fields you confirm are saved on your device. They leave the device only if you export them yourself.

### What the app does NOT collect

- No personal information (name, email, phone number)
- No location data (the app never reads your GPS position)
- No usage analytics or telemetry
- No advertising identifiers
- No crash reports sent to external services

## Permissions

- **Camera**: to photograph labels and to recognise bottles. Images are analysed entirely on the device.
- **Bluetooth, Wi-Fi and nearby devices** (on Android 12 and earlier this is shown as "location"): only to sync wines and tastings with a nearby phone that you choose. The app does not use these permissions to determine your location.
- **Internet**: only to download the optional AI model.
- **Notifications**: to show the progress of the AI model download, and to tell you when the on-device AI has finished reading a label in the background, and to remind you once a month to save a backup.

## Network Communication

- **AI model download**: when you choose to install the optional AI model, the app downloads the model files from Hugging Face (huggingface.co). Only a standard file download request is made; no personal data, photos or wine data are sent. Hugging Face's own privacy policy applies to that request.
- **Price search**: the "Find price" button opens your browser on the site you choose (Wine-Searcher, Vivino, Google Shopping, Tannico or Trovaprezzi), with the wine's producer, name and vintage in the search. Chevino itself sends nothing: the request is made by your browser, and that site's privacy policy applies.
- **Sync with a nearby phone**: wines and tastings are sent directly from your phone to another phone near you, using Google's Nearby Connections (part of Google Play services) over Bluetooth and Wi-Fi. Data travels only between the two devices and is not sent to any server.

Label recognition, text reading and the AI model all run on the device. Photos are never uploaded.

## Third-Party Services

- **Google Play services (Nearby Connections)**: used only for nearby sync, as described above.
- **Hugging Face**: hosts the optional AI model files.

The app does not integrate any analytics, advertising or tracking SDKs.

## Data Sharing

The developer receives no data, so there is nothing to share with third parties. Data leaves your device only when you choose to:

- sync with a nearby phone;
- export a backup (.zip file) and save or send it wherever you like;
- export label examples.

## Data Retention

All data is stored locally on your device. You can delete individual wines, tastings and photos at any time. Uninstalling the app removes all stored data. Backup files you exported are under your control and are not removed by the app.

## Children's Privacy

Chevino is about wine and is intended for adults of legal drinking age. It does not collect any personal information from anyone, including children.

## Changes to This Policy

Updates to this privacy policy will be published at the same address. The "Last updated" date at the top indicates the most recent revision.

## Contact

For questions about this privacy policy, contact the developer at io@nicolatomassoni.it
