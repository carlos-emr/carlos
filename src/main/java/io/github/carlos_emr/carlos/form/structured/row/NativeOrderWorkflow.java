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
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.form.FrmLabReqRecord;
import io.github.carlos_emr.carlos.form.LegacyLabOrder;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.LabCoverage;
import io.github.carlos_emr.carlos.form.structured.service.LabOrderPresets;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Launch;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

/** Requisitions keep the provider attribution, preset and prenatal order distinct from stored answers. */
final class NativeOrderWorkflow {
    private static final String ALIASES = "aliases";
    private static final String BIRTH_DATE = "birthDate";
    private static final String HEALTH_CARD_TYPE = "hcType";
    private static final String PROVINCE = "province";
    private static final String CLINIC_CITY = "clinicCity";
    private static final String FECAL_OCCULT_BLOOD = "m_fecalOccultBlood";
    private static final String CLINIC_NAME = "clinicName";
    private static final String PRINT_UNAVAILABLE = " Printing is unavailable.";

    private NativeOrderWorkflow() {}

    static Launch launch(NativeRowForm form) {
        if (form == null || !form.order()) return null;
        return new Launch("labType", form == NativeRowForm.LAB ? null : "labReq" + form.formClass.substring(6), "readOnly");
    }

    static void verify(NativeRowForm form, JsonNode geometry, JsonNode workflow) throws IOException {
        var order = workflow == null ? null : workflow.get("order");
        var toolbar = geometry.at("/navigation/actionField");
        if (!form.order()) {
            if (order != null || !toolbar.isMissingNode()) throw incompatible();
            return;
        }
        boolean directory = form == NativeRowForm.LAB_2010;
        if (order == null || !order.isObject() || order.size() != 3
                || !order.path("handoff").isBoolean() || order.path("handoff").booleanValue() != (launch(form).sessionPrefix() != null)
                || !order.path("directory").isBoolean() || directory != order.path("directory").booleanValue()
                || (directory ? !NativeLetterheads.FIELD.equals(toolbar.textValue()) : !toolbar.isMissingNode())
                || !order.path(ALIASES).isArray() || order.path(ALIASES).size() > 512) throw incompatible();
        verifyAliases(order);
        for (var entry : LegacyLabOrder.controls(form.formClass).entrySet()) {
            var column = form.controls.get(entry.getKey());
            if (column == null || !matchesKind(column.kind(), entry.getValue())) throw incompatible();
        }
    }

    private static boolean matchesKind(Kind kind, LegacyLabOrder.ControlKind expected) {
        return switch (expected) {
            case TEXT -> kind == Kind.TEXT;
            case TEXTAREA -> kind == Kind.TEXTAREA;
            case CHECKBOX -> kind == Kind.CHECKBOX;
        };
    }

    private static void verifyAliases(JsonNode order) throws IOException {
        var names = new HashSet<String>();
        for (var name : order.path(ALIASES)) {
            if (!name.isTextual() || !name.textValue().matches("[A-Za-z0-9_-]{1,64}")
                    || !names.add(name.textValue())) throw incompatible();
        }
    }

    private static IOException incompatible() { return new IOException("Invalid native order specification"); }

    static Opening initialize(Definition definition, Opening base, String preset, boolean handoff, Properties draft) {
        var form = NativeRowForm.find(definition.view());
        if (launch(form) == null || handoff && launch(form).sessionPrefix() == null) {
            throw new IllegalArgumentException("Invalid order launch");
        }
        var dao = !handoff && preset != null ? SpringUtils.getBean(FrmLabReqPreSetDao.class) : null;
        return initialize(form, base, preset, handoff, draft, dao);
    }

    /**
     * The fingerprint remains bound to the authorized blank order. Clinical defaults are explicit, editable
     * initial answers. The client submits their final values as a sparse patch even when untouched. Nothing
     * is re-read from a draft or preset during a write, so a deliberate deselection cannot be reintroduced.
     */
    static Opening initialize(NativeRowForm form, Opening base, String preset, boolean handoff,
                              Properties draft, FrmLabReqPreSetDao dao) {
        var order = new LegacyLabOrder(form.formClass, 0,
                handoff && draft != null ? draft : new Properties(), handoff, draft != null, preset, dao);
        var scalars = new HashMap<>(base.values().columns());
        var flags = new HashMap<>(base.values().flags());
        var initial = new HashSet<String>();
        for (var entry : LegacyLabOrder.controls(form.formClass).entrySet()) {
            String key = entry.getKey();
            String value = order.values().getProperty(key);
            if (value == null) continue;
            if (entry.getValue() == LegacyLabOrder.ControlKind.CHECKBOX) {
                var selected = LabOrderPresets.flag(value);
                // LegacyLabOrder exposes an explicit warning for an unrecognized flag.
                if (selected != null) {
                    flags.put(key, selected);
                    initial.add(key);
                }
            } else {
                scalars.put(key, value);
                initial.add(key);
            }
        }
        var context = new HashMap<>(base.context());
        context.put("initialPatchKeys", initial.stream().sorted().toList());
        var warnings = new ArrayList<String>();
        if (context.get("launchWarnings") instanceof List<?> previous) {
            previous.forEach(value -> warnings.add(String.class.cast(value)));
        }
        warnings.addAll(order.warnings());
        context.put("launchWarnings", List.copyOf(warnings));
        return new Opening(base.created(), base.studyId(), base.fingerprint(),
                new LegacyFormValues(scalars, flags, base.values().extensions()),
                base.extensionKeys(), context, base.issues(), base.readOnly());
    }

