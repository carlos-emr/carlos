# Golden master: does the new version answer like the old one?

A frozen list of requests (Ontario about 110,000, British Columbia 62,000) is played against the version with Struts and against the new version. For every request the status, the headers, the body,
the log lines, the changed database rows, the stored files and the questions for rights are compared. Whatever is different has to stand in a list of deliberate differences, or it is an error.
The tools are in `tools/golden` (its `README.md` explains every command), `tools/env` (the test server) and `tools/modules`.

**All recordings are gone with the machine they were made on**, and so are the two exploded WARs and the database seeds. There were: the version with Struts (d4e6f6c454) with the complete list twice per province, and with the
selections `quick`, `more`, `rights`; the first Spring version, before the declared rights, with the complete list; 0dd094a1d8 and 2d758bd153 with `quick` and `more`. Only the version with Struts has to be recorded again
(three to four hours of machine time for both provinces, see "Set up from nothing"); every later version is then compared directly with it.

## State on 29 December 2026

Compared last: commit 2d758bd153. **Everything after it has not been compared**: 61 classes and 42 pages with changed code (about 400 more files changed only in comments), 25 new and 31 deleted files of `src/main`,
and 37 operations that moved to addresses of their own (`src/test/resources/mvc/moved-operations.tsv`). That comparison is the first thing to do, see "Next steps".

The table is the result of two steps: Struts against the first Spring version, and that one against 2d758bd153. From now on Struts is compared **directly** with the new version. Tried with the old recordings:

- the receptionist, the users with all rights and without rights, and nobody signed in: 9,673 requests, nothing unexplained;
- every address as a doctor: 11,790 requests, **119 left unexplained**. 34 are PUT, DELETE and PATCH that are answered with 405 now (D50). 44 are answers of `CaseManagementEntry`; the one that was looked at shows one issue
  more for the patient, because the repaired issue search has stored one before (D48). 41 are others: uploads (one log line each), odd addresses such as `/a@b` (404 now), clinical reports, the list of native forms.
  Both steps by themselves explained such differences, so lines for the names of the quick selection are probably all that is missing; but **nobody has read the 119 one by one**.

| What | Requests | Result |
| --- | --- | --- |
| British Columbia: quick selection, later scenes, databases, stored files, rights that are asked | 806 | nothing unexplained |
| British Columbia: users with one right missing, or with one right only | 993 | no user gets more; databases equal; 28 requests differ in their log line or a header, all of known kinds |
| Ontario: scenes, a user with all rights, the receptionist, a user without rights, nobody signed in, sign-in, native forms, later scenes | 12,556 | nothing unexplained |
| Ontario: every address as a doctor, good and bad values, uploads | 11,790 | nothing unexplained, but for one report that was recorded with the wrong rights of the reporting account (right when repeated) |
| Ontario: which right is asked, per request | 24,352 | nothing unexplained |
| Ontario: databases, stored files, fingerprints of scripts, uploads that break off, `Allow` | | **not done for this commit** (nothing unexplained for 0dd094a1d8, the state before) |
| Ontario: users with one right missing, or with one right only | 10,070 | **not done for this commit** (nothing unexplained before the rights were declared) |
| The complete list (173,000 requests), Struts against the first Spring version | 168,293 | nothing unexplained. For a later version: **not done** |
| The first merged operations with addresses of their own (commits after 2d758bd153) | | **not done**: the tools are ready, nothing has been recorded |

## What it proves, and what not

- It proves "the same as before" for what the list asks. 1,159 of the 1,284 addresses gave a real answer (2xx, 3xx); `unreached.tsv` says for each of the other 125, and for 537 declared results, why not:
  mostly outside systems that are not there (DrugRef, Chromium, OLIS, ONE ID, MCEDT, DHDR, Teleplan, SMART, mail), or data the demo database lacks.
- 615 of the 792 operations that get an address of their own had a real answer; the other 178 rows are in `operations-without-answer.tsv`. **The scenes for them are written (`stories/ops-*.txt`, `flows.txt`,
  `bc-flows.txt`) but have never been played.** Expect mistakes in the scenes themselves.
- It does not see: what a browser does with a page (no script is run), `/ws` (REST and SOAP), speed and memory, requests at the same time (`parallel.py` does), stack traces, the order of headers, a decision by the name of a
  role or by program or site.
- Two answers that are equally wrong are equal. A step that is "not on the page" (status -5), a 403, 404 or 500 in both versions proves nothing about the operation behind it.

## Set up from nothing

