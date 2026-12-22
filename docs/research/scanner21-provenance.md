# Alpha21 · Local barcode and food-label reader

## Data and confirmations

- GTIN-8/12/13/14 include the GS1 check digit, leading zeroes and canonical 14-character identity. UPC-E expands only when the decoder identifies UPC-E; an eight-digit manual entry is handled as GTIN-8. Other formats, invalid checksums and repeated frames are not product matches. USDA SR Legacy has no retail barcode map. Local search matches the person's previously confirmed custom products by reserved deterministic IDs, which use the existing food shelf and archive.
- Camera permission is requested only when opening the camera. Manual entry and the system photo picker do not request permission. CameraX runs inside the app; only bounded stills in memory are handed to the reader. Selecting a local photo uses a read-only picker grant. Crop, rotation, recognition and review do not write a photo, a scratch PNG or any source text to disk or the diary. The fixed English/Russian model files are verified in app-private no-backup storage; they are not photos or user data. Dismissing the scanner drops its in-memory draft.
- Open Food Facts is an optional browser link after an explicit second confirmation. The app builds an HTTPS product URL from the digits, does not import an API response, and does not send a photograph, label, journal or profile. No new internet permission or external data copying is needed.
- A blurred/missing, ambiguous, unsupported, confidently implausible or conflicting value is unknown or marked for manual review, not filled with zero. Column headers establish a basis when readable; multiple columns must be picked individually and are never averaged or combined. kJ is divided by 4.184; grams and mg are respected, and decimals may use a comma or point. Suspect digits, ranges, percentages, missing units for energy and differing kJ/kcal readings are not silently committed.
- Original photo and recognized words appear with editable values. Only explicit product confirmation creates or returns a catalogue item (no destructive overwrite); a separate portion confirmation and final meal Save write the diary. A confirmed product does not mean a portion has been consumed. No intake recommendation or medical interpretation.

## Dependency provenance

- [GS1 GTIN formats](https://support.gs1.org/support/solutions/articles/43000734355-what-is-the-required-format-of-gtin-in-gs1-edi-standards-).
- [ZXing 3.5.4](https://github.com/zxing/zxing/releases), Apache-2.0. Maven Central `com.google.zxing:core:3.5.4`.
- [Android CameraX](https://developer.android.com/media/camera/camerax), Apache-2.0. Google Maven camera-camera2, camera-lifecycle and camera-view 1.5.1.
- [JavaCPP Presets](https://github.com/bytedeco/javacpp-presets/releases), Maven Central Tesseract 5.5.3-1.5.14, Leptonica 1.87.0-1.5.14, JavaCPP 1.5.14, plus the official Android arm64/x86_64 classifiers. All ten native program-header LOAD alignments measured at 16 KiB. No native 32-bit artifacts at these pins; manual and barcode fallbacks do not require native OCR, and no app ABI filters are introduced.
- [Tesseract tessdata_fast 4.1.0](https://github.com/tesseract-ocr/tessdata_fast/releases/tag/4.1.0), Apache-2.0. `eng.traineddata` SHA-256 `7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2`, Git object `bbef4675053b5b468cdb477053e28b1c698ba08e`; `rus.traineddata` SHA-256 `e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225`, Git object `b146cb2263acbc6383f8e92ea0ce759537687bb8`. Both were checked against the tagged GitHub repository before use. The model license ships unchanged.
- [Open Food Facts usage/attribution](https://openfoodfacts.github.io/documentation/docs/Product-Opener/api/tutorials/license-be-on-the-legal-side/). Separate browser-only lookup; no dataset merged with the app.

## Verification

Domain fixtures check canonical barcode identity, duplicate frame gating, two columns, null vs zero, decimal mistakes and suspicious original readings. `Scanner21RecognitionTest` on Android renders only synthetic barcode/grocery-label fixtures in memory with English/Cyrillic and low light. A real camera, denial flow and Android recognizer are device QA, not implied by a passing parser or desktop engine.
