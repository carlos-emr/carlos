# CARLOS EMR visual editor PDF dependencies

Detection and label rules adapted from jw098/eform-generator, eForm_Generator.html
at 6c71460806daf88985c430673a5cbc81cafc787b (see LICENSE-generator.txt).
The application only serves local assets. No npm install is needed in a WAR build.

The vendor directory contains unmodified upstream files. `vendor/manifest.json`
records each package's PURL and each file's SHA-256. Use `npm pack` with the
exact versions below for the npm packages.

* pdfjs-dist 6.5.438 (Apache-2.0), build/pdf.min.mjs and build/pdf.worker.min.mjs
  with .js extensions for Tomcat, and wasm except QuickJS. From `standard_fonts/`
  copy only `Foxit*.pfb` and `LICENSE_FOXIT`. Copying the whole directory would
  overwrite the separately pinned Liberation Sans fonts and their licence.
* tesseract.js 7.0.0 (Apache-2.0), dist/tesseract.esm.min.js as tesseract.min.js, dist/worker.min.js and their licence files.
* tesseract.js-core 7.0.0 (Apache-2.0), tesseract-core-lstm.wasm.js as core.min.js.
* @tesseract.js-data/eng 1.0.0, 4.0.0_best_int/eng.traineddata.gz
  (Tesseract English, Apache-2.0).

## Liberation Sans

For non-embedded Helvetica and Arial, pdf.js can fall back to Liberation Sans
2.1.5 (SIL Open Font License 1.1 with Reserved Font Names). Download the
[upstream TTF archive](https://github.com/liberationfonts/liberation-fonts/files/7261482/liberation-fonts-ttf-2.1.5.tar.gz)
and verify its SHA-256 against `archiveSha256` in the `liberation-fonts` entry.
Copy the four `LiberationSans-*.ttf` files into `vendor/standard_fonts/` and
copy the archive's `LICENSE` there as `LICENSE_LIBERATION`.

## Verification

After any refresh, keep the adjacent notices, update the affected package in
`vendor/manifest.json` and run both checks from the repository root.

```sh
node --test scripts/eform-pdf-import.test.js
node scripts/eform-pdf-import-browser-check.js
```
