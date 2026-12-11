# B28 independent review

Reviewed `afd0ddc10bd..7f7f9bd5046` and fixture follow-up `3f0737ab0bc`. Native evidence covers a failed migration, rollback, repair, repeat and validation. The existing Flyway transaction owns commit and rollback. The installed candidate passed 47 upgrade checks and its maintainer script applied `.72`.

- The package-smoke workflow still selects the old literal companion commit. The existing source-pin contract test reproduces the mismatch. Apply the one-line workflow change when the owner authorizes it.
- The new Flyway version tests need the official Node inventory generated from a complete passing integrated run.
- Generic prebuilt WAR qualification checks the exact Java source and the expected class header. The exact candidate and actual migration execution have separate byte and runtime receipts.
- Minor (deferred). The synthetic site fixture aggregates two original rows. A supplementary installed-fixture check will verify the stored value and a single original separately for each field.
