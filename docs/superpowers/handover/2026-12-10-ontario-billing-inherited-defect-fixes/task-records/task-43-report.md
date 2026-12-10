# Task 43 report: browser environment and the unfixed packages

Status: DONE_WITH_CONCERNS (environment works and the known check passes; concerns are environment
notes for later tasks, not repository defects).

No repository file was changed and nothing was committed. `git status` in `/home/user/carlos` is
clean. Note: HEAD moved from `3bf17868c7` to `cf9741e6db` while I worked. That commit is not mine.

`$SCRATCH` = `/tmp/claude-0/s/964493108428/scratchpad`. The proxy at run time was
`HTTPS_PROXY=http://127.0.0.1:36833`.

## Step 1: Docker

```
nohup dockerd > $SCRATCH/dockerd-t43.log 2>&1 &
# loop until `docker info` succeeds
docker pull ubuntu:26.04
```

- The daemon came up with cgroup v1 / hybrid and overlayfs. It inherits `HTTPS Proxy: http://127.0.0.1:36833`.
- `ubuntu:26.04` was in fact already present (digest `sha256:a8417def…d7edd`). The pull reported "Image is up to date".
- dockerd is still running in the background. Its log is `$SCRATCH/dockerd-t43.log`.

## Step 2: unfixed packages

The worktree `$SCRATCH/c-r08` was reused. I checked it first: HEAD `998bbf0d52092d4d6da8979bef17693d7cef647e`
and `git status` clean. I did not touch `c-base` or `c-build`.

### carlos-emr and carlos-emr-drugref

The build ran in an `ubuntu:26.04` container with `--network host`, following package-smoke.yml job `build`:
- apt sources rewritten to `https://`.
- `Acquire::https::CaInfo` set to `/run/carlos-ci-ca.crt` (the ca-bundle mounted read-only), and `Acquire::https::Proxy` set to the session proxy.
- The job's exact package list was installed.
- The proxy CA went into the system store with `update-ca-certificates`, which also updates the Java cacerts.

Scripts: `$SCRATCH/t43/bin/in-container-build.sh` (apt + CA + build) and `$SCRATCH/t43/bin/in-container-rebuild.sh` (build only).

Final, successful command (attempt 3):
```
docker run -d --name carlos-t43-build-unfixed --network host \
  -v $SCRATCH/build-unfixed:/build -v $SCRATCH/c-r08:/build/carlos \
  -v /home/user/carlos/.git:/home/user/carlos/.git:ro -v /root/.m2:/root/.m2 -v $SCRATCH/t43/bin:/t43:ro \
  -e HTTPS_PROXY="$HTTPS_PROXY" -e https_proxy="$HTTPS_PROXY" -e PROXY="$HTTPS_PROXY" \
  -e MAVEN_OPTS="-Xmx3g -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=36833" \
  carlos-t43-buildenv:26.04 bash -c 'env -u JAVA_TOOL_OPTIONS /t43/in-container-rebuild.sh > /build/build.log 2>&1; echo "EXIT $?" >> /build/build.log'
```
(`carlos-t43-buildenv:26.04` is a `docker commit` of the attempt-1 container after its apt and CA set-up.)

Toolchain: OpenJDK 25.0.5.1 (Ubuntu 26.04), Maven 3.9.12, debhelper 13.31ubuntu1. The CARLOS Maven build was BUILD SUCCESS.
- Chromium came from `storage.googleapis.com` at rev 1685886. The build log shows "sha256 ok" for both the browser and the driver.
- DrugRef was built from `bae19b0127…` (pin tag 1.0.2). The build warned that the tag is not published yet and built the pinned commit.
- Flyway runner tests: PASS. WAR container-API check: PASS (252 jars).

### carlos-ctl

`candidate_cli_package.py describe` reports `{"mode": "source-built", "version": "1.3.9"}`. The 1.3.9 release asset does
not exist on GitHub (404), so `fetch-carlos-ctl.sh` cannot work. I followed the CI source-built path instead:
```
git clone https://github.com/carlos-emr/carlos-ctl.git $SCRATCH/ctl-src/source
git -C $SCRATCH/ctl-src/source checkout 4dd81079b63ff892dda18638e3569de3a8769d66
docker run -d --name carlos-t43-build-ctl --network host -v /root/.ccr/ca-bundle.crt:/run/carlos-ci-ca.crt:ro \
  -v $SCRATCH/ctl-src:/ctl -v $SCRATCH/c-r08:/carlos:ro -v $SCRATCH/debs-unfixed:/out -v $SCRATCH/t43/bin:/t43:ro \
  -e PROXY="$HTTPS_PROXY" -e PYTHONDONTWRITEBYTECODE=1 ... ubuntu:26.04 /t43/in-container-ctl.sh
#   -> candidate_cli_package.py build --source /ctl/source --destination /out ; ... verify --destination /out
```
- The CLI's unit suite ran 2155 tests: OK (skipped=234). The ERROR lines in that log are expected negative-test output.
- `verify` passed, so the bytes match the reviewed SHA-256.

### Packages in `$SCRATCH/debs-unfixed` (SHA256SUMS written there)

