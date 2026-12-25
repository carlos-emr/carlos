/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;

/** Typed filter for the legacy ON billing claim report query. */
public record BillingClaimReportFilter(
        String billType,
        String statusType,
        String providerNo,
        String startDate,
        String endDate,
        String demoNo,
        String serviceCodes,
        String dx,
        String visitType) {

    public BillingClaimReportFilter {
        LocalDate parsedStartDate = parseOptionalDate(startDate, "startDate");
        LocalDate parsedEndDate = parseOptionalDate(endDate, "endDate");
        if (parsedStartDate != null && parsedEndDate != null && parsedEndDate.isBefore(parsedStartDate)) {
            throw new BillingValidationException(
                    "BillingClaimReportFilter: endDate must be on or after startDate");
        }
    }

    private static LocalDate parseOptionalDate(String raw, String fieldName) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new BillingValidationException(
                    "BillingClaimReportFilter: malformed " + fieldName + " ["
                            + LogSafe.sanitizeForDisplay(raw) + "]",
                    e);
        }
    }
}
