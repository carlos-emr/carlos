/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingFormData.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Provider;

/**
 * The words for the numbers and codes that a bill in British Columbia holds.
 *
 * @since 2026-12-31
 */
@Service
public class BcBillTextLoader {

    private static final String REGION = "BC";

    private final ProviderDao providers;
    private final DiagnosticCodeDao diagnoses;

    public BcBillTextLoader(ProviderDao providers, DiagnosticCodeDao diagnoses) {
        this.providers = providers;
        this.diagnoses = diagnoses;
    }

    /** "Last name, first name"; empty for a number that nobody has. */
    public String practitioner(String number) {
        Provider provider = providers.getProvider(number);
        return provider == null ? "" : provider.getFormattedName();
    }

    /** What the diagnosis is called in British Columbia; empty for an unknown code. */
    public String diagnosis(String code) {
        List<DiagnosticCode> known = diagnoses.findByDiagnosticCodeAndRegion(code, REGION);
        return known.isEmpty() ? "" : StringUtils.defaultString(known.getLast().getDescription());
    }
}
