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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.util.Objects;

/**
 * One page of the temporary consent unblock report.
 *
 * @param page         DhdrAuditPage&lt;DhdrConsentReportEntry&gt; the rows and paging
 * @param tooManyNames boolean whether the last-name filter matched more patients than the report
 *                     looks through; the page is then empty and asks for a narrower name
 * @since 2026-12-08
 */
public record DhdrConsentReport(DhdrAuditPage<DhdrConsentReportEntry> page, boolean tooManyNames) {

    /** Requires the page. */
    public DhdrConsentReport {
        Objects.requireNonNull(page, "page");
    }
}
