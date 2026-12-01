# M8 tooling: freeze v2, the three-run runner, the tolerance, the clinician's sheet, the determinism check

Eval-side tools for the frozen evaluation of the CARLOS document summary
(`carlos-m8-freeze-plan-20261201.md`, `carlos-summary-eval-freeze-design-20261201.md` sections 3, 3a and 4). Python
standard library only, offline except where stated. **Nothing here has been run on a held-back note**: it is built and
tested on development data and on synthetic records. Clinical validity: not established.

| Tool | What it does |
| --- | --- |
| `freeze_v2.py write` / `check` | Writes `FIXTURE-FREEZE-v2.json` and refuses (exit 1, one line per thing that moved) if anything moved since. It NAMES the candidate chain: the head of each pull request (`--pr N=<40-hex>`; `check --live-heads` reads `gh pr view`, or `--heads-file`), the sha256 of the gateway (Python), Java and resource files of the candidate's checkout (`--candidate-tools`, or `CARLOS_DRAFT_TOOLS`), v1's own hash and documents, the model identity, the decision rule text and these tools. It refuses to freeze uncommitted files, a missing or short head, a document that no longer matches v1, and an unverifiable head. |
| `holdout_runner.py` | One run of three: the frozen candidate (`--code candidate`) or the baseline code (`--code baseline`) over a split, raw answers recorded one line per document. It checks the freeze first (a moved freeze sends nothing), checks each document's hash before sending it, stops after three failures in a row (reported incomplete, never retried), logs one cost line, and for the held-back split needs `--holdout-confirmed`, never overwrites or resumes a file, and prints only the position, answered or not, and seconds: no label, no text. |
| `tolerance.py` | The three-run comparison by the tolerance written before the run: refusals (the candidate's worst run against the baseline's worst), points shown as the document's own words and points left out (at most 2 points of the points written, mean against mean), flags from the frozen scorer (any candidate run above the baseline's worst), latency (at most 30 % above, gaps inside the baseline's own spread are no difference) and the documents the baseline always answered. Rules 1 to 3 are PENDING until the clinician's sheet and the confirmed key facts exist. Its report names a document by position, never by label. |
| `review_sheet.py generate` / `check` | The clinician's CSV (and a cover page): every flagged point, a seeded fifth of the others, at least one per document, every point left out, every point shown as the document's own words, every added negative. Rows are content-bound (`review_id`); `check` refuses an edited, stale, duplicate or unknown row, a duplicate column and a verdict not allowed for the kind of row, treats a blank as pending, and fails the candidate on one `wrong` or `unsupported` (any of two reviewers). |
| `determinism_check.py` | Two identical requests per development note to the local Ollama model, compared by sha256. Only a model already on the host (it reads `/api/tags` first); no code path pulls, creates or deletes. Prints identical or not, lengths and times, never an answer. |

## The order on freeze day

1. Every pull request of the chain green at its recorded head (`gh pr checks`); the heads read, not remembered.
2. `freeze_v2.py write --pr 5656=... --pr 6442=... --pr 6444=... --pr 6445=... --pr 6447=... --pr 6448=... --model-identity ...`
   in a clean checkout of the candidate. Commit the file. **This comes before any held-back output exists.**
3. Three candidate runs: `holdout_runner.py --split holdout --code candidate --run 1 --out ... --holdout-confirmed --live-heads`, then 2 and 3.
4. Two more baseline runs on the same notes (`--code baseline`), only after the freeze, so the baseline is not seen before the
   candidate is fixed.
5. `review_sheet.py generate` for the candidate's runs (the sheet for a clinician), `tolerance.py` for the counts.
6. When the sheet is back: `review_sheet.py check --out summary.json`, then `tolerance.py --review-summary summary.json`.

## Record fields the sheet and the tolerance read

The records are `run_candidate.py`'s: `label`, `accepted`, `output.points[{text, evidence[]}]`, `seconds`, `calls`, `review_trace`.
Beyond those, the gateway (`document_distill.run`, commit `7721c4bc99` on `agent9/summary-negatives-20261201`, #6448) writes on the
**accepted entry of `review_trace`**: `kinds` (one per output point, in order: `model`, `protected`, `own_words`, `citation_added`,
`added_negative`) and `left_out` (always empty today: the gateway refuses a summary rather than drop a point). They are never on the
points of `output`, which the Java host parses strictly. Records from before that change have neither: those kinds and rule 4c are
then absent or PENDING, not guessed (`4b` falls back to the structural reading, a point whose text is its evidence, which also counts
every passage the host copies whole by design; `--structural-own-words` does the same for the sheet).

## What was tested, and what was not

- 40 offline unit tests (`tests/test_m8.py`) on synthetic records: each rule's pass and fail, the spread rule, every refusal of the sheet,
  the freeze's moved-file/head/identity/document/rule checks (in a temporary git repository), the runner's stop rules and its silence
  about labels and text, and the determinism check against a fake Ollama (it asks only `/api/tags` and `/api/chat`). Three guards were
  mutation-checked in a scratch copy (the sheet's edited-row check, the refusal rule's worst-run test, the held-back confirmation).
- A dry run on development data only: `tolerance.py` on the three baseline and three candidate development runs of M5, `freeze_v2.py write`
  and `check` against this checkout (output not committed), and `review_sheet.py generate` and `check` on the three candidate development runs
  (210 rows, all of kind `point`, because those records carry no markers).
- **Not run:** any held-back note; the real model through `holdout_runner.py` (its OpenRouter call is the same code as `run_candidate.py`,
  but this file's wrapper has not made a request); the determinism check against a real Ollama model; `--live-heads` against GitHub;
  a clinician filling in a sheet.
