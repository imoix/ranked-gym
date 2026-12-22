#!/usr/bin/env python3
"""Deterministic alpha21 offline extension for the exact alpha20 USDA release."""
import argparse
from collections import defaultdict
from decimal import Decimal
from pathlib import Path
import hashlib
import json
import os
import tempfile
import zipfile

from build_catalog import BASE, DEFAULT_OUTPUT, SOURCE_SHA256, number, rows, sha256

MICRO = tuple((str(i), unit) for i, unit in [
    (1106, "UG"), (1162, "MG"), (1114, "UG"), (1109, "MG"), (1185, "UG"),
    (1165, "MG"), (1166, "MG"), (1167, "MG"), (1170, "MG"), (1175, "MG"),
    (1177, "UG"), (1178, "UG"),
    (1087, "MG"), (1089, "MG"), (1090, "MG"), (1091, "MG"), (1092, "MG"),
    (1093, "MG"), (1095, "MG"), (1098, "MG"), (1101, "MG"), (1103, "UG"),
    (1099, "UG"),
    (1079, "G"), (2000, "G"), (1258, "G"), (1257, "G"), (1253, "MG"),
    (1057, "MG"), (1180, "MG"), (1051, "G"),
])
OUT = BASE / "app/src/main/assets/fdc_sr_legacy_2018_04_micro21.tsv"
MAX_USDA_VALUE = Decimal("1000000")


def read_macro_keys(path):
    obj = json.loads(path.read_bytes())
    src = obj["source"]
    if src["id"] != "usda-fdc-sr-legacy" or src["release"] != "2018-04" or src["sha256"] != SOURCE_SHA256:
        raise ValueError("Expected the exact bundled alpha20 USDA catalogue release")
    ids = [r["fdcId"] for r in obj["foods"]]
    if ids != sorted(set(ids)) or len(ids) != 7793 or any(type(i) is not int or i <= 0 for i in ids):
        raise ValueError("Unexpected alpha20 FDC catalogue IDs")
    return ids


def field(values):
    # An absent, invalid, or conflicting row is unknown; ignore no invalid duplicate.
    if len(values) != 1:
        return ""
    value = next(iter(values))
    if value is None or value > MAX_USDA_VALUE:
        return ""
    if value == 0:
        return "0"
    fixed = format(value, "f")
    return fixed.rstrip("0").rstrip(".") if "." in fixed else fixed


def build(archive_path, macro_path):
    if sha256(archive_path) != SOURCE_SHA256:
        raise ValueError("USDA archive SHA-256 does not match pinned April 2018 release")
    macro_ids = read_macro_keys(macro_path)
    allow = dict(MICRO)
    seen = defaultdict(lambda: defaultdict(set))
    with zipfile.ZipFile(archive_path) as z:
        source_units = {r["id"]: r["unit_name"] for r in rows(z, "nutrient.csv") if r["id"] in allow}
        if source_units != allow:
            raise ValueError("Unexpected USDA unit or missing definition")
        source_ids = [int(r["fdc_id"]) for r in rows(z, "food.csv") if r["data_type"] == "sr_legacy_food"]
        if sorted(source_ids) != macro_ids:
            raise ValueError("USDA source and alpha20 catalogue have different food IDs")
        ids = set(source_ids)
        for r in rows(z, "food_nutrient.csv"):
            nutrient = r["nutrient_id"]
            if nutrient not in allow:
                continue
            fdc_id = int(r["fdc_id"])
            if fdc_id in ids:
                seen[fdc_id][nutrient].add(number(r["amount"]))
    header = ["rankedgym-micro21-v1", "usda-fdc-sr-legacy", "2018-04", "CC0-1.0", SOURCE_SHA256, "per_100_g"]
    lines = ["\t".join(header), "\t".join(["fdc_id", *(f"{n}:{u}" for n, u in MICRO)])]
    counts = dict.fromkeys(allow, 0)
    zeroes = dict.fromkeys(allow, 0)
    for fdc_id in macro_ids:
        cells = [str(fdc_id)]
        for n, _ in MICRO:
            cell = field(seen[fdc_id].get(n, set()))
            counts[n] += bool(cell)
            zeroes[n] += cell == "0"
            cells.append(cell)
        lines.append("\t".join(cells))
    return ("\n".join(lines) + "\n").encode("ascii"), counts, zeroes


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--archive", required=True, type=Path)
    p.add_argument("--macro-catalogue", type=Path, default=DEFAULT_OUTPUT)
    p.add_argument("--output", type=Path, default=OUT)
    p.add_argument("--check", action="store_true")
    args = p.parse_args()
    payload, counts, zeroes = build(args.archive, args.macro_catalogue)
    if args.check:
        if args.output.read_bytes() != payload:
            raise SystemExit("Checked-in alpha21 asset does not match deterministic pinned source")
    else:
        tmp = None
        try:
            with tempfile.NamedTemporaryFile(dir=args.output.parent, delete=False) as f:
                tmp = Path(f.name)
                f.write(payload)
            os.replace(tmp, args.output)
        finally:
            if tmp is not None and tmp.exists():
                tmp.unlink()
    print(f"{len(counts)} nutrients; {sum(counts.values())} known cells; "
          f"{sum(zeroes.values())} source zeroes; bytes={len(payload)}; SHA256={hashlib.sha256(payload).hexdigest()}")
    print("coverage known/zero:", " ".join(f"{n}={counts[n]}/{zeroes[n]}" for n in counts))


if __name__ == "__main__":
    main()