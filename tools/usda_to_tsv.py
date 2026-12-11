#!/usr/bin/env python3
"""
Turns the USDA FoodData Central downloads into the app's food files:

  SR Legacy (7,793 foods, April 2018, the last release of the National Nutrient Database)  ->  ids "sr-<fdc_id>"
  FNDDS survey foods (5,432 cooked and mixed dishes, 2021-2023 release)                    ->  ids "fndds-<fdc_id>"

  app/src/main/assets/food/foods-usda.tsv   same columns as foods-indb.tsv
  app/src/main/assets/food/micro-usda.tsv   same header as micro.tsv

Usage:  python3 tools/usda_to_tsv.py <unzipped SR Legacy csv folder> <unzipped survey (FNDDS) csv folder>

FoodData Central data are in the public domain (CC0 1.0). Numbers are copied as they are, per 100 g. A food gets the first usable
household portion of the download (a cup, a slice, a piece ...) as its serving. Nothing is estimated here.
"""
import csv
import re
import sys
from fractions import Fraction
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from micro_columns import IDS as MICRO_IDS, sig

OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/food"
FOOD_HEAD = ["id", "en", "k", "p", "c", "f", "fi", "su", "na", "ml", "kind", "g", "an", "sa", "mu", "po", "aa", "cat", "ax", "cy", "src", "cu"]

# nutrient: (column used by the app, unit factor)
MACRO = {"k": "208", "p": "203", "f": "204", "c": "205", "fi": "291", "su": "269", "na": "307", "sa": "606", "mu": "645", "po": "646"}
MICRO = {
    "vit-a": "320", "vit-c": "401", "vit-d": "328", "vit-e": "323", "vit-k": "430", "vit-b1": "404", "vit-b2": "405", "vit-b3": "406",
    "vit-b5": "410", "vit-b6": "415", "vit-b9": "417", "vit-b12": "418", "choline": "421", "calcium": "301", "iron": "303",
    "magnesium": "304", "phosphorus": "305", "potassium": "306", "zinc": "309", "copper": "312", "manganese": "315", "selenium": "317",
}
# the other columns of micro_columns.py: id -> (USDA nutrient number, factor to the unit of the column)
MICRO_X = {
    "retinol": ("319", 1), "beta-carotene": ("321", 1), "alpha-carotene": ("322", 1), "beta-cryptoxanthin": ("334", 1), "lycopene": ("337", 1),
    "lutein-zeaxanthin": ("338", 1), "vit-d2": ("325", 1), "vit-d3": ("326", 1), "tocopherol-beta": ("341", 1), "tocopherol-gamma": ("342", 1),
    "tocopherol-delta": ("343", 1), "tocotrienol-alpha": ("344", 1), "tocotrienol-beta": ("345", 1), "tocotrienol-gamma": ("346", 1),
    "tocotrienol-delta": ("347", 1), "vit-e-added": ("573", 1), "vit-k1": ("430", 1), "vit-k2": ("428", 1), "vit-k-dihydro": ("429", 1),
    "folate-dfe": ("435", 1), "folate-food": ("432", 1), "folic-acid": ("431", 1), "vit-b12-added": ("578", 1), "fluoride": ("313", 1),
    "cholesterol": ("601", 1), "caffeine": ("262", 1), "theobromine": ("263", 1), "alcohol": ("221", 1), "betaine": ("454", 1),
    "phytosterols": ("636", 1), "campesterol": ("639", 1), "stigmasterol": ("638", 1), "beta-sitosterol": ("641", 1),
    "epa": ("629", 1000), "dha": ("621", 1000), "dpa": ("631", 1000), "ala": ("851", 1000),  # grams in USDA, milligrams here
}
FAT_G = {"sa", "mu", "po"}  # grams per 100 g already

