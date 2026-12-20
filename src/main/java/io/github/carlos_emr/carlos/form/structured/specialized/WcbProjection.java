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

import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms.Binding;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Convert the existing BC billing view model to bound answers. Never expose entities in the browser context. */
public final class WcbProjection {
    private static final String EMPLOYER_NAME = "w_empname";

    private static final DateTimeFormatter CHART_DATE = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private WcbProjection() {}

    /** The billing link can request a report view independently of the permission to write one. */
    public record ViewOptions(boolean fromBilling, boolean hideToBill, boolean showReport) {}

    public static NativeFormPage project(Binding binding, WCBForm form, String user, boolean fromBilling,
                                         boolean hideToBill, Locale locale) throws IOException {
        return project(binding, form, user, new ViewOptions(fromBilling, hideToBill, false), locale);
    }

    public static NativeFormPage project(Binding binding, WCBForm form, String user, ViewOptions options,
                                         Locale locale) throws IOException {
        boolean history = binding.source() > 0;
        if (!Integer.toString(binding.patient()).equals(form.getDemographic_no())
                || !Integer.toString(binding.source()).equals(form.getWcbFormId())) {
            throw new SecurityException("Patient or report mismatch");
        }
        var metadata = new LinkedHashMap<String, Object>();
        metadata.put("layout", WcbFormAdapter.configuration(binding.definition()));
        metadata.put("provider", text(form.getProviderNo()));
        metadata.put("user", user);
        metadata.put("today", LocalDate.now().toString());
        metadata.put("serviceLocation", text(form.getW_servicelocation()));
        metadata.put("fromBilling", options.fromBilling());
        metadata.put("hideToBill", options.hideToBill());
        if (history && options.showReport()) metadata.put("showReport", true);
        metadata.put("locations", new BillingFormData().getInjuryLocationList().stream()
                .map(item -> Map.of("code", item.getSidetype(), "label", item.getSidedesc())).toList());
        var previous = history ? List.<Wcb>of() : SpringUtils.getBean(WcbDao.class).findByDemographic(binding.patient());
        addHistory(metadata, previous, binding.patient());
        var opening = new Opening(text(form.getFormCreated()), "", "", answers(form, history), Set.of(),
                Map.of("wcb", metadata), Map.of(), history);
        return binding.project(opening, locale, "billing/CA/BC/formwcb");
    }

    static void addHistory(Map<String, Object> metadata, List<Wcb> previous, int patient) {
        var claims = new ArrayList<Map<String, String>>();
        var employers = new ArrayList<Map<String, String>>();
        for (var row : previous) {
            if (row.getDemographicNo() != patient) throw new SecurityException("Wrong WCB patient");
            var employer = Map.of(EMPLOYER_NAME, text(row.getEmpName()), "w_opaddress", text(row.getOpAddress()),
                    "w_opcity", text(row.getOpCity()), "w_emparea", text(row.getEmpArea()),
                    "w_empphone", text(row.getEmpPhone()));
            if (!employer.get(EMPLOYER_NAME).isBlank() && !employers.contains(employer)) employers.add(employer);
            var number = text(row.getWcbNo());
            if (number.isBlank()) continue;
            var claim = new LinkedHashMap<>(employer);
            claim.put("w_wcbno", number);
            claim.put("w_icd9", text(row.getIcd9()));
            claim.put("w_bp", text(row.getBp()));
            claim.put("w_side", text(row.getSide()));
            claim.put("w_noi", text(row.getNoi()));
            claim.put("w_doi", date(row.getDoi()));
            if (!claims.contains(claim)) claims.add(claim);
        }
        metadata.put("claims", claims);
        metadata.put("employers", employers);
    }

    private static String date(Date value) {
        if (value == null) return "";
        return new java.sql.Date(value.getTime()).toLocalDate().toString();
    }

    private static String text(String value) {
        return Objects.requireNonNullElse(value, "");
    }