Needed: Docker, JDK 25, Maven 3.9, Python 3.11 or newer (standard library only), gcc, git; 8 GB of memory for one stack beside a build, about 25 GB of disk (two database seeds of 3 GB, one copy per stack,
two exploded WARs, 500 MB per complete recording). `R` is the clone of the repository, `T` the directory `tools` of this handover, outside the clone or ignored by it.

    export CARLOS_REPO=$R JAVA_HOME=<JDK 25>
    cd $T/env     && gcc -O2 -shared -fPIC -o clock/testclock.so clock/testclock.c          # on glibc 2.39 or older: it is loaded inside the containers
    cd $T/golden  && mkdir -p rights/classes && $JAVA_HOME/bin/javac -d rights/classes rights/src/rights/*.java
    $JAVA_HOME/bin/jar --create --file rights/rights.jar --manifest rights/MANIFEST.MF -C rights/classes .
    cp <plans of this handover>/*-operations.tsv $T/modules/                                 # which operation gets which address

**Seeds** (about 10 minutes each). They are the databases of the development container, one per province:

    $T/env/db-init.sh                                                                        # container carlos-db-seed, volume carlos-dbseed
    $R/scripts/build-demo-additive.sh $R/.devcontainer/db/scripts/development.sql bc $T/env/demo-additive-bc.sql && $T/env/db-init-bc.sh      # carlos-db-seed-bc, carlos-dbseed-bc

Wait for "atabase initialization complete!" and the next "ready for connections" in `docker logs`, then `docker stop` and `docker rm` the container: the volume is the seed. Make both from the same commit and never again: old and new version
have to start from the same rows. A commit with a new database migration needs new seeds, and then new recordings of both versions. The test users (`golden0` without rights, `golden1` a receptionist, `golden2` with all rights) come from `env/users.sql`
at every start of a stack.

**One file is made from the database**: `make_rourke2009.py` writes `files/rourke2009.sql` (one FAKE record with every column filled). With any stack up: `python3 make_rourke2009.py g1`. Without it the scene in `flows.txt` ends with an error.

**The old version** is the tree with Struts of branch `release/xray`: the newest commit of `release/2026.08` that the pull request contains (`git merge-base`; for the fifth push 5b1470c031). The recordings so far were made with
d4e6f6c454, which is 50 commits older; `release.tsv` and the lines with `R1` explain what came in between.

    ./refbuild.sh <commit> struts                                                            # own work tree, clean, WAR, exploded into ../war/struts; about 6 minutes
    for p in on bc; do o=runs/old; [ $p = bc ] && o=runs/old-bc
      RIGHTS=1 ./capture.sh g1 ../war/struts $o $p                                           # the complete list: 95 minutes, British Columbia 50
      ./capture.sh g1 ../war/struts $o $p quick; ./capture.sh g1 ../war/struts $o $p rights  # 37 and 10 minutes; 25 and 4
    done

**The new version**: `mvn clean package -Dmaven.test.skip=true`, explode the WAR, then

    REPO=$R COMMIT=<commit> LISTS="later.tsv later/framework.tsv later/std.tsv later/std-2.tsv later/chart.tsv later/sonar.tsv later/req.tsv" ./step.sh g1 <exploded WAR> <name>

With both versions built from the same release commit, the lines of `release.tsv` and those with the number `R1` explain nothing any more and have to be deleted; the tools say so. If one of them is still needed, that is a finding.

Times are those of a calm machine with 4 cores; beside other builds two to three times as long. One stack at a time is enough: `../env/stack.sh down g1` removes it.

## Next steps

0. **Compare the state of the pull request as it is now.** Record Struts, then the new version with `quick`, `more` and `rights` in both provinces (`step.sh`, and `capture.sh ... rights`). For `LISTS` add `later/bc-commn.tsv`,
   `later/rx.tsv` and `later/on-billing.tsv`; in the last one take out the lines for addresses that are not in `moved-operations.tsv` yet (on this state only `OnAddEdit3rdAddr` and `ViewOnSearch3rdBillAddr` stay).
   Expect differences without a line: the pages of the merged portions were written after the last comparison. Each one is either a line with a number of the register, or a mistake to repair.
1. **The new scenes against Struts.** Try each file on a running stack first (`capture.sh g1 ../war/struts runs/.hold on hold`, then `probe.py g1 stories/ops-admin.txt -v`), repair the scenes, then record the groups of `--more`
   with both versions. Goal: every operation has one request with a real answer and, if it writes, one with changed rows, before it moves. `python3 operations.py runs/old` counts.
2. **Rights with one right missing at a time, Ontario** (`capture.sh ... on rights`, 25 minutes), after every step that touches checks. Then `rights.py` and `diff.py` with `rights-later.tsv` and the lists.
3. **`python3 short.py`** once the complete recordings and the new scenes are there: it makes `short.json`, the short selections per module (3 to 8 minutes each). Record them once with Struts (`runs/short-on`, `runs/short-bc`) and freeze the file.
4. **Every merged module**: `SHORT="<module>" LISTS="... later/<module>.tsv" ./step.sh ...`. `step.sh` makes the table of moved addresses from `src/test/resources/mvc/moved-operations.tsv` and the plans, sends each old request to the new address,
   and adds the checks `moved` (the old forms are refused and change nothing) and `links` (no page and no source uses them). In `later/bc-commn.tsv` and `later/on-billing.tsv` some lines explain ANY change of a page (`.`):
   write what changes instead when the page can be seen. Scenes that press a button which the new page names otherwise need the alternative ` ;> `. In `bc-billing.txt` it is there; in `bc-crawl.txt` (steps with `update=Update`) it is not.
   The last scene of `ops-bc.txt` presses `update=Confirm`, which gets an address of its own: look at its result.
5. **Planted mistakes.** Complete recording: all found (`faults-route.tsv`, `faults-global.tsv`). Quick selection: 27 of 31 (`faults-quick.tsv`): F09 needs the phase `typed`, F31 `parallel.py`, F12 and F28 were planted without effect and are corrected in `plant.py`,
   but not recorded again. Rights: 9 of 10 by `rights.py`, the tenth by the comparison of answers. For moved operations 27 mistakes are written (`faults_moved.py`, for the first merged portions) and none has been recorded: `plant.py --check <webapp> moved` tells which texts have changed.
6. **Two users at once**: `python3 parallel.py g1` on a running stack (5 minutes): eight sessions of two users ask the same address at the same moment. Run it on the final version and once on a WAR with mistake F31, which it has to find.
7. **The final comparison**: Struts rebuilt from the last merged release commit, both versions, both provinces, the complete list, `quick`, `rights`, databases and files. About 8 hours of machine time. Nothing unexplained, no line unused.

## Where the deliberate differences are written

- `expected.tsv`: from Struts to the first Spring version. `later.tsv`, `later/framework.tsv`: the page servlet, uploads, languages. `later/std.tsv` (written by a program, never by hand) and `later/std-2.tsv`: declared rights and methods.
  `later/req.tsv`: values read by single arguments. `later/sonar.tsv`, `later/chart.tsv`: repairs. `later/<module>.tsv`: one module; valid only for a WAR that contains it. `rights-later.tsv`: which right is asked.
- Every line has a number of the register of decisions (D, STD, REQ, SONAR, `<module>-n`) and one sentence. A difference without a number is an error until somebody decides it. Three lines still lack a number: the fax cover page
  (Cancel names its address itself), `role="presentation"` on the page of measurement types, and the 403 instead of 405 for a POST from another web site to `oneId/jwks`, `oneId/status`, `oneId/logoutReturn`.
- `DEFECTS.md`: defects of the version with Struts that the new version keeps on purpose, because the proof is "the same as before".

## What makes a run wrong without a message

- **A WAR that was not built with `clean`**: deleted classes and pages are still in it. `step.sh` warns; the other scripts do not.
- **A list for something that is not in the WAR** (`LISTS`): it explains real mistakes. The same holds for a line with `.` or with the route `*`.
- **`later/*.tsv` without `LISTS`**: `step.sh` then takes all of them.
- **One phase of a group recorded alone.** Phases of a group share the database and the server; the server also remembers things (it goes on refusing the reporting account once it was refused). Always record the whole group.
- **The rights of the reporting account** belong to the version. `stack.sh` loads the file of the WAR. Without it Report by Template and Query by Example only show their refusal, and both versions agree about nothing.
- **Two recordings on one stack at the same time**, or a script changed while it runs (bash reads it line by line): write a new file and rename it.
- **`quick.json` or `rights-plan.json` made again**: other requests, so that nothing fits the old recording. Diff tells only which phases differ in number.
- **A machine under load**: audit rows and drug warnings are written by background threads and can arrive some requests later. The rules know up to three requests. A cluster of such differences in one group: record the group again.
- **`runs/<name>.log` says `bad=1`**, or a `.jsonl` is missing: the phase broke off. The files of the others are still compared.
- **`grep` on recordings without `-a`** says "binary file matches" and shows nothing.
- **A real patient or a real key never belongs into these files.** Everything is FAKE, the made-up names say so.
