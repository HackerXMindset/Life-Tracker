#!/usr/bin/env python3
"""
Turns tools/pk-table.txt (the macro tables of the "Food Composition Table for Pakistan", 2001, typed in by hand from the scanned
book, 198 foods, per 100 g of edible portion) into app/src/main/assets/food/foods-pk.tsv.

Usage:  python3 tools/pk_to_tsv.py

A row is kept as the book prints it. It is left out only when the book's own numbers cannot agree: the energy it prints must be
within 25% of 4*protein + 4*carbohydrate + 9*fat (or within 15 kcal of it). The rows that fail are listed when this runs.
"""
import csv
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from micro_columns import IDS, ceilings, drop_implausible, sig  # noqa: E402

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "app/src/main/assets/food/foods-pk.tsv"
MICRO_OUT = HERE.parent / "app/src/main/assets/food/micro-pk.tsv"
HEAD = ["id", "en", "k", "p", "c", "f", "fi", "su", "na", "ml", "kind", "g", "an", "sa", "mu", "po", "aa", "cat", "ax", "cy", "src", "cu"]

# Rows the book prints inconsistently (found by the check below, looked at again on the scanned page). For 33 lentil cooked, 93 jaman and
# 131 cheese (paneer) the moisture, protein, fat, carbohydrate and ash add up to 100 g on the page, so only the printed energy is wrong
# (paneer prints 35 kcal); their energy is worked out from their own macros (4 x protein + 4 x carbohydrate + 9 x fat).
ENERGY_FROM_MACROS = {33, 93, 131}
# Left out: 43 sunflower seed, 139 yogurt, 146 chicken meat and 196 instant coffee. Their protein, fat, carbohydrate, moisture and ash do
# not add up to 100 g either (95, 94, 106 and 47 g), so there is no printed number to trust.
DROP = {43, 139, 146, 196}

# The English column says "Wheat bread" for six different breads; the Urdu column says which.
RENAME = {
    18: "Naan (Nan), wheat bread",
    19: "Chapati (Roti), wheat bread",
    20: "Paratha (Parata), wheat bread",
    21: "Puri, wheat bread",
    22: "Double roti (Bread), wheat",
    23: "Biscuit, wheat flour",
}
# Liquids, measured in ml.
LIQUID = {129, 133, 134, 135, 136, 193, 194, 195}


def fmt(v, digits=1):
    if v == 0:
        return ""
    s = f"{v:.{digits}f}"
    return s.rstrip("0").rstrip(".") if "." in s else s


# The micro pages of the book (tools/pk-micro.txt, typed in from the scan, 198 rows):
# serial|calcium mg|phosphorus mg|iron mg|zinc mg|iodine|thiamin mg|riboflavin mg|niacin mg|vitamin C mg|beta-carotene mcg|vitamin A RE|cholesterol mg
# "-" is not given. The iodine column says ppm but its numbers only make sense as ppb (micrograms in a kilo of food), which is a tenth of
# a microgram in 100 g (liver 15, cow milk 1.1, river fish 2 to 3). The vitamin A column often disagrees with the book's own
# beta-carotene column (about two thirds of the plant foods), so for plants vitamin A is worked out from the carotene (12 mcg = 1 RE, the
# way IFCT is read); the printed value is kept only for foods of animal origin, where retinol is in it and carotene cannot check it.
MICRO_FIELDS = ["calcium", "phosphorus", "iron", "zinc", "iodine", "vit-b1", "vit-b2", "vit-b3", "vit-c", "beta-carotene", "vit-a", "cholesterol"]
ANIMAL = {"dairy", "meat", "fish", "egg", "oil"}


def micro_rows(cats, kept, micro_head):
    ceiling = ceilings(HERE.parent / "app/src/main/assets/food/micro-usda.tsv")
    out, dropped = [], []
    for line in open(HERE / "pk-micro.txt", encoding="utf-8"):
        if not line.strip() or line.startswith("#"):
            continue
        r = line.rstrip("\n").split("|")
        serial = int(r[0])
        if serial not in kept:
            continue
        v = {k: (None if x == "-" else float(x)) for k, x in zip(MICRO_FIELDS, r[1:])}
        v = {k: x for k, x in v.items() if x}  # blank and zero are the same in the table
        if "iodine" in v:
            v["iodine"] /= 10
        if cats[serial] not in ANIMAL:
            v.pop("vit-a", None)
            if "beta-carotene" in v:
                v["vit-a"] = v["beta-carotene"] / 12
        v = drop_implausible(v, ceiling, dropped, f"pk-{serial}")
        out.append([f"pk-{serial}"] + [sig(v.get(k, 0)) for k in micro_head])
    return out, dropped


def main():
    rows, left = [], []
    for line in open(HERE / "pk-table.txt", encoding="utf-8"):
        if not line.strip() or line.startswith("#"):
            continue
        r = line.rstrip("\n").split("|")
        serial, cat, en, ur = int(r[0]), r[1], r[2].strip(), r[3].strip()
        kcal, _moist, p, f, c, fi, _ash = map(float, r[4:])
        atwater = 4 * p + 4 * c + 9 * f
        gap = abs(kcal - atwater)
        consistent = gap <= 15 or gap / max(kcal, atwater) <= 0.25
        if serial in ENERGY_FROM_MACROS:
            kcal = round(atwater)
            gap, consistent = 0, True
        if serial in DROP:
            left.append((serial, en, "dropped, see DROP"))
            continue
        if not consistent:
            left.append((serial, en, f"energy {kcal:g} vs {atwater:.0f} from macros"))
            continue
        name = RENAME.get(serial) or (f"{en} ({ur})" if ur and ur.lower() not in en.lower() else en)
        rows.append([
            f"pk-{serial}", name, fmt(kcal, 0), fmt(p), fmt(c), fmt(f), fmt(fi), "", "",
            "1" if serial in LIQUID else "", "", "", "", "", "", "", "", cat, "", "", "Pakistan FCT 2001", "pk",
        ])
    with open(OUT, "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh, delimiter="\t", lineterminator="\n")
        w.writerow(HEAD)
        w.writerows(rows)
    print(f"{len(rows)} foods written")
    cats = {int(r[0].removeprefix("pk-")): r[17] for r in rows}
    micro, dropped = micro_rows(cats, set(cats), IDS)
    with open(MICRO_OUT, "w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh, delimiter="\t", lineterminator="\n")
        w.writerow(["id"] + IDS)
        w.writerows(micro)
    print(f"{len(micro)} rows of vitamins and minerals written; left out as impossible: {dropped}")
    for s, n, why in left:
        print(f"  left out: {s} {n}: {why}")


if __name__ == "__main__":
    main()
