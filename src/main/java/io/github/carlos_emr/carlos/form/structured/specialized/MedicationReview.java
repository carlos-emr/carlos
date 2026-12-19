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
package io.github.carlos_emr.carlos.form.structured.specialized;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms.Binding;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import jakarta.servlet.http.HttpServletRequest;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Display-only projection of the existing medication review. No chart entities reach the browser. */
public final class MedicationReview {
    private static final String PRINT_LABEL = "print";
    private static final String REVIEW_ACTION = "review";
    private static final String PRINT_ACTION = "print";
    private static final String REVIEW_LAYOUT = "review";

    public static final String VIEW = "formBPMH";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, Kind> FIELDS = Map.of("form.note", Kind.TEXTAREA, "form.confirm", Kind.CHECKBOX,
            "bpmhReportedMedication", Kind.TEXT, "bpmhReportedUse", Kind.TEXTAREA, "bpmhInstruction", Kind.TEXTAREA);
    private static final Set<String> SECTIONS = Set.of("identity", "patient", "family", "medications",
            "declaration", "notes", "controls", "owner");
    private static final Set<String> FLAGS = Set.of("HistoryTooLarge", "HistoryBusy", "SavedDraftChanged", "ReviewChanged",
            "InvalidReportedMedication", "ReviewUnavailable", "MissingProvider");
    private static final Set<String> LABELS = Set.of(
        "allergiesRequired", "confirm", "drugs", "drugs.how", "drugs.how.sub", "drugs.instructions",
        "drugs.instructions.sub", "drugs.what", "drugs.what.sub", "drugs.why", "drugs.why.sub", "edit",
        "error.missing.provider", "error.unknown", "familyDr", "familyDr.fax", "familyDr.name",
        "familyDr.phone", "formowner", "history.busy", "history.tooLarge", "notes", "patient",
        "patient.allergies", "patient.dob", "patient.gender", "patient.insurance", "patient.name",
        "patient.phone", "preparedby", "preparedon", PRINT_LABEL, "reported.add", "reported.medication",
        "reported.nameRequired", "reported.remove", "reported.rowLimit", "reported.use",
        "review.changed", "review.directionsUnconfirmed", "review.dispenseConflict",
        "review.maximumOnly", "review.minimumOnly", "review.removed", "review.removedDraft",
        "review.repeatConflict", "review.retry", "review.rowChanged", "review.savedDraftChanged",
        "review.unconfirmedDispenseUnit", "review.unknown", "review.unreadableHistory", "save",
        "savedon", "title");

    private MedicationReview() {}

    public static SpecializedFormAdapter adapter() {
        return new SpecializedFormAdapter("native-medication-review", "bpmh", VIEW, "BPMH", "formBPMH",
                Set.of("opaque-payload", "prescription-read", "provider-prefill", "read-only-history",
                        "repeat-groups", "report-generation", "save-and-print"),
                Set.of("save", PRINT_ACTION, REVIEW_ACTION), MedicationReview::verify);
    }

    private static void verify(Definition d) throws IOException {
        var workflow = d.asset("assets/workflow.json");
        var layout = workflow.path(REVIEW_LAYOUT);
        var display = JSON.readTree(d.json());
        if (layout.size() != 4 || !layout.path("maximumReported").isInt()
                || layout.path("maximumReported").intValue() != 256 || display.path("pages").size() != 1
                || !display.path("actions").equals(JSON.valueToTree(List.of("save", "browserPrint")))
                || !workflow.at("/controller/readOnly").equals(JSON.valueToTree(List.of(PRINT_ACTION)))) {
            throw new IOException("Invalid medication review contract");
        }
        var remaining = new HashMap<>(FIELDS);
        for (var field : d.bindings().fields()) {
            if (remaining.remove(field.key()) != field.kind() || field.readOnly()) {
                throw new IOException("Unsupported medication field");
            }
        }
        if (!remaining.isEmpty()) throw new IOException("Incomplete medication fields");
        exact(layout.path("sections"), SECTIONS);
        exact(layout.path("columns"), Set.of("what", "how", "why", "instructions"));
        var labels = layout.path("labels");
        if (!labels.isObject() || labels.size() != LABELS.size()) throw new IOException("Invalid medication labels");
        for (var name : LABELS) {
            String path = labels.path(name).textValue();
            if (path == null || !path.matches("/pages/0(?:/items/\\d{1,4}){1,12}")
                    || !display.at(path).isTextual() || display.at(path).textValue().isBlank()) {
                throw new IOException("Missing medication label");
            }
        }
    }