    /** Call the established chart and ordering-practitioner services only on a brand new order. */
    static NativeRowPrefill.Initial fresh(NativeRowForm form, LoggedInInfo actor, int patient, LocalDate today)
            throws SQLException {
        var chart = NativeRowPrefill.chart(actor, patient);
        var provider = actor.getLoggedInProviderNo();
        var props = switch (form) {
            case LAB -> {
                var handler = new FrmLabReqRecord();
                yield handler.getFormCustRecord(handler.getFormRecord(actor, patient, 0), Integer.parseInt(provider));
            }
            case LAB_2007 -> {
                var handler = new FrmLabReq07Record();
                yield handler.getFormCustRecord(actor, handler.getFormRecord(actor, patient, 0), provider);
            }
            case LAB_2010 -> {
                var handler = new FrmLabReq10Record();
                yield handler.getFormCustRecord(handler.getFormRecord(actor, patient, 0), provider);
            }
            default -> throw new IllegalArgumentException("Unexpected order family");
        };
        if (!String.valueOf(patient).equals(props.getProperty("demographic_no"))) {
            throw new IllegalStateException("Order chart unavailable");
        }
        // The requisition services supply UHIP handling and practitioner defaults. Fill only missing
        // chart values, in particular split names for reports. Never reapply chart data on a revision.
        NativeRowPrefill.fresh(form, chart, null, today).forEach((key, value) -> {
            if (value != null && !value.isEmpty() && !form.controls.containsKey(key)) props.putIfAbsent(key, value);
        });
        return new NativeRowPrefill.Initial(materialize(form, props, today,
                CarlosProperties.getInstance().getProperty("clinic_code")), false);
    }

    static Map<String, String> materialize(NativeRowForm form, Properties props, LocalDate today, String clinicCode) {
        var values = new HashMap<String, String>();
        String marker = LegacyLabOrder.sexMarker(props.getProperty("sex"));
        for (var column : form.columns.values()) {
            var key = column.name();
            values.put(key, initialValue(form, column, props.getProperty(key), marker));
        }
        values.put("formCreated", today.toString());
        if (form != NativeRowForm.LAB) {
            if (clinicCode != null && !props.containsKey("aci")) values.put("aci", " \n" + clinicCode);
            values.put("b_dateSigned", today.toString());
            var birth = values.get(BIRTH_DATE);
            if (birth != null) {
                values.put("patientBirthYear", birth.substring(0, 4));
                values.put("patientBirthMth", birth.substring(5, 7));
                values.put("patientBirthDay", birth.substring(8));
            }
        }
        if (form == NativeRowForm.LAB_2007) values.put(PROVINCE, props.getProperty(HEALTH_CARD_TYPE));
        if (form == NativeRowForm.LAB_2010) {
            values.put(NativeLetterheads.FIELD, "-1");
            values.put(CLINIC_CITY, (props.getProperty(CLINIC_CITY, "") + " " + props.getProperty("clinicProvince", "")).strip());
        }
        if (!values.keySet().equals(form.columns.keySet())) throw new IllegalStateException("Unexpected order column");
        return values;
    }

    private static String initialValue(NativeRowForm form, NativeRowForm.Column column, String value, String marker) {
        String key = column.name();
        if (form == NativeRowForm.LAB_2010 && ("male".equals(key) || "female".equals(key))) {
            // A new requisition must never inherit an old helper's default or a draft's marker.
            return key.equals(marker) ? "1" : null;
        }
        if ("date".equals(column.type())) {
            return value == null || value.isBlank() ? null : LocalDate.parse(value.replace('/', '-')).toString();
        }
        if ("tinyint(1)".equals(column.type())) return initialFlag(column, value);
        return value == null && column.kind() != null ? "" : value;
    }

    private static String initialFlag(NativeRowForm.Column column, String value) {
        if (value == null) return column.flag() ? "0" : null;
        boolean selected = Objects.requireNonNull(LabOrderPresets.flag(value), "Unrecognized order answer");
        return selected ? "1" : "0";
    }

