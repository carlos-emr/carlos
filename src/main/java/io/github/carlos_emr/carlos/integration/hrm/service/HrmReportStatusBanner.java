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
package io.github.carlos_emr.carlos.integration.hrm.service;

import java.util.Locale;

/**
 * Classifies OntarioMD HRM v4.3 {@code ResultStatus} codes ({@code F}/{@code S} Final/Signed,
 * {@code C} Corrected/Amended, {@code X}/{@code D} Cancelled/Deleted, {@code P} Preliminary)
 * into structured display banner metadata for clinical report viewers.
 *
 * @since 2026-12-20
 */
public final class HrmReportStatusBanner {

    /**
     * Normalized clinical result status classification.
     */
    public enum StatusKind {
        FINAL,
        AMENDED,
        CANCELLED,
        PRELIMINARY,
        UNKNOWN
    }

    /**
     * Immutable display banner metadata rendered on HRM report screens.
     *
     * @param kind           StatusKind normalized clinical status
     * @param rawCode        String raw HRM {@code ResultStatus} value
     * @param bannerRequired boolean {@code true} when a prominent clinical status banner should be shown
     * @param alertLevel     String Bootstrap alert style ({@code danger}, {@code warning}, {@code info}, or {@code ""})
     * @param messageKey     String i18n message bundle key for the status banner text (or {@code ""})
     */
    public record Banner(
            StatusKind kind,
            String rawCode,
            boolean bannerRequired,
            String alertLevel,
            String messageKey) {
    }

    private HrmReportStatusBanner() {
    }

    /**
     * Resolves the clinical status banner metadata for an HRM {@code ResultStatus} code.
     *
     * @param rawStatus String raw {@code ResultStatus} value from XML or {@code HRMDocument.reportStatus}
     * @return Banner non-null immutable classification result
     */
    public static Banner classify(String rawStatus) {
        String normalized = rawStatus == null ? "" : rawStatus.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return new Banner(StatusKind.UNKNOWN, "", false, "", "");
        }
        return switch (normalized) {
            case "X", "D", "CANCELLED", "CANCELED", "DELETED" -> new Banner(
                    StatusKind.CANCELLED, normalized, true, "danger", "hrm.status.banner.cancelled");
            case "C", "A", "AMENDED", "CORRECTED" -> new Banner(
                    StatusKind.AMENDED, normalized, true, "warning", "hrm.status.banner.amended");
            case "P", "PRELIMINARY" -> new Banner(
                    StatusKind.PRELIMINARY, normalized, true, "info", "hrm.status.banner.preliminary");
            case "F", "S", "FINAL", "SIGNED" -> new Banner(
                    StatusKind.FINAL, normalized, false, "", "");
            default -> new Banner(StatusKind.UNKNOWN, normalized, false, "", "");
        };
    }
}