SR_CAT = {
    "Dairy and Egg Products": "dairy", "Spices and Herbs": "spice", "Baby Foods": "pantry", "Fats and Oils": "oil",
    "Poultry Products": "meat", "Soups, Sauces, and Gravies": "sauce", "Sausages and Luncheon Meats": "meat",
    "Breakfast Cereals": "grain", "Fruits and Fruit Juices": "fruit", "Pork Products": "meat",
    "Vegetables and Vegetable Products": "veg", "Nut and Seed Products": "nut", "Beef Products": "meat", "Beverages": "drink",
    "Finfish and Shellfish Products": "fish", "Legumes and Legume Products": "legume", "Lamb, Veal, and Game Products": "meat",
    "Baked Products": "bakery", "Sweets": "sweet", "Cereal Grains and Pasta": "grain", "Fast Foods": "snack",
    "Meals, Entrees, and Side Dishes": "pantry", "Snacks": "snack", "American Indian/Alaska Native Foods": "pantry",
    "Restaurant Foods": "snack",
}
WWEIA = [
    (r"\b(egg|omelet)", "egg"), (r"\b(milk|yogurt|cheese|cream)", "dairy"), (r"\b(juice|coffee|tea|soda|water|beer|wine|liquor|cocktail|smoothie|milkshake|energy drink|sports drink|nutritional beverage|diet drink|fruit drink|drink)", "drink"),
    (r"\b(fish|shellfish|seafood)", "fish"), (r"\b(beef|pork|chicken|turkey|ham|bacon|sausage|lamb|veal|game|poultry|cold cut|meat|frankfurter|hot dog)", "meat"),
    (r"\b(bean|lentil|legume|tofu|soy)", "legume"), (r"\b(nut|seed|peanut)", "nut"),
    (r"\b(candy|cake|cookie|brownie|pie|ice cream|pudding|dessert|sweet|sugar|syrup|jelly|chocolate|gelatin|frozen|doughnut|pastry|cobbler)", "sweet"),
    (r"\b(rice|pasta|noodle|oatmeal|cereal|grain|oat|tortilla|corn)", "grain"), (r"\b(bread|roll|bagel|muffin|biscuit|pancake|waffle|cracker|bun)", "bakery"),
    (r"\b(fruit|apple|banana|citrus|berries|melon|grape)", "fruit"), (r"\b(vegetable|potato|salad|tomato|carrot|broccoli|greens|onion|cabbage)", "veg"),
    (r"\b(oil|butter|margarine|fat|lard)", "oil"), (r"\b(sauce|dressing|gravy|condiment|salsa|spread|soup)", "sauce"),
    (r"\b(pizza|sandwich|burger|chips|snack|fries|popcorn|pretzel|taco|burrito|wing|nugget)", "snack"),
]


def cat_for_fndds(desc):
    d = desc.lower()
    for pat, cat in WWEIA:
        if re.search(pat, d):
            return cat
    return "pantry"


def fmt(v, digits=2):
    if v is None or v == 0:
        return ""
    s = f"{v:.{digits}f}"
    # Only a decimal point makes trailing zeros removable: "250" must stay "250", "2.50" becomes "2.5".
    return s.rstrip("0").rstrip(".") if "." in s else s


def lead_number(text):
    m = re.match(r"\s*(\d+\s+\d+/\d+|\d+/\d+|\d+(?:\.\d+)?)", text)
    if not m:
        return 1.0
    s = m.group(1).split()
    try:
        return float(sum(Fraction(x) for x in s))
    except (ValueError, ZeroDivisionError):
        return 1.0


def kind_of(text):
    t = text.lower()
    if re.search(r"\bcup", t):
        return "cup"
    if re.search(r"\b(tbsp|tablespoon)", t):
        return "tbsp"
    if re.search(r"\bslice", t):
        return "slice"
    if re.search(r"\b(glass|fl oz|bottle|can)\b", t):
        return "glass"
    if re.search(r"\bbowl", t):
        return "bowl"
    if re.search(r"\b(serving|container|packet|plate|portion|sandwich|burger|pizza)", t):
        return "serving"
    return "unit"