| Package | Version | Arch | SHA-256 |
|---|---|---|---|
| carlos-emr | 2026.09.0~snapshot33 | amd64 | eb9dc82793ed9ed1fb9e675ce53a0814ba98f5568fc9fef2e3a732b35598949e |
| carlos-emr-drugref | 2026.09.0~snapshot33 | all | 36899ac895cd7768b2c40669cf70c56506c6144a4b631f18175e1389eadf5ca8 |
| carlos-ctl | 1.3.9 | all | d305b2e4569bd17c3a4b26d1d37de00c36c6b17458d1403b3a40193b82009f92 (= reviewed pin) |

The directory also holds the `.buildinfo` and `.changes` files. The installed `carlos-build.properties` reads
`build.version=2026.08.0-beta11-SNAPSHOT`, `build.number=2026.09.0~snapshot33`.

### Cleanup

- Ran `fakeroot debian/rules clean` in the build-env container, which removed `debian/build`, including its private `m2` (366M).
- Removed `target/` (1.2G) inside the container.
- `c-r08` is back to clean `git status` at `998bbf0d52`.
- Kept:
  - the checksum-verified Chromium as `$SCRATCH/build-cache/chromium` (687M), usable as `CHROMIUM_DIST` for the fixed build;
  - the build logs in `$SCRATCH/build-unfixed/`;
  - the image `carlos-t43-buildenv:26.04`.
- The build containers were removed. About 44 GB is free.

## Step 3: unfixed install

```
cd /home/user/carlos
CARLOS_DISPOSABLE_HOST=true DEBS_DIR=$SCRATCH/debs-unfixed CARLOS_PROVINCE=on \
  BUILD_PROXY=http://127.0.0.1:36833 BUILD_CA_BUNDLE=/root/.ccr/ca-bundle.crt APT_FORCE_HTTPS=true \
  LOG_DIR=$SCRATCH/t43/logs-unfixed scripts/deb-docker-validation.sh up
```

Output:
- `carlos-ctl check: all checks passed`. It reported 462 tables, 106 Flyway migrations, and QBE as `carlos_report`.
- Fixtures staged.
- First-login reset done.
- Vascular dictionary initialised.
- `ready: https://127.0.0.1/carlos (suite environment in carlos-deb-validation:/root/suite-env.sh)`.

The install log has no "NOT ready" line. carlos-emr, nginx and mariadb are all active. The logs are in
`$SCRATCH/t43/logs-unfixed/` (install.log, carlos-ctl-check.log, fixtures.log, first-login-reset.log, …) and
`$SCRATCH/t43/up-unfixed.log`.

## Step 4: known check

```
docker exec carlos-deb-validation bash -c '. /root/suite-env.sh; CARLOS_DISPOSABLE_HOST=true \
  node scripts/run-playwright-suite.js --only billing-on-hospital-shortcut --province ON --residue-audit \
  --junit /root/t43-hospital-shortcut.xml'
```
```
--- billing-on-hospital-shortcut (core) ---
  PASS billing-on-hospital-shortcut: the Master Record offers Hospital Billing for this patient
  PASS billing-on-hospital-shortcut: Hospital Billing opens the shortcut page for this patient
  PASS billing-on-hospital-shortcut: the service-date calendar records the picked date
  PASS billing-on-hospital-shortcut: Next shows the Confirmation with the schedule fee and writes nothing
  PASS billing-on-hospital-shortcut: Back to Edit returns to page 1 with the entries kept
  PASS billing-on-hospital-shortcut: a GET to the save route writes nothing
  PASS billing-on-hospital-shortcut: Save writes one claim for this patient and closes the window
  PASS billing-on-hospital-shortcut: page 1 reopened lists the saved claim in the patient's history
  PASS billing-on-hospital-shortcut: Save and Back writes a second claim and returns to page 1
  PASS billing-on-hospital-shortcut: a French browser's Next and Save price and write the bill too
PASS billing-on-hospital-shortcut
residue audit: no residue
residue audit: not installed here: billingmaster
residue audit: rows added to tables that grow on every run (not residue): log 8
  PASS    billing-on-hospital-shortcut  17.1s
  1 passed, 0 failed, 0 skipped
  browser: chromium 154.0.8025.0
```
(full log: `$SCRATCH/t43/step4-hospital-shortcut.log`)

I also ran the strict qualification wrapper:
```
CARLOS_DISPOSABLE_HOST=true LOG_DIR=$SCRATCH/t43/logs-unfixed scripts/deb-docker-validation.sh suite --expect-all --only billing-on-hospital-shortcut
```
Result: PASS (16.1s), no residue, "ON installed browser JUnit verified 1 requested cases", EXIT 0, and no restart failure.
The log is `$SCRATCH/t43/step4-wrapper-suite.log`.

All data is FAKE demo data. Nothing was sent to MOH/MCEDT.

## How later tasks reach the container (left running)

- Container `carlos-deb-validation` (image `carlos-deb-validation:26.04`): privileged, host network, systemd.
  The front door is `https://127.0.0.1/carlos` on the host.
