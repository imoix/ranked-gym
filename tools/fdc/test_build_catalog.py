import json
from decimal import Decimal
import tempfile
import unittest
from pathlib import Path

from build_catalog import DEFAULT_OUTPUT, SOURCE_SHA256, build, macro_fields, number


class FoodSourceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = json.loads(DEFAULT_OUTPUT.read_text(encoding="utf-8"))
        cls.foods = {food["fdcId"]: food for food in cls.catalog["foods"]}

    def test_asset_is_pinned_original_fooddata_central(self):
        self.assertEqual(self.catalog["format"], 1)
        self.assertEqual(self.catalog["source"]["release"], "2018-04")
        self.assertEqual(self.catalog["source"]["license"], "CC0-1.0")
        self.assertEqual(self.catalog["source"]["sha256"], SOURCE_SHA256)
        self.assertEqual(self.catalog["source"]["units"], "per_100_g")
        self.assertEqual(self.catalog["source"]["nutrientIds"],
                         {"energyKcal": 1008, "proteinG": 1003, "fatG": 1004, "carbsG": 1005})
        self.assertEqual(len(self.catalog["foods"]), 7793)
        self.assertEqual(len(self.foods), 7793)
        self.assertEqual(list(self.foods), sorted(self.foods))
        self.assertGreaterEqual(sum("nameRu" in food for food in self.foods.values()), 90)
        self.assertEqual(self.catalog["omittedRecords"], 0)
        for item in self.foods.values():
            self.assertTrue(item["nameEn"])
            self.assertNotIn("density", item)
            self.assertNotIn("portion", item)

    def test_known_usda_samples_and_actual_zero(self):
        banana = self.foods[173944]
        self.assertEqual(banana["nameEn"], "Bananas, raw")
        self.assertIn("бананы", banana["aliasesRu"])
        self.assertEqual((banana["energyKcal"], banana["proteinG"], banana["fatG"], banana["carbsG"]),
                         (89, 1.09, 0.33, 22.84))
        apple = self.foods[171688]
        self.assertEqual((apple["energyKcal"], apple["proteinG"], apple["fatG"], apple["carbsG"]),
                         (52, 0.26, 0.17, 13.81))
        self.assertEqual(self.foods[168877]["energyKcal"], 365)  # Raw USDA rice
        self.assertEqual(self.foods[168878]["energyKcal"], 130)  # Cooked USDA rice
        water = self.foods[173647]
        self.assertEqual((water["energyKcal"], water["proteinG"], water["fatG"], water["carbsG"]),
                         (0, 0, 0, 0))

    def test_missing_conflicting_or_invalid_source_is_not_zero_filled(self):
        source = {"1008": {Decimal("52")}, "1003": {Decimal("0.26")},
                  "1004": {Decimal("0.17")}, "1005": {Decimal("13.81")}}
        self.assertEqual(macro_fields(source)["proteinG"], 0.26)
        self.assertIsNone(macro_fields({k: v for k, v in source.items() if k != "1004"}))
        self.assertIsNone(macro_fields(source | {"1004": {None}}))
        self.assertIsNone(macro_fields(source | {"1004": {Decimal("0.17"), Decimal("1")}}))
        self.assertIsNone(number("NaN"))
        self.assertIsNone(number("-1"))
        self.assertEqual(number("0"), Decimal("0"))

    def test_unpinned_archive_rejected_before_parsing(self):
        with tempfile.TemporaryDirectory() as tmp:
            false_zip = Path(tmp) / "fake.zip"
            false_zip.write_bytes(b"an unknown input file")
            with self.assertRaisesRegex(ValueError, "pinned"):
                build(false_zip, Path(tmp) / "not-read.tsv")


if __name__ == "__main__":
    unittest.main()
