"""
The vitamin, mineral and other nutrient columns of the food tables, shared by indb_to_tsv.py, usda_to_tsv.py and ifct_to_tsv.py.

Every column is a nutrient id of the app (see DefaultNutrients in Nutrients.kt) and holds the amount in 100 g in the unit written
here. micro.tsv, micro-indb.tsv and micro-usda.tsv all have exactly these columns, in this order.
"""

# (id, name, unit, group, daily target or 0)   group: vitamin, mineral or compound
NUTRIENTS = [
    # the starters (they were the only ones before)
    ("vit-a", "Vitamin A", "µg", "vitamin", 900), ("vit-c", "Vitamin C", "mg", "vitamin", 90), ("vit-d", "Vitamin D", "µg", "vitamin", 20),
    ("vit-e", "Vitamin E", "mg", "vitamin", 15), ("vit-k", "Vitamin K", "µg", "vitamin", 120),
    ("vit-b1", "Vitamin B1 (thiamin)", "mg", "vitamin", 1.2), ("vit-b2", "Vitamin B2 (riboflavin)", "mg", "vitamin", 1.3),
    ("vit-b3", "Vitamin B3 (niacin)", "mg", "vitamin", 16), ("vit-b5", "Vitamin B5 (pantothenic acid)", "mg", "vitamin", 5),
    ("vit-b6", "Vitamin B6", "mg", "vitamin", 1.7), ("vit-b9", "Vitamin B9 (folate)", "µg", "vitamin", 400),
    ("vit-b12", "Vitamin B12", "µg", "vitamin", 2.4), ("choline", "Choline", "mg", "vitamin", 550),
    ("calcium", "Calcium", "mg", "mineral", 1300), ("iron", "Iron", "mg", "mineral", 18), ("magnesium", "Magnesium", "mg", "mineral", 420),
    ("phosphorus", "Phosphorus", "mg", "mineral", 1250), ("potassium", "Potassium", "mg", "mineral", 4700), ("zinc", "Zinc", "mg", "mineral", 11),
    ("copper", "Copper", "mg", "mineral", 0.9), ("manganese", "Manganese", "mg", "mineral", 2.3), ("selenium", "Selenium", "µg", "mineral", 55),
    ("vit-b7", "Vitamin B7 (biotin)", "µg", "vitamin", 30),
    # vitamin forms and carotenoids
    ("retinol", "Retinol", "µg", "vitamin", 0), ("beta-carotene", "Beta-carotene", "µg", "vitamin", 0), ("alpha-carotene", "Alpha-carotene", "µg", "vitamin", 0),
    ("gamma-carotene", "Gamma-carotene", "µg", "vitamin", 0), ("beta-cryptoxanthin", "Beta-cryptoxanthin", "µg", "vitamin", 0),
    ("lycopene", "Lycopene", "µg", "vitamin", 0), ("lutein", "Lutein", "µg", "vitamin", 0), ("zeaxanthin", "Zeaxanthin", "µg", "vitamin", 0),
    ("lutein-zeaxanthin", "Lutein + zeaxanthin", "µg", "vitamin", 0), ("carotenoids", "Carotenoids (total)", "µg", "vitamin", 0),
    ("vit-d2", "Vitamin D2 (ergocalciferol)", "µg", "vitamin", 0), ("vit-d3", "Vitamin D3 (cholecalciferol)", "µg", "vitamin", 0),
    ("vit-d-25oh", "25-hydroxy vitamin D3", "µg", "vitamin", 0),
    ("tocopherol-beta", "Beta-tocopherol", "mg", "vitamin", 0), ("tocopherol-gamma", "Gamma-tocopherol", "mg", "vitamin", 0),
    ("tocopherol-delta", "Delta-tocopherol", "mg", "vitamin", 0), ("tocotrienol-alpha", "Alpha-tocotrienol", "mg", "vitamin", 0),
    ("tocotrienol-beta", "Beta-tocotrienol", "mg", "vitamin", 0), ("tocotrienol-gamma", "Gamma-tocotrienol", "mg", "vitamin", 0),
    ("tocotrienol-delta", "Delta-tocotrienol", "mg", "vitamin", 0), ("vit-e-added", "Vitamin E added (fortified)", "mg", "vitamin", 0),
    ("vit-k1", "Vitamin K1 (phylloquinone)", "µg", "vitamin", 0), ("vit-k2", "Vitamin K2 (menaquinones)", "µg", "vitamin", 0),
    ("vit-k-dihydro", "Dihydrophylloquinone", "µg", "vitamin", 0),
    ("folate-dfe", "Folate (dietary folate equivalents)", "µg", "vitamin", 0), ("folate-food", "Folate from food", "µg", "vitamin", 0),
    ("folic-acid", "Folic acid", "µg", "vitamin", 0), ("vit-b12-added", "Vitamin B12 added (fortified)", "µg", "vitamin", 0),
    # more minerals
    ("fluoride", "Fluoride", "µg", "mineral", 0), ("chromium", "Chromium", "µg", "mineral", 35), ("molybdenum", "Molybdenum", "µg", "mineral", 45),
    ("cobalt", "Cobalt", "µg", "mineral", 0), ("lithium", "Lithium", "µg", "mineral", 0), ("nickel", "Nickel", "µg", "mineral", 0),
    ("aluminium", "Aluminium", "µg", "mineral", 0), ("arsenic", "Arsenic", "µg", "mineral", 0), ("cadmium", "Cadmium", "µg", "mineral", 0),
    ("lead", "Lead", "µg", "mineral", 0), ("mercury", "Mercury", "µg", "mineral", 0),
    # other compounds
    ("cholesterol", "Cholesterol", "mg", "compound", 0), ("caffeine", "Caffeine", "mg", "compound", 0), ("theobromine", "Theobromine", "mg", "compound", 0),
    ("alcohol", "Alcohol", "g", "compound", 0), ("betaine", "Betaine", "mg", "compound", 0), ("phytosterols", "Phytosterols", "mg", "compound", 0),
    ("campesterol", "Campesterol", "mg", "compound", 0), ("stigmasterol", "Stigmasterol", "mg", "compound", 0), ("beta-sitosterol", "Beta-sitosterol", "mg", "compound", 0),
    ("epa", "EPA (omega-3)", "mg", "compound", 0), ("dha", "DHA (omega-3)", "mg", "compound", 0), ("dpa", "DPA (omega-3)", "mg", "compound", 0),
    ("ala", "ALA (omega-3)", "mg", "compound", 0),
    # only the Pakistan table gives it
    ("iodine", "Iodine", "µg", "mineral", 150),
]
IDS = [n[0] for n in NUTRIENTS]

