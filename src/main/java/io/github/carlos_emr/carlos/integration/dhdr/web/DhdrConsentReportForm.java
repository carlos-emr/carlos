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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import java.util.HashMap;
import java.util.Map;

/** The filters and the page number of the DHDR consent report. The last name is of a patient: it is only ever posted. */
public record DhdrConsentReportForm(String lastName, String demographicNo, String from, String to, String page) {

    /** By the names of {@link DhdrAuditFilterValidator}; {@code null} for a filter that was not sent. */
    Map<String, String> values() {
        Map<String, String> values = new HashMap<>();
        values.put(DhdrAuditFilterValidator.LAST_NAME, lastName);
        values.put(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, demographicNo);
        values.put(DhdrAuditFilterValidator.FROM, from);
        values.put(DhdrAuditFilterValidator.TO, to);
        values.put(DhdrAuditFilterValidator.PAGE, page);
        return values;
    }
}
