# Installed package lifecycle execution

The required `package-clean-reinstall`, `package-main-upgrade`, `package-beta5-upgrade`,
`package-beta8-upgrade`, `package-beta10-upgrade` and `package-beta10-o19-resume` checks run independent Ubuntu 26.04/systemd cells per
province. They cover the candidate clean install and equal-version reinstall,
the pinned beta5, beta6 and beta8 upgrades, and the direct beta10 upgrade.
Each ordinary upgrade or reinstall cell uses the same client source before and after its package transaction,
creates clinical canaries through the UI, reopens them afterward, cleans its owned
graph, and independently compares all cells in eleven clinical tables and the
document store. The beta5, beta6, beta8 and beta10 cells start on CLI versions
1.3.0, 1.3.1, 1.3.5 and 1.3.7 respectively. Each checks that APT refuses the original CLI
under the candidate's 1.5.2 minimum and resolves the reviewed 1.5.2 package
in a simulated transaction. The installed package state is compared before and after both simulations.

The candidate pin names the reviewed source build on the companion branch.
The release maintainer must publish `carlos-ctl` 1.5.2 from that exact commit
and verify the attested Debian asset against `candidateCli` before packaging a
release. A local source build alone cannot satisfy the release attachment gate.

The beta10 client seeds a synthetic patient's home and work fields with two
legacy spellings. After installation it requires both canonical values and both
originals linked to the migration run. The upgrade verifier checks the committed
run report separately.

The package retains the digest-checked Beta 10 stock policy in `o19map_schema.beta10.json`.
The pinned 1.5.2 CLI checks the destination's seed counts before migration. A retained
Beta 10 database may therefore fail the check for reference rows introduced later.
Keep the resume check open until a format-6 CLI verifies the predecessor policy and
passes the full lifecycle below.

The OSCAR 19 cell starts with a stock beta10 target and the published 1.3.7 CLI.
It builds the province-specific synthetic source from the pinned OSCAR 19 revision,
measures the source digests, and submits an import with a lab type that exceeds
the beta10 limit. It verifies the staged row, original backup and empty target,
installs the candidate, and repeats the original command with `--resume`.
The cell verifies that APT configured the EMR and CLI and deferred DrugRef
because the import owns the database. It checks the two vendor columns and the
single missing chart attachment in the synthetic fixture before acknowledging
them. After import verification it configures DrugRef and requires a clean
package audit.
Qualification requires the recovery backup, the old and new schema hashes, Flyway
history, successful import verification and exactly one intact target row.

The host requires the exclusive disposable local Docker daemon at
`unix:///var/run/docker.sock`. Cells publish no ports, use the normal bridge and
session proxies/CA, and mount source, browser and package inputs read-only. Their
systemd setup requires privileged containers and private cgroup namespaces. Run
only on a disposable qualification host. The runtime contains test clients but no
preinstalled application, JDK, Maven or application server. An example recipe is
[package-lifecycle-runtime.Dockerfile](package-lifecycle-runtime.Dockerfile).
The resulting immutable `sha256:…` image ID is required; mutable image names fail.

Before running any cells, provision Node 22/npm 10.9.9 and run `npm ci` at the
source checkout root. This installs the locked `playwright` and `playwright-core`
modules under the checkout's `node_modules`, which is included in the read-only
`/source` mount. Global packages do not satisfy this requirement. The host checks
both local package versions, the Chromium identity manifest, and module loading
before starting any container or installing packages. Supply the corresponding
locked Chromium executable directory through `browserDirectory` below.

Set `CARLOS_DISPOSABLE_HOST=true`, `EXCLUSIVE=1` and
`CARLOS_PACKAGE_LIFECYCLE_CONFIG` to a private JSON file outside the checkout.
The configuration has this shape; replace every placeholder with verified local
inputs. Predecessor and CLI digests must match the committed
[baseline manifest](release-2026.08-lifecycle-baselines.json). Candidate packages
must contain the exact WAR supplied to the release runner, with only the two
reviewed Debian transforms. The final in-container application attestation checks
every entry, rather than trusting the package version or health endpoint.

