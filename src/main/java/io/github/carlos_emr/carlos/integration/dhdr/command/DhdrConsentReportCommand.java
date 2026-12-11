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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import java.time.LocalDate;

/**
 * The filters of one page of the temporary consent unblock report (OntarioMD DHDR13.02). Built
 * only by {@code DhdrAuditFilterValidator}; every filter is optional.
 *
 * @param from          LocalDate the first day of decisions to include, or {@code null}
 * @param to            LocalDate the last day of decisions to include, or {@code null}
 * @param demographicNo Integer the patient's number, or {@code null}
 * @param lastName      String the start of the patient's last name, or {@code null}
 * @param page          int the page wanted, counted from 0
 * @since 2026-12-08
 */
public record DhdrConsentReportCommand(LocalDate from, LocalDate to, Integer demographicNo, String lastName,
        int page) {

    /** A report with no filters, from its first page. */
    public static final DhdrConsentReportCommand FIRST_PAGE = new DhdrConsentReportCommand(null, null, null, null, 0);

    /** Refuses a negative page. */
    public DhdrConsentReportCommand {
        if (page < 0) {
            throw new IllegalArgumentException("pages are counted from 0");
        }
    }

    /**
     * @return boolean whether any filter narrows the report
     */
    public boolean isFiltered() {
        return from != null || to != null || demographicNo != null || lastName != null;
    }
}
