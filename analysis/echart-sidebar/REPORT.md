<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
# Keep classic eChart panels independent for now

For #7692, investigate the final CaseManagementView requests and the time to
render the first editable note before changing sidebar transport. In this test
CaseManagementView finished last on **143 of 144** opens (Contacts once). All
25 sidebar modules had already settled before usable notes on **129 of 144**.
The median signed gap from final response to usable notes was 86.5 ms. Notes
were ready before that response on 30 opens. The last response is a timing
landmark, not proof that one action blocked the editor.

**Grouping saved one request but did not reliably help the clinician.** Against
the same provider-name optimization with independent Issues requests, grouping
made notes ready sooner on 11/24 solo opens and 14/24 concurrent opens. In the
concurrent case the median improved but the p95 for notes and sidebar regressed.
The median paired change in notes time even switched sign across JVM starts
(−175, −18.5, +173 ms, mixing both widths). A 24-open p95 is the second slowest
observation, and each concurrent cell contains only 12 independent batches.
Treat these results as exploratory.

If another deployment warrants a trial, pair **unresolved + resolved Issues**
first. They read the same issue list, have distinct gates and can keep their own
reload URLs. The group waits for both renders, makes a transport failure common
to both and requires separate audit attribution and stale-result handling.
Keep a switch back to the independent initial POSTs, retain both original routes
and fall back to them for retry. Roll back the lab by discarding the exploded
deployment and redeploying the stock WAR. No application feature ships here.

## Observations

[Per-open CSV](results.csv) · [Fixture, run order, definitions and reproduction](README.md)

Each row below summarizes 24 opens. All 144 passed the patient, visibility,
transport, script and module checks. Times are p50 / p95 milliseconds from navigation.

| Clients | Mode | Document load | Usable notes | Sidebar settled | Last app response |
|---:|---|---:|---:|---:|---:|
| 1 | stock | 1547.5 / 2211 | 3582 / 5367 | 3233 / 5043 | 3518 / 5270 |
| 1 | local | 1571.5 / 2040 | 3503.5 / 4645 | 3325 / 4297 | 3448.5 / 4591 |
| 1 | group | 1561.5 / 2246 | 3659.5 / 4814 | 3351.5 / 4378 | 3534.5 / 4721 |
| 2 | stock | 3196 / 4407 | 6372.5 / 8906 | 6103.5 / 8052 | 6169 / 8905 |
| 2 | local | 3013.5 / 3948 | 6509.5 / 8108 | 6146.5 / 6922 | 6535 / 7773 |
| 2 | group | 3035 / 4776 | 6319.5 / 8453 | 5937 / 8011 | 6202 / 8350 |

To isolate the pair, subtract local from group **within** the same start,
round, provider, patient and width. Negative favors grouping. Parentheses count
faster grouped opens out of 24. Differences of marginal medians above can differ
from these paired medians.

| Clients | Usable notes Δ ms | Sidebar Δ ms | Last Δ ms |
|---:|---:|---:|---:|
| 1 | +107.5 (11) | +50 (11) | +120.5 (11) |
| 2 | −120.5 (14) | −170.5 (13) | −99.5 (13) |

Median counts per open. Within/across partition exact SELECT repeats. Family
columns count secObjPrivilege, provider, secRole and casemgmt_issue respectively.
The CSV uses actor for the provider identifier and provider for the read count.

| Clients | Mode | Requests | SELECT | Within | Across | Privilege | Provider | Role | Issues | Commits |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | stock | 31 | 637.5 | 92 | 231.5 | 220.5 | 54.5 | 38.5 | 5.5 | 538 |
| 1 | local | 31 | 623.5 | 78 | 231.5 | 220.5 | 40 | 38.5 | 5.5 | 524 |
| 1 | group | 30 | 617 | 78 | 225 | 217.5 | 39 | 37 | 5 | 523 |
| 2 | stock | 31 | 637.5 | 92 | 231 | 220.5 | 54.5 | 38.5 | 5.5 | 538 |
| 2 | local | 31 | 623.5 | 78 | 231.5 | 220.5 | 40 | 38.5 | 5.5 | 524 |
| 2 | group | 30 | 616 | 78 | 224.5 | 217.5 | 38.5 | 37 | 5 | 522 |

Provider-name reuse in Preventions is the narrower follow-up. Pooling both
widths and providers, large-chart median SELECTs fell from 710.5 to 682.5,
including 69.5 to 41.5 provider reads. Small-chart SELECTs stayed at 563.5.
Adding grouping brought those totals to 676 and 557. The large repeat count
across requests is not a justification for sharing authorization state.

Mean CPU, allocation and throttling per completed open, plus aggregate throughput.
CPU combines Tomcat and MariaDB. Worker CPU is a subset. Throttle time covers
the entire cgroup including Chromium. MB are decimal.

| Clients | Mode | CPU ms | Worker ms | MB | Throttled ms | Opens/s |
|---:|---|---:|---:|---:|---:|---:|
| 1 | stock | 6745 | 2746 | 83.4 | 697 | 0.265 |
| 1 | local | 6286 | 2617 | 83.1 | 681 | 0.273 |
| 1 | group | 6698 | 2753 | 82.7 | 702 | 0.266 |
| 2 | stock | 5895 | 2892 | 82.8 | 1723 | 0.289 |
| 2 | local | 5829 | 2969 | 82.2 | 1786 | 0.292 |
| 2 | group | 5620 | 2733 | 81.2 | 1617 | 0.297 |

## Scope and checks

* Release `1e1169c15ea8e376943844eb5f79f1373ecf2c23`, JDK 25.0.3, Tomcat
  11.0.24, MariaDB 11.8.10, Playwright 1.60.0 and Chromium 154.0.8037.57.
  Direct loopback HTTP, Debian 13 host, four CPU quota, 16 GiB. Three fresh
  Tomcat starts with a warm DB, 18 excluded warmup opens, 108 timed batches.
  No cold-start latency claim. Several legacy HRM report files are missing.
* One-minute load averages after warmup were 4.85, 7.47, 5.84. Separate 3 s
  idle windows consumed 150/20, 550/0, 550/0 ms Tomcat/MariaDB CPU.
  Process figures include background work and JIT. Worker totals exclude
  off-thread work. The JDBC probe, browser and DB share the host, so use the
  within-lab comparisons, not absolute times against the issue's earlier host.
* The admin doctor saw both synthetic markers, the other doctor only the
  unresolved marker, on both charts. Warmups exercised separate live reloads.
  The DB audit delta was 162 read/eChart records for 162 opens including warmups.
  That verifies chart-level volume only. The Issues actions keep their own
  checks, with no evidence here of separate durable per-panel records. Require
  that audit design and review of route filters before production adoption.
* Timed overlay and runner are at `f589b13b78e`. Subsequent review changes
  tighten validation, error handling, launch configuration, heartbeat exclusion
  and fallback for unmatched panels. No heartbeat appeared in the access log.
  Every timed open matched its server trace and showed 31 or 30 application
  requests as expected. Earlier setup and smoke attempts are excluded.
* After review, repeated the six browser smoke opens on a fresh deployment.
  In a separate check, opened chart 1 as the admin doctor in all three modes.
  Preventions and both Issues panels had identical visible text. With the
  grouped chart still open, reassigned only the synthetic `_resolvedissues`
  grant from admin to receptionist in the fixture DB. Calling
  `reloadNav('resolvedIssues')` made one standalone displayResolvedIssues
  request and cleared that panel. Unresolved text stayed unchanged. Restored
  the grant immediately. This checks the module gate independently of issue
  filtering and confirms that a refresh re-evaluates access.
