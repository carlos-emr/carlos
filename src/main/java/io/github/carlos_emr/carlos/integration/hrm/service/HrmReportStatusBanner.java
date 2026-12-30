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
 * The one place that says what an OntarioMD HRM {@code ResultStatus} means. The report page, the
 * report lists, the inbox and the PDF all ask here, so that they cannot disagree.
 *
 * <p>HRM 4.3 (data element 77) defines {@code S} (signed) and {@code C} (cancelled, "the report is
 * null and void"). {@code C} is not the HL7 v2 "corrected": HRM has no code for a changed report,
 * which arrives as a new version with status {@code S}. The HRM schema also permits {@code P} and
 * {@code D}. {@code P} is shown as preliminary; what {@code D} means is defined nowhere, so the
 * reader is asked to check with the sender instead of being told a guess. The remaining codes and
 * words do not occur in HRM messages and are kept for rows from other sources.</p>
 *
 * @since 2026-12-20
 */
public final class HrmReportStatusBanner {

    /**
     * Normalized clinical result status classification. {@code UNDEFINED} is a status that was sent
     * but has no known meaning, {@code UNKNOWN} is a report without any status.
     */
    public enum StatusKind {
        FINAL,
        AMENDED,
        CANCELLED,
        PRELIMINARY,
        UNDEFINED,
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

        /** Short label for the list and report details, independent of whether a warning is needed. */
        public String labelKey() {
            return switch (kind) {
                case FINAL -> "hrm.status.label.signed";
                case AMENDED -> "hrm.status.label.amended";
                case CANCELLED -> "hrm.status.label.cancelled";
                case PRELIMINARY -> "hrm.status.label.preliminary";
                case UNDEFINED -> "hrm.status.label.undefined";
                case UNKNOWN -> "hrm.status.label.unknown";
            };
        }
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
            case "C", "X", "CANCELLED", "CANCELED", "DELETED" -> new Banner(
                    StatusKind.CANCELLED, normalized, true, "danger", "hrm.status.banner.cancelled");
            case "A", "AMENDED", "CORRECTED" -> new Banner(
                    StatusKind.AMENDED, normalized, true, "warning", "hrm.status.banner.amended");
            case "P", "PRELIMINARY" -> new Banner(
                    StatusKind.PRELIMINARY, normalized, true, "info", "hrm.status.banner.preliminary");
            case "F", "S", "FINAL", "SIGNED" -> new Banner(
                    StatusKind.FINAL, normalized, false, "", "");
            default -> new Banner(
                    StatusKind.UNDEFINED, normalized, true, "info", "hrm.status.banner.undefined");
        };
    }

    /**
     * Tells whether the sending facility cancelled the report, which makes it null and void.
     *
     * @param rawStatus String raw {@code ResultStatus} value (may be {@code null})
     * @return boolean {@code true} when the report is cancelled
     */
    public static boolean isCancelled(String rawStatus) {
        return classify(rawStatus).kind() == StatusKind.CANCELLED;
    }
}
