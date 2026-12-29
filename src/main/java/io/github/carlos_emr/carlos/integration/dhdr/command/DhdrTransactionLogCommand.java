/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.command;

import java.time.LocalDate;

/**
 * The filters of the DHDR transaction log page (plan section 11.5, OAG04.01): one list of DHDR
 * interactions and one of context service interactions, paged separately. Built only by
 * {@code DhdrAuditFilterValidator}; every filter is optional.
 *
 * @param from          LocalDate the first day to include, or {@code null}
 * @param to            LocalDate the last day to include, or {@code null}
 * @param providerNo    String the user, or {@code null}
 * @param demographicNo Integer the patient's number, or {@code null}
 * @param outcome       String a DHDR outcome, which narrows the DHDR list only, or {@code null}
 * @param reference     String a transaction identifier or support reference, or {@code null}
 * @param dhdrPage      int the page of the DHDR list, counted from 0
 * @param cmsPage       int the page of the context service list, counted from 0
 * @since 2026-12-08
 */
public record DhdrTransactionLogCommand(LocalDate from, LocalDate to, String providerNo, Integer demographicNo,
        String outcome, String reference, int dhdrPage, int cmsPage) {

    /** Refuses a negative page. */
    public DhdrTransactionLogCommand {
        if (dhdrPage < 0 || cmsPage < 0) {
            throw new IllegalArgumentException("pages are counted from 0");
        }
    }
}
