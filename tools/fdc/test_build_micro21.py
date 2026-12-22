"""Asset integrity and unknown-preserving extraction checks, no internet needed."""
from decimal import Decimal
import hashlib
import unittest

from build_catalog import DEFAULT_OUTPUT, number
from build_micro21 import MICRO, OUT, SOURCE_SHA256, field, read_macro_keys


class Micro21SourceTest(unittest.TestCase):
    def test_deterministic_asset_is_exact_same_food_set(self):
        payload = OUT.read_bytes()
        self.assertEqual(hashlib.sha256(payload).hexdigest(),
                         "bbaac0a8b74955ec6ed4b0c4048a9e694f3a2de743e5e453b4d3948e68adaf61")
        header, columns, *foods = payload.decode("ascii").splitlines()
        self.assertEqual(header.split("\t"), ["rankedgym-micro21-v1", "usda-fdc-sr-legacy", "2018-04",
                                             "CC0-1.0", SOURCE_SHA256, "per_100_g"])
        self.assertEqual(columns.split("\t"), ["fdc_id", *(f"{n}:{u}" for n, u in MICRO)])
        rows = [r.split("\t") for r in foods]
        self.assertEqual([int(r[0]) for r in rows], read_macro_keys(DEFAULT_OUTPUT))
        self.assertTrue(all(len(r) == 32 for r in rows))
        cells = [x for row in rows for x in row[1:]]
        self.assertEqual(sum(bool(x) for x in cells), 203895)
        self.assertEqual(cells.count("0"), 34156)
        self.assertEqual(cells.count(""), 37688)

    def test_ambiguous_missing_and_actual_zero_have_different_encoding(self):
        self.assertEqual("", field(set()))
        self.assertEqual("", field({number("broken")}))
        self.assertEqual("", field({Decimal("1"), Decimal("2")}))
        self.assertEqual("", field({None, Decimal("0")}))
        self.assertEqual("0", field({Decimal("0"), Decimal("-0.0")}))
        self.assertEqual("20", field({Decimal("20.00")}))
        self.assertEqual("0.001", field({Decimal("0.001000")}))


if __name__ == "__main__":
    unittest.main()