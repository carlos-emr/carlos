/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.billings.ca.on.web.PrivateServiceCodeForm;
import io.github.carlos_emr.carlos.billings.ca.on.web.ServiceCodeForm;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Changes the service codes ({@code billingservice}): the dated entries of the codes of the province, and the private
 * codes of the clinic.
 *
 * @since 2026-04-27
 */
@Service
@Transactional
public class ServiceCodePersister {

    private static final String REFUSED = "danger";
    public static final String SEARCH_PROMPT = "Type in a service code and search first to see if it is available.";
    /** Marks a private code in the table. The pages show the code without it. */
    public static final String PRIVATE_CODE_PREFIX = "_";

    private static final String MSG_SAME_DATE_EXISTS =
            "The selected Service Code has an entry for this Issue Date. <br> Select new issue date, or use 'Save' to update the existing entry.";
    private static final String MSG_INVALID_ISSUE_DATE =
            "Enter a valid issued date in YYYY-MM-DD format. Nothing was saved.";
    private static final String MSG_EDIT_DATE_EXISTS =
            "Another entry for this service code already uses that Issue Date. Choose a different date. Nothing was saved.";
    private static final String MSG_LIMITS_DATE_EXISTS =
            "This service code already has percentage limits on that Issue Date. Choose a different date. Nothing was saved.";
    private static final String MSG_INVALID_PERCENTAGE =
            "Enter the percentage as a nonnegative decimal of at most eight characters. Nothing was saved.";
    private static final String MSG_INVALID_PERCENTAGE_LIMITS =
            "Enter a percentage and both the minimum and maximum, or leave both limits blank. "
                    + "Each limit must be a nonnegative decimal of at most eight characters. Nothing was saved.";
    private static final String MSG_INVERTED_PERCENTAGE_LIMITS =
            "The minimum percentage limit cannot exceed the maximum. Nothing was saved.";
    private static final int DECIMAL_FIELD_LENGTH = 8;

    private final BillingServiceDao dao;
    private final BillingPercLimitDao billingPercLimitDao;

    public ServiceCodePersister(BillingServiceDao dao, BillingPercLimitDao billingPercLimitDao) {
        this.dao = dao;
        this.billingPercLimitDao = billingPercLimitDao;
    }

    /** Changes a private code that the search has found. */
    public PrivateCodeResult savePrivateCode(PrivateServiceCodeForm form) {
        String serviceCode = PRIVATE_CODE_PREFIX + form.service_code();
        if (!isSearched(form.searchedCode(), form.service_code())) {
            return new PrivateCodeResult(REFUSED, searchFirstPlain(serviceCode), form.service_code());
        }
        List<BillingService> rows = dao.findByServiceCode(serviceCode);
        if (rows.isEmpty()) {
            return new PrivateCodeResult(REFUSED, serviceCode + " was not found. Nothing was saved.",
                    form.service_code());
        }
        for (BillingService b : rows) {
            b.setDescription(form.description());
            b.setValue(form.value());
            b.setPercentage("0.00");
            switch (StringUtils.noNull(form.gstFlag()).trim()) {
                case "1", "true" -> b.setGstFlag(true);
                case "0", "false" -> b.setGstFlag(false);
                default -> { /* Keep the stored flag when absent or unusable. */ }
            }
            b.setBillingserviceDate(ConversionUtils.fromDateString(form.billingservice_date()));
            dao.merge(b);
        }
        return new PrivateCodeResult("info", serviceCode + " is updated.<br>" + SEARCH_PROMPT,
                form.service_code());
    }

    /** Adds a private code that the search has not found. */
    public PrivateCodeResult addPrivateCode(PrivateServiceCodeForm form) {
        String serviceCode = PRIVATE_CODE_PREFIX + form.service_code();
        if (!isSearched(form.searchedCode(), form.service_code())) {
            return new PrivateCodeResult(REFUSED, searchFirstPlain(serviceCode), form.service_code());
        }
        BillingService b = new BillingService();
        b.setServiceCompositecode("");
        b.setServiceCode(serviceCode);
        b.setDescription(form.description());
        b.setValue(form.value());
        b.setPercentage("0.00");
        b.setGstFlag("1".equals(form.gstFlag()));
        b.setBillingserviceDate(ConversionUtils.fromDateString(form.billingservice_date()));
        b.setSliFlag(false);
        b.setTerminationDate(ConversionUtils.fromDateString("9999-12-31"));
        if (!dao.persistPrivateCodeIfAbsent(b)) {
            return new PrivateCodeResult(REFUSED, searchFirstPlain(serviceCode), form.service_code());
        }
        return new PrivateCodeResult("info", serviceCode + " is added.<br>" + SEARCH_PROMPT,
                form.service_code());
    }

