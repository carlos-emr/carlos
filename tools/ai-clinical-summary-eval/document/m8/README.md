# M8 tooling: freeze v2, the three-run runner, the tolerance, the clinician's sheet, the determinism check

Eval-side tools for the frozen evaluation of the CARLOS document summary
(`carlos-m8-freeze-plan-20261201.md`, `carlos-summary-eval-freeze-design-20261201.md` sections 3, 3a and 4). Python
standard library only, offline except where stated. **Nothing here has been run on a held-back note**: it is built and
tested on development data and on synthetic records. Clinical validity: not established.

| Tool | What it does |
| --- | --- |
| `freeze_v2.py write` / `check` | Writes `FIXTURE-FREEZE-v2.json` and refuses (exit 1, one line per thing that moved) if anything moved since. It NAMES the candidate chain: the head of each pull request (`--pr N=<40-hex>`; `check --live-heads` reads `gh pr view`, or `--heads-file`), the sha256 of the gateway (Python), Java and resource files of the candidate's checkout (`--candidate-tools`, or `CARLOS_DRAFT_TOOLS`), v1's own hash and documents, the model identity, the decision rule text and these tools. It refuses to freeze uncommitted files, a missing or short head, a document that no longer matches v1, and an unverifiable head. |
| `holdout_runner.py` | One run of three: the frozen candidate (`--code candidate`) or the baseline code (`--code baseline`) over a split, raw answers recorded one line per document. It checks the freeze first (a moved freeze sends nothing), checks each document's hash before sending it, stops after three failures in a row (reported incomplete, never retried), logs one cost line to the required `--runs-log FILE` (real runs: the run owner's log; there is no default, so a test cannot reach the real log), and for the held-back split needs `--holdout-confirmed`, never overwrites or resumes a file, and prints only the position, answered or not, and seconds: no label, no text. |
| `tolerance.py` | The three-run comparison by the tolerance written before the run: refusals (the candidate's worst run against the baseline's worst), points shown as the document's own words and points left out (at most 2 points of the points written, mean against mean), flags from the frozen scorer (any candidate run above the baseline's worst), latency (at most 30 % above, gaps inside the baseline's own spread are no difference) and the documents the baseline always answered. Rule 1 is PENDING until the clinician's sheet exists. Rules 2 and 3 are PENDING until `--facts FILE` (the key facts, from `answers_to_facts.py`; `facts_rules.py`) is given; the tool refuses pending facts unless `--allow-pending-facts`, and open facts give PENDING, never PASS. **Rule 2** fails when a fact the baseline found in ALL THREE of its runs of that document is missing from any candidate run, and when a fact the baseline found in at least one run is found in NONE of the candidate's three runs (never finding what the baseline sometimes finds is not noise; this closes the case where the baseline's own spread would otherwise hide it from rule 3). A fact the baseline found in only one or two runs that some candidate run misses while another finds it is reported, not failed, and the any-baseline-run reading is printed beside it as information, never as the gate. The screens freeze skips the shared keys the screens also use (`global.btnClose`, `global.btnBack`, `dms.incomingDocs.*`); the freeze text says so. **Rule 3** fails when the candidate's mean facts found per run is below the baseline's mean by more than the baseline's own spread (largest minus smallest run), for all required facts and for the critical ones separately. A fact counts as found when its patterns match the points' text with the M5 measures' matcher: a candidate until a person confirms it on the sheet. These readings are also in the freeze's decision-rule text. Its report names a document by position, never by label. |
| `review_sheet.py generate` / `check` | The clinician's CSV (and a cover page): every flagged point, a seeded fifth of the others, at least one per document, every point left out, every point shown as the document's own words, every added negative. Rows are content-bound (`review_id`); `check` refuses an edited, stale, duplicate or unknown row, a duplicate column and a verdict not allowed for the kind of row, treats a blank as pending, and fails the candidate on one `wrong` or `unsupported` (any of two reviewers). |
| `determinism_check.py` | Two identical requests per development note to the local Ollama model, compared by sha256. Only a model already on the host (it reads `/api/tags` first); no code path pulls, creates or deletes. Prints identical or not, lengths and times, never an answer. |

## One command: `run_eval.py` (test the current model, compare another model with it)

```
run_eval.py current --baseline-tools B --out-dir DIR --runs-log FILE                    # prints the plan
run_eval.py current --baseline-tools B --out-dir DIR --runs-log FILE --yes-send         # sends the frozen development notes
run_eval.py compare --candidate qwen3.5-9b --baseline-tools B --out-dir DIR --runs-log FILE --yes-send
```

