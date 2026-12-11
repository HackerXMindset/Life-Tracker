#!/usr/bin/env python3
"""
Turns the Indian Nutrient Databank (INDB.xlsx, 1,014 recipes; Anuvaad Solutions / Jaacks et al., Curr Dev Nutr 2024)
into the app's food files:

  app/src/main/assets/food/foods-indb.tsv   same columns as foods.tsv, plus  src (source tag) and cu (cuisine)
  app/src/main/assets/food/micro-indb.tsv   the columns of tools/micro_columns.py

Usage:  python3 tools/indb_to_tsv.py path/to/INDB.xlsx
Needs:  pip install openpyxl

Numbers are copied from the databank as they are (per 100 g). Nothing is estimated here. A serving weight is the grams that
the databank's own per-serving energy stands for (unit_serving_energy_kcal / energy_kcal * 100).
"""
import csv
import re
import sys
from pathlib import Path

import openpyxl

sys.path.insert(0, str(Path(__file__).resolve().parent))
from micro_columns import IDS as MICRO_IDS, ceilings, drop_implausible, sig

OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/food"

FOOD_HEAD = ["id", "en", "k", "p", "c", "f", "fi", "su", "na", "ml", "kind", "g", "an", "sa", "mu", "po", "aa", "cat", "ax", "cy", "src", "cu"]

# The unit words of the databank, by what the app can count.
BOWL = {"bowl", "small bowl", "soup bowl", "curry bowl"}
CUP = {"cup", "tea cup"}
GLASS = {"glass", "tall glass"}
SLICE = {"slice", "large slice", "toasted slice"}
SPOON = {"tablespoon"}
# A whole plate or dish is "1 serving"; anything else (a roti, a cookie, a samosa) is "1 piece".
SERVING = {"plate", "dish", "jar", "portion", "souffle dish", "shallow dish", "casserole dish", "small mould", "mould", "pie dish"}

DRINK = re.compile(r"\b(tea|chai|coffee|shake|milkshake|juice|lassi|sharbat|sherbet|squash|buttermilk|chaas|cooler|lemonade|punch|smoothie|nimbu pani|kanji)\b", re.I)
SWEET = re.compile(r"\b(halwa|kheer|payasam|ladoo|laddu|burfi|barfi|gulab|jalebi|rasgulla|cake|cookie|biscuit|pudding|ice cream|pastry|tart|brownie|mousse|custard|sandesh|peda|rabri|shrikhand|kulfi|sweet|toffee|fudge|souffle|trifle|cheesecake|muffin|doughnut)\b", re.I)
SNACK = re.compile(r"\b(samosa|pakora|pakoda|bhaji|bhajia|cutlet|chaat|sandwich|tikki|kachori|vada|puff|patty|roll|burger|pizza|chips|nuggets|fries|kabab|kebab|spring roll)\b", re.I)


def unit_kind(unit):
    u = (unit or "").strip().lower()
    if u in BOWL:
        return "bowl"
    if u in CUP:
        return "cup"
    if u in GLASS:
        return "glass"
    if u in SLICE:
        return "slice"
    if u in SPOON:
        return "tbsp"
    if u in SERVING:
        return "serving"
    return "unit"


def category(name):
    if DRINK.search(name):
        return "drink"
    if SWEET.search(name):
        return "sweet"
    if SNACK.search(name):
        return "snack"
    return "indian"


def num(v):
    return float(v) if isinstance(v, (int, float)) else 0.0


def fmt(v, digits=2):
    if v is None or v == 0:
        return ""
    s = f"{v:.{digits}f}"
    # Only a decimal point makes trailing zeros removable: "250" must stay "250", "2.50" becomes "2.5".
    return s.rstrip("0").rstrip(".") if "." in s else s


