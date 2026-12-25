/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * One line of the page that shows {@code ereferral_audit_log}. It names the user and, for the patient, only the number.
 *
 * @param time          String the clinic's local date and time
 * @param user          String name and number of the user, the number alone for one CARLOS does not know, or null
 * @param demographicNo Integer the patient, or null
 * @param application   String client id of the application, or null
 * @param operation     String what was asked for
 * @param outcome       String how it ended
 * @param reason        String fixed reason code of a refusal, or null
 * @param correlationId String shared by the lines of one request
 *
 * @since 2026-12-25
 */
public record EReferralAuditEntryDto(
        String time,
        String user,
        Integer demographicNo,
        String application,
        String operation,
        String outcome,
        String reason,
        String correlationId) {

    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static EReferralAuditEntryDto of(SmartAuditLog row, Map<String, String> userNames) {
        String number = row.getProviderNo();
        String name = userNames.get(number);
        return new EReferralAuditEntryDto(
                SECONDS.withZone(ZoneId.systemDefault()).format(row.getCreatedAt()),
                name == null ? number : name + " (" + number + ")",
                row.getDemographicNo(), row.getClientId(), row.getOperation(), row.getOutcome(),
                row.getErrorCategory(), row.getCorrelationId());
    }
}