- **What it runs.** The frozen DEVELOPMENT notes (committed FAKE documents) through the frozen BASELINE pipeline, three runs per
  model, each by `holdout_runner.py`, so every rule above still holds (freeze check, document hashes, stop after three failures
  in a row, the cost line, the derived record file name). Only the model changes in a comparison.
- **The run log** (`--runs-log FILE`) is required and has no default, as for `holdout_runner.py`: the wrapper passes it to every
  runner command and checks that it opens for append before the first note is sent. A plan without `--yes-send` does not open it.
- **Models** are listed in `models.json`: exactly one `current`, any number of `candidate` entries. To test a new model add an
  entry, then write its freeze once: `freeze_v2.py write --candidate-tools tools/ai-clinical-summary-draft --baseline-tools B
  --pr NUMBER=<40-hex head> --model-identity ID --out FIXTURE-FREEZE-v2-NAME.json` (the wrapper prints this exact command with the
  identity filled in when the file is missing, and never writes a freeze itself).
- **`B`** is `tools/ai-clinical-summary-draft` of a checkout of the v1 source commit (`FIXTURE-FREEZE.json`, `source_commit`),
  NOT of this branch: this branch's draft tools are no longer the code v1 froze, and `freeze_v2.py` refuses them as the baseline.
- **Output** goes outside the repository (`--out-dir`; the wrapper refuses a folder inside this repository or inside any other git
  checkout or worktree): the record files, then `current-report/` or `compare-NAME-report/` with `report.md` (one page) and
  `report.json`. A run whose record file is already complete is not sent again. `compare` applies `tolerance.py`'s rules 4a, 5
  and 6 to the two models' runs (each side was checked against its own freeze); rules that need a clinician's sheet or confirmed
  facts stay PENDING.
- **What it does not do.** It never sends anything without `--yes-send`, never touches the held-back split (no flag exists; that
  stays the ledgered `holdout_runner.py` route), and never compares a candidate PIPELINE: that is `freeze_v2.py`,
  `holdout_runner.py` and `tolerance.py` with a freeze that names the candidate's code. Every report ends with "clinical
  validity: not established".
- **Not yet run against a real model.** The 22 tests in `tests/test_run_eval.py` use a fake runner; one of them checks every flag
  the wrapper passes against `holdout_runner.py`'s own command line. The first real `--yes-send` is the maintainer's to start on
  purpose (it spends model money).

## What the run is bound to (review of #6450)

An independent review found that the freeze, the runs and the verdicts were not bound to each other. Now:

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
- **The freeze file is pinned.** `freeze_v2.py sha` prints its sha256 for the run's owner to record before the first held-back call;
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
   in a clean checkout of the candidate. Commit the file, run `freeze_v2.py sha --freeze FILE`, and have the run's owner RECORD that
   sha256. **This comes before any held-back output exists.**
3. Three candidate runs: `holdout_runner.py --split holdout --code candidate --run 1 --out-dir DIR --holdout-confirmed
   --expect-freeze-sha256 <recorded> --live-heads --runs-log FILE`, then 2 and 3 (no `--limit`; each run is started once: see the ledger).
4. Three baseline runs on the same notes (`--code baseline`, `--baseline-tools` the code v1 froze), only after the freeze, so the
   baseline is not seen before the candidate is fixed.
5. `review_sheet.py generate --runs C1 C2 C3 --baseline-runs B1 B2 B3 --freeze F --split holdout --out DIR` (the BLINDED sheet and
   its `key.json`; give the reviewers `review.csv` and `cover.md` only), `tolerance.py --freeze F` for the counts.
6. When the sheet is back: `review_sheet.py check ... --sheet S [S2] --key key.json --out summary.json`, then
   `tolerance.py --freeze F --review-summary summary.json` (the summary is bound to these run files and this freeze).

## The local route: the run that gates the pilot (plan D2, 3 Dec)

The held-back run on the clinic AI machine's local model gates the pilot; the hosted candidate and baseline runs are the
comparison. The freeze plan and the day's commands were kept with the pilot's run records.

- `freeze_v2.py write ... --local-model-identity ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>
  --local-digest <64 hex> --local-seed N --local-runs-allowed 1|3 --ollama-version V --ai-machine-spki <64 hex> --ai-machine-asset TAG`
  (all of them or none) adds `local_confirmation`, `ai_machine` (the gateway server key's SPKI sha256 and the asset tag; the pilot's
  `clinic.server_key_sha256` must equal the SPKI) and `local_run_config`, and sets `policy.gate` to `local`. The identity must agree
  with the digest and seed beside it and must say the transport's own settings (ctx 32768, predict 4096, think off).
  `--pr` takes up to 20 heads: the 16 chain heads, then L1 and L2.
