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
import java.util.Map;

/**
 * What the DHDR settings page shows (plan sections 11.5 and 13). Every text is already in the
 * user's language; the page encodes each value for where it is placed.
 *
 * @param settingsReadable   boolean whether the settings row could be read; when it could not,
 *                           the page shows {@code unreadableNotice} and no form
 * @param unreadableNotice   String the notice naming the migration to apply, or {@code null}
 * @param canWrite           boolean whether the user may save; without it the form is read-only
 * @param outcome            DhdrNotice the result of the last save, or {@code null}
 * @param errors             List&lt;String&gt; one message for each problem with the posted form
 * @param fieldErrors        Map&lt;String, String&gt; the first message for each field with a problem
 * @param values             Map&lt;String, String&gt; each field's value as the form shows it
 * @param hints              Map&lt;String, String&gt; help text for the fields that have limits
 * @param queryProfiles      List&lt;String&gt; the query shapes this release knows
 * @param searchModes        List&lt;String&gt; the default period's modes
 * @param state              String the availability state, as {@code DhdrAvailability.State} names it
 * @param stateText          String that state in words
 * @param missing            List&lt;String&gt; what DHDR needs and does not have, in words
 * @param gatewayTimeoutText String the gateway read timeout in force, in words
 * @param gatewayTimeoutLow  boolean whether that timeout is under the recommended minimum
 * @since 2026-12-08
 */
public record DhdrSettingsViewModel(
        boolean settingsReadable,
        String unreadableNotice,
        boolean canWrite,
        DhdrNotice outcome,
        List<String> errors,
        Map<String, String> fieldErrors,
        Map<String, String> values,
        Map<String, String> hints,
        List<String> queryProfiles,
        List<String> searchModes,
        String state,
        String stateText,
        List<String> missing,
        String gatewayTimeoutText,
        boolean gatewayTimeoutLow) {

    /** Copies the collections. */
    public DhdrSettingsViewModel {
        errors = errors == null ? List.of() : List.copyOf(errors);
        fieldErrors = fieldErrors == null ? Map.of() : Map.copyOf(fieldErrors);
        values = values == null ? Map.of() : Map.copyOf(values);
        hints = hints == null ? Map.of() : Map.copyOf(hints);
        queryProfiles = queryProfiles == null ? List.of() : List.copyOf(queryProfiles);
        searchModes = searchModes == null ? List.of() : List.copyOf(searchModes);
        missing = missing == null ? List.of() : List.copyOf(missing);
    }
}
