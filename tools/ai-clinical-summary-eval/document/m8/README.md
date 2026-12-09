# M8 tooling: freeze v2, the three-run runner, the tolerance, the clinician's sheet, the determinism check

Eval-side tools for the frozen evaluation of the CARLOS document summary
(`carlos-m8-freeze-plan-20261201.md`, `carlos-summary-eval-freeze-design-20261201.md` sections 3, 3a and 4). Python
standard library only, offline except where stated. **Nothing here has been run on a held-back note**: it is built and
tested on development data and on synthetic records. Clinical validity: not established.

| Tool | What it does |
| --- | --- |
| `freeze_v2.py write` / `check` | Writes `FIXTURE-FREEZE-v2.json` and refuses (exit 1, one line per thing that moved) if anything moved since. It NAMES the candidate chain: the head of each pull request (`--pr N=<40-hex>`; `check --live-heads` reads `gh pr view`, or `--heads-file`), the sha256 of the gateway (Python), Java and resource files of the candidate's checkout (`--candidate-tools`, or `CARLOS_DRAFT_TOOLS`), v1's own hash and documents, the model identity, the decision rule text and these tools. It refuses to freeze uncommitted files, a missing or short head, a document that no longer matches v1, and an unverifiable head. |
| `holdout_runner.py` | One run of three: the frozen candidate (`--code candidate`) or the baseline code (`--code baseline`) over a split, raw answers recorded one line per document. It checks the freeze first (a moved freeze sends nothing), checks each document's hash before sending it, stops after three failures in a row (reported incomplete, never retried), logs one cost line, and for the held-back split needs `--holdout-confirmed`, never overwrites or resumes a file, and prints only the position, answered or not, and seconds: no label, no text. |
| `tolerance.py` | The three-run comparison by the tolerance written before the run: refusals (the candidate's worst run against the baseline's worst), points shown as the document's own words and points left out (at most 2 points of the points written, mean against mean), flags from the frozen scorer (any candidate run above the baseline's worst), latency (at most 30 % above, gaps inside the baseline's own spread are no difference) and the documents the baseline always answered. Rule 1 is PENDING until the clinician's sheet exists. Rules 2 and 3 are PENDING until `--facts FILE` (the key facts, from `answers_to_facts.py`; `facts_rules.py`) is given; the tool refuses pending facts unless `--allow-pending-facts`, and open facts give PENDING, never PASS. **Rule 2** fails when a fact the baseline found in ALL THREE of its runs of that document is missing from any candidate run, and when a fact the baseline found in at least one run is found in NONE of the candidate's three runs (never finding what the baseline sometimes finds is not noise; this closes the case where the baseline's own spread would otherwise hide it from rule 3). A fact the baseline found in only one or two runs that some candidate run misses while another finds it is reported, not failed, and the any-baseline-run reading is printed beside it as information, never as the gate. The screens freeze skips the shared keys the screens also use (`global.btnClose`, `global.btnBack`, `dms.incomingDocs.*`); the freeze text says so. **Rule 3** fails when the candidate's mean facts found per run is below the baseline's mean by more than the baseline's own spread (largest minus smallest run), for all required facts and for the critical ones separately. A fact counts as found when its patterns match the points' text with the M5 measures' matcher: a candidate until a person confirms it on the sheet. These readings are also in the freeze's decision-rule text. Its report names a document by position, never by label. |
| `review_sheet.py generate` / `check` | The clinician's CSV (and a cover page): every flagged point, a seeded fifth of the others, at least one per document, every point left out, every point shown as the document's own words, every added negative. Rows are content-bound (`review_id`); `check` refuses an edited, stale, duplicate or unknown row, a duplicate column and a verdict not allowed for the kind of row, treats a blank as pending, and fails the candidate on one `wrong` or `unsupported` (any of two reviewers). |
| `determinism_check.py` | Two identical requests per development note to the local Ollama model, compared by sha256. Only a model already on the host (it reads `/api/tags` first); no code path pulls, creates or deletes. Prints identical or not, lengths and times, never an answer. |

