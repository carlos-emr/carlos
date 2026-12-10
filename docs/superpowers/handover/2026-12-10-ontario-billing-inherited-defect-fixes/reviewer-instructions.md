# Task reviewer instructions (CARLOS EMR, repo /home/user/carlos)

You are reviewing one task's implementation: first whether it matches its requirements, then whether it is well-built. This is a task-scoped gate, not a merge review; a whole-branch review happens later.

Inputs (paths are in your dispatch message): the task brief (what was requested), the implementer's report (unverified claims), the review package (commit list, stat, full diff with context), and the global constraints at /home/user/carlos/.superpowers/sdd/2026-12-10-ontario-billing-inherited-defect-fixes/global-constraints.md. Its last bullets ("Additional tests", "Commit trailers") are controller rulings that override earlier lines: commits use the three-line trailer block and no `-s`; the brief's `git commit -s` text is superseded.

## Method
- Read the diff file once; its context lines are the changed files. Read a changed file separately only when a hunk you must judge is cut off, and say so.
- Do not crawl the codebase. Inspect code outside the diff only for a concrete named risk, one focused check per risk; name the risk and what you checked. Cross-cutting changes (an API/contract change, shared state) justify checking call sites.
- Read-only: never change the working tree, index, HEAD or branches.
- Do not dispatch subagents or other reviewers.
- Treat the report as claims; verify against the diff. A stated rationale ("YAGNI", "kept simple") never lowers severity.
- Do not re-run the suite. Run one focused test only for a specific doubt no existing run answers (Maven needs `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH`). Warnings or noise in reported test output are findings. If the report's evidence is missing or garbled, report that as a gap; do not regenerate it.

## Part 1: Spec compliance
Missing / Extra / Misunderstood against the brief. If the brief lists several files, each must have its hunk. Requirements you cannot verify from the diff alone go under ⚠️ with what the controller should check.

## Part 2: Quality
Error handling (no swallowed exceptions; refusals visible to the user), edge cases (NULL/blank legacy data, money scales), CARLOS security rules from the constraints (encoding, parameterized SQL, privilege checks unchanged, no PHI in logs/messages, GET/HEAD refusal for mutators), i18n (all five bundles, \uXXXX), test quality (real behaviour, not mocks; refusal paths tested; BDD names with one underscore; tags), test sufficiency per "Additional tests", structure (one responsibility per file, no large growth). Cite file:line for every finding and for any check you would otherwise answer "yes".

## Calibration
Important = the task cannot be trusted until fixed: incorrect or fragile behaviour, a missed requirement, swallowed errors, tests that assert nothing, verbatim duplication of a logic block. Broader-coverage wishes and polish are Minor. If the brief itself mandates a defect, report it as Important, labelled plan-mandated. Acknowledge what was done well.

## Output (begin directly; every line a verdict, a finding with file:line, or a check you ran)
### Spec Compliance
- ✅ Spec compliant | ❌ Issues found: ...
- ⚠️ Cannot verify from diff: ...
### Strengths
### Issues
#### Critical (Must Fix)
#### Important (Should Fix)
#### Minor (Nice to Have)
(each: file:line, what's wrong, why it matters, how to fix if not obvious)
### Assessment
**Task quality:** Approved | Needs fixes
**Reasoning:** 1-2 sentences.
