<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Running all browser checks on #7678

For a session of its own that does nothing else. `scripts/playwright-suite.json` has 1,154 checks. Without those that need a special
setting, a manual step or an outside service, 1,043 are for Ontario and 833 for British Columbia. Nobody has run them all on the Spring
version yet: [browser.md](browser.md) says which ones ran, on which commit, and what is open.

The question for each check: does the application still do what it did with Struts? So every check that fails here is repeated on the
Struts version. If it fails there in the same way, the migration did not cause it.

## Rules

- **FAKE data only**, and only in the container that the script makes. No account, password or address of a real service.
- **Do not push to `claude/fervent-wozniak-c3t9dk`.** Another session works on it, and each push there stops the checks that GitHub is
  running. Never push to `develop`, `main` or `release/*`. No new pull request, no comment on GitHub.
- **Find, do not repair.** No change to the application or to a check. A check that is wrong itself is a finding as well.
- **Access and security:** if a failure shows that somebody can see or do something without the right, write it down like every other result, and
  name it first in the conversation. What is known already is in [access-findings.md](access-findings.md).
- A result counts for the commit it ran on. Keep one version for a whole province, and name it.

## Set up

JDK and Maven are not needed: GitHub builds the packages for every version of the branch and keeps them for seven days.

```bash
cd <clone of carlos-emr/carlos>
git fetch origin claude/fervent-wozniak-c3t9dk release/2026.08
# The newest packages of both versions: artifact, commit, time
gh api "repos/carlos-emr/carlos/actions/artifacts?name=pr-debs&per_page=50" --jq '.artifacts[]
  | select(.expired == false)
  | select(.workflow_run.head_branch == "claude/fervent-wozniak-c3t9dk" or .workflow_run.head_branch == "release/2026.08")
  | [.id, .workflow_run.head_branch, .workflow_run.head_sha, .created_at] | @tsv'
```

Then for each of the two versions a worktree at exactly the commit of its packages, because the checks belong to the version:

```bash
git worktree add --detach ../spring <commit of claude/fervent-wozniak-c3t9dk>
git worktree add --detach ../struts <commit of release/2026.08>
mkdir -p ../debs/spring && cd ../debs/spring
gh api repos/carlos-emr/carlos/actions/artifacts/<id>/zip > debs.zip && unzip -q debs.zip && sha256sum -c SHA256SUMS && rm debs.zip
```

About 570 MB each. Load the Struts packages only when they are needed.

```bash
cd ../spring
export CARLOS_DISPOSABLE_HOST=true CARLOS_PROVINCE=on DEBS_DIR=<absolute path>/debs/spring
export BUILD_PROXY="$HTTPS_PROXY" BUILD_CA_BUNDLE=/root/.ccr/ca-bundle.crt APT_FORCE_HTTPS=true   # in a cloud container of Claude Code
bash scripts/deb-docker-validation.sh up      # Ubuntu 26.04 with the packages, firewall and FAKE data; run it in the background
bash scripts/deb-docker-validation.sh down    # before the other province or the other version: they use the same ports
```

`docs/ui-tests/deb-install-validation.md` explains what the script does and lists known troubles with a proxy (about the word
"proxy"). If Docker does not run: `sudo service docker start` or `dockerd &`. A container with `/sys/fs/cgroup/unified` can start it.

## Run

[browser-portions.sh](browser-portions.sh) runs a province in portions of 25 and writes a line for each check to `<folder>/<province>.tsv`.
It goes on where it stopped. It has been tried with a stand-in for Docker only, not yet with the real container.

```bash
P=docs/superpowers/handoff/2026-12-29-spring-mvc-migration/remaining/browser-portions.sh
nohup bash $P on <results>/spring > <results>/on.log 2>&1 &
```

1. **Ontario, Spring version.** Before the complete run: a file with a few names (`login application-health schedule-links drug-search`)
   as third argument, to see that the set-up works.
2. Repeat each failure once, alone: delete its line and name it in the file. A check that then passes is "unstable"; keep both results.
3. **British Columbia, Spring version**, the same way (`CARLOS_PROVINCE=bc`).
4. **Struts version, both provinces:** only the checks that failed on the Spring version. A check that exists only on the Spring branch
   cannot be compared; write that.
5. **Special settings**, if there is time: `bash scripts/deb-docker-validation.sh suite --profile <name>` for `multisite`, `no-pin`,
   `private-consent`, `address-lock`, `appointment-options`, `appointment-lock-expiry`, `caisi-admin`, `legacy-contacts`,
   `on-billing-single-click`, `first-nations`, `first-nations-encoding`, `consult-health-care-team`; British Columbia also `native-pathnet` and
   `legacy-teleplan` (this one needs `profile legacy-teleplan` first and `profile default` afterwards).

**Time.** On a machine that was overloaded a check took 159 seconds on average: 46 hours for Ontario and 37 for British Columbia at that
speed. A machine that does nothing else should be faster; measure the first 50 and write down what you find. If one province alone
takes too long, a second session can take the other one.

**Failures that are known:** six checks have an `expectedFailure` in `scripts/playwright-suite.json`; the runner reports them as skipped with
"known". [browser.md](browser.md) lists the open ones and those that need a real account (`fax-backbone-loopback`, `fax-inbox-lifecycle`,
`fax-dedup-no-reimport`, `fax-prescription-drugref`).

## Write down

On the branch of the session itself, in `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/browser-results/<commit>/`: `on.tsv`,
`bc.tsv`, and `findings.md`. Commit and push after every four or five portions, because the container of a session is lost when it is idle for long.

`findings.md` has one entry for each check that fails twice on the Spring version:

- name, province, the step that failed and what the page or the server said (`journalctl -u carlos-emr` in the container);
- the same check on Struts: passes, fails in the same way, fails differently, does not exist;
- a first judgement: fault of the migration, older fault, fault of the check, or trouble of the machine, and why.

Faults of the migration come first, and among them those that lose or change patient data.
