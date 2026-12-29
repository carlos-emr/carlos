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
package io.github.carlos_emr.carlos.integration.dhdr.viewmodel;

import java.util.List;

/**
 * One message in the notices region of the DHDR page (DHDR14.01): an issue DHDR reported, or
 * what CARLOS has to say about how the search ended. Text is complete and in the page's
 * language, except the wording OntarioMD mandates, which is always English.
 *
 * @param kind       String what the notice is about, for the page's own behaviour: an outcome
 *                   name, ISSUE, TEMPORARY_UNBLOCK, PARTIAL, UNREAD_RECORDS, NOT_COMPLETED,
 *                   PATIENTS_DIFFER, PATIENT_DETAILS_DIFFER or PATIENT_NOT_GIVEN
 * @param level      String danger, warning or info
 * @param text       String the message
 * @param code       String the code DHDR returned with an issue, or empty
 * @param severity   String the severity DHDR gave an issue, or empty
 * @param supportRef String the reference an administrator can find the attempt by, or empty
 * @param at         String when it happened, as {@code yyyy-MM-dd HH:mm}
 * @param items      List&lt;String&gt; what is missing or not accepted, each already worded
 * @param actions    List&lt;String&gt; what the page offers: TRY_AGAIN, CONNECT, SEARCH_AGAIN,
 *                   PICK_ORGANISATION
 * @since 2026-12-08
 */
public record DhdrNotice(
        String kind,
        String level,
        String text,
        String code,
        String severity,
        String supportRef,
        String at,
        List<String> items,
        List<String> actions) {

    /** Danger: the search failed. */
    public static final String DANGER = "danger";
    /** Warning: the search did not run, or ran only in part. */
    public static final String WARNING = "warning";
    /** Information. */
    public static final String INFO = "info";

    /** Copies the lists. */
    public DhdrNotice {
        items = items == null ? List.of() : List.copyOf(items);
        actions = actions == null ? List.of() : List.copyOf(actions);
    }
}
