#!/usr/bin/env python3
"""
Costruisce core/recognition/src/main/assets/producers.json dai vini di Open Food Facts.

Fonte: export parquet di Open Food Facts (https://huggingface.co/datasets/openfoodfacts/product-database),
licenza Open Database License (ODbL) 1.0: il file prodotto resta sotto ODbL e va citata la fonte.

Si esegue a mano, non durante la build:

    uv run --with duckdb scripts/producers/build_producers.py            # legge il parquet remoto (solo le colonne utili)
    uv run --with duckdb scripts/producers/build_producers.py --parquet off_wines.parquet

Si aggiungono le aziende del vino di Wikidata (licenza CC0): cantine e aziende con settore o prodotto "vino".

Il campo usato di Open Food Facts è `brands`: per i vini è quasi sempre il produttore, a volte il nome del vino o il marchio
di un supermercato. Si tolgono le forme societarie, i marchi della grande distribuzione, le parole generiche
e i nomi uguali a una denominazione o a un vitigno dei nostri dizionari.
"""
import argparse
import collections
import json
import pathlib
import random
import re
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "core/recognition/src/main/assets"
REMOTE = "https://huggingface.co/datasets/openfoodfacts/product-database/resolve/main/food.parquet"
WIKIDATA = "https://query.wikidata.org/sparql"
# Cantine (Q156362 e sottoclassi), aziende del settore vino o che producono vino. Etichetta in italiano, se no in inglese.
WIKIDATA_QUERY = """
SELECT DISTINCT ?w ?name ?it WHERE {
  { ?w wdt:P31/wdt:P279* wd:Q156362 }
  UNION { ?w wdt:P452 ?ind . VALUES ?ind { wd:Q282 wd:Q1067089 wd:Q10856 wd:Q2207288 } }
  UNION { ?w wdt:P1056 wd:Q282 }
  OPTIONAL { ?w rdfs:label ?l_it FILTER(lang(?l_it) = "it") }
  OPTIONAL { ?w rdfs:label ?l_en FILTER(lang(?l_en) = "en") }
  BIND(COALESCE(?l_it, ?l_en) AS ?name)
  FILTER(BOUND(?name))
  BIND(EXISTS { ?w wdt:P17 wd:Q38 } AS ?it)
}
"""

# Uguale a WineDictionary.producerKey (Dictionary.kt): le chiavi devono coincidere.
LEGAL_FORM = re.compile(
    r"\b(?:az(?:ienda)?\.? ?agr(?:icola|aria)?\.?|soc(?:ieta)?\.? ?agr(?:icola)?\.?|s\.?r\.?l\.?|s\.?p\.?a\.?|"
    r"s\.?s\.?|s\.?a\.?s\.?|s\.?n\.?c\.?|gmbh|ltd|inc|sarl|sas|scea|earl|gaec)(?=\s|$|[,.])\.?"
)

# Grande distribuzione e loro marchi: non sono produttori.
RETAILERS = {
    "carrefour", "carrefour bio", "carrefour selection", "reflets de france", "auchan", "lidl", "aldi", "coop", "conad",
    "esselunga", "eurospin", "tesco", "tesco finest", "sainsbury's", "taste the difference", "marks & spencer", "m&s",
    "leclerc", "e.leclerc", "intermarche", "casino", "monoprix", "franprix", "super u", "u", "systeme u", "cora",
    "match", "spar", "despar", "pam", "penny", "penny market", "md", "lidl deluxe", "deluxe", "aldi specially selected",
    "specially selected", "waitrose", "morrisons", "asda", "co-op", "the co-operative", "mercadona", "hacendado",
    "dia", "el corte ingles", "rewe", "edeka", "netto", "kaufland", "jumbo", "albert heijn", "ah", "delhaize",
    "colruyt", "migros", "lidl italia", "iper", "bennet", "tigros", "crai", "sigma", "carrefour extra", "nicolas",
    "vinatis", "cdiscount", "amazon", "la vinicola", "cave", "cellier des dauphins", "selection", "premium", "bio",
}

# Parole che da sole non identificano un produttore.
GENERIC = {
    "vin", "vino", "wine", "vins", "vini", "wines", "rouge", "rosso", "blanc", "bianco", "rose", "rosato", "red", "white",
    "champagne", "prosecco", "cava", "bordeaux", "bourgogne", "chianti", "doc", "docg", "igt", "aoc", "aop", "igp",
    "sans marque", "no brand", "unknown", "inconnu", "generic", "divers", "autre", "other", "maison", "domaine",
    "chateau", "cantina", "cantine", "tenuta", "bodega", "bodegas", "weingut", "castello", "fattoria", "podere",
    "vignerons", "cave cooperative", "cooperative", "les vignerons", "grand vin", "cuvee", "reserve", "riserva",
}

# Nomi di una parola che sono parole comuni, toponimi del vino o tipi di azienda, non produttori.
STOPWORDS = {
    "delle", "della", "dello", "degli", "dei", "del", "vale", "valle", "baglio", "masseria", "cascina", "villa", "vigne",
    "vigna", "vigneti", "terre", "colli", "poggio", "borgo", "casa", "corte", "castel", "torre", "monte", "rocca",
    "tenute", "cantine", "vini", "vinicola", "enoteca", "selezione", "classico", "superiore", "riserva", "gran",
    "grand", "cru", "clos", "mas", "quinta", "finca", "hacienda", "estate", "vineyards", "winery", "cellars", "family",
    "famiglia", "fratelli", "marchesi", "conti", "principe", "duca", "barone", "nobile", "antica", "vecchia", "nuova",
    "italia", "italy", "france", "espana", "spain", "sicilia", "toscana", "piemonte", "veneto", "puglia", "sardegna",
}
# Voci di Wikidata che descrivono un territorio o un settore, non un'azienda.
NOT_A_COMPANY = re.compile(r"^(viticoltura|vitivinicoltura|vinicoltura|viticulture|winemaking|wine (?:industry|region)|vino |vini )")

