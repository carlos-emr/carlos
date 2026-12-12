/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package db.migration.common;

import io.github.carlos_emr.carlos.phone.conversion.PhoneNumberConversion;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Convert the contacts already present at upgrade time, including the province directory. */
public final class V1_0_59_72__Convert_phone_numbers extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        // Flyway may leave autocommit on for databases without transactional DDL.
        boolean ownTransaction = connection.getAutoCommit();
        if (ownTransaction) {
            connection.setAutoCommit(false);
        }
        boolean completed = false;
        try {
            var options = new PhoneNumberConversion.Options(PhoneNumberConversion.Mode.CONVERT,
                    "migration", System.getenv("CARLOS_PHONE_LOCAL_AREA_CODE"), null, List.of());
            PhoneNumberConversion.run(connection, options);
            if (ownTransaction) {
                connection.commit();
                completed = true;
            }
        } catch (SQLException | RuntimeException | Error failure) {
            if (ownTransaction) {
                try {
                    connection.rollback();
                    completed = true;
                } catch (SQLException | RuntimeException rollbackFailure) {
                    // Restoring autocommit here would commit any earlier writes.
                    failure.addSuppressed(rollbackFailure);
                    try {
                        connection.abort(Runnable::run);
                    } catch (SQLException | RuntimeException abortFailure) {
                        failure.addSuppressed(abortFailure);
                    }
                }
            }
            throw failure;
        } finally {
            if (completed) {
                connection.setAutoCommit(true);
            }
        }
    }
}
