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

/** The filters and the two page numbers of the DHDR transaction log. None is a name, so they may be in the address. */
public record DhdrTransactionLogForm(String from, String to, String providerNo, String demographicNo, String outcome,
        String reference, String dhdrPage, String cmsPage) {

    /** By the names of {@link DhdrAuditFilterValidator}; {@code null} for a filter that was not sent. */
    Map<String, String> values() {
        Map<String, String> values = new HashMap<>();
        values.put(DhdrAuditFilterValidator.FROM, from);
        values.put(DhdrAuditFilterValidator.TO, to);
        values.put(DhdrAuditFilterValidator.PROVIDER_NO, providerNo);
        values.put(DhdrAuditFilterValidator.DEMOGRAPHIC_NO, demographicNo);
        values.put(DhdrAuditFilterValidator.OUTCOME, outcome);
        values.put(DhdrAuditFilterValidator.REFERENCE, reference);
        values.put(DhdrAuditFilterValidator.DHDR_PAGE, dhdrPage);
        values.put(DhdrAuditFilterValidator.CMS_PAGE, cmsPage);
        return values;
    }
}
