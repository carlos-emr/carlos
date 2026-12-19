/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Clinical catalogue identities, stage-specific prompts and the native mental health exclusion rule. */
final class NativeMentalHealth {
    private static final String CATALOGUE_KEY = "catalogues";
    private static final String INITIAL_DATE = "initialDate";

    private NativeMentalHealth() {}

    private static final String OBJECT = "_formMentalHealth";

    record Catalogue(int page, List<String> keys, String other, List<String> choices) {}

    private static Catalogue slots(int page, String stem, int count) {
        return new Catalogue(page, List.of(stem + "1", stem + "2", stem + "3"), stem + "Other",
                IntStream.rangeClosed(1, count).mapToObj(Integer::toString).toList());
    }

    // Existing rows store one-based line numbers in the original referral, assessment and outcome lists.
    private static final List<Catalogue> CATALOGUES = List.of(
            slots(1, "r_rps", 27), slots(1, "r_rpi", 35), slots(1, "r_rmpi", 7),
            slots(1, "r_ir", 11), slots(1, "r_arm", 7),
            slots(2, "a_aps", 27), slots(2, "a_api", 35), slots(2, "a_ampi", 7), slots(2, "a_tp", 9),
            slots(3, "o_sp", 11), slots(3, "o_pe", 11), slots(3, "o_d", 7), slots(3, "o_pns", 6));

    private static final Map<String, List<String>> CODES = CATALOGUES.stream()
            .flatMap(group -> group.keys().stream().map(key -> Map.entry(key, group.choices())))
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));

    static void verify(JsonNode workflow, NativeRowForm form) throws IOException {
        if (form == NativeRowForm.MENTAL_HEALTH
                ? !new ObjectMapper().valueToTree(CATALOGUES).equals(workflow.path(CATALOGUE_KEY))
                : workflow.has(CATALOGUE_KEY)) {
            throw new IOException("Unexpected native catalogue assignments");
        }
    }

    static boolean valid(String key, String value) {
        var codes = CODES.get(key);
        return codes == null || value == null || value.isEmpty() || codes.contains(value);
    }

    static void authorize(LoggedInInfo actor, SecurityInfoManager security) {
        checkExclusion(OscarRoleObjectPrivilege.getPrivilegeRows(OBJECT), actor.getLoggedInProviderNo(),
                OscarRoleObjectPrivilege.resolveActiveRoleNames(security, actor));
    }

    /** The native landing page checks for explicit 'o' on top of ordinary chart and form permissions. */
    static void checkExclusion(List<PrivilegeRow> rows, String provider, List<String> roles) {
        if (provider == null || provider.isBlank() || rows == null || roles == null
                || OscarRoleObjectPrivilege.evaluateRows(rows, OBJECT, provider, roles, false, SecurityInfoManager.NORIGHTS)) {
            throw new SecurityException("Mental health form unavailable");
        }
    }

    static Map<String, String> details(int page, String status, Map<String, String> row,
                                       int source, int latest, LocalDate today) {
        if (page == 1) return Map.of("roster", Objects.toString(status, ""));
        if (page == 2 && (source == 0 || source == latest) && Objects.toString(row.get("a_formDate"), "").isEmpty()) {
            return Map.of(INITIAL_DATE, today.toString().replace('-', '/'));
        }
        return Map.of();
    }

    static void project(Map<String, Object> context, Map<String, String> details) {
        context.put(CATALOGUE_KEY, CATALOGUES);
        String status = details.get("roster");
        if (status != null && !"RO".equalsIgnoreCase(status)) {
            context.put("rosterWarning", "Only rostered patients can be referred to Social Worker.\n"
                    + "(Roster Status: \"" + status + "\")");
        }
        if (details.containsKey(INITIAL_DATE)) {
            context.put("initialAnswers", Map.of("a_formDate", details.get(INITIAL_DATE)));
        }
    }
}