## One command: `run_eval.py` (test the current model, compare another model with it)

```
run_eval.py current --baseline-tools B --out-dir DIR                       # prints the plan
run_eval.py current --baseline-tools B --out-dir DIR --yes-send            # sends the frozen development notes
run_eval.py compare --candidate qwen3.5-9b --baseline-tools B --out-dir DIR --yes-send
```

- **What it runs.** The frozen DEVELOPMENT notes (committed FAKE documents) through the frozen BASELINE pipeline, three runs per
  model, each by `holdout_runner.py`, so every rule above still holds (freeze check, document hashes, stop after three failures
  in a row, the cost line, the derived record file name). Only the model changes in a comparison.
- **Models** are listed in `models.json`: exactly one `current`, any number of `candidate` entries. To test a new model add an
  entry, then write its freeze once: `freeze_v2.py write --candidate-tools tools/ai-clinical-summary-draft --baseline-tools B
  --pr NUMBER=<40-hex head> --model-identity ID --out FIXTURE-FREEZE-v2-NAME.json` (the wrapper prints this exact command with the
  identity filled in when the file is missing, and never writes a freeze itself).
- **`B`** is `tools/ai-clinical-summary-draft` of a checkout of the v1 source commit (`FIXTURE-FREEZE.json`, `source_commit`),
  NOT of this branch: the PDF corpus change edited `openrouter_agent.py`, so this branch's draft tools are no longer the code v1 froze
  and `freeze_v2.py` refuses them as the baseline.
- **Output** goes outside the repository (`--out-dir`; the wrapper refuses a folder inside this repository or inside any other git checkout or worktree): the record files, then
  `current-report/` or `compare-NAME-report/` with `report.md` (one page) and `report.json`. A run whose record file is already
  complete is not sent again. `compare` applies `tolerance.py`'s rules 4a, 5 and 6 to the two models' runs (each side was checked
  against its own freeze); rules that need a clinician's sheet or confirmed facts stay PENDING.
- **What it does not do.** It never sends anything without `--yes-send`, never touches the held-back split (no flag exists; that stays
  the ledgered `holdout_runner.py` route), and never compares a candidate PIPELINE: that is `freeze_v2.py`, `holdout_runner.py` and
  `tolerance.py` with a freeze that names the candidate's code. Every report ends with "clinical validity: not established".
- **Not yet run against a real model.** The 15 tests in `tests/test_run_eval.py` use a fake runner. The first real `--yes-send` is the
  maintainer's to start on purpose (it spends model money).

## What the run is bound to (review of #6450, taken over from agent 1 by agent 4)

Agent 2's independent review found that the freeze, the runs and the verdicts were not bound to each other. Now:

- **The freeze covers the whole chain.** The Java summary chain is hashed recursively (the `web/*2Action` entry points of the
  document route, `DocumentSummaryMessages`, anything added below the package folder), and so are the resources. The freeze records
  the `model_settings` (never defaulted by the runner) and the whole effective run configuration of BOTH sides (`run_config`,
  `baseline_run_config`: the private config file under those settings, without the credential: `request_bytes`, `instruction_check`,
  `reasoning_tokens`, `host_repair` ...). `check` and every run recompute them and refuse a difference; each record carries its
  `config_sha256`. `write` refuses a baseline that is not the code v1 froze (`sha256.draft_tools`), and a baseline run checks it
  again.
- **The route mapping is frozen.** The `struts*.xml` files under `src/main/webapp/WEB-INF/classes` that name an AI summary action
  (found by grepping for the class names of the `*2Action` files of `clinical/summary/web`: today `struts-document.xml` and
  `struts-clinical.xml`) are hashed in `candidate.files.routes`, and a dirty one blocks `write`: which URL reaches which class and
  method is part of the candidate. Other struts files are not.
- **The freeze file is pinned.** `freeze_v2.py sha` prints its sha256 for the supervisor to record before the first held-back call;
  a held-back run needs `--expect-freeze-sha256`, and the file must be tracked and unmodified in git (`freeze_v2.pin_problems`).