# The most 100 g of food can plausibly hold, to catch a number in a source that is plainly a typing or unit mistake (a value over
# it is left out and listed). For the nutrients USDA measures, 3 times the largest value of USDA SR and FNDDS is used (see ceilings()).
HAND_CEILING = {"vit-b7": 500, "chromium": 2000, "molybdenum": 2000, "cobalt": 2000, "lithium": 5000, "nickel": 20000, "vit-d-25oh": 100, "vit-d2": 150, "iodine": 2000}


def sig(v, digits=4):
    """A number with at most `digits` significant digits, as short text ('' for zero or missing)."""
    if not v or v <= 0:
        return ""
    s = f"{v:.{digits}g}"
    if "e" in s:
        s = f"{v:.10f}".rstrip("0").rstrip(".")
    return s


def ceilings(usda_micro_path):
    """{nutrient id: the most a food can plausibly hold in 100 g}, from the USDA table written by usda_to_tsv.py and HAND_CEILING."""
    import csv

    rows = list(csv.reader(open(usda_micro_path, encoding="utf-8"), delimiter="\t"))
    head, top = rows[0], {}
    for r in rows[1:]:
        for i in range(1, min(len(head), len(r))):
            if r[i]:
                top[head[i]] = max(top.get(head[i], 0), float(r[i]))
    out = {k: v * 3 for k, v in top.items()}
    out.update(HAND_CEILING)
    return out


def drop_implausible(values, ceiling, dropped, fid):
    """values with every amount above its ceiling removed; what was removed is added to `dropped` as (food, nutrient, amount)."""
    out = {}
    for k, v in values.items():
        if k in ceiling and v > ceiling[k]:
            dropped.append((fid, k, v))
        else:
            out[k] = v
    return out
