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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Validated handoff from the specialised editor to the established BC billing workflow. */
public final class WcbSubmission {
    private static final String DEMOGRAPHIC_NO = "demographic_no";
    private static final String PROVIDER_VIEW = "providerview";
    private static final String SERVICE_LOCATION = "w_servicelocation";
    private static final String FORM_NEEDED = "formNeeded";

    private static final Set<String> BILLING = Set.of(DEMOGRAPHIC_NO, "demographic_name", PROVIDER_VIEW,
            "user_no", "apptProvider_no", "appointment_no", "appointment_date", "billForm", "billRegion",
            "bNewForm", "status", "fromBilling", "wcbFormId", SERVICE_LOCATION, "method");

    private WcbSubmission() {}

    /** An uninstalled package can still dispatch an old editor. Mounted forms require their own editor ticket. */
    public static Optional<WCB> save(HttpServletRequest request, LoggedInInfo actor, int patient) throws IOException {
        String operation = operation(request);
        var binding = SpecializedForms.select(request, actor, WcbFormAdapter.VIEW, patient, 0, operation);
        if (binding.isEmpty()) return Optional.empty();

        var transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        var values = submitted(request);
        check(Integer.toString(patient).equals(values.get(DEMOGRAPHIC_NO)));
        check(actor.getLoggedInProviderNo().equals(values.get("user_no")));
        var report = report(values);
        var result = transaction.execute(_ -> binding.get().save(values, () -> {
            authorize(actor, values);
            report.setProvider_no(actor.getLoggedInProviderNo());
            report.setStatus("W");
            var created = new java.util.Date();
            report.setFormCreated(created);
            report.setFormEdited(created);
            return SpringUtils.getBean(BillingmasterDAO.class).appendReport(report);
        }));
        // A receipt replay returns the ID of the original report without calling the insert callback.
        report.setId(Objects.requireNonNull(result));
        return Optional.of(report);
    }

    private static void authorize(LoggedInInfo actor, Map<String, String> values) {
        if (!SpringUtils.getBean(SecurityInfoManager.class).hasPrivilege(actor, "_billing", "w", null)) {
            throw new SecurityException("Missing WCB privilege");
        }
        var patient = values.get(DEMOGRAPHIC_NO);
        var chart = SpringUtils.getBean(DemographicManager.class).getDemographic(actor, patient);
        if (chart == null || !patient.equals(chart.getDemographicNo().toString())) {
            throw new SecurityException("WCB chart unavailable");
        }
        requireCurrentChart(values, chart);
        var provider = SpringUtils.getBean(ProviderDao.class).getProvider(values.get(PROVIDER_VIEW));
        if (provider == null || !values.get("w_pracno").equals(Objects.toString(provider.getOhipNo(), ""))
                || !values.get("w_payeeno").equals(Objects.toString(provider.getBillingNo(), ""))) {
            throw new RehabSubmission.Stale();
        }
        check(new BillingFormData().getInjuryLocationList().stream()
                .anyMatch(choice -> values.get("w_side").equals(choice.getSidetype())));
    }

    static void requireCurrentChart(Map<String, String> values, Demographic chart) {
        String rawDate = String.join("-", chart.getYearOfBirth(), chart.getMonthOfBirth(), chart.getDateOfBirth());
        String dob = WcbProjection.chartBirthDate(rawDate);
        if (dob.isEmpty() || !dob.equals(values.get("w_dob"))
                || !Objects.toString(chart.getSex(), "").equals(values.get("w_gender"))) {
            throw new RehabSubmission.Stale();
        }
    }

    static String operation(HttpServletRequest request) {
        String chosen = null;
        for (String name : WcbFormAdapter.ACTIONS) {
            var entries = request.getParameterValues(name);
            if (entries == null) continue;
            check(chosen == null && entries.length == 1);
            chosen = name;
        }
        return chosen == null ? "save" : chosen;
    }

    static Map<String, String> submitted(HttpServletRequest request) {
        var values = normalize(request);
        checkBilling(values);
        checkCodes(values);
        WcbFormAdapter.LIMITS.forEach((name, max) -> check(values.get(name).length() <= max));
        WcbFormAdapter.ASCII.forEach(name -> check(values.get(name).chars()
                .allMatch(c -> c == '\n' || c >= 32 && c <= 126)));
        return Map.copyOf(values);
    }

    private static Map<String, String> normalize(HttpServletRequest request) {
        var values = new LinkedHashMap<String, String>();
        for (String key : request.getParameterMap().keySet()) {
            if (!key.startsWith("w_") && !key.equals(FORM_NEEDED) && !BILLING.contains(key)) continue;
            var sequence = request.getParameterValues(key);
            check(sequence != null && sequence.length == 1);
            String value = sequence[0];
            check(value != null && value.indexOf(0) == -1);
            if (WcbFormAdapter.NARRATIVES.contains(key)) value = value.replace("\r\n", "\n").replace('\r', '\n');
            values.put(key, value);
        }
        return values;
    }

