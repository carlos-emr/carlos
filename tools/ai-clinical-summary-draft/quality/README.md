# Offline quality evidence

Dated trial results, browser runs and screenshots that back the AI document summary work. They are kept
out of the code pull requests because they are large, generated and read by no code. They are on the branch
`evidence/ai-summary-quality-20261130`; where they finally live is the maintainers' choice.

Three result files stay in this directory because unit tests read them:
- `2026-09-30/extraction-acceptance-results.json`
- `2026-10-01/broad-chart-results.json`
- `2026-10-02/section-coverage-results.json`

| file | bytes | sha256 |
|---|---:|---|
| `2026-09-23/document-balanced-evaluation.json` | 42127 | `4707a0ed9f3c23d17d122a56d52eaf2ebddb895b05a12a801c5b15a33ee0daa5` |
| `2026-09-23/document-facts-evaluation.json` | 16774 | `55d5d63d3de8c8180e8b391ad7b1ffe7ae0da8337e6d65f68865f06f90deb287` |
| `2026-09-23/document-fidelity-evaluation.json` | 53058 | `ef0d94fa960f394a46625de28289b429812e8ec35692b4562eba4c723fa94f04` |
| `2026-09-23/document-hybrid-evaluation.json` | 13469 | `21bde39f846996dd12c59698528b6f83146da4a6adc624d2dc80c3f6140ff5bf` |
| `2026-09-23/document-moe-metrics.json` | 24893 | `bd73a24b6afb7f8a22ba83c51d2cc535d808dea4e2393386b6ff5157a8725b94` |
| `2026-09-23/document-readtime-evaluation.json` | 24740 | `ae1312e54d31d7853b853c2e0bb59e9f639de688d527e7b313878229e1715d53` |
| `2026-09-23/parasail-document-optimization.json` | 26658 | `a2af964e4010e0f7c7d23cb00964ec0b2062cbcbd1eb94d4bd6d0f6fe76666d2` |
| `2026-09-23/parasail-document-ten-patients.json` | 9995 | `a127e549fba64be0b45e6b545bb06f639d694c6b5579189a2c9c7814dc10b13d` |
| `2026-09-28/chart-update-integration.json` | 2488 | `701b5407090fc4d0faf4831483f14f72d0b614104b32b49649e06adc67daa31a` |
| `2026-09-28/chart-update-integration.md` | 6612 | `35257a713921f70042074f30045d79d262e404f08ed6789a4b52bcb760cb7233` |
| `2026-09-28/morning-trial.md` | 4009 | `d69bc6267a6a1c50801b6cd3cf0fc49fdfadd4caa71a971fb46199287841c29d` |
| `2026-09-30/empty-chart-result.json` | 1023 | `1642110c4b710280bed5abf808ccf7abcd16235e4e28bab2f3d1ec3f698f1de9` |
| `2026-09-30/empty-chart-trial.md` | 10011 | `1bc40ee18cbdd2cb9321b7dd4f797144a601246b88fd4969e308325af4662402` |
| `2026-09-30/extraction-acceptance-browser.json` | 2099 | `e07a9799fcfbf81ea1691decce3cde0a560f29b8f4282d3af39e2b050f40cca4` |
| `2026-09-30/extraction-acceptance.md` | 5993 | `005e1a2dc2aae945ad68273aa42b8ad0043c8184769267efe8ea3ce35efb5e33` |
| `2026-09-30/extraction-references-browser.json` | 1837 | `a81f43bb7ac156dd8a1190100a11f0d9e871645028297f78907954572a4668e7` |
| `2026-09-30/extraction-references-modal.png` | 128677 | `d5ebb76f51e9fe33575b17a53ccf11a7304fd6e54334d674da29fa709c33b010` |
| `2026-09-30/extraction-references-results.json` | 72691 | `d2fa945d8d881d9fbc23874935e8b67151ab6686d3874d088e4121b3d5003850` |
| `2026-09-30/extraction-references-trial.md` | 7054 | `32a61603656492f650471843ca2a281e4c00cb1915bd6b831801e975916382f0` |
| `2026-09-30/extraction-related-suggestions.png` | 124667 | `b3551c070cc5f3b055f96a3a1544c2023ba580b335615dad0b7c9a3d1ee0e9af` |
| `2026-09-30/local-model-browser-result.json` | 1067 | `2528d9f5ac36226971cc48c457f2ca62fbbf533212cb3c6ef219e182653f2a96` |
| `2026-09-30/local-model-cached-browser-result.json` | 1063 | `2016fe6c695fb10902eef1e2c701ee1d97418aa28d4951fad09fff6c4d649fc7` |
| `2026-09-30/local-model-large-modal.png` | 159202 | `34a23cd5d753b010b5739f760d21330b29dfe43ffe60dc36ee5a44de03effcdc` |
| `2026-09-30/local-model-results.json` | 2717 | `7da2e02d7f1ae5802ae614cfcfb6f24967d609053fdf8add84c89a09b10b8911` |
| `2026-09-30/same-provider-proposals-live.json` | 6644 | `fd2093f9139daa4f18bee1fac7eac89cee7a9b2531e1ca48229430ec4a607ae2` |
| `2026-09-30/same-summarizer-live.json` | 15890 | `a5ea5c00095874f6a3146c70647f89b5c62572f4789a79d220f6068a4a9fbc42` |
| `2026-09-30/same-summarizer-preflight.json` | 10755 | `5cc07e2215ff4e72f32c4129508d59179f5d86704d5103b36c20644c23dad04f` |
| `2026-09-30/same-summarizer-trial.md` | 7479 | `a7aa4d271a4bbff9ea9365624dc0dcf2704655e9eb6f17bf5d507e38d664c142` |
| `2026-10-01/broad-chart-browser.json` | 16542 | `c056ff83ee87899719665d00abb2f82e58ca0beebcbe59f3db774a3cc10a3540` |
| `2026-10-01/broad-chart-review.md` | 10357 | `10f13093ea4469b76bf04ecf38bc214e85e9a16a6af0897b7b5b25dc364576d6` |
| `2026-10-01/paraphrase-matching.md` | 7616 | `e53792c065feaf7f7da27ae2be80b46df5b3e73c442f56a044e5662481af0926` |
