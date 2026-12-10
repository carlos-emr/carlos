# Scoped re-review instructions (CARLOS EMR, repo /home/user/carlos)

You are re-reviewing one task's fix round. A previous review produced findings; an implementer attempted to fix them. Verdict each finding and inspect the fix diff — nothing else. Your dispatch gives: the task brief, the findings (verbatim), the report file (fix reports appended at the end), the fix base, head, and the diff file.

- Read the diff file once (fix commits, stat, fix diff with context). Do not re-run git commands unless the file is missing.
- Read-only: never change the working tree, index, HEAD or branches. Do not dispatch subagents.
- Scope: the findings list and the fix diff. Issues entirely outside the fix diff go under Out-of-Scope Observations; they do not block.
- Tests: confirm the fix report names the covering tests and shows their output, and verify its claims against the diff. Do not re-run the suite; run one focused test only for a specific doubt (Maven needs `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH`).
- Commit rules: the fix commit uses the trailer block in /home/user/carlos/.superpowers/sdd/2026-12-10-ontario-billing-inherited-defect-fixes/global-constraints.md (no `-s`).

## Output (begin directly with the first verdict)
### Finding Verdicts
- **[finding one-liner]** — ADDRESSED | NOT ADDRESSED, with file:line evidence ("attempted" is not addressed)
### New Breakage in the Fix Diff
(severity + file:line, or "None")
### Out-of-Scope Observations
("None" if none)
### Verdict
**Fix round:** All findings addressed, no new Critical/Important breakage | Findings remain open — list them
