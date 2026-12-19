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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Two views of the same annual examination. The legacy tables do not record which view created a row. */
final class NativeAnnualWorkflow {
    private static final String SAVED_DETAILS = "savedDetails";

    private NativeAnnualWorkflow() {}

    /** Historical report-only columns. They never become ordinary editable answers. */
    private static final List<String> PRINT = List.of("mammogram", "breast", "pap", "femaleImmunization",
            "precontraceptive", "femaleCardiac", "osteoporosis", "femaleOther1c", "femaleOther1", "femaleOther2c", "femaleOther2");

    static void verifyWorkflow(NativeRowForm form, JsonNode workflow) throws IOException {
        if (form == NativeRowForm.ANNUAL
                ? !new ObjectMapper().valueToTree(PRINT).equals(workflow.path(SAVED_DETAILS))
                : workflow.has(SAVED_DETAILS)) {
            throw new IOException("Unexpected historical report bindings");
        }
    }

    static void verifyGeometry(NativeRowForm form, JsonNode geometry) throws IOException {
        if (geometry.path("navigation").has("consultationLabel") != (form == NativeRowForm.ANNUAL_V2)) {
            throw new IOException("Unexpected consultation action");
        }
        int page = 0;
        for (var screen : geometry.path("pages")) {
            if (screen.has("savedPrint") != (form == NativeRowForm.ANNUAL && page == 0)) {
                throw new IOException("Unexpected historical report action");
            }
            page++;
        }
    }

    static String landing(NativeRowForm form, String sex) {
        // Retain both versions' original chart-based routing, including the fallback for unspecified sex.
        return "F".equals(Objects.toString(sex, "").trim()) ? form.pages().getFirst() : form.pages().getLast();
    }

    static Map<String, String> details(NativeRowForm form, LoggedInInfo actor, SecurityInfoManager security,
                                       int patient, String sex) {
        String chart = Integer.toString(patient);
        boolean consult = form == NativeRowForm.ANNUAL_V2
                && security.hasPrivilege(actor, "_eChart", SecurityInfoManager.READ, null)
                && security.hasPrivilege(actor, "_con", SecurityInfoManager.READ, chart)
                && security.hasPrivilege(actor, "_con", SecurityInfoManager.WRITE, chart);
        return Map.of("chartSex", Objects.toString(sex, "").trim(), "consultation", Boolean.toString(consult));
    }

    static void project(Map<String, Object> context, NativeRowSnapshot snapshot) {
        var form = snapshot.form();
        var details = snapshot.details();
        if (form == NativeRowForm.ANNUAL_V2 && "true".equals(details.get("consultation"))) {
            context.put("consultationUrl", "/encounter/oscarConsultationRequest/ViewConsultationFormRequest?de="
                    + snapshot.patient());
        }
        if (form == NativeRowForm.ANNUAL && snapshot.page() == 1) {
            var saved = new HashMap<String, String>();
            for (var key : PRINT) saved.put(key, Objects.toString(snapshot.raw().get(key), ""));
            context.put(SAVED_DETAILS, Map.copyOf(saved));
        }
        String sex = details.get("chartSex");
        boolean expected = (snapshot.page() == 1 ? "F" : "M").equals(sex);
        int alternate = snapshot.page() == 1 ? 2 : 1;
        boolean more = snapshot.source() > 0 && hasAdditionalAnswers(form, snapshot.raw(), alternate);
        if (!expected || more) {
            context.put("variantWarning", more
                    ? "The other annual review layout contains additional saved answers."
                    : "The sex recorded in the chart does not identify this layout. Check the layout before saving.");
            context.put("alternateUrl", "/form/" + form.pages().get(alternate - 1)
                    + "?demographic_no=" + snapshot.patient() + "&formId=" + snapshot.source());
        }
    }

    private static boolean hasAdditionalAnswers(NativeRowForm form, Map<String, String> row, int alternate) {
        for (var column : form.columns.values()) {
            if (!onAlternatePage(form, column, alternate)) continue;
            String value = row.get(column.name());
            if (value != null && !value.isBlank() && (!"tinyint(1)".equals(column.type()) || !"0".equals(value))) {
                return true;
            }
        }
        return false;
    }

    private static boolean onAlternatePage(NativeRowForm form, NativeRowForm.Column column, int page) {
        String key = column.key();
        if (column.kind() == null) return form == NativeRowForm.ANNUAL && page == 1 && PRINT.contains(key);
        return !form.controls.containsKey(key + "_2") && form.controlPages.get(key) == page;
    }
}