    public PrivateCodeResult deletePrivateCode(String code) {
        String serviceCode = PRIVATE_CODE_PREFIX + code;
        List<BillingService> rows = dao.findByServiceCode(serviceCode);
        if (rows.isEmpty()) {
            return new PrivateCodeResult(REFUSED, serviceCode + " was not found. Nothing was deleted.",
                    code);
        }
        for (BillingService b : rows) {
            dao.remove(b.getId());
        }
        return new PrivateCodeResult("info", serviceCode + " is deleted.<br>" + SEARCH_PROMPT, "");
    }

    /**
     * Gives every entry of a service code, one for each date of its fee, the same description.
     *
     * @return the number of entries, 0 for an unknown code
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int updateDescriptionByServiceCode(String serviceCode, String newDescription) {
        // An entry is written back whole, so nobody may change its fee between the search and the write.
        dao.lockForDatedFeeWrite();
        List<BillingService> bs = dao.findByServiceCode(serviceCode);
        for (BillingService b : bs) {
            b.setDescription(newDescription);
            dao.merge(b);
        }
        return bs.size();
    }

    /** Saves the values over the entry that the user has chosen. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AddEditServiceCodeResult saveEntry(ServiceCodeForm form) {
        if (!isSearched(form.searchedCode(), form.service_code())) {
            return searchAgain(REFUSED, searchFirst(form.service_code()), form.service_code());
        }
        String serviceCode = form.service_code();
        dao.lockForDatedFeeWrite();
        BillingService bs = findChosenEntry(form);
        if (bs == null) {
            return new AddEditServiceCodeResult(REFUSED,
                    SafeEncode.forHtml(serviceCode) + " is not updated. Action failed! Try edit it again.",
                    null, typedValues(form), Map.of());
        }
        Date issueDate = parseIssuedDate(form.billingservice_date());
        String selectedIssueDate = MyDateFormat.getMyStandardDate(bs.getBillingserviceDate());
        boolean movingDate = issueDate != null && !MyDateFormat.getMyStandardDate(issueDate).equals(selectedIssueDate);
        String refusal = percentageValidationMessage(form);
        if (refusal.isEmpty() && issueDate == null) {
            String typedDate = form.billingservice_date();
            boolean keepingUndated = bs.getBillingserviceDate() == null && (typedDate == null || typedDate.isBlank());
            if (!keepingUndated || hasPercentageLimits(form)) {
                refusal = MSG_INVALID_ISSUE_DATE;
            }
        }
        if (refusal.isEmpty()) refusal = terminationRefusal(form.termination_date(), issueDate);
        if (refusal.isEmpty() && movingDate) {
            refusal = issueDateMoveRefusal(serviceCode, issueDate);
        }
        if (!refusal.isEmpty()) {
            return refuse(form, refusal, bs);
        }

        bs.setDescription(form.description());
        bs.setValue(amount(form));
        bs.setPercentage(form.percentage());
        bs.setBillingserviceDate(issueDate);
        bs.setSliFlag(form.sliFlag());
        bs.setTerminationDate(parseIssuedDate(form.termination_date()));
        applyDisplayStyle(bs, form.servicecode_style());

        upsertPercLimit(form, issueDate);

        dao.merge(bs);
        return searchAgain("success", SafeEncode.forHtml(serviceCode) + " is updated.<br>" + SEARCH_PROMPT, serviceCode);
    }

    /**
     * The entry that is saved over, or null to refuse. The number must belong to an entry of the code, because the page
     * may be older than the table. Without a number the entry is only certain when the code has exactly one.
     */
    private BillingService findChosenEntry(ServiceCodeForm form) {
        if (form.billingservice_no() != null) {
            BillingService bs = dao.find(form.billingservice_no());
            return bs != null && isOntarioFee(bs) && form.service_code().equals(bs.getServiceCode()) ? bs : null;
        }
        List<BillingService> bsList = dao.findByServiceCode(form.service_code()).stream()
                .filter(ServiceCodePersister::isOntarioFee).toList();
        return bsList.size() == 1 ? bsList.get(0) : null;
    }

