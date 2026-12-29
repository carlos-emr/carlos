# Installed packages across the change from Struts to Spring MVC

Question of this test: can a clinic upgrade from the last version with Struts, install the same version again and go back,
without losing data or settings and without leftovers of the other version? State of 29 December 2026.

## State

**Ontario is done.** The old version (commit 7937e1dee0, CI run 52525035631) was installed fresh in an Ubuntu 26.04 container.
Then: upgrade to the new version (acb97c9b6b, CI run 52525154654), the same version again, back to the old one, and the
new one once more.

- `apt-get` ended with 0 each time, dpkg asked no question, and no unit failed. `scripts/deb-upgrade-verify.sh` gave 47 passed, 0
  failed after each step. After the last step it first gave 47, 1, because Tomcat was still starting; repeated later 47, 0.
- Nothing was lost: 533 tables, 156 Flyway entries, schema, grants, documents, 13 settings changed by an operator, and a FAKE
  patient with 20 rows in 14 tables, checked in the tables, on the pages and for the PDF byte for byte.
- No leftovers: the new version has no Struts file and no `*2Action*` class, the old one no class of `app/mvc`. No compiled JSP
  was older than the start of Tomcat, because the start script deletes them.
- Of 184 addresses only `/administration/` has another status (404, now 200). 44 or 45 main pages were opened after each step, without a script error.
- Going back needs `apt-get install --allow-downgrades ./*.deb`; without the option apt stops and changes nothing. The
  database needs nothing: there is no migration between the two versions.
- Each change of the packages ends all sessions, in both directions. Open windows go to the sign-in page.
- Time without a 200 from the front door: 172, 156, 198 and 524 s on a machine under heavy load. Each `apt-get` took 171 to 399 s.

**Browser checks on the upgraded install.** Smoke tier after the upgrade: 10 passed, 3 failed. After the last step 12 more passed:
`oauth-token-lifecycle`, `billing-bc-province-guard`, `document-upload`, `eform-saved-render`, `prevention-lifecycle`,
`allergy-custom-lifecycle`, `report-obec-file`, `billing-on-invoice-letterhead`, `lab-forward-picker`,
`clinical-forms-save-reopen-mental-health-reopen`, `authz-read-role-matrix`, `mcedt-mailbox-outbox-short-name`.
The three failures of the smoke tier: `document-upload` (time limit under load, passed later) and two that are the same with the old
version (see the last section).

## Not finished

- **British Columbia:** nothing but the fresh install of the CI job "Debian build and installed smoke", which passed for both versions.
- **Published beta 12 to the new version, and back:** only the package files were compared.
- **`contact-lifecycle`** (Ontario only) failed once on the new version: `contacts: clicking opened no popup within 20000ms`. The same
  link had opened its window at least three times before in the same run, which speaks for the load of the machine. But the class
  behind the window is one that changed (`ContactController`, before `Contact2Action`). It was neither repeated nor run with the old version.
- `document-add-link` never came to a result: its own limit of 180 s was too short under load. `tickler-bulk-state-actions` and
  `inbox-document-dates` were interrupted.
- CI runs 40 of the 1,149 browser checks for Ontario and 37 of the same 40 for British Columbia. The complete suite has not run on
  this change, in neither province.
- Not tested: own logging configuration, own JSPs, installed form packages, a real certificate, AppArmor, and restoring a
  backup of the old version into the new one.

## Next steps

1. **`contact-lifecycle` on both versions.** Cheapest on GitHub: add `--only contact-lifecycle` for Ontario to the list in
   `.github/workflows/package-smoke.yml` on a test branch. Locally: `sample.sh CONTAINER NAME TREE lists/repeat-1.txt` on the new version. If it
   fails again on a quiet machine, go back to the old version (step 4 below) and run it there with the scripts of the old version.
2. **British Columbia**, then **beta 12**, as described below.
3. **Browser checks that should run first after this change**, because CI runs none or few of them:
   - the 52 checks that only British Columbia has (`lists/order-bc-own.txt`): all billing pages of the province moved, and CI runs
     none of these checks;
   - `lists/sample-on.txt`: one check for each module, chosen for what the two frameworks do differently;
   - uploads, because the parts of a request are read by other code: `lab-upload*`, `patient-photo-upload`, `billing-bc-remittance-upload`,
     `admin-login-agreement-upload`, `document-upload`;
   - answers that are no page (PDF, CSV, ZIP): `direct-response-contract`, `export-content-*`;
   - rights and methods, now declared at the handler: `authz-*`, `get-reject-*`, `csrf-*`;
   - binding of long forms, with empty values and boxes that are not ticked: `clinical-forms-save-reopen*`, `double-submit-*`;
   - broad walks that find a dead address cheaply: `page-health-*`, `surface-audit:*`, `admin-index-links`, `retired-view-aliases`.
4. **The complete suite on GitHub's runners**: see "Complete browser suite" below.

### How the package run is repeated

The scripts are in `tools/packages/`. Copy them to `$UPG/bin`, `lists/` to `$UPG/meta`, and set `UPG` to your working directory. They ran
in one place only, and since their paths were replaced by `$UPG` only the syntax was checked: read each one before you use it. `getset.sh` names the two CI artifacts of the Ontario run and serves only as an example.