def main(path):
    ws = openpyxl.load_workbook(path, read_only=True, data_only=True).worksheets[0]
    it = ws.iter_rows(values_only=True)
    head = next(it)
    rows = [dict(zip(head, r)) for r in it if r[0]]
    micro_head = ["id"] + MICRO_IDS

    foods, micro, dropped = [], [], []
    ceiling = ceilings(OUT / "micro-usda.tsv")
    for r in rows:
        code = str(r["food_code"]).strip()
        name = re.sub(r"\s+", " ", str(r["food_name"] or "")).strip()
        kcal = num(r["energy_kcal"])
        if not name or kcal <= 0:
            continue
        fid = "indb-" + code.lower()
        unit = (r["servings_unit"] or "").strip()
        serving_kcal = num(r["unit_serving_energy_kcal"])
        grams = serving_kcal / kcal * 100 if unit and serving_kcal > 0 else 0
        if grams < 1 or grams > 1200:
            unit, grams = "", 0
        cat = category(name)
        foods.append([
            fid, name, fmt(kcal, 0), fmt(num(r["protein_g"])), fmt(num(r["carb_g"])), fmt(num(r["fat_g"])),
            fmt(num(r["fibre_g"])), fmt(num(r["freesugar_g"])), fmt(num(r["sodium_mg"]), 1),
            "1" if cat == "drink" else "",
            unit_kind(unit) if unit else "", fmt(grams, 0) if unit else "",
            "", fmt(num(r["sfa_mg"]) / 1000), fmt(num(r["mufa_mg"]) / 1000), fmt(num(r["pufa_mg"]) / 1000),
            "", cat, "", "", "INDB", "in",
        ])
        # Vitamin D: only D3 (D2 in cooked dishes comes from plants and mushrooms and would make a plate of roti look like a source).
        values = {
            "vit-a": num(r["vita_ug"]), "vit-c": num(r["vitc_mg"]), "vit-d": num(r["vitd3_ug"]), "vit-e": num(r["vite_mg"]),
            "vit-k": num(r["vitk1_ug"]) + num(r["vitk2_ug"]), "vit-b1": num(r["vitb1_mg"]), "vit-b2": num(r["vitb2_mg"]),
            "vit-b3": num(r["vitb3_mg"]), "vit-b5": num(r["vitb5_mg"]), "vit-b6": num(r["vitb6_mg"]), "vit-b9": num(r["vitb9_ug"]),
            "calcium": num(r["calcium_mg"]), "iron": num(r["iron_mg"]), "magnesium": num(r["magnesium_mg"]),
            "phosphorus": num(r["phosphorus_mg"]), "potassium": num(r["potassium_mg"]), "zinc": num(r["zinc_mg"]),
            "copper": num(r["copper_mg"]), "manganese": num(r["manganese_mg"]), "selenium": num(r["selenium_ug"]),
            "vit-b7": num(r["vitb7_ug"]),
            # the rest of what the databank gives (chromium and molybdenum come in mg, the app keeps µg)
            "vit-d2": num(r["vitd2_ug"]), "vit-d3": num(r["vitd3_ug"]), "vit-k1": num(r["vitk1_ug"]), "vit-k2": num(r["vitk2_ug"]),
            "carotenoids": num(r["carotenoids_ug"]), "cholesterol": num(r["cholesterol_mg"]),
            "chromium": num(r["chromium_mg"]) * 1000, "molybdenum": num(r["molybdenum_mg"]) * 1000,
        }
        values = drop_implausible(values, ceiling, dropped, fid)
        micro.append([fid] + [sig(values.get(k, 0)) for k in micro_head[1:]])

    with open(OUT / "foods-indb.tsv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(FOOD_HEAD)
        w.writerows(foods)
    with open(OUT / "micro-indb.tsv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(micro_head)
        w.writerows(micro)
    print(f"{len(foods)} foods written; left out as impossible: {[(a, b, round(c, 1)) for a, b, c in dropped]}")


if __name__ == "__main__":
    main(sys.argv[1])