    /** Adds an entry to the code, for an issue date that no entry of the code has yet. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AddEditServiceCodeResult addEntry(ServiceCodeForm form) {
        if (!isSearched(form.searchedCode(), form.service_code())) {
            return searchAgain(REFUSED, searchFirst(form.service_code()), form.service_code());
        }
        String serviceCode = form.service_code();
        Date issueDate = parseIssuedDate(form.billingservice_date());
        String refusal = percentageValidationMessage(form);
        if (refusal.isEmpty() && issueDate == null) refusal = MSG_INVALID_ISSUE_DATE;
        if (refusal.isEmpty()) refusal = terminationRefusal(form.termination_date(), issueDate);
        if (!refusal.isEmpty()) {
            return refuse(form, refusal, null);
        }

        dao.lockForDatedFeeWrite();
        List<BillingService> sameDate = dao.findByServiceCodeAndDate(serviceCode, issueDate).stream()
                .filter(ServiceCodePersister::isOntarioFee).toList();
        if (sameDate.size() > 1) {
            return searchAgain(REFUSED, "Several fees have this issue date. Search and choose the entry to edit.", serviceCode);
        }
        if (!sameDate.isEmpty()) {
            return refuse(form, MSG_SAME_DATE_EXISTS, sameDate.getFirst());
        }
        if (billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode, issueDate) != null) {
            return refuse(form, MSG_LIMITS_DATE_EXISTS, null);
        }

        BillingService bs = new BillingService();
        bs.setServiceCompositecode("");
        bs.setServiceCode(serviceCode);
        bs.setDescription(form.description());
        bs.setValue(amount(form));
        bs.setPercentage(form.percentage());
        bs.setBillingserviceDate(issueDate);
        bs.setSpecialty("");
        bs.setRegion("ON");
        bs.setAnaesthesia("00");
        bs.setTerminationDate(parseIssuedDate(form.termination_date()));
        bs.setSliFlag(form.sliFlag());
        applyDisplayStyle(bs, form.servicecode_style());
        bs.setGstFlag(false);

        upsertPercLimit(form, issueDate);

        dao.persist(bs);
        return searchAgain("success", SafeEncode.forHtml(serviceCode) + " is added.<br>" + SEARCH_PROMPT, serviceCode);
    }

    private static boolean isSearched(String searchedCode, String serviceCode) {
        return searchedCode != null && !searchedCode.isEmpty() && searchedCode.equals(serviceCode);
    }

    private static String searchFirst(String serviceCode) {
        return "You can not save the service code - " + SafeEncode.forHtml(serviceCode)
                + ". Please search the service code first.";
    }

    private static String searchFirstPlain(String serviceCode) {
        return "You can not save the service code - " + serviceCode + ". Please search the service code first.";
    }

    private static boolean isOntarioFee(BillingService bs) {
        return BillingOnConstants.isOntarioFeeForEditing(bs.getRegion(), bs.getServiceCode());
    }

    /** A fee that is a percentage is stored with the amount .00, which the calculation of the bill looks for. */
    private static String amount(ServiceCodeForm form) {
        boolean noAmount = StringUtils.noNull(form.value()).isBlank();
        return noAmount && !StringUtils.noNull(form.percentage()).isBlank() ? ".00" : form.value();
    }

    private static String terminationRefusal(String text, Date issueDate) {
        if (text == null || text.isBlank()) return "";
        Date termination = parseIssuedDate(text);
        if (termination == null) return "Enter a valid termination date.";
        return issueDate != null && termination.before(issueDate) ? "Termination must be on or after the issue date." : "";
    }

    private static Date parseIssuedDate(String text) {
        try {
            String normalized = BillingDates.normalizeIsoDateText(text, "issued date");
            Date date = Date.valueOf(normalized);
            // The MariaDB DATE range starts at 1000. JDBC must also represent the submitted day exactly.
            return normalized.compareTo("1000-01-01") >= 0 && normalized.equals(date.toString()) ? date : null;
        } catch (IllegalArgumentException invalidDate) {
            return null;
        }
    }