MIN_KEY = 4  # come MIN_PRODUCER_KEY in Dictionary.kt


def normalize(s: str) -> str:
    s = unicodedata.normalize("NFD", s)
    s = "".join(c for c in s if unicodedata.category(c) != "Mn")
    s = re.sub(r"[’‘`´]", "'", s).lower()
    return re.sub(r"\s+", " ", s).strip()


def producer_key(name: str) -> str:
    k = LEGAL_FORM.sub(" ", normalize(name))
    return re.sub(r"\s+", " ", k).strip().strip(",.- ")


def nice_case(variants: collections.Counter) -> str:
    """La grafia più frequente, preferendo quella con maiuscole e minuscole a quella tutta maiuscola."""
    mixed = [(n, c) for n, c in variants.items() if any(ch.islower() for ch in n) and any(ch.isupper() for ch in n)]
    pool = mixed or list(variants.items())
    return max(pool, key=lambda nc: nc[1])[0].strip()


def load_reserved() -> set[str]:
    """Denominazioni e vitigni, interi e parola per parola ("Amarone", "Valdobbiadene" non sono produttori)."""
    den = json.loads((ASSETS / "denominations.json").read_text())["denominations"]
    gr = json.loads((ASSETS / "grapes.json").read_text())["grapes"]
    names = {normalize(d["name"]) for d in den} | {normalize(g["name"]) for g in gr}
    words = {w for n in names for w in re.split(r"[ '\-]", n) if len(w) >= 4}
    return names | words


def acceptable(key: str, reserved: set[str]) -> bool:
    if len(key) < MIN_KEY or key in RETAILERS or key in GENERIC or key in reserved or key in STOPWORDS:
        return False
    if NOT_A_COMPANY.match(key) or not re.search(r"[a-z]{3}", key):
        return False
    return True


def fetch(parquet: str | None) -> list[tuple[str, str, list[str]]]:
    import duckdb

    c = duckdb.connect()
    if parquet is None:
        c.sql("INSTALL httpfs; LOAD httpfs")
        source = REMOTE
    else:
        source = parquet
    rows = c.sql(
        f"""select code, brands, countries_tags from '{source}'
            where list_contains(categories_tags, 'en:wines') and brands is not null and trim(brands) <> ''"""
    ).fetchall()
    return [(code, brands, countries or []) for code, brands, countries in rows]


def fetch_wikidata() -> list[tuple[str, bool]]:
    import csv
    import io
    import urllib.parse
    import urllib.request

    req = urllib.request.Request(
        WIKIDATA + "?" + urllib.parse.urlencode({"query": WIKIDATA_QUERY}),
        headers={"Accept": "text/csv", "User-Agent": "chevino-build-script/0.1"},
    )
    with urllib.request.urlopen(req, timeout=120) as r:
        rows = list(csv.DictReader(io.StringIO(r.read().decode())))
    # Le etichette senza nome vero sono l'id ("Q123456").
    return [(row["name"], row["it"] == "true") for row in rows if not re.fullmatch(r"Q\d+", row["name"])]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--parquet", help="parquet locale (anche solo i vini), invece di quello remoto")
    ap.add_argument("--min-products", type=int, default=1, help="minimo di prodotti diversi per tenere un produttore")
    ap.add_argument("--out", default=str(ASSETS / "producers.json"))
    ap.add_argument("--no-wikidata", action="store_true", help="solo Open Food Facts")
    ap.add_argument("--dry-run", action="store_true", help="stampa la copertura senza scrivere il file")
    args = ap.parse_args()

    reserved = load_reserved()
    rows = fetch(args.parquet)

    variants: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    products: dict[str, set[str]] = collections.defaultdict(set)
    italian: set[str] = set()
    for code, brands, countries in rows:
        # Il primo marchio è di solito il produttore; gli altri sono spesso linee o distributori.
        brand = brands.split(",")[0].strip()
        key = producer_key(brand)
        if not acceptable(key, reserved):
            continue
        variants[key][brand] += 1
        products[key].add(code)
        if "en:italy" in countries:
            italian.add(key)

    kept = {k for k, codes in products.items() if len(codes) >= args.min_products}
    off_count = len(kept)

    wikidata = [] if args.no_wikidata else fetch_wikidata()
    for name, is_italian in wikidata:
        # "Cantina X (azienda)": la parentesi di Wikidata non fa parte del nome.
        name = re.sub(r"\s*\(.*?\)\s*$", "", name).strip()
        key = producer_key(name)
        if not acceptable(key, reserved):
            continue
        variants[key][name] += 1
        kept.add(key)
        if is_italian:
            italian.add(key)
    producers = sorted(({"name": nice_case(variants[k])} for k in kept), key=lambda p: normalize(p["name"]))

    print(f"vini con marchio: {len(rows)} -> produttori da Open Food Facts: {off_count}")
    print(f"aziende da Wikidata: {len(wikidata)}")
    print(f"produttori tenuti: {len(producers)} (venduti in Italia: {len(kept & italian)})")
    random.seed(1)
    sample = random.sample(sorted(kept & italian), min(40, len(kept & italian)))
    print("campione italiano:", ", ".join(nice_case(variants[k]) for k in sample))

    if not args.dry_run:
        out = {"version": 1, "source": "Open Food Facts (ODbL 1.0) e Wikidata (CC0)", "producers": producers}
        pathlib.Path(args.out).write_text(json.dumps(out, ensure_ascii=False, indent=0) + "\n")
        print(f"scritto {args.out}")


if __name__ == "__main__":
    main()
