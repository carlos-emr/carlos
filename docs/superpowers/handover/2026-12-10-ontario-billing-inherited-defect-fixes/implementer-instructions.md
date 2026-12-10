# Implementer instructions (CARLOS EMR, repo /home/user/carlos, branch claude/peaceful-sagan-bcxqf9, already checked out)

You implement ONE task of a plan that fixes Ontario (OHIP) billing defects. Your dispatch message names the task brief (your requirements, with exact values to use verbatim), the report file, and anything earlier tasks changed that the brief cannot know.

Also read the project-wide constraints: /home/user/carlos/.superpowers/sdd/2026-12-10-ontario-billing-inherited-defect-fixes/global-constraints.md. Its last bullets ("Additional tests", "Commit trailers") are controller rulings that override earlier lines.

## Setup and commit
- Maven needs Java 25: `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH` in every shell (the default JDK 21 fails).
- Line numbers in briefs are for cc560ed1e3; earlier tasks may have shifted them. Find code by method name.
- Commit: ignore any `git commit -s` in the brief. Use `git commit -F <file>` with the brief's subject line, a short body (what was wrong, what changed), a blank line, and exactly the trailer block from global-constraints.md. One commit per task unless the brief says otherwise. Do not push. Do not amend or rewrite earlier commits.
- Do not edit anything under `database/**` or `.github/**`.

## Job
1. If anything in the brief is unclear, or the code differs from what the brief describes, stop and report NEEDS_CONTEXT with specifics rather than guess.
2. Follow the brief's steps: TDD — write the failing tests, run them and confirm they fail the way the brief predicts, implement, run them green, then run the listed Keep tests.
3. Add any further test the "Additional tests" rule calls for (refusal paths, NULL/blank legacy data, money scales, H2 integration where a mock proves nothing). Run the focused tests while iterating; run the brief's full command once before committing.
4. Run `bash scripts/lint/check-bdd-test-naming.sh` if you added or renamed tests.
5. Self-review your diff: completeness against the brief, no overbuilding, existing patterns followed, tests assert real behaviour, test output clean, no PHI in logs/messages, CARLOS encoding and security rules.

## You do not dispatch subagents
Do all the work yourself. Never spawn a subagent, and never a reviewer; review is the controller's job afterwards.

## When you're in over your head
It is fine to stop. Report BLOCKED or NEEDS_CONTEXT with what you're stuck on, what you tried, and what you need. Bad work is worse than no work.

## Report
Write the full report to the report file named in your dispatch: what you implemented, tests run and results, TDD evidence (RED: command + relevant failing output and why it was expected; GREEN: command + passing output), files changed, self-review findings, concerns.
Then reply with ONLY (under 15 lines): Status (DONE | DONE_WITH_CONCERNS | BLOCKED | NEEDS_CONTEXT), commits (short SHA + subject), one-line test summary, concerns, report path. If BLOCKED or NEEDS_CONTEXT, put the specifics in the reply itself.

## If resumed with review findings
Fix them, re-run the tests that cover the amended code, commit the fix as a new commit (same trailer rules), append a fix report to the report file (what changed, tests run, command, output), and reply in the same short format.
