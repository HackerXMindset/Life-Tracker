#!/usr/bin/env python3
"""
Builds tools/nutrients-extra.tsv: every nutrient the food tables give that is not one of the 75 listed by hand in micro_columns.py
(amino acids, fatty acids by chain, sugars and starch, organic acids, polyphenols and the rest). Run it once when the sources change;
the file is committed. Kotlin's NutrientCatalog.kt is made from it by make_kotlin_catalog.py.

Usage:  python3 tools/make_catalog.py <USDA SR csv folder> <ifct2017/compositions folder>
Columns of the file: id, name, unit, group, usda (nutrient number or empty), ifct (column code or empty)
"""
import csv
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from micro_columns import HAND, MICRO_USDA_NBR, MICRO_IFCT_CODE  # noqa: E402

OUT = Path(__file__).resolve().parent / "nutrients-extra.tsv"

# USDA nutrients that are already a column of the app's food tables (calories, protein, fat, carbs, fibre, sugar, sodium, fat types), or a
# repeat of another number (energy in kJ, vitamin A and D in international units, folate and ash sums)
SKIP_USDA = {"203", "204", "205", "208", "268", "269", "291", "307", "606", "645", "646", "318", "324", "957", "958", "2047", "2048"}
# IFCT columns that are already a column, or a sum of other columns written out one by one
SKIP_IFCT = {"code", "name", "scie", "lang", "grup", "regn", "tags", "enerc", "protcnt", "fatce", "choavldf", "cho", "fibtg", "fasat", "fams", "fapu",
             "vit", "vitb", "vitd", "vitk", "vita", "tocph", "toctr", "amiace", "amiacce", "amiacne", "amiac", "orgac", "fauns", "faess", "facn3", "facn6",
             "facn9", "facn5", "facn7", "facis", "olsac", "phystr", "mnrleq", "mnrlet", "mnrlpet", "mnrlnet", "mnrltx", "carot", "xantp", "cartbeq", "vite"}
# IFCT column -> USDA nutrient number, where both tables give the same thing
SAME = {
    "starch": "209", "sucs": "210", "glus": "211", "frus": "212", "lactose": "213", "mals": "214",
    "thr": "502", "trp": "501", "ile": "503", "leu": "504", "lys": "505", "met": "506", "cys": "507", "phe": "508", "tyr": "509", "val": "510",
    "arg": "511", "his": "512", "ala": "513", "asp": "514", "glu": "515", "gly": "516", "pro": "517", "ser": "518",
    "f4d0": "607", "f6d0": "608", "f8d0": "609", "f10d0": "610", "f12d0": "611", "f14d0": "612", "f15d0": "652", "f16d0": "613", "f18d0": "614",
    "f20d0": "615", "f22d0": "624", "f24d0": "654", "f14d1cn5": "625", "f16d1cn7": "626", "f18d1cn9": "617", "f18d1tn9": "663", "f20d1cn9": "628",
    "f22d1cn9": "630", "f24d1cn9": "671", "f18d2cn6": "675", "f20d2n6": "672", "f20d3n6": "689", "f20d4n6": "620", "fatrn": "605", "water": "255", "ash": "207",
}
COMMON = {
    "4:0": "Butyric", "6:0": "Caproic", "8:0": "Caprylic", "10:0": "Capric", "11:0": "Undecanoic", "12:0": "Lauric", "13:0": "Tridecanoic",
    "14:0": "Myristic", "15:0": "Pentadecanoic", "16:0": "Palmitic", "17:0": "Margaric", "18:0": "Stearic", "20:0": "Arachidic", "22:0": "Behenic",
    "24:0": "Lignoceric", "14:1": "Myristoleic", "16:1": "Palmitoleic", "18:1": "Oleic", "20:1": "Gadoleic", "22:1": "Erucic", "24:1": "Nervonic",
    "18:2": "Linoleic", "18:3": "Linolenic", "20:4": "Arachidonic", "20:5": "EPA", "22:5": "DPA", "22:6": "DHA",
}
KIND = {"SFA": "Saturated", "MUFA": "Monounsaturated", "PUFA": "Polyunsaturated", "TFA": "Trans"}
FACTOR = {"g": 1, "mg": 1000, "µg": 1_000_000}


def slug(s):
    return re.sub(r"-+", "-", re.sub(r"[^a-z0-9]+", "-", s.lower())).strip("-")


