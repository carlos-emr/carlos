/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.eform;

import java.sql.SQLException;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;

public final class EFormSqlSafety {

    private EFormSqlSafety() {
    }

    public static void validateLegacySqlSafety(String sql) {
        if (sql == null) {
            throw new SecurityException("Null SQL is not allowed");
        }

        String normalized = sql.trim();

        // Block unresolved template markers before validating report-template SQL.
        if (normalized.contains("${")) {
            throw new SecurityException("Unsafe dynamic SQL template detected");
        }
        try {
            LegacyJdbcQuery.validateReportSelectQuery(sql);
        } catch (SQLException e) {
            throw new SecurityException(e.getMessage(), e);
        }
    }
}
