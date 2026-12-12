# CARLOS EMR visual editor PDF dependencies

Detection and label rules adapted from jw098/eform-generator, eForm_Generator.html
at 6c71460806daf88985c430673a5cbc81cafc787b (see LICENSE-generator.txt).
The application only serves local assets. No npm install is needed in a WAR build.

The vendor directory contains unmodified files from the following npm distributions.
Use npm pack with the exact versions below to refresh them, keep the adjacent notices
and run the PDF import browser check before updating.

* pdfjs-dist 6.5.438 (Apache-2.0), build/pdf.min.mjs and build/pdf.worker.min.mjs
  with .js extensions for Tomcat, standard_fonts and wasm except QuickJS.
* tesseract.js 7.0.0 (Apache-2.0), dist/tesseract.esm.min.js as tesseract.min.js, dist/worker.min.js and their licence files.
* tesseract.js-core 7.0.0 (Apache-2.0), tesseract-core-lstm.wasm.js as core.min.js.
* @tesseract.js-data/eng 1.0.0, 4.0.0_best_int/eng.traineddata.gz
  (Tesseract English, Apache-2.0).
