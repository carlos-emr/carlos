/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import io.github.carlos_emr.carlos.phone.PhoneStorageState.Status;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reads at start whether a conversion is on record, and so whether
 * {@link StoredPhoneNumberConverter} may put readable numbers in the stored form (spec "If the
 * conversion did not run" and "Where it runs", part 4).
 *
 * <p>{@link Status#ACTIVE} when a run is on record, the shape check finds nothing to convert and
 * it could check every contact field; {@link Status#VALUES_WAITING} when a run is on record and
 * values wait for {@code carlos-ctl phone-convert}, or a field could not be checked (its table or
 * column is missing, so it is not known to be clean); otherwise {@link Status#NO_RUN_RECORD}. The shape check runs
 * only once a run is on record, so a database that never had a conversion (or an H2 test
 * schema without the archive table) runs no MariaDB-specific SQL.
 *
 * <p>It never stops the application from starting: a failure leaves the state passive and is
 * logged. The log gives the status and the count only, never a value. Declared in
 * {@code spring_jpa.xml} after the Flyway gate, which it depends on, so a migration applied at
 * boot is seen.
 */
public final class PhoneConversionStateLoader {

    private static final Logger LOG = LogManager.getLogger(PhoneConversionStateLoader.class);

    /** The two questions asked of the database; {@link PhoneStorageCheck} answers them. */
    interface Check {
        boolean runOnRecord(Connection connection) throws SQLException;

        PhoneStorageCheck.Result notStored(Connection connection) throws SQLException;
    }

    private static final Check STORAGE_CHECK = new Check() {
        @Override
        public boolean runOnRecord(Connection connection) throws SQLException {
            return PhoneStorageCheck.runOnRecord(connection);
        }

        @Override
        public PhoneStorageCheck.Result notStored(Connection connection) throws SQLException {
            return PhoneStorageCheck.notStored(connection, null);
        }
    };

    private final DataSource dataSource;
    private final Check check;

    /** @param dataSource the application's data source */
    public PhoneConversionStateLoader(DataSource dataSource) {
        this(dataSource, STORAGE_CHECK);
    }

    PhoneConversionStateLoader(DataSource dataSource, Check check) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
        this.check = Objects.requireNonNull(check, "check");
    }

    /** Runs the check and sets {@link PhoneStorageState}. Spring's init method; never throws. */
    public void load() {
        Status status = Status.NO_RUN_RECORD;
        long waiting = 0;
        int unchecked = 0;
        try (Connection connection = dataSource.getConnection()) {
            if (check.runOnRecord(connection)) {
                PhoneStorageCheck.Result result = check.notStored(connection);
                waiting = result.total();
                unchecked = result.skipped().size();
                // One waiting value is enough to stay passive, and a field that could not be
                // checked is not known to be clean.
                status = waiting == 0 && unchecked == 0 ? Status.ACTIVE : Status.VALUES_WAITING;
            }
        } catch (SQLException | RuntimeException e) {
            // The exception's class only: a driver message can quote SQL text, never a value we
            // want in the log. The state stays passive, which changes no stored number.
            PhoneStorageState.set(Status.NO_RUN_RECORD, 0);
            LOG.warn("Phone number storage check failed ({}); stored numbers will not be rewritten on save",
                    e.getClass().getSimpleName());
            return;
        }
        PhoneStorageState.set(status, waiting);
        LOG.info("Phone number storage: {}, {} values not in the stored form, {} fields not checked",
                status, waiting, unchecked);
    }
}