- The repository `/home/user/carlos` is mounted **read-only and live** at `/root/carlos`. New or edited check scripts
  in the repo are visible immediately with no copy. Debs are at `/debs` (= `$SCRATCH/debs-unfixed`).
- Shell: `docker exec -it carlos-deb-validation bash`, or
  `CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh shell`.
- Suite environment: `/root/suite-env.sh` inside the container (mode 0600). It sets BASE_URL, CHROME_PATH,
  TEST_USER/PIN, `TEST_PASSWORD=Carlos2026!Verify`, MYSQL_* (root over the unix socket), BILLING_*, etc., and `cd /root/carlos`.
- Run one check (diagnostic):
  `docker exec carlos-deb-validation bash -c '. /root/suite-env.sh; CARLOS_DISPOSABLE_HOST=true node scripts/run-playwright-suite.js --only <name> --province ON --residue-audit --junit /root/<name>.xml'`.
  A check that is not yet in `scripts/playwright-suite.json` can be run as `node scripts/<file>-playwright-checks.js` after sourcing the env.
- Strict qualification run (from `/home/user/carlos` on the host):
  `CARLOS_DISPOSABLE_HOST=true LOG_DIR=$SCRATCH/t43/logs-unfixed scripts/deb-docker-validation.sh suite --expect-all --only <name>`.
- Database: `docker exec -it carlos-deb-validation mariadb -u root carlos`.
- Tear down and bring up another package set:
  ```
  CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh down
  CARLOS_DISPOSABLE_HOST=true DEBS_DIR=$SCRATCH/debs-fixed CARLOS_PROVINCE=on BUILD_PROXY="$HTTPS_PROXY" \
    BUILD_CA_BUNDLE=/root/.ccr/ca-bundle.crt APT_FORCE_HTTPS=true LOG_DIR=$SCRATCH/t43/logs-fixed \
    scripts/deb-docker-validation.sh up
  ```
  `DEBS_DIR` must hold exactly one of each of the three debs. Copy `carlos-ctl_1.3.9_all.deb` from `debs-unfixed`.
  Read `$HTTPS_PROXY` again at that time, because the port changes on a session restart.
- Only one validation container can run at a time, because it binds host ports 80/443/3306/18080/9515.
- If dockerd has died (session restart), start it as in Step 1 first. The container then has to be started again with `docker start`, or rebuilt with `down`/`up`.

## Problems hit and what I did

1. **The brief's JAVA_TOOL_OPTIONS breaks the package build.**
   - Symptom: `FlywayRunnerJdbcTest` fails with "invalid URL must produce one sanitized error line without a stack trace".
   - Cause: the test starts a child JVM and requires its stderr to be exactly one line. That JVM inherits `JAVA_TOOL_OPTIONS` and prints "Picked up JAVA_TOOL_OPTIONS: …" first.
   - The CI job sets no JAVA_TOOL_OPTIONS, so this is an environment artifact, not a repo defect.
   - Fix: I passed the proxy to Maven through `MAVEN_OPTS` and ran the build with `env -u JAVA_TOOL_OPTIONS`.
   - Attempt 2 failed again because `docker commit` had baked the attempt-1 `-e JAVA_TOOL_OPTIONS` into the image; `env -u` fixed it.
   - For the fixed build, use the same `env -u JAVA_TOOL_OPTIONS` plus `MAVEN_OPTS` approach.
   - Logs: `$SCRATCH/build-unfixed/build-attempt{1,2}.log`.
2. **`deb-docker-validation.sh up` without `APT_FORCE_HTTPS=true` fails.**
   - The image build got `405 Method Not Allowed` on `http://archive.ubuntu.com` from the CONNECT-only proxy.
   - I added the documented `APT_FORCE_HTTPS=true`, which package-smoke.yml also sets. The brief's Step 3 command lacks it.
   - Log: `$SCRATCH/t43/up-unfixed-attempt1.log`, `$SCRATCH/t43/logs-unfixed/image-build-attempt1.log`.
3. **carlos-ctl 1.3.9 has no published release asset (404).**
   - I built it from the pinned source commit with `candidate_cli_package.py build`, the CI path for `mode: source-built`.
   - The bytes match the reviewed SHA-256.
4. **The `~/.m2` mount does not seed anything.**
   - `debian/rules` forces `-Dmaven.repo.local=debian/build/m2`, and `dpkg-buildpackage` wipes that at clean.
   - Every package build therefore downloads its dependencies from Central through the proxy (about 5 min, no failures).
5. **`LOG_DIR`.** I put it in `$SCRATCH/t43/logs-unfixed` instead of the default repo `target/` to keep the repo untouched.
6. **No host was refused by the proxy.** No 403 `[agent-proxy]` lines. Hosts reached:
   - archive.ubuntu.com
   - repo.maven.apache.org
   - github.com
   - storage.googleapis.com
   - registry.npmjs.org
   - Docker Hub (image already cached)

## Concerns

- The fixed build (later task) must use `env -u JAVA_TOOL_OPTIONS` plus `MAVEN_OPTS` for the proxy, and `up` needs `APT_FORCE_HTTPS=true`.
- The container mounts the live repo. The checks it runs come from whatever `/home/user/carlos` holds at run time; the packages are what is under test.
