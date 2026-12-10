#!/usr/bin/env python3
"""
Turns tools/pk-table.txt (the macro tables of the "Food Composition Table for Pakistan", 2001, typed in by hand from the scanned
book, 198 foods, per 100 g of edible portion) into app/src/main/assets/food/foods-pk.tsv.

Usage:  python3 tools/pk_to_tsv.py

A row is kept as the book prints it. It is left out only when the book's own numbers cannot agree: the energy it prints must be
within 25% of 4*protein + 4*carbohydrate + 9*fat (or within 15 kcal of it). The rows that fail are listed when this runs.
"""
import csv
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "app/src/main/assets/food/foods-pk.tsv"
HEAD = ["id", "en", "k", "p", "c", "f", "fi", "su", "na", "ml", "kind", "g", "an", "sa", "mu", "po", "aa", "cat", "ax", "cy", "src", "cu"]

# Rows the book prints inconsistently (found by the check below, looked at again on the scanned page): left out.
# 33 lentil cooked, 43 sunflower seed, 93 jaman, 131 cheese (paneer), 139 yogurt, 146 chicken meat: the energy and the macros do not
# agree on the page itself. 196 instant coffee: its macros add up to 47 g in 100 g.
DROP = {33, 43, 93, 131, 139, 146, 196}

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
    for s, n, why in left:
        print(f"  left out: {s} {n}: {why}")


if __name__ == "__main__":
    main()