def usda_entry(nbr, name, unit):
    """(id, name, app unit, group) for a USDA nutrient."""
    n = int(float(nbr))
    if 501 <= n <= 521:
        return slug(name), name, "mg", "amino"
    if 209 <= n <= 214 or n == 287:
        return slug(name), name, "g", "sugar"
    if n in (255, 207):
        return slug(name), name, "g", "compound"
    if n == 221:
        return "alcohol", "Alcohol", "g", "compound"
    m = re.match(r"(SFA|MUFA|PUFA|TFA)\s+(\d+:\d+)(.*)", name)
    if m:
        kind, chain, rest = m.groups()
        rest = rest.strip()
        label = f"{COMMON[chain]} acid " if chain in COMMON and kind != "TFA" else f"{KIND[kind]} fatty acid "
        return f"{kind.lower()}-" + slug(f"{chain} {rest}"), (label + chain + (" " + rest if rest else "")).strip(), "mg", "fat"
    if name.startswith("Fatty acids, total"):
        return slug(name.replace("Fatty acids, total", "fat")), name.replace("Fatty acids, total", "Total").replace("trans-monoenoic", "trans monoenoic").replace("trans-polyenoic", "trans polyenoic").strip() + " fatty acids", "mg", "fat"
    if n >= 605 and n <= 859:
        return slug(name), name, "mg", "fat"
    return slug(name), name, ("g" if unit == "G" else "mg" if unit == "MG" else "µg"), "compound"


def ifct_entry(code, name, rep):
    unit = {"g": "g", "mg": "mg", "ug": "µg", "ng": "µg"}.get(rep["unit"], "mg")
    if re.match(r"f\d", code):
        group = "fat"
    elif code in ("his", "ile", "leu", "lys", "met", "cys", "phe", "thr", "trp", "val", "ala", "arg", "asp", "glu", "gly", "pro", "ser", "tyr"):
        group = "amino"
    elif code in ("starch", "frus", "glus", "sucs", "mals", "fsugar", "lactose", "rafs", "stas", "vers", "ajgs", "fibins", "fibsol"):
        group = "sugar"
    elif code in ("oxalt", "oxals", "oxali", "caconac", "citac", "fumac", "malac", "quinac", "sucac", "tarac"):
        group = "acid"
    elif code in ("water", "ash"):
        group = "compound"
    else:
        group = "plant"
    return slug(name), name, unit, group


def main(usda_dir, ifct_dir):
    taken = {h[0] for h in HAND}
    rows = {}
    usda_nutrient = {}
    for r in csv.DictReader(open(Path(usda_dir) / "nutrient.csv", encoding="utf-8")):
        usda_nutrient[r["nutrient_nbr"]] = r
    # the USDA nutrients that have data (the ones the converters read), minus those already a column
    have = set()
    with open(Path(usda_dir) / "food_nutrient.csv", encoding="utf-8", newline="") as f:
        by_id = {r["id"]: r["nutrient_nbr"] for r in usda_nutrient.values()}
        for r in csv.DictReader(f):
            try:
                if float(r["amount"]) > 0:
                    have.add(by_id.get(r["nutrient_id"], ""))
            except ValueError:
                pass
    used_nbr = set(MICRO_USDA_NBR.values())
    for nbr in sorted(have, key=lambda x: float(x) if x else 0):
        if not nbr or nbr in SKIP_USDA or nbr in used_nbr:
            continue
        r = usda_nutrient[nbr]
        i, name, unit, group = usda_entry(nbr, r["name"], r["unit_name"])
        if i in taken or i in rows:
            print("clash", i, nbr, file=sys.stderr)
            continue
        rows[i] = [i, name, unit, group, nbr, ""]
    by_nbr = {v[4]: k for k, v in rows.items()}
    cols = list(csv.DictReader(open(Path(ifct_dir) / "columns/index.csv", encoding="utf-8")))
    rep = {r["code"]: r for r in csv.DictReader(open(Path(ifct_dir) / "representations/index.csv", encoding="utf-8"))}
    src = list(csv.DictReader(open(Path(ifct_dir) / "compositions/index.csv", encoding="utf-8")))
    used_code = set(MICRO_IFCT_CODE.values())
    for c in cols:
        code = c["code"]
        if code in SKIP_IFCT or code in used_code:
            continue
        if not any(float(s.get(code) or 0) > 0 for s in src if re.match(r"^-?[\d.eE+-]*$", s.get(code) or "")):
            continue
        if code in SAME and SAME[code] in by_nbr:
            rows[by_nbr[SAME[code]]][5] = code
            continue
        if code in SAME and SAME[code] in used_nbr:  # same as one of the 75 (e.g. the existing "ala")
            continue
        i, name, unit, group = ifct_entry(code, c["name"], rep.get(code, {"unit": "mg"}))
        if i in taken or i in rows:
            i = i + "-" + code
        rows[i] = [i, name, unit, group, "", code]
    with open(OUT, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(["id", "name", "unit", "group", "usda", "ifct"])
        w.writerows(rows.values())
    import collections
    print(len(rows), "nutrients;", dict(collections.Counter(r[3] for r in rows.values())))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
