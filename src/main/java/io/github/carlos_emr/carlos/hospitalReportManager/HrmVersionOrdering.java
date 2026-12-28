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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalLong;
import java.util.function.Function;

/**
 * Recency order of the Hospital Report Manager (HRM) report versions within a shared
 * {@link HrmVersionService.ReportGroup}.
 *
 * <p>Two versions are compared by the first of these that both have and that differs:</p>
 * <ol>
 *   <li>the Message Date (6th caret-delimited field of {@code MessageUniqueID}), set by the hospital;</li>
 *   <li>the HRM Process Date (1st field), set by HRM to the millisecond;</li>
 *   <li>the document ID, which grows in the order of storage.</li>
 * </ol>
 *
 * <p>The status takes no part: a cancellation follows the report it cancels, and a report sent again after a
 * cancellation follows that. {@link #isCancellationUndecided} tells when no date decided between them.</p>
 *
 * @since 2026-12-19
 */
public final class HrmVersionOrdering {

    private static final int PROCESS_DATE_FIELD_INDEX = 0;
    private static final int MESSAGE_DATE_FIELD_INDEX = 5;
    /** {@code YYYYMMDDHHMMSSsss}; another length is no process date and could not be compared with one. */
    private static final int PROCESS_DATE_DIGITS = 17;

    private HrmVersionOrdering() {
    }

    /**
     * What one version says about its place among the others.
     *
     * @param documentId       Integer HRM document primary key
     * @param messageTimestamp OptionalLong Message Date from {@code MessageUniqueID}
     * @param processTimestamp OptionalLong HRM Process Date from {@code MessageUniqueID}
     * @param cancelled        boolean {@code true} when {@link HrmReportStatusBanner#isCancelled} says so
     */
    public record VersionKey(
            Integer documentId, OptionalLong messageTimestamp, OptionalLong processTimestamp, boolean cancelled) {

        /**
         * Builds a {@link VersionKey} from a document ID and parsed {@link HRMReport}.
         *
         * @param documentId Integer HRM document ID
         * @param report     HRMReport parsed report (may be {@code null})
         * @return VersionKey the version's key
         */
        public static VersionKey of(Integer documentId, HRMReport report) {
            String messageUniqueId = report == null ? null : report.getMessageUniqueId();
            String status = report == null ? null : report.getResultStatus();
            return new VersionKey(
                    documentId,
                    parseMessageTimestamp(messageUniqueId),
                    parseProcessTimestamp(messageUniqueId),
                    HrmReportStatusBanner.isCancelled(status));
        }
    }

    /**
     * Orders the versions of one report, newest first.
     *
     * <p>This is no {@link Comparator}: with a date missing from some versions, comparing them in pairs can run
     * in a circle. The versions with a date are therefore put in order first, and each of the others then takes
     * its place among them.</p>
     *
     * @param <T>      type of the version
     * @param versions Collection of versions of one report
     * @param keyOf    Function giving the key of a version
     * @return List of the same versions, newest first
     */
    public static <T> List<T> newestFirst(Collection<T> versions, Function<T, VersionKey> keyOf) {
        List<T> byStorage = versions.stream()
                .sorted(Comparator.comparing(version -> keyOf.apply(version).documentId(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        List<T> byProcessDate = refine(byStorage, version -> keyOf.apply(version).processTimestamp());
        return refine(byProcessDate, version -> keyOf.apply(version).messageTimestamp());
    }

    /**
     * Whether the newest version stands before a cancelled one although no date of theirs says that it is newer.
     *
     * @param newestFirst List of the versions in the order of {@link #newestFirst}
     * @return boolean {@code true} when the reader must be told that a version was cancelled
     */
    public static boolean isCancellationUndecided(List<VersionKey> newestFirst) {
        VersionKey newest = newestFirst.getFirst();
        return !newest.cancelled() && newestFirst.stream().anyMatch(other -> other.cancelled()
                && !differ(newest.messageTimestamp(), other.messageTimestamp())
                && !differ(newest.processTimestamp(), other.processTimestamp()));
    }

    private static boolean differ(OptionalLong first, OptionalLong second) {
        return first.isPresent() && second.isPresent() && first.getAsLong() != second.getAsLong();
    }

    /** Orders by a date, latest first. Versions that share a date, or have none, keep their order to the others. */
    private static <T> List<T> refine(List<T> versions, Function<T, OptionalLong> date) {
        List<T> ordered = new ArrayList<>(versions.stream()
                .filter(version -> date.apply(version).isPresent())
                .sorted(Comparator.comparingLong((T version) -> date.apply(version).getAsLong()).reversed())
                .toList());
        // Oldest first, so that the undated versions keep their order among themselves.
        for (T undated : versions.reversed()) {
            if (date.apply(undated).isPresent()) {
                continue;
            }
            int place = 0;
            while (place < ordered.size() && versions.indexOf(ordered.get(place)) < versions.indexOf(undated)) {
                place++;
            }
            ordered.add(place, undated);
        }
        return ordered;
    }

    /**
     * Parses the 6th caret-delimited field (index 5) of {@code messageUniqueId} as a signed
     * {@code long}, returning {@link OptionalLong#empty()} when absent or non-numeric.
     *
     * @param messageUniqueId String HRM {@code MessageUniqueID}
     * @return OptionalLong parsed numeric timestamp, or empty
     */
    public static OptionalLong parseMessageTimestamp(String messageUniqueId) {
        try {
            return OptionalLong.of(Long.parseLong(field(messageUniqueId, MESSAGE_DATE_FIELD_INDEX)));
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    private static OptionalLong parseProcessTimestamp(String messageUniqueId) {
        String candidate = field(messageUniqueId, PROCESS_DATE_FIELD_INDEX);
        return candidate.length() == PROCESS_DATE_DIGITS && candidate.chars().allMatch(c -> c >= '0' && c <= '9')
                ? OptionalLong.of(Long.parseLong(candidate))
                : OptionalLong.empty();
    }

    private static String field(String messageUniqueId, int index) {
        String[] fields = messageUniqueId == null ? new String[0] : messageUniqueId.split("\\^", -1);
        return fields.length > index ? fields[index].trim() : ""; // NOSONAR javabugs:S6466 - the length is checked in this line; both indexes are constants
    }
}
