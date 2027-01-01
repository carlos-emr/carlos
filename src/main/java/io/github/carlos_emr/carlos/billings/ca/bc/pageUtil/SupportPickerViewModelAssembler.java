/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: extracted from billing/CA/BC/support/*.jsp.
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbNoiCodeDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbBpCode;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbNoiCode;
import io.github.carlos_emr.carlos.billing.CA.dao.WcbBpCodeDao;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.SupportPickerViewModel.SupportRow;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Assembles {@link SupportPickerViewModel} instances for the five BC billing support lookup popups
 * using parameterized DAO queries (removing legacy scriptlet lookups and {@code mysqlEscape}).
 *
 * @since 2027-01-01
 */
@Service
public class SupportPickerViewModelAssembler {

    private static final Pattern SCRIPT_IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final BillingServiceDao billingServiceDao;
    private final DiagnosticCodeDao diagnosticCodeDao;
    private final WcbBpCodeDao wcbBpCodeDao;
    private final WcbNoiCodeDao wcbNoiCodeDao;

    /**
     * Creates the assembler backed by the BC billing code repositories.
     *
     * @param billingServiceDao BillingServiceDao for service codes and BC fee items
     * @param diagnosticCodeDao DiagnosticCodeDao for ICD-9 diagnostic codes
     * @param wcbBpCodeDao      WcbBpCodeDao for WorkSafeBC body part codes
     * @param wcbNoiCodeDao     WcbNoiCodeDao for WorkSafeBC nature-of-injury codes
     */
    public SupportPickerViewModelAssembler(
            BillingServiceDao billingServiceDao,
            DiagnosticCodeDao diagnosticCodeDao,
            WcbBpCodeDao wcbBpCodeDao,
            WcbNoiCodeDao wcbNoiCodeDao) {
        this.billingServiceDao = Objects.requireNonNull(billingServiceDao);
        this.diagnosticCodeDao = Objects.requireNonNull(diagnosticCodeDao);
        this.wcbBpCodeDao = Objects.requireNonNull(wcbBpCodeDao);
        this.wcbNoiCodeDao = Objects.requireNonNull(wcbNoiCodeDao);
    }

    /**
     * Lists all billing service codes for {@code support/billingcodes.jsp}.
     *
     * @param form  String opener form name
     * @param field String opener field name
     * @return SupportPickerViewModel containing all billing service codes
     */
    @Transactional(readOnly = true)
    public SupportPickerViewModel serviceCodes(String form, String field) {
        List<SupportRow> rows = billingServiceDao.findAll().stream()
                .map(SupportPickerViewModelAssembler::fromBillingService)
                .toList();
        return new SupportPickerViewModel(
                sanitizeIdentifier(form),
                sanitizeIdentifier(field),
                "",
                false,
                rows);
    }

    /**
     * Searches BC billing fee items effective on {@code serviceDate} for {@code support/billingfeeitem.jsp}.
     *
     * @param form        String opener form name
     * @param field       String opener code field name
     * @param feeField    String optional opener fee amount field name
     * @param searchStr   String optional substring filter
     * @param serviceDate String optional effective date formatted {@code yyyyMMdd}
     * @param corrections String non-null when opened in billing corrections mode
     * @return SupportPickerViewModel containing matching BC fee items
     */
    @Transactional(readOnly = true)
    public SupportPickerViewModel feeItems(
            String form,
            String field,
            String feeField,
            String searchStr,
            String serviceDate,
            String corrections) {
        Date effectiveDate = UtilDateUtilities.StringToDate(serviceDate, "yyyyMMdd");
        if (effectiveDate == null) {
            effectiveDate = new Date();
        }
        List<SupportRow> rows = billingServiceDao.search(likePattern(searchStr), BillingServiceDao.BC, effectiveDate)
                .stream()
                .map(SupportPickerViewModelAssembler::fromBillingService)
                .toList();
        return new SupportPickerViewModel(
                sanitizeIdentifier(form),
                sanitizeIdentifier(field),
                sanitizeIdentifier(feeField),
                corrections != null,
                rows);
    }