    /** Chart month and day columns permit single digits. A missing or invalid DOB must still block submission. */
    static String chartBirthDate(String input) {
        if (!text(input).matches("\\d{4}-\\d{1,2}-\\d{1,2}")) return "";
        try {
            var date = LocalDate.parse(input, CHART_DATE);
            return date.getYear() >= 1900 && date.getYear() <= 3100 ? date.toString() : "";
        } catch (DateTimeParseException _) {
            return "";
        }
    }

    static LegacyFormValues answers(WCBForm form, boolean history) {
        var columns = new LinkedHashMap<String, String>();
        var flags = new LinkedHashMap<String, Boolean>();
        flags.put("formNeeded", "true".equals(form.getFormNeeded()) || "1".equals(form.getFormNeeded()));
        choice(flags, "w_reporttype", form.getW_reporttype());
        columns.put("w_wcbno", text(form.getW_wcbno()));
        columns.put(EMPLOYER_NAME, text(form.getW_empname()));
        columns.put("w_opaddress", text(form.getW_opaddress()));
        columns.put("w_opcity", text(form.getW_opcity()));
        columns.put("w_emparea", text(form.getW_emparea()));
        columns.put("w_empphone", text(form.getW_empphone()));
        columns.put("w_lname", text(form.getW_lname()));
        columns.put("w_fname", text(form.getW_fname()));
        columns.put("w_mname", text(form.getW_mname()));
        columns.put("w_dob", history ? text(form.getW_dob()) : chartBirthDate(form.getW_dob()));
        columns.put("w_gender", text(form.getW_gender()));
        columns.put("w_phn", text(form.getW_phn()));
        columns.put("w_area", text(form.getW_area()));
        columns.put("w_phone", text(form.getW_phone()));
        columns.put("w_address", text(form.getW_address()));
        columns.put("w_city", text(form.getW_city()));
        columns.put("w_postal", text(form.getW_postal()));
        choice(flags, "w_rphysician", form.getW_rphysician());
        choice(flags, "w_duration", form.getW_duration());
        columns.put("w_ftreatment", text(form.getW_ftreatment()));
        columns.put("w_problem", text(form.getW_problem()));
        columns.put("w_servicedate", text(form.getW_servicedate()).replace('-', '/'));
        columns.put("w_doi", text(form.getW_doi()).replace('-', '/'));
        columns.put("w_diagnosis", text(form.getW_diagnosis()));
        columns.put("w_feeitem", text(form.getW_feeitem()));
        columns.put("w_extrafeeitem", text(form.getW_extrafeeitem()));
        columns.put("w_icd9", text(form.getW_icd9()));
        columns.put("w_bp", text(form.getW_bp()));
        columns.put("w_side", !history && text(form.getW_side()).isBlank() ? "N" : text(form.getW_side()));
        columns.put("w_noi", text(form.getW_noi()));
        choice(flags, "w_work", form.getW_work());
        columns.put("w_workdate", text(form.getW_workdate()).replace('-', '/'));
        columns.put("w_clinicinfo", text(form.getW_clinicinfo()));
        choice(flags, "w_capability", form.getW_capability());
        columns.put("w_capreason", text(form.getW_capreason()));
        choice(flags, "w_estimate", form.getW_estimate());
        choice(flags, "w_rehab", form.getW_rehab());
        choice(flags, "w_rehabtype", form.getW_rehabtype());
        choice(flags, "w_wcbadvisor", form.getW_wcbadvisor());
        columns.put("w_estimatedate", text(form.getW_estimatedate()).replace('-', '/'));
        choice(flags, "w_tofollow", form.getW_tofollow());
        columns.put("w_payeeno", text(form.getW_payeeno()));
        columns.put("w_pracno", text(form.getW_pracno()));
        return new LegacyFormValues(columns, flags, Map.of());
    }

    private static void choice(Map<String, Boolean> flags, String column, String answer) {
        String values = WcbFormAdapter.CODES.get(column);
        for (int i = 0; i < values.length(); i++) {
            flags.put(WcbFormAdapter.key(column, i), values.substring(i, i + 1).equals(answer));
        }
    }
}
