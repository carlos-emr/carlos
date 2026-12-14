# Preserving annual review lists and prevention reminders in 2026.08

Schedule a maintenance window for the switch. Freeze editor writes and drain
the old application nodes before bringing new nodes into service. Keep the
old deployment and the backups below until the clinic verifies both settings.
Repeat the inventory before a rollback or a second upgrade.

## Annual review risk list and checklist

1. Before replacing the old web application, back up the active copies of
   `desannualreviewplannerrisk.xml` and `desannualreviewplannerriskchecklist.xml`
   from each node's deployed `decision/annualreview/` directory. Record their
   checksums. Back up any files with those names in `DOCUMENT_DIR` separately.
2. Compare the deployed files with the old packaged defaults. Have the clinic
   reconcile any differences between nodes or existing overrides. Copy each
   approved customization directly into `DOCUMENT_DIR` under its original name.
   Leaving an override absent selects the new packaged default. An unreadable
   override also falls back to that default, so verify access as the service user.
3. Configure every node to use the same persistent directory. Editing requires
   writable storage supporting file locks and atomic replacement. Check both
   **Edit Risk** and **Edit CheckList** against the approved copies. On a test
   record, verify a known risk and its checklist on screen and in print on
   each node. Verify that an approved edit survives reopening on another node.

For rollback, capture both current effective documents, including any changes
since upgrade. After redeploying the old application, install the approved,
old-version-compatible copies in each deployed `decision/annualreview/`
directory. The old editors use that directory. Repeat the editor, screen and
print checks before restoring access.

## Prevention notification settings

1. Export every `property` row named `hide_prevention_stop_signs`, including
   IDs and provider values. Record the clinic's intended selection and compare
   it with **Prevention Notification Settings** and a test appointment on the
   day sheet. No row or `false` enables all reminders. `master` disables all.
   A value such as `[Flu][Td]` disables only the listed types.
2. Older readers can use only one row. The new writer can split a selection
   across several 255-character rows at whole-name boundaries. Never mix old
   and new writers. If there are duplicate rows, stale chunks or conflicting
   values, reconcile the complete selection with the clinic before switching.
   In one transaction replace all rows for this key with the approved selection.
   Use a single sentinel or complete bracketed names, never both.
3. Apply the release database migrations, including `providerLabRoutingLock`,
   before enabling saves. Verify the full list after reopening the editor and
   check both a visible and a suppressed reminder where applicable. Check every
   node after restart or allow 30 seconds for cached settings to expire.

Before rollback, export the latest rows. Convert the approved selection to
one value and replace all rows for the key in one transaction while writers
are stopped. If it exceeds 255 characters, keep the new readers in service
until the clinic approves a representable selection. Never truncate or take
only the last chunk. Verify the editor and day sheet again on every old node.
