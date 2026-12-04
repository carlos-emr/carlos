/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.util.Properties;
import javax.sql.DataSource;

import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;

/** Allows tests outside the report package to supply an isolated JDBC connection. */
public final class ReportTemplateQueryTestSupport {
    private ReportTemplateQueryTestSupport() {
    }

    public static SQLReporter reporterWithConnection(DataSource dataSource) {
        Properties properties = new Properties();
        // The policy only compares schema qualifiers. Test queries use unqualified table names.
        properties.setProperty("db_name", "carlos");
        var queries = new ReportTemplateQueryService((ignored, deadlineNanos) -> dataSource.getConnection(),
                QueryByExampleSqlValidator::validateTemplateStatement, () -> properties);
        return new SQLReporter(ReportResultBudget.Limits.defaults(), System::nanoTime, queries);
    }
}