```json
{
  "runtimeImage": "sha256:<64 lowercase hexadecimal characters>",
  "caFile": "/absolute/session-ca.pem",
  "browserDirectory": "/absolute/locked-chromium-directory",
  "packages": {
    "target": {
      "emr": {"path": "/absolute/candidate-emr.deb", "sha256": "<sha256>"},
      "drugref": {"path": "/absolute/candidate-drugref.deb", "sha256": "<sha256>"},
      "ctl": {"path": "/absolute/carlos-ctl_1.5.2_all.deb", "sha256": "<sha256>"},
      "libmodsecurity3t64": {"path": "/absolute/backport-library.deb", "sha256": "<sha256>"},
      "libmodsecurity-dev": {"path": "/absolute/backport-headers.deb", "sha256": "<sha256>"}
    },
    "2026.08.0-beta6": {
      "emr": {"path": "/absolute/main-emr.deb", "sha256": "<sha256>"},
      "drugref": {"path": "/absolute/main-drugref.deb", "sha256": "<sha256>"},
      "ctl": {"path": "/absolute/carlos-ctl_1.3.1_all.deb", "sha256": "<sha256>"}
    },
    "2026.08.0-beta8": {
      "emr": {"path": "/absolute/beta8-emr.deb", "sha256": "<sha256>"},
      "drugref": {"path": "/absolute/beta8-drugref.deb", "sha256": "<sha256>"},
      "ctl": {"path": "/absolute/carlos-ctl_1.3.5_all.deb", "sha256": "<sha256>"}
    },
    "2026.08.0-beta10": {
      "emr": {"path": "/absolute/beta10-emr.deb", "sha256": "<sha256>"},
      "drugref": {"path": "/absolute/beta10-drugref.deb", "sha256": "<sha256>"},
      "ctl": {"path": "/absolute/carlos-ctl_1.3.7_all.deb", "sha256": "<sha256>"}
    },
    "2026.08.0-beta5": {
      "emr": {"path": "/absolute/prior-emr.deb", "sha256": "<sha256>"},
      "drugref": {"path": "/absolute/prior-drugref.deb", "sha256": "<sha256>"},
      "ctl": {"path": "/absolute/carlos-ctl_1.3.0_all.deb", "sha256": "<sha256>"}
    }
  }
}
```

Use the normal source-bound release runner with each of those six `--check`
values, `--profile ON` (then BC) and `--artifact` pointing to its built WAR. The runner
keeps `packaged: true`; the explicit orchestrated deployment scope validates the selected
in-container application record during collection and final receipt verification.
Plan validation keeps all six role checks required; failure in one does not
prevent collecting an independent baseline. Missing, duplicated or altered cell evidence fails. There is no
requirement for a candidate application installed on the Docker host.

First-login reset runs before ordinary authentication. The fixture setup enables
the documented username-lock mode and installs the exact bundled synthetic
consultation signature only when absent; it refuses conflicting existing bytes.
Browser identity must match the committed Playwright lock. Version ordering uses
Debian control fields, including `~`, and rejects downgrade/equal-version upgrade
before mutation.

Private recovery configuration, the generated owned test credentials, journals
and browser artifacts remain in each
owned evidence directory. Do not publish them. A failed cell is retained, never
retried in place or removed by this controller. A successful cell is removed only
after evidence retention; all its input files are hashed into the command result.
Host interruption may leave its container running: use its recorded exact name to
inspect and reconcile it before another operation. Do not certify cleanup merely
because the Docker client stopped.

The broader `deb-clean-upgrade-reinstall` acceptance remains independently
blocking for actual unsupported-schema/dependency refusals, interrupted/failed
transaction recovery and remaining service-recovery cases. This core controller
does not turn those unimplemented or unexecuted cases green.

The transition preflight runs the same authenticated and anonymous application
routes, DrugRef search, and schedule links on both installed versions. The full
candidate smoke also exercises the heartbeat on reload and its live network-failure
control, coverage introduced after the published beta 10. Independent snapshots around each read-only
phase compare all clinical cells, stored files and the key. The same owned
appointment, tickler, note and prescription workflow creates and reopens canaries
for all four upgrades and reinstall. The complete release smoke selection runs after
every transition. The earlier full current-contract run against main remains
failed and retained; its [four baseline observations](release-2026.08-main-release-browser-findings.json)
require separate HTTP/client compatibility review. No candidate expected-failure
pin or compatibility waiver is introduced.

The configured target EMR package digest is captured before execution and kept
in the receipt. The clean cell must match that exact package as well as the WAR;
final verification revalidates both bindings.