    static LegacyLabOrder.SexReview sexReview(NativeRowForm form, Map<String, String> raw) {
        return form == NativeRowForm.LAB_2010
                ? LegacyLabOrder.reviewSex(raw.get("sex"), raw.get("male"), raw.get("female"))
                : LegacyLabOrder.SexReview.NONE;
    }

    static Optional<Map<String, String>> birthDateForPrint(Map<String, String> raw) {
        return LegacyLabOrder.birthDateForPrint(raw.get(BIRTH_DATE), raw.get("patientBirthYear"),
                raw.get("patientBirthMth"), raw.get("patientBirthDay"));
    }

    static List<String> warnings(NativeRowForm form, Map<String, String> raw) {
        var warnings = new ArrayList<String>();
        if (!unmapped(form, raw).isEmpty()) {
            warnings.add("Additional historical test fields have no place in this edition. Review the original before ordering. Printing is unavailable.");
        }
        LabCoverage.warning(form.formClass, raw::get).ifPresent(note -> warnings.add(note + PRINT_UNAVAILABLE));
        var review = sexReview(form, raw);
        if (review != LegacyLabOrder.SexReview.NONE) {
            warnings.add(review.message() + (review == LegacyLabOrder.SexReview.CONFLICT ? PRINT_UNAVAILABLE : ""));
        }
        if (birthDateForPrint(raw).isEmpty()) {
            warnings.add(LegacyLabOrder.BIRTH_DATE_WARNING + PRINT_UNAVAILABLE);
        }
        return List.copyOf(warnings);
    }

    static Set<String> unmapped(NativeRowForm form, Map<String, String> raw) {
        var keys = new HashSet<String>();
        for (var entry : raw.entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("o_otherTests") && !form.controls.containsKey(key) && !text(entry.getValue()).isBlank()) {
                keys.add(key);
            }
        }
        if (form == NativeRowForm.LAB_2010 && raw.get(FECAL_OCCULT_BLOOD) != null
                && !"0".equals(raw.get(FECAL_OCCULT_BLOOD))) keys.add(FECAL_OCCULT_BLOOD);
        return Set.copyOf(keys);
    }

    static String text(String value) { return Objects.toString(value, ""); }

    static boolean displayFamilyProvider(NativeRowForm form, CarlosProperties settings) {
        // Preserve the deployed JSP's absent-property default. getBooleanProperty compares an
        // expected value, so it would incorrectly expose two additional lines on a stock install.
        return form == NativeRowForm.LAB || !"true".equals(settings.getProperty("lab_req_override", "true"));
    }

    static Map<String, String> details(NativeRowForm form, Map<String, String> raw) {
        var settings = CarlosProperties.getInstance();
        var clinic = SpringUtils.getBean(ClinicDAO.class).getClinic();
        var details = new HashMap<>(details(form, raw, text(clinic.getClinicName()), text(clinic.getClinicProvince()),
                displayFamilyProvider(form, settings),
                settings.getProperty("clinic_no", "").startsWith("1022") ? "Physician:" : "Family Physician:"));
        if (raw.get(form.primary) != null && form != NativeRowForm.LAB
                && settings.getBooleanProperty("use_lab_clientreference", "true")) {
            details.put("clientRefNo", io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(
                    java.util.Locale.getDefault(), "encounter.form.labreq.clientreference") + ":" + raw.get(form.primary));
        }
        return Map.copyOf(details);
    }

    static Map<String, String> details(NativeRowForm form, Map<String, String> raw, String clinicName, String province,
                                       boolean family, String title) {
        var details = new HashMap<String, String>();
        for (String key : List.of("reqProvName", "clinicAddress", "clinicPC", "practitionerNo", "healthNumber",
                "version", PROVINCE, "phoneNumber", "patientAddress", "patientCity", "patientPC", "patientChartNo")) {
            details.put(key, text(raw.get(key)));
        }
        details.put("clientName", text(raw.get("patientName")));
        details.put("clientDOB", text(raw.get(BIRTH_DATE)).replace('-', '/'));
        details.put("clientSex", text(raw.get("sex")));
        details.put(HEALTH_CARD_TYPE, text(raw.get(form == NativeRowForm.LAB_2007 ? PROVINCE : HEALTH_CARD_TYPE)));
        details.put(CLINIC_NAME, raw.containsKey(CLINIC_NAME) ? text(raw.get(CLINIC_NAME)) : clinicName);
        var city = text(raw.get(CLINIC_CITY));
        if (form != NativeRowForm.LAB_2010 && !province.isEmpty()) {
            city += (form == NativeRowForm.LAB ? " ," : ",") + province;
        }
        details.put(CLINIC_CITY, city);
        details.put("familyTitle", family ? title : "");
        details.put("familyProvider", family ? text(raw.get("provName")) : "");
        return Map.copyOf(details);
    }
}
