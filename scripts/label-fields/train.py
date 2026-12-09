#!/usr/bin/env python3
"""
Addestra il detector dei campi dell'etichetta (core/recognition/src/main/assets/label_fields.tflite) con MediaPipe Model Maker.

Dati: "Wine Label Detection" v7 di Wine Label su Roboflow Universe, export COCO, licenza CC BY 4.0
(va citato: è nei crediti del README). Le foto sono etichette già ritagliate, con i riquadri dei singoli
campi: produttore (Maker-Name), annata, denominazione, tipo di vino, logo, gradazione...
L'export ha le cartelle train/, valid/, test/, ognuna con le immagini e _annotations.coco.json.

Ambiente (Model Maker vuole Python 3.11, TensorFlow 2.15, mediapipe 0.10.21, setuptools < 70):

    uv venv --python 3.11 mpmm
    uv pip install --python mpmm/bin/python mediapipe-model-maker "mediapipe==0.10.21" "setuptools<70" \
        "tensorflow[and-cuda]==2.15.1" "tensorflow-metadata==1.14.0" "tensorflow-datasets==4.9.4" "protobuf<4.26"
    mpmm/bin/python scripts/label-fields/train.py --data "/percorso/Wine Label Detection.v7-5th-run.coco"
"""
import argparse
import json
import pathlib
import shutil
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "core/recognition/src/main/assets/label_fields.tflite"
SPLITS = {"train": "train", "validation": "valid", "test": "test"}

# Classi del dataset -> nomi usati dall'app (LabelFieldDetector.kt). L'id 0 del dataset è la supercategoria, senza riquadri.
CLASSES = {
    "Maker-Name": "producer",
    "VintageYear": "vintage",
    "Appellation AOC DOC AVARegion": "appellation",
    "Appellation QualityLevel": "quality",
    "TypeWine Type": "type",
    "AlcoholPercentage": "alcohol",
    "CountryCountry": "country",
    "Established YearYear": "established",
    "Distinct Logo": "logo",
}


def to_model_maker(src: pathlib.Path, dst: pathlib.Path) -> dict[str, int]:
    """Export Roboflow -> formato Model Maker (images/ + labels.json), con l'id 0 riservato allo sfondo."""
    coco = json.loads((src / "_annotations.coco.json").read_text())
    names = {c["id"]: c["name"] for c in coco["categories"]}
    ours = list(CLASSES.values())
    remap = {cid: ours.index(CLASSES[n]) + 1 for cid, n in names.items() if n in CLASSES}
    (dst / "images").mkdir(parents=True)
    for img in coco["images"]:
        shutil.copy(src / img["file_name"], dst / "images" / img["file_name"])
    anns = [
        dict(a, category_id=remap[a["category_id"]])
        for a in coco["annotations"]
        if a["category_id"] in remap and a.get("bbox") and a["bbox"][2] > 1 and a["bbox"][3] > 1
    ]
    out = {
        "images": coco["images"],
        "annotations": anns,
        "categories": [{"id": 0, "name": "background"}] + [{"id": i + 1, "name": n} for i, n in enumerate(ours)],
    }
    (dst / "labels.json").write_text(json.dumps(out))
    counts = {n: 0 for n in ours}
    for a in anns:
        counts[ours[a["category_id"] - 1]] += 1
    return counts


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", required=True, type=pathlib.Path, help="cartella dell'export COCO (train/, valid/, test/)")
    ap.add_argument("--epochs", type=int, default=40)
    ap.add_argument("--batch", type=int, default=16)
    ap.add_argument("--quant", choices=["float16", "qat"], default="float16", help="quantizzazione del modello esportato")
    ap.add_argument("--qat-epochs", type=int, default=8)
    ap.add_argument("--model", choices=["mobilenet_multi_avg", "mobilenet_multi_avg_i384", "mobilenet_v2"], default="mobilenet_multi_avg_i384")
    ap.add_argument("--work", type=pathlib.Path, help="cartella di lavoro (default: temporanea)")
    ap.add_argument("--qat-only", action="store_true",
                    help="riparte dal modello float già addestrato in --work/export/float_ckpt ed esporta solo il modello quantizzato")
    ap.add_argument("--out", type=pathlib.Path, default=OUT)
    args = ap.parse_args()

    from mediapipe_model_maker import object_detector

    work = args.work or pathlib.Path(tempfile.mkdtemp(prefix="label-fields-"))
    work.mkdir(parents=True, exist_ok=True)
    print(f"cartella di lavoro: {work}", flush=True)
    data = {}
    for split, folder in SPLITS.items():
        src = args.data / folder
        if not src.is_dir():
            continue
        dst = work / split
        if not (args.qat_only and (dst / "labels.json").exists()):
            if dst.exists():
                shutil.rmtree(dst)
            print(f"{split}: {to_model_maker(src, dst)}", flush=True)
        data[split] = object_detector.Dataset.from_coco_folder(str(dst), cache_dir=str(work / f"cache-{split}"))

    spec = {
        "mobilenet_multi_avg": object_detector.SupportedModels.MOBILENET_MULTI_AVG,
        "mobilenet_multi_avg_i384": object_detector.SupportedModels.MOBILENET_MULTI_AVG_I384,
        "mobilenet_v2": object_detector.SupportedModels.MOBILENET_V2,
    }[args.model]
    options = object_detector.ObjectDetectorOptions(
        supported_model=spec,
        # Con --qat-only si addestra 1 epoca solo per costruire il modello, in una cartella a parte:
        # create() salva il suo checkpoint e sovrascriverebbe quello buono.
        hparams=object_detector.HParams(
            epochs=1 if args.qat_only else args.epochs, batch_size=args.batch,
            export_dir=str(work / ("export-qat" if args.qat_only else "export")),
        ),
    )
    model = object_detector.ObjectDetector.create(train_data=data["train"], validation_data=data["validation"], options=options)
    test = data.get("test", data["validation"])

    if args.qat_only:
        for f in (work / "export").glob("float_ckpt.*"):
            shutil.copy(f, work / "export-qat" / f.name)
        model.restore_float_ckpt()
        _, m = model.evaluate(test, batch_size=args.batch)
        print(f"float (ripreso): mAP {m['AP']:.3f}  AP50 {m['AP50']:.3f}", flush=True)
    else:
        loss, m = model.evaluate(test, batch_size=args.batch)
        print(f"float: mAP {m['AP']:.3f}  AP50 {m['AP50']:.3f}  loss {loss}", flush=True)
        model.export_model("label_fields_float.tflite")

    if args.quant == "qat":
        # Int8 con addestramento (QAT): solo per le architetture che lo supportano (non mobilenet_multi_avg_i384).
        model.quantization_aware_training(
            data["train"], data["validation"],
            qat_hparams=object_detector.QATHParams(learning_rate=0.3, batch_size=args.batch, epochs=args.qat_epochs, decay_steps=6),
        )
        _, q = model.evaluate(test, batch_size=args.batch)
        print(f"int8:  mAP {q['AP']:.3f}  AP50 {q['AP50']:.3f}", flush=True)
        model.export_model("label_fields.tflite")
    else:
        # Float16 dopo l'addestramento: metà dimensione, stessa precisione.
        from mediapipe_model_maker import quantization
        model.export_model("label_fields.tflite", quantization_config=quantization.QuantizationConfig.for_float16())

    exported = work / ("export-qat" if args.qat_only else "export") / "label_fields.tflite"
    args.out.write_bytes(exported.read_bytes())
    print(f"scritto {args.out} ({args.out.stat().st_size / 1e6:.1f} MB)", flush=True)


if __name__ == "__main__":
    main()
