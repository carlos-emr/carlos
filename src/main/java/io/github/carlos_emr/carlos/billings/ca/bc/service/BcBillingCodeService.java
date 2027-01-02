/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The search patterns and the change of a description come from billingDigNewSearch.jsp,
 * billingCodeNewSearch.jsp, billingDigSearch.jsp, billingReferCodeSearch.jsp and the pages that saved them.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    /** A code with a letter (V01, 01A, E906), alone or with the description that the correction page puts behind it. */
    private static final Pattern CODE_WITH_LETTER = Pattern.compile("(\\d*[A-Za-z]\\d+|\\d+[A-Za-z])(\\|.*)?");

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

    /**
     * Looks for the digits of a text among the codes and for the rest among the descriptions. A code with a letter is not
     * divided; a description can name such a word as well, for example B12.
     */
    @Transactional(readOnly = true)
    public List<DiagnosticCode> findDiagnoses(String text) {
        Matcher code = CODE_WITH_LETTER.matcher(text.strip());
        if (code.matches()) {
            List<DiagnosticCode> found = diagnoses.searchCode(code.group(1) + "%");
            return found.isEmpty() ? diagnoses.searchText(code.group(1)) : found;
        }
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

    /**
     * Adds the codes that CARLOS does not know. The text of a known code stays as the clinic has it.
     *
     * @param descriptions the description of each code
     * @return how many were added
     */
    @Transactional
    public int addUnknownDiagnoses(Map<String, String> descriptions) {
        int added = 0;
        for (Map.Entry<String, String> code : descriptions.entrySet()) {
            if (diagnoses.getByDxCode(code.getKey()).isEmpty()) {
                DiagnosticCode unknown = new DiagnosticCode();
                unknown.setDiagnosticCode(code.getKey());
                unknown.setDescription(code.getValue());
                unknown.setRegion("BC");
                unknown.setStatus("A");
                diagnoses.persist(unknown);
                added++;
            }
        }
        return added;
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
