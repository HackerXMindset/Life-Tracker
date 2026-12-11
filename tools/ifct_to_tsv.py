#!/usr/bin/env python3
"""
Fills the vitamin, mineral and other nutrient columns of the IFCT 2017 foods (ids ifct-<code>) in app/src/main/assets/food/micro.tsv
from the table of the Indian Food Composition Tables (National Institute of Nutrition, Hyderabad; github.com/ifct2017/compositions).
Rows of other foods in micro.tsv are kept (with the new columns empty). Every IFCT component that is a vitamin, mineral or one of the
other compounds of micro_columns.py is taken.

Usage:  python3 tools/ifct_to_tsv.py path/to/ifct2017/compositions/compositions/index.csv
"""
import csv
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from micro_columns import IDS, ceilings, drop_implausible, sig

OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/food"
MG, UG = 1000, 1_000_000  # the table has grams in 100 g

# column of the app: (IFCT code, factor)
DIRECT = {
    "vit-c": ("vitc", MG), "vit-e": ("vite", MG), "vit-b1": ("thia", MG), "vit-b2": ("ribf", MG), "vit-b3": ("nia", MG), "vit-b5": ("pantac", MG),
    "vit-b6": ("vitb6c", MG), "vit-b7": ("biot", UG), "vit-b9": ("folsum", UG),
    "calcium": ("ca", MG), "iron": ("fe", MG), "magnesium": ("mg", MG), "phosphorus": ("p", MG), "potassium": ("k", MG), "zinc": ("zn", MG),
    "copper": ("cu", MG), "manganese": ("mn", MG), "selenium": ("se", UG),
    "retinol": ("retol", UG), "beta-carotene": ("cartb", UG), "alpha-carotene": ("carta", UG), "gamma-carotene": ("cartg", UG),
    "beta-cryptoxanthin": ("crypxb", UG), "lycopene": ("lycpn", UG), "lutein": ("lutn", UG), "zeaxanthin": ("zea", UG), "carotenoids": ("cartoid", UG),
    "vit-d2": ("ergcal", UG), "vit-d3": ("chocal", UG), "vit-d-25oh": ("doh25", UG),
    "tocopherol-beta": ("tocphb", MG), "tocopherol-gamma": ("tocphg", MG), "tocopherol-delta": ("tocphd", MG),
    "tocotrienol-alpha": ("toctra", MG), "tocotrienol-beta": ("toctrb", MG), "tocotrienol-gamma": ("toctrg", MG), "tocotrienol-delta": ("toctrd", MG),
    "vit-k1": ("vitk1", UG), "vit-k2": ("vitk2", UG),
    "chromium": ("cr", UG), "molybdenum": ("mo", UG), "cobalt": ("co", UG), "lithium": ("li", UG), "nickel": ("ni", UG), "aluminium": ("al", UG),
    "arsenic": ("as", UG), "cadmium": ("cd", UG), "lead": ("pb", UG), "mercury": ("hg", UG),
    "cholesterol": ("cholc", MG), "phytosterols": ("phystr", MG), "campesterol": ("camt", MG), "stigmasterol": ("stgstr", MG), "beta-sitosterol": ("stostrb", MG),
    "epa": ("f20d5n3", MG), "dha": ("f22d6n3", MG), "dpa": ("f22d5n3", MG), "ala": ("f18d3n3", MG),
}
ANIMAL = {"Mushrooms", "Animal Meat", "Poultry", "Egg and Egg Products", "Marine Fish", "Fresh Water Fish and Shellfish", "Marine Shellfish", "Marine Mollusks", "Milk and Milk Products"}


def values(r):
    def g(code):
        try:
            return float(r.get(code) or 0)
        except ValueError:
            return 0.0

    v = {k: g(code) * f for k, (code, f) in DIRECT.items()}
    # Vitamin A in retinol activity equivalents: retinol + beta-carotene/12 + alpha-carotene/24 + beta-cryptoxanthin/24.
    v["vit-a"] = v["retinol"] + v["beta-carotene"] / 12 + v["alpha-carotene"] / 24 + v["beta-cryptoxanthin"] / 24
    # Vitamin D: D3, and D2 only for animal foods and mushrooms (the D2 of other plants would make a plate of roti look like a source).
    v["vit-d"] = v["vit-d3"] + (v["vit-d2"] if r["grup"] in ANIMAL else 0)
    v["vit-k"] = v["vit-k1"] + v["vit-k2"]
    v["lutein-zeaxanthin"] = v["lutein"] + v["zeaxanthin"]
    return v


SIGNATURE = ["calcium", "iron", "magnesium", "phosphorus", "potassium", "zinc"]


def fill_from_usda(kept):
    """
    The vitamins and minerals of the base list foods came from USDA SR Legacy, but not which SR food each one is. A base food whose six
    minerals are exactly those of one single SR food is that food: its empty columns are filled from the SR food. Returns how many.
    """
    rows = list(csv.reader(open(OUT / "micro-usda.tsv", encoding="utf-8"), delimiter="\t"))
    head = rows[0]
    col = {k: head.index(k) for k in IDS}
    by_sig = {}
    for r in rows[1:]:
        if not r[0].startswith("sr-"):
            continue
        sig6 = tuple(round(float(r[col[k]] or 0)) for k in SIGNATURE)
        by_sig.setdefault(sig6, []).append(r)
    filled = 0
    for row in kept:
        if not all(row[1 + IDS.index(k)] for k in SIGNATURE[:3]):
            continue
        sig6 = tuple(round(float(row[1 + IDS.index(k)] or 0)) for k in SIGNATURE)
        match = by_sig.get(sig6, [])
        if len(match) != 1:
            continue
        before = sum(1 for x in row[1:] if x)
        for i, k in enumerate(IDS):
            if not row[1 + i] and match[0][col[k]]:
                row[1 + i] = match[0][col[k]]
        filled += sum(1 for x in row[1:] if x) > before
    return filled


def main(path):
    src = {r["code"]: r for r in csv.DictReader(open(path, encoding="utf-8"))}
    head = ["id"] + IDS
    kept = []
    old = list(csv.reader(open(OUT / "micro.tsv", encoding="utf-8"), delimiter="\t"))
    old_head = old[0]
    for row in old[1:]:
        if row[0].startswith("ifct-"):
            continue
        by = {old_head[i]: row[i] for i in range(1, min(len(old_head), len(row)))}
        kept.append([row[0]] + [by.get(k, "") for k in IDS])
    print(fill_from_usda(kept), "base list foods filled from the USDA food they are")
    new, dropped = [], []
    ceiling = ceilings(OUT / "micro-usda.tsv")
    foods = [r[0] for r in csv.reader(open(OUT / "foods-ifct.tsv", encoding="utf-8"), delimiter="\t")][1:]
    for fid in foods:
        code = fid.removeprefix("ifct-")
        if code not in src:
            print("not in the table:", fid)
            continue
        v = drop_implausible(values(src[code]), ceiling, dropped, fid)
        new.append([fid] + [sig(v.get(k, 0)) for k in IDS])
    with open(OUT / "micro.tsv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(head)
        w.writerows(kept + new)
    print(len(kept), "other rows kept,", len(new), "IFCT rows written")
    summary = {}
    for _, k, _v in dropped:
        summary[k] = summary.get(k, 0) + 1
    print("left out as impossible (more than any food holds):", summary)


if __name__ == "__main__":
    main(sys.argv[1])