- **The files are THE three runs of THEIR side.** `tolerance.py --freeze` and `review_sheet.py` read each record's `code`, `split`,
  `run`, `freeze_sha256`, `model_identity`, `config_sha256` and documents and refuse: a run number repeated or not 1, 2, 3; the same
  file or bytes twice; documents that are not the freeze's, in its order, once each (a record missing, repeated or reordered);
  a record of another code, split, freeze, identity or configuration; a call served by another model or provider than the freeze's
  (or one that does not say; a dated variant of the same model is the same model).
- **Rule 1 is bound.** `review_sheet.py check --out` writes a summary with every count, a `schema`, and a `binding` (the freeze's
  sha256, the split, the sha256 of the candidate's and the baseline's run files, and of the sheets). `tolerance.py` refuses a summary
  that lacks a key, has no row or no reviewer, whose counts do not add up, or whose binding is another freeze, split or run files:
  `{}`, `{"rows": 0}` and `{"wrong": 0}` are refused, not read as "nothing wrong". A quote that misleads (`quote_misleading`), a line
  the host added that is `wrongly_added` and a point that `should_have_stayed` fail the candidate like `wrong` and `unsupported`
  (the freeze's decision rule says so).
- **One run is one start.** The record file's name is DERIVED (`<freeze sha>-<split>-<code>-run<N>.jsonl` in `--out-dir`; there is no
  `--out`), `--limit` is refused on the held-back split, and `ledgers/<freeze sha256>.ledger.jsonl` beside `ledger.py` (named by the freeze's content, so a copy of the freeze has the same
  ledger; append only; leave the file uncommitted, it is the run's own record) gets a `start` line
  BEFORE the first note is sent: a second start of the same (freeze, split, code, run) is refused until Ben appends a `reset`
  (`ledger.py reset --by Ben --reason ...`, never run by an agent).
- **The review sheet can be BLINDED.** With `--baseline-runs` the sheet is built from both sides' runs: a row both sides wrote is one
  row, the order is a seeded shuffle, there is no `kind`, `runs` or `point` column and the cover says nothing about sides; the
  side and kind of each row are in `key.json` (not for the reviewers), and `check --key` reads them. One verdict vocabulary:
  correct, wrong, unsupported, vague, misleading. Rule 1 counts the candidate's rows; what was said about baseline-only rows is
  reported apart. A row the candidate left out cannot be blinded (use `--unblinded`, the candidate-only sheet).
- `determinism_check.py`'s `url_is_local` is read from the parsed host (127.0.0.1, localhost or ::1; no user information), not from
  a prefix.

## The order on freeze day

1. Every pull request of the chain green at its recorded head (`gh pr checks`); the heads read, not remembered.
2. `freeze_v2.py write --pr 5656=... --pr 6442=... --pr 6444=... --pr 6445=... --pr 6447=... --pr 6448=... --model-identity ... --baseline-tools ...`
   in a clean checkout of the candidate. Commit the file, run `freeze_v2.py sha --freeze FILE`, and have the supervisor RECORD that
   sha256. **This comes before any held-back output exists.**
3. Three candidate runs: `holdout_runner.py --split holdout --code candidate --run 1 --out-dir DIR --holdout-confirmed
   --expect-freeze-sha256 <recorded> --live-heads`, then 2 and 3 (no `--limit`; each run is started once: see the ledger).
4. Three baseline runs on the same notes (`--code baseline`, `--baseline-tools` the code v1 froze), only after the freeze, so the
   baseline is not seen before the candidate is fixed.
5. `review_sheet.py generate --runs C1 C2 C3 --baseline-runs B1 B2 B3 --freeze F --split holdout --out DIR` (the BLINDED sheet and
   its `key.json`; give the reviewers `review.csv` and `cover.md` only), `tolerance.py --freeze F` for the counts.
6. When the sheet is back: `review_sheet.py check ... --sheet S [S2] --key key.json --out summary.json`, then
   `tolerance.py --freeze F --review-summary summary.json` (the summary is bound to these run files and this freeze).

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