    private static void checkBilling(Map<String, String> values) {
        check(values.keySet().containsAll(BILLING) && values.keySet().containsAll(WcbFormAdapter.LIMITS.keySet())
                && values.keySet().containsAll(WcbFormAdapter.DATES));
        check("0".equals(values.get("wcbFormId")) && "0".equals(values.get("appointment_no"))
                && "save".equals(values.get("method")) && "BC".equals(values.get("billRegion"))
                && "GP".equals(values.get("billForm")) && "t".equals(values.get("status"))
                && "1".equals(values.get("bNewForm")) && values.get(SERVICE_LOCATION).isEmpty());
        check(values.get(PROVIDER_VIEW).equals(values.get("apptProvider_no"))
                && values.get(PROVIDER_VIEW).matches("[A-Za-z0-9_-]{1,6}"));
        date(values.get("appointment_date"), true);
        check(!values.containsKey(FORM_NEEDED) || "1".equals(values.get(FORM_NEEDED)));
        check(values.get("w_wcbno").matches("\\d*"));
    }

    private static void checkCodes(Map<String, String> values) {
        for (String name : values.keySet()) {
            if (BILLING.contains(name) || name.equals(FORM_NEEDED) || WcbFormAdapter.DATES.contains(name)) continue;
            check(WcbFormAdapter.CODES.containsKey(name) || WcbFormAdapter.LIMITS.containsKey(name));
        }
        for (var entry : WcbFormAdapter.CODES.entrySet()) {
            String value = values.get(entry.getKey());
            if (value == null && "w_rehabtype".equals(entry.getKey())) continue;
            check(value != null && value.length() == 1 && entry.getValue().contains(value));
        }
    }

    static Date date(String input, boolean required) {
        if (!required && input.isEmpty()) return null;
        check(input.matches("\\d{4}-\\d{2}-\\d{2}"));
        try {
            var parsed = LocalDate.parse(input);
            check(parsed.getYear() >= 1900 && parsed.getYear() <= 3100);
            return Date.valueOf(parsed);
        } catch (DateTimeParseException _) {
            throw new IllegalArgumentException("Invalid WCB date");
        }
    }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Incomplete or invalid BC WCB submission");
    }

    static WCB report(Map<String, String> values) {
        var report = new WCB();
        report.setDemographic_no(Integer.parseInt(values.get(DEMOGRAPHIC_NO)));
        report.setFormNeeded(values.containsKey(FORM_NEEDED) ? 1 : 0);
        report.setW_servicelocation(values.get(SERVICE_LOCATION));
        report.setW_reporttype(values.get("w_reporttype"));
        report.setW_wcbno(values.get("w_wcbno"));
        report.setW_empname(values.get("w_empname"));
        report.setW_opaddress(values.get("w_opaddress"));
        report.setW_opcity(values.get("w_opcity"));
        report.setW_emparea(values.get("w_emparea"));
        report.setW_empphone(values.get("w_empphone"));
        report.setW_lname(values.get("w_lname"));
        report.setW_fname(values.get("w_fname"));
        report.setW_mname(values.get("w_mname"));
        report.setW_dob(date(values.get("w_dob"), true));
        report.setW_gender(values.get("w_gender"));
        report.setW_phn(values.get("w_phn"));
        report.setW_area(values.get("w_area"));
        report.setW_phone(values.get("w_phone"));
        report.setW_address(values.get("w_address"));
        report.setW_city(values.get("w_city"));
        report.setW_postal(values.get("w_postal"));
        report.setW_rphysician(values.get("w_rphysician"));
        report.setW_duration(Integer.parseInt(values.get("w_duration")));
        report.setW_ftreatment(values.get("w_ftreatment"));
        report.setW_problem(values.get("w_problem"));
        report.setW_servicedate(date(values.get("w_servicedate"), true));
        report.setW_doi(date(values.get("w_doi"), true));
        report.setW_diagnosis(values.get("w_diagnosis"));
        report.setW_feeitem(values.get("w_feeitem"));
        report.setW_extrafeeitem(values.get("w_extrafeeitem"));
        report.setW_icd9(values.get("w_icd9"));
        report.setW_bp(values.get("w_bp"));
        report.setW_side(values.get("w_side"));
        report.setW_noi(values.get("w_noi"));
        report.setW_work(values.get("w_work"));
        report.setW_workdate(date(values.get("w_workdate"), false));
        report.setW_clinicinfo(values.get("w_clinicinfo"));
        report.setW_capability(values.get("w_capability"));
        report.setW_capreason(values.get("w_capreason"));
        report.setW_estimate(values.get("w_estimate"));
        report.setW_rehab(values.get("w_rehab"));
        report.setW_rehabtype(values.get("w_rehabtype"));
        report.setW_wcbadvisor(values.get("w_wcbadvisor"));
        report.setW_estimatedate(date(values.get("w_estimatedate"), false));
        report.setW_tofollow(values.get("w_tofollow"));
        report.setW_payeeno(values.get("w_payeeno"));
        report.setW_pracno(values.get("w_pracno"));
        return report;
    }
}