    /**
     * Searches WorkSafeBC body part codes for {@code support/bodypart.jsp}.
     *
     * @param form      String opener form name
     * @param field     String opener field name
     * @param searchStr String optional substring filter
     * @return SupportPickerViewModel containing matching body part codes
     */
    @Transactional(readOnly = true)
    public SupportPickerViewModel bodyParts(String form, String field, String searchStr) {
        List<SupportRow> rows = wcbBpCodeDao.findByCodeOrAnyLevel(likePattern(searchStr)).stream()
                .map(SupportPickerViewModelAssembler::fromBodyPart)
                .toList();
        return new SupportPickerViewModel(
                sanitizeIdentifier(form),
                sanitizeIdentifier(field),
                "",
                false,
                rows);
    }

    /**
     * Searches active ICD-9 diagnostic codes for {@code support/icd9.jsp}.
     *
     * @param form      String opener form name
     * @param field     String opener field name
     * @param searchStr String optional substring filter
     * @return SupportPickerViewModel containing matching diagnostic codes
     */
    @Transactional(readOnly = true)
    public SupportPickerViewModel diagnosisCodes(String form, String field, String searchStr) {
        String safeSearch = searchStr == null ? "" : searchStr;
        List<SupportRow> rows = diagnosticCodeDao.search(safeSearch).stream()
                .map(SupportPickerViewModelAssembler::fromDiagnosticCode)
                .toList();
        return new SupportPickerViewModel(
                sanitizeIdentifier(form),
                sanitizeIdentifier(field),
                "",
                false,
                rows);
    }

    /**
     * Searches WorkSafeBC nature-of-injury codes for {@code support/natureinjury.jsp}.
     *
     * @param form      String opener form name
     * @param field     String opener field name
     * @param searchStr String optional substring filter
     * @return SupportPickerViewModel containing matching nature-of-injury codes
     */
    @Transactional(readOnly = true)
    public SupportPickerViewModel naturesOfInjury(String form, String field, String searchStr) {
        List<SupportRow> rows = wcbNoiCodeDao.findByCodeOrLevel(likePattern(searchStr)).stream()
                .map(SupportPickerViewModelAssembler::fromNatureOfInjury)
                .toList();
        return new SupportPickerViewModel(
                sanitizeIdentifier(form),
                sanitizeIdentifier(field),
                "",
                false,
                rows);
    }

    private static SupportRow fromBillingService(BillingService service) {
        return new SupportRow(
                StringUtils.noNull(service.getServiceCode()),
                StringUtils.noNull(service.getDescription()),
                StringUtils.noNull(service.getValue()),
                "",
                "",
                "",
                "");
    }

    private static SupportRow fromDiagnosticCode(DiagnosticCode diagnosticCode) {
        return new SupportRow(
                StringUtils.noNull(diagnosticCode.getDiagnosticCode()),
                StringUtils.noNull(diagnosticCode.getDescription()),
                "",
                "",
                "",
                "",
                "");
    }

    private static SupportRow fromBodyPart(WcbBpCode code) {
        return new SupportRow(
                StringUtils.noNull(code.getCode()),
                "",
                "",
                StringUtils.noNull(code.getLevel1()),
                StringUtils.noNull(code.getLevel2()),
                StringUtils.noNull(code.getLevel3()),
                StringUtils.noNull(code.getUsagenote()));
    }

    private static SupportRow fromNatureOfInjury(WcbNoiCode code) {
        String note = code.getUsagenote() == null ? "" : new String(code.getUsagenote(), StandardCharsets.UTF_8);
        return new SupportRow(
                StringUtils.noNull(code.getCode()),
                "",
                "",
                StringUtils.noNull(code.getLevel1()),
                StringUtils.noNull(code.getLevel2()),
                StringUtils.noNull(code.getLevel3()),
                note);
    }

    private static String likePattern(String searchStr) {
        if (searchStr == null || searchStr.isEmpty()) {
            return "%";
        }
        return "%" + searchStr + "%";
    }

    private static String sanitizeIdentifier(String value) {
        if (value == null || !SCRIPT_IDENTIFIER.matcher(value).matches()) {
            return "";
        }
        return value;
    }
}