- **Freeze day uses `--local-runs-allowed 3`.** One held-back local run may stand for three (`--local-runs-allowed 1`) only on
  evidence from the run's own path (review point S1; `local_evidence.py`): development local runs 1 and 2 of THIS freeze, made
  with `holdout_runner.py --split development --code local --run 1|2 --asset TAG`, through the pre-screen, fencing, review and
  repair and L1's transport.
  - They count only if all of these hold:
    - they cover the same notes, at least three different development notes, in the freeze's order, all accepted;
    - for every note, the accepted output's sha256 and each model call's answer sha256 are identical;
    - every record is on the frozen machine with the model in one placement.
  - With runs allowed 1, the held-back run is refused before it starts without that evidence.
  - Before its ledger start, one development note warms the model, and its placement must already be the evidence's.
    Otherwise it exits with no held-back note sent and the run not spent.
  - A placement change during the run voids it.
  - The gate needs `tolerance.py --local L1 --gate local --local-determinism D1 D2` and checks all of it again.
  - If the two runs differ, the freeze is written again with 3: no held-back note has been sent yet.
  - `determinism_check.py --local-identity` (one direct chat per note, under the run's options) is only an early hint for
    choosing; it is not evidence.
- **The machine is part of the measurement** (review point S2). Every local record carries `machine`: the asset tag
  (`--asset`, which must be the freeze's `ai_machine.asset_tag`; `check --code local --asset TAG` refuses another machine)
  and the model's placement from Ollama's `/api/ps` (`size`, `size_vram`), read after each document.
  - The first document fixes the placement, or the evidence's does for a held-back run standing for three. A CPU fallback or
    another GPU split mid-run voids the run.
  - The gate refuses local records from another machine, or with the placement changing within a run.
- `local_run_config` is the candidate's frozen `run_config` with the upstream swapped for the local model (`model` the tag,
  `provider` `ollama-local`, `upstream` `ollama`, `ollama_digest`, `seed`). The AI machine has no OpenRouter config and needs none:
  the local run rebuilds its configuration from the freeze. The loopback URL is configuration, not part of it.
- `freeze_v2.py check --code local --model-identity <the local identity>` is the AI machine's check: everything the hosted check
  compares except re-reading the hosted private config, plus the freeze's local sections against each other.
- **The clinic gateway's code identity** (4 Dec; L2's `clinic.gateway_code_sha256` pins it).
  - When the candidate has the clinic gateway (`local_mode.py`), `write` records `gateway_identity`:
    - `code_sha256`, the value of the gateway's `local_mode.code_identity()` and what its `/health` reports;
    - the sha256 and size of every file that value covers: each `.py`, `.txt` and `.json` file directly in the gateway
      folder, and five resources.
  - `write` checks the freeze's rule against the gateway's own function (run with `python3 -I -B`, nothing written) and
    refuses if they differ. The local route is refused without it.
  - `check` compares the folder file by file. With `--health-code-sha256 HEX` (the AI machine's `/health` value) it
    compares that too.
  - On the AI machine, with no git, `freeze_v2.py gateway --freeze FILE --gateway-dir <the gateway folder as it runs>
    [--health-code-sha256 HEX]` names each file that is missing, changed or added. It prints
    `GATEWAY FROZEN: clinic.gateway_code_sha256=<value>`, the line the pilot configuration copies.
  - A private config file left in the gateway folder counts as an added `.json` and changes `/health`'s value: keep it
    outside the folder.
- **What the candidate is made of** (review point, 4 Dec). Checking that the named heads did not move says
  nothing about what else the candidate holds, so `write` and `check` also read its history:
  - every named head must be an ancestor of the candidate's commit;
  - every commit no named head reaches must be a merge whose other parents bring in nothing beyond the named heads, or a
    commit given with `write --allow-commit SHA40` (a recorded stack-only patch, such as C3's stack-7 commit `b0ec0bdbaa4`);
  - anything else is refused, as is an allowed commit that is not in the candidate;
  - the freeze records the merges and the allowed commits (`candidate.composition`). `check` re-reads them against the
    frozen heads, at the frozen candidate commit (`candidate.repo_commit`, which must be in the checked-out history).
  - Committing the freeze (freeze-day step 1.4) puts one commit on top of the candidate. `check` (and the run's
    preflight) accepts exactly that: nothing after the candidate commit, or ONE commit, a non-merge child of it, whose
    only change is the freeze file being checked (`--freeze`). Any other commit after the freeze is refused (freeze-day
    rehearsal, 4 Dec: before this, a committed freeze failed `check`, and an uncommitted one failed
    `--expect-freeze-sha256`'s "not tracked").
  - Merge resolutions are not judged here (the candidate's files are frozen by hash, and resolutions are reviewed), but
    each merge's own changes are measured with `git diff-tree --cc` and recorded: the files, the changed lines in the
    resolved hunks, and the lines in no parent at all (code the merge itself wrote). `write` prints each merge that has
    any, and `check` prints them again as "frozen merge …" and refuses if the candidate's merges no longer match the
    record. On C3 `2a5e91978da`, 3 of 13 merges carry one: `7b6a5bffbb4` (openrouter_agent.py, 14 lines, 2 in no
    parent), `f8b312b47ed` (DocumentSummaryExcerptUnitTest.java, 66, 0) and `b881199095e` (openrouter_agent.py, 12, 0).
  - `MAX_PR_HEADS` is 32. 20 pull requests were named on 4 Dec.
- **The pilot's pre-screen settings** (review point, 4 Dec: `prescreen_fence` was in neither the freeze nor `/health`).
  - A local freeze requires `prescreen` on and `prescreen_fence` set (true or false) in the run configuration it records.
    The real config reader always fills both from the gateway's defaults, so this refuses only an edited configuration.
  - `check --health-json FILE` and `gateway --health-json FILE` compare the AI machine's saved `/health` report with the
    freeze: `code_sha256`, `prescreen`, `prescreen_fence`, `model` and `digest`.
  - A gateway that does not report `prescreen_fence` (older than #6510's) fails the comparison.
- `holdout_runner.py --code local --ollama-url http://127.0.0.1:<port> --model-identity <the local identity> ...` runs the
  candidate's code through **L1's `ollama_upstream.OllamaTransport`**, imported from the candidate's own gateway directory, so the run
  measures the transport the pilot runs. It refuses a freeze without `local_confirmation`, a run number above `runs_allowed`,
  `--ollama-url` on a hosted run, and a model whose digest or Ollama version is not the freeze's (checked before the ledger's start,
  so nothing is started or sent). The model is checked again before and after every document; a change voids the run (it is never
  counted as a refusal). The 540 s deadline is the candidate's, unchanged. The ledger and the record file treat `local` as a code of its
  own (`<freeze>-holdout-local-run1.jsonl`). The cost line adds `host=<asset tag> ollama=<v> digest=<12>`.
- `served_problems` accepts provider `ollama-local` only under a local identity, and then only it and only the frozen tag.
- `tolerance.py ... --local L1 [L2 L3] --gate local` scores the local run(s) as the candidate against the three baseline runs.
  - It requires the freeze's `policy.gate` to be `local`, and `--gate` must match it either way.
  - It requires exactly `runs_allowed` local files, numbered 1..n, each THE local run of this freeze: local identity,
    `local_run_config`, provider `ollama-local`, the freeze's documents.
  - With `runs_allowed` 1 (the development runs were identical) the one run stands for all three: its refusals are the worst and
    the mean, and a document it refused counts as refused in every run (rule 6).
  - The hosted candidate's three runs are scored beside it under `hosted_candidate_not_gating` and never change the overall.
  - A review summary is bound to the local run files: build the sheet with `review_sheet.py generate|check --side local --runs L1 ...`.

## Record fields the sheet and the tolerance read

The records are `run_candidate.py`'s: `label`, `accepted`, `output.points[{text, evidence[]}]`, `seconds`, `calls`, `review_trace`.
Beyond those, the gateway (`document_distill.run`, commit `7721c4bc99`, #6448) writes on the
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
- The local route: 27 offline tests (`tests/test_m8_local.py`) with a FAKE gateway and a FAKE `ollama_upstream` in a temporary tools
  directory: the identity's parts and refusals, the local configuration, the served-model checks both ways, the local sections and
  the AI machine's check (which reads no hosted config), the runner's start, mid-run and configuration refusals, the ledger key,
  the local gate in `tolerance.py` (one run standing for three, three runs, refusals, the hosted comparison never deciding), and
  both CLIs. Three guards were mutation-checked in a scratch copy (the gate check, the hosted labels' removal, the after-document
  model check): each mutant failed the test written for it. Once, by hand and not committed: the runner with L1's REAL `ollama_upstream.py` (at `ba0038c392`) against a FAKE Ollama
  HTTP server on loopback: verified at the start, `think` false, `num_ctx` 32768 and the frozen seed in every call, provider
  `ollama-local` recorded, a swapped digest refused. Not run: a real Ollama model, the real gateway pipeline on the local model,
  the sheet's "rows where the hosted candidate differs" (the hosted comparison is counts only).
- **Not run:** any held-back note; the real model through `holdout_runner.py` (its OpenRouter call is the same code as `run_candidate.py`,
  but this file's wrapper has not made a request); the determinism check against a real Ollama model; `--live-heads` against GitHub;
  a clinician filling in a sheet.
