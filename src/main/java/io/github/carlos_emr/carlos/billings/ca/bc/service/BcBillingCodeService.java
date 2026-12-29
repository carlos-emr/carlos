/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.CtlServiceCodesDxCodesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.CtlServiceCodesDxCodes;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;

/**
 * The codes of a bill in British Columbia: finds diagnoses, service codes and referral doctors by what stands in the
 * fields of a bill, and changes the descriptions of diagnoses and service codes.
 *
 * @since 2026-12-29
 */
@Service
@Transactional
public class BcBillingCodeService {

    /** The pattern for an empty field. No code, description or name is a single blank. */
    private static final String NOTHING = " ";

    private final DiagnosticCodeDao diagnoses;
    private final BillingServiceDao serviceCodes;
    private final CtlServiceCodesDxCodesDao diagnosesOfServiceCodes;
    private final BillingreferralDao referralDoctors;

    public BcBillingCodeService(DiagnosticCodeDao diagnoses, BillingServiceDao serviceCodes,
                                CtlServiceCodesDxCodesDao diagnosesOfServiceCodes, BillingreferralDao referralDoctors) {
        this.diagnoses = diagnoses;
        this.serviceCodes = serviceCodes;
        this.diagnosesOfServiceCodes = diagnosesOfServiceCodes;
        this.referralDoctors = referralDoctors;
    }

    /** Looks for the digits of a text among the codes and for the rest among the descriptions. */
    @Transactional(readOnly = true)
    public List<DiagnosticCode> findDiagnoses(String text) {
        String digits = text.replaceAll("\\D", "");
        String words = text.replaceAll("\\d", "");
        List<DiagnosticCode> found = new ArrayList<>();
        if (!words.isEmpty()) {
            found.addAll(diagnoses.searchText(words));
        }
        if (!digits.isEmpty() || words.isEmpty()) {
            found.addAll(diagnoses.searchCode(digits + "%"));
        }
        return found;
    }

    /** Takes each field for the beginning of a code or a part of a description. */
    @Transactional(readOnly = true)
    public List<DiagnosticCode> findDiagnoses(String first, String second, String third) {
        return diagnoses.newSearch(beginsWith(first), beginsWith(second), beginsWith(third),
                contains(first), contains(second), contains(third));
    }

    /** Takes each field for the beginning of a code or a part of a description. */
    @Transactional(readOnly = true)
    public List<BillingService> findServiceCodes(String first, String second, String third) {
        return serviceCodes.search_service_code(beginsWith(first), beginsWith(second), beginsWith(third),
                contains(first), contains(second), contains(third));
    }

    /** Takes each field for the beginning of a number, or of a last name that a comma and a first name may follow. */
    @Transactional(readOnly = true)
    public List<Billingreferral> findReferralDoctors(String first, String second, String third) {
        return referralDoctors.searchReferralCode(beginsWith(first), beginsWith(second), beginsWith(third),
                lastName(first), firstName(first), lastName(second), firstName(second), lastName(third), firstName(third));
    }

    /** @return the diagnoses that the clinic has stored for a service code */
    @Transactional(readOnly = true)
    public List<String> diagnosesOf(String serviceCode) {
        return diagnosesOfServiceCodes.findByServiceCode(serviceCode).stream().map(CtlServiceCodesDxCodes::getDxCode).toList();
    }

    /** @return whether there is such a code */
    public boolean describeDiagnosis(String code, String description) {
        List<DiagnosticCode> rows = diagnoses.findByDiagnosticCode(code);
        for (DiagnosticCode row : rows) {
            row.setDescription(description);
            diagnoses.merge(row);
        }
        return !rows.isEmpty();
    }

    /** @return whether there is such a code */
    public boolean describeServiceCode(String code, String description) {
        List<BillingService> rows = serviceCodes.findByServiceCode(code);
        for (BillingService row : rows) {
            row.setDescription(description);
            serviceCodes.merge(row);
        }
        return !rows.isEmpty();
    }

    private static String beginsWith(String field) {
        return field.isEmpty() ? NOTHING : field + "%";
    }

    private static String contains(String field) {
        return field.isEmpty() ? NOTHING : "%" + field + "%";
    }

    private static String lastName(String field) {
        return field.isEmpty() ? NOTHING : StringUtils.substringBefore(field, ",") + "%";
    }

    private static String firstName(String field) {
        return StringUtils.substringAfter(field, ",").trim() + "%";
    }
}