    private static void exact(com.fasterxml.jackson.databind.JsonNode items, Set<String> expected) throws IOException {
        var remaining = new HashSet<>(expected);
        if (!items.isArray() || items.size() != expected.size()) throw new IOException("Incomplete review layout");
        for (var item : items) {
            if (!item.isTextual() || !remaining.remove(item.textValue())) throw new IOException("Invalid review layout");
        }
    }

    /** Redacted repeated row, including the review information needed by the existing save guard. */
    private static Map<String, Object> medication(BpmhDrug item, boolean saved) {
        var row = new HashMap<String, Object>();
        row.put("id", item.getId());
        row.put("what", item.getWhat());
        row.put("how", item.getHow());
        row.put("why", item.getWhy());
        row.put("reported", item.getReportedMedication());
        row.put("use", item.getPatientReportedUse());
        row.put("instruction", item.getInstruction());
        row.put("unconfirmedUnit", item.isDispenseUnitUnconfirmed());
        row.put("writtenQuantity", item.getConflictingWrittenQuantity());
        row.put("chartQuantity", item.getConflictingChartQuantity());
        row.put("writtenRepeats", item.getConflictingWrittenRepeats());
        row.put("repeat", item.getRepeat());
        row.put("minimumOnly", item.getRecordedMinimumOnly());
        row.put("maximumOnly", item.getRecordedMaximumOnly());
        if (!saved) {
            row.put("changed", item.isReviewChanged());
            row.put("version", item.getReviewedVersion());
        }
        return row;
    }

    private static List<?> drugs(List<BpmhDrug> rows, boolean saved) {
        return rows == null ? List.of() : rows.stream().map(item -> medication(item, saved)).toList();
    }

    public static NativeFormPage page(Binding binding, HttpServletRequest request, BpmhForm2Bean bean) throws IOException {
        var profile = new HashMap<String, Object>();
        boolean saved = binding.source() > 0;
        var patient = bean.getDemographic();
        boolean unavailable = Boolean.TRUE.equals(request.getAttribute("bpmhReviewUnavailable"));
        if (!Integer.toString(binding.patient()).equals(bean.getDemographicNo())
                || !Integer.toString(binding.source()).equals(bean.getFormId())
                || (patient == null ? !unavailable : !Objects.equals(patient.getDemographicNo(), binding.patient()))) {
            throw new SecurityException("Mismatched medication review");
        }
        if (patient != null) {
            profile.put("name", patient.getFullName());
            profile.put("healthNumber", patient.getHin());
            profile.put("gender", patient.getSex());
            profile.put("dateOfBirth", patient.getFormattedDob());
            profile.put("phone", patient.getPhone());
        }
        profile.put("layout", binding.definition().asset("assets/workflow.json").path(REVIEW_LAYOUT));
        profile.put("allergies", bean.getAllergiesString());
        profile.put("familyName", bean.getFamilyDrName());
        profile.put("familyPhone", bean.getFamilyDrPhone());
        profile.put("familyFax", bean.getFamilyDrFax());
        profile.put("prepared", bean.getFormDateFormatted());
        profile.put("saved", bean.getEditDateFormatted());
        var provider = bean.getProvider();
        if (provider != null && !Boolean.TRUE.equals(request.getAttribute("bpmhMissingProvider"))) {
            profile.put("provider", provider.getFormattedName());
            profile.put("providerNumber", provider.getOhipNo());
        }
        profile.put("warnings", FLAGS.stream().filter(key -> Boolean.TRUE.equals(request.getAttribute("bpmh" + key))).toList());
        profile.put("rows", drugs(bean.getDrugs(), saved));
        profile.put("savedMessage", request.getAttribute("savedMessage"));
        if (!saved) {
            profile.put("editProvider", bean.getFamilyDrContactId() != null && !bean.getFamilyDrContactId().isEmpty());
            profile.put("removed", drugs(bean.getRemovedReviewRows(), false));
            profile.put("review", bean.getReviewToken());
            profile.put("submission", request.getAttribute("bpmhSubmissionToken"));
        }
        var values = new LegacyFormValues(Map.of("form.note", Objects.toString(bean.getNote(), "")),
                Map.of("form.confirm", bean.isConfirm()), Map.of());
        // These fields are absent outside a repeated row. Do not invent an empty or NULL medication.
        var repeating = Set.of("bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction");
        var opening = new Opening("", "", "", values, repeating, Map.of("medication", profile), Map.of(), saved);
        return binding.project(opening, request.getLocale());
    }
}
