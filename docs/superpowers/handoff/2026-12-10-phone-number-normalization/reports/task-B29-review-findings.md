# B29 independent review

Reviewed `7f7f9bd5046..072e5f908f8`. The administrator gates, POST-only acknowledgment, monotonic marker and page-only audit are present. Six findings remain.

1. Each row must respect the reader's access to that individual chart. A denied chart requires the restricted presentation.
2. Include archived provider XML tag entries in the typo review.
3. Pair each clinic list fix with its archived position.
4. Use the original conversion context when showing a moved note beside a completed seven-digit value.
5. Link to the physical record that generated the row, including duplicate Ontario address names and adopted databases with multiple clinic rows.
6. Preserve distinct reasons when grouping restricted results, without disclosing protected values.

## Fix rounds accepted

Round 1 at `7332805ed59` verified per-chart access, provider XML and sparse clinic list identity, moved-note context, exact Ontario address navigation and distinct restricted reasons. Its 16 focused JVM tests and 11 native cases passed. Clinic navigation remained open.

Round 2 at `bba630a94a0` bound the positive-ID path to the exact physical clinic. The server-managed positive row opens the existing editor with an identity guard. Other positive rows open a read-only view. Scoped review found that the legacy signed Clinic ID also permits zero and negative rows, and directed a final correction. All 28 focused and 313 broader tests, six JSP policy checks and two Jasper pages passed in this round.

Independent review approved round 3 at `9fe89846126`. A real MariaDB fixture with `NO_AUTO_VALUE_ON_ZERO` verified Clinic IDs −1, 0, 9 and 10 and the exact read-only destinations. Malformed ID syntax returns HTTP 400 and absent rows return 404. All 31 focused and 313 authorization and mutation tests passed. The existing writer continues to require its server-managed positive row. Signed-in integration replay is part of B30.
