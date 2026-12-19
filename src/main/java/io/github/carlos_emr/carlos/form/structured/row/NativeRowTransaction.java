/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/** One patient authorization and Spring-bound connection for both single-screen and paged rows. */
final class NativeRowTransaction {
    private NativeRowTransaction() {}

    @FunctionalInterface
    interface Operation<T> {
        T run(Connection connection, SecurityInfoManager security) throws SQLException;
    }

    static <T> T authorized(LoggedInInfo actor, int patient, boolean writing, Operation<T> operation) {
        if (writing && (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            throw new IllegalStateException("Native save transaction required");
        }
        var template = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        return Objects.requireNonNull(template.execute(_ -> {
            var security = SpringUtils.getBean(SecurityInfoManager.class);
            String chart = Integer.toString(patient);
            PatientRecordAccess.require(security, actor, chart, "_form", "r");
            PatientRecordAccess.require(security, actor, chart, "_demographic", "r");
            if (writing) PatientRecordAccess.require(security, actor, chart, "_form", "w");
            var dataSource = SpringUtils.getBean(DataSource.class);
            var connection = DataSourceUtils.getConnection(dataSource);
            try {
                if (!DataSourceUtils.isConnectionTransactional(connection, dataSource)) {
                    throw new IllegalStateException("Detached native connection");
                }
                return operation.run(connection, security);
            } catch (SQLException failure) {
                // Driver diagnostics may contain the contents of a clinical row.
                throw new IllegalStateException("Native form storage failed (" + failure.getSQLState() + ")");
            } finally {
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        }));
    }
}
