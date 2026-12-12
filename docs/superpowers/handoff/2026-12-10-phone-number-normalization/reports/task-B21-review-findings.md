# B21 independent review

Reviewed the private ordered integration from `c7b5b0bdb58` to `538d19d29b1`. The retained Maven report shows 271 tests across 20 suites with zero failures or skips. The MariaDB reviewer fixture found exactly three qualifying rows in a request group whose source rows share a timestamp. Four findings remain open.

1. `PatientPhoneIntake.existing` trusts a collated lookup and can reuse the physical identifier of a differently spelled `demo_cell` or `phoneComment` extra. A REST or HL7 update can rename or overwrite that row. Verify the exact persisted key and exercise native MariaDB collation.
2. `PatientPhoneIntake.record` removes the preference row after a selected number is cleared. One unsubmitted legacy mark can then select a different line. Exercise the machine writers with B20's explicit-clear state.
3. `DemographicService.preparePhoneWrite` omits an existing phone extra when the key and value compare unchanged, even if metadata changed. The same path rejects unchanged historical rows with distinct IDs and the same physical key on a complete GET-to-PUT update. Preserve native phone bytes along with the existing metadata and history contract.
4. Pharmacy REST and the staff MFN handler currently compose notes from a read that can race another update. Both archive entries can commit while one of the moved lines disappears. Verify the append behavior with concurrent transactions.