def read(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def portions(folder, units):
    """The first usable portion of each food: (kind, grams for one)."""
    best = {}
    rows = sorted(read(folder / "food_portion.csv"), key=lambda r: (int(r["fdc_id"]), int(r["seq_num"] or 99)))
    for r in rows:
        fid = r["fdc_id"]
        if fid in best:
            continue
        gw = float(r["gram_weight"] or 0)
        if gw <= 0:
            continue
        text = r["portion_description"].strip() or (units.get(r["measure_unit_id"], "") + " " + r["modifier"]).strip()
        if not text or "not specified" in text.lower() or "nfs" in text.lower() and "container" not in text.lower():
            continue
        if r["portion_description"].strip():
            n = lead_number(r["portion_description"])
        else:
            n = float(r["amount"] or 1)
        grams = gw / n if n > 0 else gw
        if grams < 1 or grams > 1200:
            continue
        best[fid] = (kind_of(text), grams)
    return best


def amounts(folder, wanted, by_nbr):
    """{fdc_id: {nutrient_nbr: amount}} for the nutrients we use."""
    nutrients = {r["id"]: r["nutrient_nbr"] for r in read(folder / "nutrient.csv")}
    keep = set(MACRO.values()) | set(MICRO.values()) | {v[0] for v in MICRO_X.values()} | {"324", "2047", "2048", "957", "958"}
    out = {}
    with open(folder / "food_nutrient.csv", encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            nbr = r["nutrient_id"] if by_nbr else nutrients.get(r["nutrient_id"], "")
            if nbr not in keep:
                continue
            try:
                out.setdefault(r["fdc_id"], {})[nbr] = float(r["amount"])
            except ValueError:
                pass
    return out


def convert(folder, prefix, tag, micro_head, rows_out, micro_out):
    folder = Path(folder)
    units = {r["id"]: r["name"] for r in read(folder / "measure_unit.csv")}
    foods = read(folder / "food.csv")
    by_nbr = prefix == "fndds"
    amt = amounts(folder, None, by_nbr)
    port = portions(folder, units)
    if by_nbr:
        wweia = {r["wweia_food_category"]: r["wweia_food_category_description"] for r in read(folder / "wweia_food_category.csv")}
    else:
        sr_cat = {r["id"]: r["description"] for r in read(folder / "food_category.csv")}
    n = 0
    for fd in foods:
        fid = fd["fdc_id"]
        a = amt.get(fid, {})
        kcal = a.get("208") or a.get("957") or a.get("958") or 0
        name = re.sub(r"\s+", " ", fd["description"]).strip()
        if not name or kcal <= 0:
            continue
        if by_nbr:
            cat = cat_for_fndds(wweia.get(fd["food_category_id"], "") + " " + name)
        else:
            cat = SR_CAT.get(sr_cat.get(fd["food_category_id"], ""), "pantry")
            if cat == "fruit" and re.search(r"juice|nectar", name, re.I):
                cat = "drink"
            if cat == "dairy" and re.match(r"egg", name, re.I):
                cat = "egg"
        kind, grams = port.get(fid, ("", 0))
        row = {
            "id": f"{prefix}-{fid}", "en": name, "k": fmt(kcal, 0), "p": fmt(a.get("203", 0)), "c": fmt(a.get("205", 0)), "f": fmt(a.get("204", 0)),
            "fi": fmt(a.get("291", 0)), "su": fmt(a.get("269", 0)), "na": fmt(a.get("307", 0), 1),
            "ml": "1" if cat == "drink" else "", "kind": kind, "g": fmt(grams, 0) if kind else "", "an": "",
            "sa": fmt(a.get("606", 0)), "mu": fmt(a.get("645", 0)), "po": fmt(a.get("646", 0)), "aa": "", "cat": cat, "ax": "", "cy": "",
            "src": tag, "cu": "",
        }
        rows_out.append([row[k] for k in FOOD_HEAD])
        micro_out.append([f"{prefix}-{fid}"] + [sig(micro_value(a, k)) for k in micro_head[1:]])
        n += 1
    print(prefix, n, "foods")


def micro_value(a, key):
    """The amount of one column of micro_columns.py for one food (a = USDA nutrient number -> amount)."""
    if key in MICRO:
        v = a.get(MICRO[key], 0)
        if key == "vit-d" and not v:
            v = a.get("324", 0) / 40  # only international units given: 1 IU of vitamin D is 0.025 µg
        return v
    if key in MICRO_X:
        nbr, factor = MICRO_X[key]
        return a.get(nbr, 0) * factor
    return 0



if __name__ == "__main__":
    micro_head = ["id"] + MICRO_IDS
    rows, micro = [], []
    convert(sys.argv[1], "sr", "USDA SR", micro_head, rows, micro)
    convert(sys.argv[2], "fndds", "USDA FNDDS", micro_head, rows, micro)
    with open(OUT / "foods-usda.tsv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(FOOD_HEAD)
        w.writerows(rows)
    with open(OUT / "micro-usda.tsv", "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(micro_head)
        w.writerows(micro)
