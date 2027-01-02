/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: extracted from billing/CA/BC/wcbForms.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WcbFormsViewModel.WcbFormEntry;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Assembles {@link WcbFormsViewModel} for {@code billing/CA/BC/wcbForms.jsp}, precomputing
 * selection state and localized verification tooltip bodies outside the JSP.
 *
 * @since 2027-01-01
 */
@Service
public class WcbFormsViewModelAssembler {

    private final BillingmasterDAO claims;

    /**
     * Creates the assembler backed by the BC billing master DAO.
     *
     * @param claims BillingmasterDAO qualified as {@code billingmasterDAO}
     */
    public WcbFormsViewModelAssembler(@Qualifier("billingmasterDAO") BillingmasterDAO claims) {
        this.claims = Objects.requireNonNull(claims);
    }

    /**
     * Loads and maps the patient's WCB forms for the BC billing form fragment.
     *
     * @param demographicNo  int patient identifier
     * @param wcbIdParam     String optional currently selected WCB form identifier
     * @param billingCode    String optional billing code carried when reopening a form
     * @param userProviderNo String signed-in provider number used as default physician
     * @param locale         Locale resolved via {@link LocaleUtils#resolveBundleLocale}
     * @return WcbFormsViewModel containing mapped WCB form rows
     */
    @Transactional(readOnly = true)
    public WcbFormsViewModel assemble(
            int demographicNo,
            String wcbIdParam,
            String billingCode,
            String userProviderNo,
            Locale locale) {
        List<WCB> forms = claims.getWCBForms(demographicNo);
        return fromForms(demographicNo, wcbIdParam, billingCode, userProviderNo, forms, locale);
    }

    /**
     * Maps an already-loaded list of {@link WCB} forms into a {@link WcbFormsViewModel}.
     *
     * @param demographicNo  int patient identifier
     * @param wcbIdParam     String optional currently selected WCB form identifier
     * @param billingCode    String optional billing code carried when reopening a form
     * @param userProviderNo String signed-in provider number used as default physician
     * @param forms          List of WCB entities to display
     * @param locale         Locale used to resolve verification tooltip messages
     * @return WcbFormsViewModel containing mapped WCB form rows
     */
    public static WcbFormsViewModel fromForms(
            int demographicNo,
            String wcbIdParam,
            String billingCode,
            String userProviderNo,
            List<WCB> forms,
            Locale locale) {
        Integer selectedId = parseSelectedId(wcbIdParam);
        Locale effectiveLocale = locale == null ? Locale.ENGLISH : locale;
        List<WcbFormEntry> entries = (forms == null ? List.<WCB>of() : forms).stream()
                .map(wcb -> toEntry(wcb, selectedId, effectiveLocale))
                .toList();
        return new WcbFormsViewModel(
                Integer.toString(demographicNo),
                StringUtils.noNull(userProviderNo),
                StringUtils.noNull(billingCode),
                entries);
    }

    private static WcbFormEntry toEntry(WCB wcb, Integer selectedId, Locale locale) {
        List<String> fnnErrors = safeErrorKeys(wcb.verifyFormNotNeeded());
        List<String> fullErrors = safeErrorKeys(wcb.verifyEverythingOnForm());
        return new WcbFormEntry(
                wcb.getId(),
                selectedId != null && selectedId == wcb.getId(),
                StringUtils.noNull(wcb.getW_icd9()),
                StringUtils.noNull(wcb.getW_feeitem()),
                StringUtils.noNull(wcb.getW_extrafeeitem()),
                wcb.getW_doi(),
                wcb.getFormCreated(),
                StringUtils.noNull(wcb.getW_diagnosis()),
                fnnErrors.size(),
                resolveTooltip(fnnErrors, locale),
                fullErrors.size(),
                resolveTooltip(fullErrors, locale));
    }

    @SuppressWarnings("unchecked")
    private static List<String> safeErrorKeys(List<?> rawErrors) {
        if (rawErrors == null || rawErrors.isEmpty()) {
            return List.of();
        }
        return (List<String>) rawErrors;
    }

    private static String resolveTooltip(List<String> keys, Locale locale) {
        if (keys.isEmpty()) {
            return "";
        }
        return keys.stream()
                .map(key -> LocaleUtils.getMessage(locale, key))
                .collect(Collectors.joining("\n"));
    }

    private static Integer parseSelectedId(String wcbIdParam) {
        if (wcbIdParam == null || wcbIdParam.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(wcbIdParam);
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
