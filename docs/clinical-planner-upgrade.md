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
2. Choose a dedicated directory for annual-review configuration. Keep it
   outside the deployed application, `DOCUMENT_DIR` and every upload, fax
   and import directory. Give the service account exclusive write access.
   The same directory must be available to all nodes, with file locks and
   atomic replacement. Include it in backups.

   | Installation | Directory |
   | --- | --- |
   | Debian with standard properties | `/var/lib/carlos-emr/CarlosDocument/carlos/annual-review-config` |
   | Development container | `/var/lib/CarlosDocument/carlos/annual-review-config` |
   | Custom Tomcat | Set `ANNUAL_REVIEW_CONFIG_DIR` in `carlos.properties` to an absolute path such as `/srv/clinic/annual-review-config`. Provision its parent first. |

   With no explicit setting, a `DOCUMENT_DIR` ending in `/document` selects
   its sibling `annual-review-config`. The service can create the final
   directory on the first save. For other layouts set the property before
   editing. An absent override selects the bundled default. An unreadable
   or linked override requires administrator attention.

3. Compare the deployed files with the old packaged defaults. Have the clinic
   reconcile any differences between nodes and approve the customizations.
   Place each reviewed file under its original name in the new directory.
   The application ignores copies in the upload and document directories.
4. Check both **Edit Risk** and **Edit CheckList** against the approved
   copies. On a test record, verify a known risk and its checklist on
   screen and in print on each node. Verify that an approved edit survives
   reopening on another node.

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
