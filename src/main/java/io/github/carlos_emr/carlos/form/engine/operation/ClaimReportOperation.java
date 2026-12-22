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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Hands an injury report to the billing module, which sends it to the insurer or bills with it. The billing module has one
 * such report today, of WorkSafeBC. Its field names and code sets are the insurer's and not those of a form.
 */
@Component
class ClaimReportOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "billing.claimReport@1").needs("_billing", "w")
            .fixed(ValueType.TEXT, "kind").required(ValueType.TEXT, "provider").required(ValueType.DATE, "serviceDate", "injuryDate")
            .detail(ValueType.DATE, "returnDate", "estimateDate").detail(ValueType.BOOLEAN, "needed").detail(ValueType.TEXT, "field.*")
            .gives(ValueType.TEXT, "id").changes("billing.claims@1", "billing.employers@1").single();
    private static final int YEAR_FROM = 1900;
    private static final int YEAR_TO = 3100;
    /** Codes of the teleplan specification. */
    private static final Map<String, String> CODES = Map.of("w_reporttype", "FC", "w_rphysician", "YN", "w_duration", "129", "w_work", "YN",
            "w_capability", "YN", "w_estimate", "01239", "w_rehab", "YN", "w_rehabtype", "CO", "w_wcbadvisor", "YN", "w_tofollow", "YN");
    private static final Set<String> OPTIONAL_CODES = Set.of("w_rehabtype");
    /** Longest text of the other fields. */
    private static final Map<String, Integer> LIMITS = Map.ofEntries(Map.entry("w_wcbno", 25), Map.entry("w_empname", 25), Map.entry("w_opaddress", 25),
            Map.entry("w_opcity", 25), Map.entry("w_emparea", 3), Map.entry("w_empphone", 7), Map.entry("w_lname", 18), Map.entry("w_fname", 12),
            Map.entry("w_mname", 1), Map.entry("w_phn", 12), Map.entry("w_area", 3), Map.entry("w_phone", 7), Map.entry("w_address", 25),
            Map.entry("w_city", 20), Map.entry("w_postal", 6), Map.entry("w_ftreatment", 25), Map.entry("w_problem", 160), Map.entry("w_diagnosis", 120),
            Map.entry("w_feeitem", 5), Map.entry("w_extrafeeitem", 5), Map.entry("w_icd9", 5), Map.entry("w_bp", 5), Map.entry("w_side", 2), Map.entry("w_noi", 5),
            Map.entry("w_clinicinfo", 800), Map.entry("w_capreason", 240));
    /** The transmission file has no other characters. */
    private static final Set<String> ASCII = Set.of("w_problem", "w_diagnosis", "w_capreason", "w_clinicinfo");

    private final DemographicManager patients;
    private final ProviderDao providers;
    private final BillingBCDao codes;
    private final BillingmasterDAO billing;

    ClaimReportOperation(SecurityInfoManager security, DemographicManager patients, ProviderDao providers,
                         BillingBCDao codes, @Qualifier("billingmasterDAO") BillingmasterDAO billing) {
        super(CONTRACT, security);
        this.patients = patients;
        this.providers = providers;
        this.codes = codes;
        this.billing = billing;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        input.choice("kind", "workSafeBc");
        var chart = patients.getDemographic(context.user(), context.demographicNo());
        var provider = providers.getProvider(input.needed("provider"));
        if (chart == null) throw new SecurityException("missing required sec object (_demographic)");
        if (provider == null) throw new OperationFailure("The practitioner of the claim report was not found.");

        var report = new WCB();
        var fields = PropertyAccessorFactory.forBeanPropertyAccess(report);
        checked(input.group("field"), chart, provider).forEach(fields::setPropertyValue);
        report.setW_servicedate(day(input, "serviceDate"));
        report.setW_doi(day(input, "injuryDate"));
        report.setW_workdate(day(input, "returnDate"));
        report.setW_estimatedate(day(input, "estimateDate"));
        report.setFormNeeded(input.flag("needed", false) ? 1 : 0);
        report.setW_servicelocation("");
        report.setDemographic_no(context.demographicNo());
        report.setProvider_no(context.user().getLoggedInProviderNo());
        report.setStatus("W");
        var now = new Date();
        report.setFormCreated(now);
        report.setFormEdited(now);
        int id = billing.appendReport(report);
        audit(context, "add", "injury claim report", id);
        return List.of(new Row().text("id", Integer.toString(id)).map());
    }

    /** Every field of the report. What the chart and the practitioner say about themselves is never taken from the form. */
    private Map<String, Object> checked(Map<String, String> given, Demographic chart, Provider provider) throws OperationFailure {
        var known = Map.of("w_dob", birthDate(chart).toString(), "w_gender", Objects.toString(chart.getSex(), ""),
                "w_pracno", Objects.toString(provider.getOhipNo(), ""), "w_payeeno", Objects.toString(provider.getBillingNo(), ""));
        for (var one : given.entrySet()) {
            var name = one.getKey();
            if (known.containsKey(name)) {
                if (!known.get(name).strip().equals(one.getValue())) throw new OperationFailure("The chart or the practitioner was changed after this form was opened. Reload the form.");
            } else if (!CODES.containsKey(name) && !LIMITS.containsKey(name)) {
                throw new IllegalArgumentException("The claim report has no field " + name);
            }
        }
        var values = new TreeMap<String, Object>(known);
        values.put("w_dob", Row.stored(birthDate(chart)));
        for (var code : CODES.entrySet()) {
            var value = given.get(code.getKey());
            if (value == null ? !OPTIONAL_CODES.contains(code.getKey()) : value.length() != 1 || !code.getValue().contains(value)) throw invalid(code.getKey());
            values.put(code.getKey(), value);
        }
        for (var limit : LIMITS.entrySet()) {
            var name = limit.getKey();
            var value = given.getOrDefault(name, "").replaceAll("\\R", "\n");
            boolean sendable = !ASCII.contains(name) || value.chars().allMatch(letter -> letter == '\n' || letter >= 32 && letter <= 126);
            if (value.length() > limit.getValue() || !sendable) throw invalid(name);
            values.put(name, value);
        }
        if (!values.get("w_wcbno").toString().matches("\\d*")) throw invalid("w_wcbno");
        if (codes.findInjuryLocations().stream().noneMatch(side -> String.valueOf(side[0]).equals(values.get("w_side")))) throw invalid("w_side");
        return values;
    }

    private static LocalDate birthDate(Demographic chart) throws OperationFailure {
        try {
            var date = LocalDate.of(Integer.parseInt(chart.getYearOfBirth()), Integer.parseInt(chart.getMonthOfBirth()), Integer.parseInt(chart.getDateOfBirth()));
            if (date.getYear() >= YEAR_FROM && date.getYear() <= YEAR_TO) return date;
        } catch (NumberFormatException | DateTimeException _) {
            // Reported below like any other unusable date.
        }
        throw new OperationFailure("The claim report needs a complete date of birth in the chart.");
    }

    private static Date day(Input input, String name) throws OperationFailure {
        var day = input.date(name);
        if (day != null && (day.getYear() < YEAR_FROM || day.getYear() > YEAR_TO)) throw invalid(name);
        return Row.stored(day);
    }

    private static OperationFailure invalid(String field) {
        return new OperationFailure("The claim report cannot be saved. This field is missing or not valid: " + field + ".");
    }
}
