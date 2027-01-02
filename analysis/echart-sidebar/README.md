<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
# Classic eChart sidebar experiment (#7865)

**[Results and recommendation for #7692](REPORT.md)** · [144 measured opens](results.csv)

## What changes in the lab

* **stock** uses the release loader and action logic.
* **local** reuses provider display names for identical non-null provider numbers
  only while the Preventions action runs. The map is cleared in `finally`. Role,
  privilege, patient and module checks are unchanged.
* **group** keeps local provider reuse and replaces the two initial Issues POSTs
  with one. Compare **group against local** to isolate the effect of grouping and
  **local against stock** to isolate provider reuse.
  The two actions run serially. Each re-enters patient authorization and module checks
  with independent role checks, then filters the issue list for the signed-in provider and
  program. Only the unfiltered lookup by demographic is common, in an object created
  for that pair. The overlay introduces no session cache, cached access decision or shared rendered fragment.
  Single-panel replacement and retry use the ordinary routes. Cancellation suppresses
  delivery to that consumer. It cannot stop work already sent for the pair.

This is a disposable overlay. It uses internal Struts action calls under the first
request's filter chain. Individual action checks and logging still run, but there is
only one transport/access-log entry. A production design would need to account for
all route-specific interceptors and audit attribution, and test session expiry,
chart switching, program changes and mid-request permission changes separately.
No production endpoint, dependency or release artifact changes.

## Reproduction

Use only an isolated loopback lab with the synthetic legacy fixture. The overlay
is unsuitable for an installed clinic. The fixture uses public demo credentials.
Keep all server logs and the intermediate trace private.

1. Use release/2026.08 at `1e1169c15ea8e376943844eb5f79f1373ecf2c23`, with
   this analysis directory. From the repository root, build with JDK 25 and
   `mvn -B -ntp -DskipTests clean package`. Install the repo's Playwright dependencies
   and Chromium (in order, `CHROME_PATH`, `CHROME_BIN`, `CARLOS_SMOKE_CHROMIUM`,
   `CHROMIUM_PATH`, `CHROMIUM`, then `/usr/bin/chromium`).
2. Create a fresh MariaDB 11.8 instance with lower_case_table_names=1,
   sql_mode=NO_ENGINE_SUBSTITUTION, utf8mb4 and utf8mb4_general_ci (including
   character-set-collations), innodb_flush_log_at_trx_commit=2. Load the Ontario
   common + on migrations and legacy branch of
   `.devcontainer/db/scripts/populate_db.sh` (`CARLOS_DEMO_PROFILE=legacy`).
   Only the carlos schema through admin_test_account.sql is needed. Apply
   [fixture.sql](fixture.sql) once. Use the devcontainer override properties with
   local database settings and document paths, copying the shipped
   `demo-hrm-diagnostic-imaging.xml` into DOCUMENT_DIR. Keep the MariaDB driver.
3. Bind a fresh Tomcat 11 HTTP connector to 127.0.0.1:8095 with autoDeploy off.
   Extract the lab copy once, pointing ANNOTATIONS at the SpotBugs annotations
   JAR from the Maven cache. The installer recompiles five release sources plus Panels and Probe, then updates
   the integrity hash of the modified client in this exploded deployment only.

   ```sh
   lab=analysis/echart-sidebar
   python3 "$lab/overlay.py" "$CATALINA_HOME" target/*.war "$ANNOTATIONS"
   export CATALINA_OPTS="-Xms2g -Xmx4g -XX:+UseCompactObjectHeaders --add-opens=java.base/java.net=ALL-UNNAMED -Djava.awt.headless=true -Dcarlos_override_properties=$override -Dlab.trace=$trace"
   ```

4. Use an empty absolute trace file per experiment, appending across starts. Set `work` to a private output directory.
   Start Tomcat, export JVM and DB as the Tomcat and MariaDB process IDs on
   Linux (USER_HZ=100, cgroup v2), and run the command below for each start
   number 1, 2, 3. Restart Tomcat between runs, keeping MariaDB warm. Omit the
   number for a smoke run including individual reload checks.

   ```sh
   node "$lab/run.cjs" "$start" > "$work/$start.jsonl"
   # After the third run in a working copy of this analysis directory
   python3 "$lab/summarize.py" "$trace" "$work"/{1,2,3}.jsonl
   ```

5. Run `python3 analysis/echart-sidebar/summarize.py` without arguments to read
   the checked-in results. Run `node analysis/echart-sidebar/pair.test.cjs` and
   `python3 -B -m unittest discover analysis/echart-sidebar` for the isolated tests.

## Measurement contract

Each start uses a new Chromium process with two signed-in contexts and warmed HTTP caches.
Each open gets a fresh page. The small chart is demographic 12 (40 note rows),
the large chart 1 (289 rows). Provider 999998 has doctor + admin, provider 1 only
doctor. The fixture makes resolved Issues admin-only and gives the charts distinct
markers. The outer gate in
[EctDisplayAction](../../src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayAction.java)
builds `_resolvedissues` from the command and checks the configured privilege
before the action invokes `filterIssues`. A module denial returns the empty
fragment. The separate issue-role filter selects individual rows for permitted
viewers. A run stops on the wrong chart, missing allowed marker, nonempty denied
panel, failed module, application HTTP/network error, script error or unexpected
number of standalone resolved calls. Browser teardown releases note locks. The
warmup also checks reload URLs and reloads allowed panels individually.

For each start warm stock, local, group in order, each with admin/large then doctor/small.
Exclude these six opens. In each of two rounds visit admin/large, doctor/small,
admin/small, doctor/large, then the first two together and the second two together.
Rotate the three modes left by (zero-based case index + start number − 1) modulo
three, reversing that order on round two. The CSV is in execution order.
Two clients model an overlapping pair of clinicians. These are closed batches,
so the throughput numbers do not estimate maximum capacity.

* Browser ms from navigation start. `load` is loadEventEnd, `history` the first
  animation frame with a note body in the chart, `notes` also requires a laid-out,
  enabled writable note textarea. The individual panel columns and `sidebar` are
  first observed settled frames for each logical module and the entire sidebar.
  Simultaneous completions can land in one frame. `last` is the latest response
  end among same-app document/fetch/XHR requests observed through completion and
  drain, including redirects. `tail` identifies its path leaf. The count excludes static
  assets, session heartbeat, login and subsequent lock cleanup.
* SQL and allocation come from synchronous document/iframe/empty-destination
  servlet threads tagged by open ID. The JDBC wrapper counts SELECT executions
  and successful JDBC commit calls. It fingerprints statement text with the
  driver's parameter rendering, salted per JVM. Exact here means identical driver
  representations, not normalized query shapes or a wire capture. Driver truncation
  or ambiguous values can collapse distinct bindings. Families use the first FROM
  table. `within` counts copies after the first in each request. `across` counts
  one per additional request for the same fingerprint in that open. Neither
  implies it is safe to reuse those results.
* `allocation` is worker bytes, `threadMs` worker CPU. These include probe overhead
  and exclude other threads. `java`, `db`, `throttled` and `elapsed` are **whole
  batch** ms repeated on both rows of a pair. Process CPU includes background
  work. Throttling is accumulated cgroup time, not a percentage. Throughput is
  completed opens divided by total timed batch wall time (navigation through
  verification, excluding page setup and teardown). Medians use the mean of the
  middle pair, p95 uses nearest rank.