    private String issueDateMoveRefusal(String serviceCode, Date issueDate) {
        if (dao.findByServiceCodeAndDate(serviceCode, issueDate).stream().anyMatch(ServiceCodePersister::isOntarioFee)) {
            return MSG_EDIT_DATE_EXISTS;
        }
        // Historical limits can exist without a matching fee row. A move must not adopt or overwrite them.
        return billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode, issueDate) == null
                ? "" : MSG_LIMITS_DATE_EXISTS;
    }

    private void upsertPercLimit(ServiceCodeForm form, Date effectiveDate) {
        if (!hasPercentageLimits(form)) {
            return;
        }
        BillingPercLimit pl = billingPercLimitDao.findByServiceCodeAndEffectiveDate(form.service_code(), effectiveDate);
        if (pl == null) {
            pl = new BillingPercLimit();
            pl.setService_code(form.service_code());
            pl.setMin(form.min());
            pl.setMax(form.max());
            pl.setEffective_date(effectiveDate);
            billingPercLimitDao.persist(pl);
            return;
        }
        pl.setMin(form.min());
        pl.setMax(form.max());
        billingPercLimitDao.merge(pl);
    }

    private static String percentageValidationMessage(ServiceCodeForm form) {
        String percentage = StringUtils.noNull(form.percentage());
        String min = StringUtils.noNull(form.min());
        String max = StringUtils.noNull(form.max());
        if (!percentage.isBlank() && !isDecimalField(percentage)) {
            return MSG_INVALID_PERCENTAGE;
        }
        if (min.isBlank() && max.isBlank()) {
            return "";
        }
        if (percentage.isBlank() || !isDecimalField(min) || !isDecimalField(max)) {
            return MSG_INVALID_PERCENTAGE_LIMITS;
        }
        return new BigDecimal(min).compareTo(new BigDecimal(max)) > 0 ? MSG_INVERTED_PERCENTAGE_LIMITS : "";
    }

    private static boolean isDecimalField(String value) {
        if (value.isEmpty() || value.length() > DECIMAL_FIELD_LENGTH || ".".equals(value)) {
            return false;
        }
        return value.indexOf('.') == value.lastIndexOf('.')
                && value.chars().allMatch(ch -> ch == '.' || (ch >= '0' && ch <= '9'));
    }

    // Call only after validation, which requires both bounds when either was supplied.
    private static boolean hasPercentageLimits(ServiceCodeForm form) {
        return !StringUtils.noNull(form.min()).isBlank();
    }

    /** Shows what the user has typed again. The page lists only the entry given, which is the one that Save changes. */
    private static AddEditServiceCodeResult refuse(ServiceCodeForm form, String message, BillingService entry) {
        Properties prop = typedValues(form);
        Map<String, String> codes = Map.of();
        if (entry != null) {
            String entryNo = entry.getId().toString();
            prop.setProperty("billingservice_no", entryNo);
            codes = Map.of(entryNo, MyDateFormat.getMyStandardDate(entry.getBillingserviceDate()));
        }
        return new AddEditServiceCodeResult(REFUSED, message, form.service_code(), prop, codes);
    }

    /** Shows the code alone. It has to be searched before the next change. */
    private static AddEditServiceCodeResult searchAgain(String alert, String message, String serviceCode) {
        Properties prop = new Properties();
        prop.setProperty("service_code", serviceCode);
        return new AddEditServiceCodeResult(alert, message, null, prop, Map.of());
    }

    private static void applyDisplayStyle(BillingService bs, String servicecodeStyle) {
        if (servicecodeStyle == null || servicecodeStyle.startsWith("-1")) {
            bs.setDisplayStyle(null);
            return;
        }
        String[] tmp = servicecodeStyle.split(",");
        try {
            bs.setDisplayStyle(Integer.parseInt(tmp[0]));
        } catch (NumberFormatException nfe) {
            bs.setDisplayStyle(null);
        }
    }

    private static Properties typedValues(ServiceCodeForm form) {
        Properties prop = new Properties();
        prop.setProperty("service_code", form.service_code());
        setIfPresent(prop, "description", form.description());
        setIfPresent(prop, "value", form.value());
        setIfPresent(prop, "percentage", form.percentage());
        setIfPresent(prop, "min", form.min());
        setIfPresent(prop, "max", form.max());
        setIfPresent(prop, "billingservice_date", form.billingservice_date());
        setIfPresent(prop, "termination_date", form.termination_date());
        prop.setProperty("sliFlag", String.valueOf(form.sliFlag()));
        // Without it the page would show the style "None" and the next Save would clear the style.
        String style = form.servicecode_style();
        if (style != null && !style.startsWith("-1")) {
            prop.setProperty("displaystyle", style.split(",", 2)[0]);
        }
        return prop;
    }

    private static void setIfPresent(Properties prop, String key, String value) {
        if (value != null) {
            prop.setProperty(key, value);
        }
    }

    /**
     * What the page shows after a save or a refusal.
     *
     * @param searchedCode the code that can be saved without another search, or null
     * @param prop         the values of the fields
     * @param codes        the entries to choose from: number and issue date
     */
    public record AddEditServiceCodeResult(String alert, String message, String searchedCode,
                                           Properties prop, Map<String, String> codes) {
        public AddEditServiceCodeResult {
            prop = prop == null ? new Properties() : (Properties) prop.clone();
            codes = codes == null ? Map.of() : new LinkedHashMap<>(codes);
        }
    }

    /**
     * What the page of the private codes shows after a change or a refusal.
     *
     * @param code the text that the search field keeps
     */
    public record PrivateCodeResult(String alert, String message, String code) {
    }
}
