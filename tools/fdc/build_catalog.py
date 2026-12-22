#!/usr/bin/env python3
"""Deterministically extract per-100 g macros from one pinned USDA SR Legacy release."""
import argparse
from collections import defaultdict
import csv
from decimal import Decimal, InvalidOperation
import hashlib
import io
import json
import os
from pathlib import Path
import tempfile
import zipfile

SOURCE_URL = "https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip"
SOURCE_PAGE = "https://fdc.nal.usda.gov/download-datasets/"
SOURCE_SHA256 = "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0"
BASE = Path(__file__).resolve().parents[2]
DEFAULT_LABELS = Path(__file__).with_name("sr_legacy_ru.tsv")
DEFAULT_OUTPUT = BASE / "app/src/main/assets/fdc_sr_legacy_2018_04.json"
MACROS = {
    "1008": ("energyKcal", "KCAL"),
    "1003": ("proteinG", "G"),
    "1004": ("fatG", "G"),
    "1005": ("carbsG", "G"),
}


def sha256(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def rows(archive, name):
    members = [m for m in archive.namelist() if not m.endswith("/") and m.rsplit("/", 1)[-1] == name]
    if len(members) != 1:
        raise ValueError(f"Expected exactly one {name} in the official source")
    with archive.open(members[0]) as stream:
        yield from csv.DictReader(io.TextIOWrapper(stream, encoding="utf-8-sig", newline=""))


def number(raw):
    try:
        value = Decimal(raw.strip())
    except (AttributeError, InvalidOperation):
        return None
    return value if value.is_finite() and value >= 0 else None


def macro_fields(record):
    """No missing-to-zero coercion, cross-unit conversion or ambiguous-row averaging."""
    result = {}
    for key, (field, _) in MACROS.items():
        values = record.get(key, set())
        if len(values) != 1:
            return None
        value = next(iter(values))
        if value is None:
            return None
        result[field] = int(value) if value == value.to_integral_value() else float(value)
    return result


def read_labels(path):
    labels = {}
    with path.open(encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f, delimiter="\t"):
            identifier = int(row["fdcId"])
            name = row["nameRu"].strip()
            if identifier in labels or identifier <= 0 or not name:
                raise ValueError(f"Invalid or duplicate translation for FDC ID {identifier}")
            labels[identifier] = {
                "nameRu": name,
                "aliasesRu": [entry.strip() for entry in row["aliasesRu"].split("|") if entry.strip()],
            }
    return labels


def build(archive_path, labels_path):
    if sha256(archive_path) != SOURCE_SHA256:
        raise ValueError("USDA ZIP SHA-256 does not match the pinned April 2018 SR Legacy source")
    labels = read_labels(labels_path)
    with zipfile.ZipFile(archive_path) as archive:
        units = {row["id"]: row["unit_name"] for row in rows(archive, "nutrient.csv")}
        for key, (_, expected) in MACROS.items():
            if units.get(key) != expected:
                raise ValueError(f"Unexpected unit for nutrient {key}")
        names = {}
        for row in rows(archive, "food.csv"):
            if row["data_type"] != "sr_legacy_food":
                continue
            identifier = int(row["fdc_id"])
            name = row["description"].strip()
            if identifier <= 0 or not name or identifier in names:
                raise ValueError(f"Invalid or duplicate food {identifier}")
            names[identifier] = name
        nutrients = defaultdict(lambda: defaultdict(set))
        for row in rows(archive, "food_nutrient.csv"):
            key = row["nutrient_id"]
            if key not in MACROS:
                continue
            identifier = int(row["fdc_id"])
            if identifier in names:
                nutrients[identifier][key].add(number(row["amount"]))
    foods = []
    for identifier, name in sorted(names.items()):
        values = macro_fields(nutrients.get(identifier, {}))
        if values is not None:
            foods.append({"fdcId": identifier, "nameEn": name, **labels.get(identifier, {}), **values})
    missing_labels = labels.keys() - {row["fdcId"] for row in foods}
    if missing_labels:
        raise ValueError(f"Translations without a complete source record: {sorted(missing_labels)}")
    return {
        "format": 1,
        "source": {
            "id": "usda-fdc-sr-legacy",
            "release": "2018-04",
            "license": "CC0-1.0",
            "url": SOURCE_URL,
            "sourcePage": SOURCE_PAGE,
            "sha256": SOURCE_SHA256,
            "units": "per_100_g",
            "nutrientIds": {field: int(key) for key, (field, _) in MACROS.items()},
        },
        "omittedRecords": len(names) - len(foods),
        "foods": foods,
    }


def encoded(catalog):
    return (json.dumps(catalog, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False) + "\n").encode("utf-8")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--archive", required=True, type=Path)
    parser.add_argument("--labels", type=Path, default=DEFAULT_LABELS)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--check", action="store_true", help="Verify checked-in bytes without changing files")
    args = parser.parse_args()
    catalog = build(args.archive, args.labels)
    payload = encoded(catalog)
    if args.check:
        if args.output.read_bytes() != payload:
            raise SystemExit("Existing asset does not match the deterministic extraction")
    else:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        tmp = None
        try:
            with tempfile.NamedTemporaryFile(dir=args.output.parent, delete=False) as f:
                tmp = Path(f.name)
                f.write(payload)
            os.replace(tmp, args.output)
        finally:
            if tmp is not None and tmp.exists():
                tmp.unlink()
    print(f"{len(catalog['foods'])} foods; {sum('nameRu' in row for row in catalog['foods'])} localized; "
          f"{catalog['omittedRecords']} omitted; SHA256={hashlib.sha256(payload).hexdigest()}")


if __name__ == "__main__":
    main()
