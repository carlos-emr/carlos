/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import java.util.Comparator;
import java.util.OptionalLong;

/**
 * Strictly transitive, TimSort-safe recency comparator for Hospital Report Manager (HRM)
 * report versions within a shared {@link HrmVersionService.ReportGroup}.
 *
 * <p>Ordering precedence (newest/winner first):</p>
 * <ol>
 *   <li>Parsed numeric 6th caret-delimited field (index 5) of {@code MessageUniqueID}:
 *       present numeric timestamps precede absent/unparseable timestamps, and higher
 *       numeric timestamps precede lower ones.</li>
 *   <li>Non-cancelled status precedes cancelled status, as told by {@link HrmReportStatusBanner#isCancelled}.</li>
 *   <li>Higher document ID precedes lower document ID (null-safe).</li>
 * </ol>
 *
 * @since 2026-12-19
 */
public final class HrmVersionOrdering {

    private static final int TIMESTAMP_FIELD_INDEX = 5;

    private HrmVersionOrdering() {
    }

    /**
     * Immutable comparable key representing one candidate HRM report version.
     *
     * @param documentId       Integer HRM document primary key
     * @param messageTimestamp OptionalLong parsed 6th caret field from {@code MessageUniqueID}
     * @param cancelled        boolean {@code true} when {@link HrmReportStatusBanner#isCancelled} says so
     */
    public record VersionKey(Integer documentId, OptionalLong messageTimestamp, boolean cancelled) {

        /**
         * Builds a {@link VersionKey} from a document ID and parsed {@link HRMReport}.
         *
         * @param documentId Integer HRM document ID
         * @param report     HRMReport parsed report (may be {@code null})
         * @return VersionKey comparable version key
         */
        public static VersionKey of(Integer documentId, HRMReport report) {
            String messageUniqueId = report == null ? null : report.getMessageUniqueId();
            String status = report == null ? null : report.getResultStatus();
            return new VersionKey(
                    documentId,
                    parseMessageTimestamp(messageUniqueId),
                    HrmReportStatusBanner.isCancelled(status));
        }
    }

    /**
     * Strictly transitive comparator ordering the winning (newest) version first.
     */
    public static final Comparator<VersionKey> NEWEST_FIRST = (a, b) -> {
        if (a == b) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }

        boolean aHasTs = a.messageTimestamp().isPresent();
        boolean bHasTs = b.messageTimestamp().isPresent();
        if (aHasTs != bHasTs) {
            return aHasTs ? -1 : 1;
        }
        if (aHasTs) {
            int tsCmp = Long.compare(b.messageTimestamp().getAsLong(), a.messageTimestamp().getAsLong());
            if (tsCmp != 0) {
                return tsCmp;
            }
        }

        int cancelCmp = Boolean.compare(a.cancelled(), b.cancelled());
        if (cancelCmp != 0) {
            return cancelCmp;
        }

        Integer aId = a.documentId();
        Integer bId = b.documentId();
        if (aId == null && bId == null) {
            return 0;
        }
        if (aId == null) {
            return 1;
        }
        if (bId == null) {
            return -1;
        }
        return Integer.compare(bId.intValue(), aId.intValue());
    };

    /**
     * Parses the 6th caret-delimited field (index 5) of {@code messageUniqueId} as a signed
     * {@code long}, returning {@link OptionalLong#empty()} when absent or non-numeric.
     *
     * @param messageUniqueId String HRM {@code MessageUniqueID}
     * @return OptionalLong parsed numeric timestamp, or empty
     */
    public static OptionalLong parseMessageTimestamp(String messageUniqueId) {
        if (messageUniqueId == null || messageUniqueId.isBlank()) {
            return OptionalLong.empty();
        }
        String[] fields = messageUniqueId.split("\\^", -1);
        if (fields.length <= TIMESTAMP_FIELD_INDEX) {
            return OptionalLong.empty();
        }
        String candidate = fields[TIMESTAMP_FIELD_INDEX].trim();
        if (candidate.isEmpty()) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(candidate));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }
}