1. **Packages.** `gh run download RUN --name pr-debs --dir $UPG/dl/old`, the same for the new set (570 MB each, kept for 7
   days; those of run 52525035631 until 5 January 2027). Then `sha256sum -c SHA256SUMS`. If `carlos-ctl_*.deb` is not in the set:
   `debian/fetch-carlos-ctl.sh DIR`.
2. **Numbers.** Both builds are called `2026.09.0~snapshot33`, and dpkg then sees no upgrade. `reversion.sh SRC DST '2026.09.0~snapshot33'
   '2026.09.0~snapshot34'` makes a copy with a test-only number (DST: an empty directory). It changes only the control part.
   Not needed if `dpkg-deb -f` shows two different versions. For beta 12 it is not needed either.
3. **Trees.** The checks must be those of the installed version: `git archive COMMIT | tar -x` into `$UPG/old-tree` and `$UPG/meta/new-tree`.
4. **Container.** Image: `docker build --build-context debs=$UPG/dl/old -t upg-validation:26.04 .` with the `Dockerfile` and your CA bundle
   beside it as `extra-ca.crt`. It expects Node 22 in `/opt/node22`, and `playwright` 1.61.1, `axe-core` 4.14.0, `entities` 4.5.0 and
   `pngjs` 7.0.0 in `$UPG/nodemods/node_modules`. Then, with `CARLOS_DISPOSABLE_HOST=true CONTAINER=upg-bc CARLOS_PROVINCE=bc
   CONTAINER_NETWORK=bridge DEBS_DIR=$UPG/dl/old LOG_DIR=…` and `UPG_REPO_ROOT` set to a checkout: `deb-docker-validation.upg.sh up`. This is the script
   of the project with other mounts, a heap of 1536 MB and one call of DrugRef before the first sign-in.
5. **Before the first upgrade**, in the container: `operator.sh` (settings that an operator changes; on a small machine also
   `operator2.sh`), `upg-canary.js create /root/upg-out/canary.state.json` with `UPG_TREE=/root/carlos-old` (the FAKE patient),
   `carlos-ctl backup full`, `carlos-ctl backup verify`, `state.sh s1-old old`; on the host `use.sh upg-bc s1-old /root/carlos-old`.
6. **Steps**, on the host. After each one `use.sh CONTAINER STEP TREE`, with the tree of the version that is now installed:
   - `step.sh upg-bc s2-new old new34 --no-remove`
   - `step.sh upg-bc s3-reinstall new34 new34 --reinstall --no-remove`
   - `step.sh upg-bc s4-back new34 old --allow-downgrades`
   - `step.sh upg-bc s5-again old new34 --no-remove`
7. **Comparison.** `pull.sh upg-bc s1-old s2-new …`, then `compare.py` for each pair: `pre-s2-new` with `s2-new` (what the packages did),
   `s1-old` with `s4-back`, `s2-new` with `s5-again`. It covers rows, schema, grants, Flyway, files below `/etc` and in the document
   store, dpkg questions, units, compiled JSPs, addresses and their text, and the log.

Time: about three hours for a province on a busy machine, without the browser checks. Do not
start `use.sh` before `step.sh` has ended, and wait for a 200: the checks sign in at once and fail on a starting Tomcat.

**Beta 12** (tag `2026.08.0-beta12`): `python3 scripts/lib/deb-release-assets.py 2026.08.0-beta12 $UPG/dl/beta12`, a tree of that tag, then the same steps.
41 migrations are newer than beta 12 (19 common, 17 for Ontario, 5 for British Columbia), so the way back is a restored backup, not a downgrade: test that instead of step 4. Expect questions of dpkg:
22 configuration files became 25 and most of them differ. `operator.sh` edits two of them, `carlos-emr-limits.conf` and
`local-exclusions-before-crs.conf`; the second is the file in which operators are told to keep their own rules.

### Complete browser suite

Wanted: a workflow that runs all browser checks on the packages which CI has already built, started by the label `browser suite`.
Only the design exists (`drafts/browser-suite/design.md`), no code. Measured: a check takes about 30 s on a GitHub runner on average, installing the packages
4 to 6 minutes. So 8 parts for each province are about an hour each, and about two and a half hours in all with 8 at a time.

## Found, not changed

- `debian/carlos-emr.postinst:2760`: the installer waits 10 s for DrugRef (`curl --max-time 10`) and then prints `WARNING: DrugRef did not deploy`, although it
  only answers later (18 s, measured once). The same with the old version.
- `debian/carlos-emr.postinst:2750`: on a slow machine the installer ends with 0 and `the application has not answered after five
  minutes`; the application then works. The script is the same in both versions.
- The schedule reloads itself about every three minutes. If that meets a starting application, the window stays on the error page of
  nginx (`504 Gateway Time-out`). The nginx files are the same in both versions.
- `mutator-get-rejection-live` is red with both versions: eight addresses below `/carlosrx/` refuse GET and HEAD with 403, and the check
  expects 405.
- The check `login` leaves one row each in `oneid_security_audit` and `oneid_security_epoch`, which `--residue-audit` reports. Both versions.
