/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

/**
 * Write access to the {@code billing_service} table — the private-code
 * admin workflow (add / update / delete). Split out of the former
 * {@code BillingONServiceCodeService}; reads now live on
 * {@link ServiceCodeLoader}.
 *
 * @since 2026-04-27
 */
@Service
@Transactional
public class ServiceCodePersister {

    private static final String MSG_SAME_DATE_EXISTS =
            "The selected Service Code has an entry for this Issue Date. <br> Select new issue date, or use 'Save' to update the existing entry.";
    private static final String MSG_INVALID_ISSUE_DATE =
            "Enter a valid issued date in YYYY-MM-DD format. Nothing was saved.";
    private static final String MSG_EDIT_DATE_EXISTS =
            "Another entry for this service code already uses that Issue Date. Choose a different date. Nothing was saved.";
    private static final String MSG_LIMITS_DATE_EXISTS =
            "This service code already has percentage limits on that Issue Date. Choose a different date. Nothing was saved.";
    private static final String MSG_SEARCH_FIRST =
            "You can not save the service code. Please search the service code first.";
    private static final String MSG_INVALID_PERCENTAGE =
            "Enter the percentage as a nonnegative decimal of at most eight characters. Nothing was saved.";
    private static final String MSG_INVALID_PERCENTAGE_LIMITS =
            "Enter a percentage and both the minimum and maximum, or leave both limits blank. "
                    + "Each limit must be a nonnegative decimal of at most eight characters. Nothing was saved.";
    private static final String MSG_INVERTED_PERCENTAGE_LIMITS =
            "The minimum percentage limit cannot exceed the maximum. Nothing was saved.";
    private static final int DECIMAL_FIELD_LENGTH = 8;
    private static final String PRIVATE_CODE_SEARCH_PROMPT =
            "Type in a service code and search first to see if it is available.";
    private static final String FONT_RED_NOT = "<font color='red'>NOT</font>";
    private static final String VERB_UPDATED = "u" + "pdated";
    private static final String VERB_DELETED = "d" + "eleted";
    private static final String VERB_ADDED = "added";

    private final BillingServiceDao dao;
    private final BillingPercLimitDao billingPercLimitDao;

    @Autowired
    public ServiceCodePersister(BillingServiceDao dao, BillingPercLimitDao billingPercLimitDao) {
        this.dao = dao;
        this.billingPercLimitDao = billingPercLimitDao;
    }

    /** Test-friendly constructor — package-private, takes a DAO mock directly. */
    ServiceCodePersister(BillingServiceDao dao) {
        this(dao, null);
    }

    public boolean updateCodeByName(String serviceCode, String description, String value,
                                    String percentage, String billingservice_date, String gstFlag) {
        List<BillingService> bs = dao.findByServiceCode(serviceCode);
        String postedFlag = StringUtils.noNull(gstFlag).trim();
        for (BillingService b : bs) {
            b.setDescription(description);
            b.setValue(value);
            b.setPercentage(percentage);
            switch (postedFlag) {
                case "1", "true" -> b.setGstFlag(true);
                case "0", "false" -> b.setGstFlag(false);
                default -> { /* Keep the stored flag when absent or unusable. */ }
            }
            b.setBillingserviceDate(ConversionUtils.fromDateString(billingservice_date));
            dao.merge(b);
        }
        return true;
    }

    public int addCodeByStr(String serviceCode, String description, String value,
                            String percentage, String billingservice_date, String gstFlag) {
        BillingService b = new BillingService();
        b.setServiceCompositecode("");
        b.setServiceCode(serviceCode);
        b.setDescription(description);
        b.setValue(value);
        b.setPercentage(percentage);
        b.setGstFlag("1".equals(gstFlag));
        b.setBillingserviceDate(ConversionUtils.fromDateString(billingservice_date));
        b.setSliFlag(false);
        b.setTerminationDate(ConversionUtils.fromDateString("9999-12-31"));

        if (serviceCode.startsWith("_")) {
            if (!dao.persistPrivateCodeIfAbsent(b)) return 0;
        } else {
            dao.persist(b);
        }
        return b.getId();
    }

    public boolean deletePrivateCode(String serviceCode) {
        List<BillingService> bs = dao.findByServiceCode(serviceCode);
        for (BillingService b : bs) {
            dao.remove(b.getId());
        }
        return true;
    }

    /** Applies the private-code add/edit/delete branches for the admin page. */
    public PrivateCodeMutationResult saveOrDeletePrivateCode(PrivateCodeMutationRequest request) {
        String submit = request.submit();
        if ("Save".equals(submit)) {
            return handlePrivateCodeSave(request);
        }
        if ("Delete".equals(submit)) {
            return handlePrivateCodeDelete(request);
        }
        return new PrivateCodeMutationResult("info", PRIVATE_CODE_SEARCH_PROMPT, "search", Map.of());
    }

    private PrivateCodeMutationResult handlePrivateCodeSave(PrivateCodeMutationRequest request) {
        String action = nullToEmpty(request.action());
        if (action.startsWith("edit")) {
            return handlePrivateCodeEdit(request, action);
        }
        if (action.startsWith("add")) {
            return handlePrivateCodeAdd(request, action);
        }
        return new PrivateCodeMutationResult("error", MSG_SEARCH_FIRST, "search", Map.of());
    }

    private PrivateCodeMutationResult handlePrivateCodeEdit(PrivateCodeMutationRequest request, String action) {
        String serviceCode = "_" + nullToEmpty(request.serviceCode());
        Map<String, String> formFields = new LinkedHashMap<>();
        if (!serviceCode.equals(action.substring("edit".length()))) {
            formFields.put("service_code", serviceCode);
            String message = new StringBuilder()
                    .append("You can ").append(FONT_RED_NOT)
                    .append(" save the service code - ")
                    .append(SafeEncode.forHtml(serviceCode))
                    .append(". Please search the service code first.")
                    .toString();
            return new PrivateCodeMutationResult("info", message, "search", formFields);
        }
        boolean ok = updateCodeByName(serviceCode, request.description(), request.value(), "0.00",
                request.billingServiceDate(), request.gstFlag());
        formFields.put("service_code", serviceCode);
        String safeCode = SafeEncode.forHtml(serviceCode);
        if (ok) {
            String message = new StringBuilder()
                    .append(safeCode).append(" is ").append(VERB_UPDATED)
                    .append(".<br>").append(PRIVATE_CODE_SEARCH_PROMPT)
                    .toString();
            return new PrivateCodeMutationResult("info", message, "search", formFields);
        }
        capturePrivateCodeFields(request, formFields, serviceCode);
        String message = new StringBuilder()
                .append(safeCode).append(" is ").append(FONT_RED_NOT)
                .append(" ").append(VERB_UPDATED)
                .append(". Action failed! Try edit it again.")
                .toString();
        return new PrivateCodeMutationResult("info", message, "edit" + serviceCode, formFields);
    }

    private PrivateCodeMutationResult handlePrivateCodeAdd(PrivateCodeMutationRequest request, String action) {
        String serviceCode = "_" + nullToEmpty(request.serviceCode());
        Map<String, String> formFields = new LinkedHashMap<>();
        String safeCode = SafeEncode.forHtml(serviceCode);
        if (!serviceCode.equals(action.substring("add".length()))) {
            formFields.put("service_code", serviceCode);
            String message = new StringBuilder()
                    .append("You can not save the service code - ")
                    .append(safeCode)
                    .append(". Please search the service code first.")
                    .toString();
            return new PrivateCodeMutationResult("error", message, "search", formFields);
        }
        int rc = addCodeByStr(serviceCode, request.description(), request.value(), "0.00",
                request.billingServiceDate(), request.gstFlag());
        if (rc == 0) {
            formFields.put("service_code", serviceCode);
            return new PrivateCodeMutationResult("error", MSG_SEARCH_FIRST, "search", formFields);
        }
        if (rc > 0) {
            formFields.put("service_code", serviceCode);
            String message = new StringBuilder()
                    .append(safeCode).append(" is ").append(VERB_ADDED)
                    .append(".<br>").append(PRIVATE_CODE_SEARCH_PROMPT)
                    .toString();
            return new PrivateCodeMutationResult("info", message, "search", formFields);
        }
        capturePrivateCodeFields(request, formFields, serviceCode);
        return new PrivateCodeMutationResult("error",
                safeCode + " is not added. Action failed! Try edit it again.",
                "add" + serviceCode, formFields);
    }

    private PrivateCodeMutationResult handlePrivateCodeDelete(PrivateCodeMutationRequest request) {
        if (request.serviceCode() == null) {
            return new PrivateCodeMutationResult("info", "Please type in a right service code.", "search", Map.of());
        }
        String serviceCode = "_" + nullToEmpty(request.serviceCode());
        if (deletePrivateCode(serviceCode)) {
            Map<String, String> formFields = new LinkedHashMap<>();
            formFields.put("service_code", "_");
            String message = new StringBuilder()
                    .append(SafeEncode.forHtml(serviceCode))
                    .append(" is ").append(VERB_DELETED)
                    .append(".<br>").append(PRIVATE_CODE_SEARCH_PROMPT)
                    .toString();
            return new PrivateCodeMutationResult("info", message, "search", formFields);
        }
        return new PrivateCodeMutationResult("info", PRIVATE_CODE_SEARCH_PROMPT, "search", Map.of());
    }

    private static void capturePrivateCodeFields(PrivateCodeMutationRequest request,
                                                 Map<String, String> formFields,
                                                 String serviceCode) {
        formFields.put("service_code", serviceCode);
        formFields.put("description", nullToEmpty(request.description()));
        formFields.put("value", nullToEmpty(request.value()));
        formFields.put("billingservice_date", nullToEmpty(request.billingServiceDate()));
        formFields.put("gstFlag", nullToEmpty(request.gstFlag()));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * Bulk-update the description on every {@link BillingService} row sharing
     * a service code. Used by the {@code billingCodeUpdate.jsp} popup's
     * "update &lt;code&gt;" branch.
     *
     * @param serviceCode    String 5-char service code (e.g. {@code "A001A"})
     * @param newDescription String replacement description
     * @return int count of rows merged
     */
    public int updateDescriptionByServiceCode(String serviceCode, String newDescription) {
        List<BillingService> bs = dao.findByServiceCode(serviceCode);
        int updated = 0;
        for (BillingService b : bs) {
            b.setDescription(newDescription);
            dao.merge(b);
            updated++;
        }
        return updated;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AddEditServiceCodeResult saveOrAdd(AddEditServiceCodeRequest request) {
        String value = request.value();
        if (!StringUtils.noNull(request.percentage()).isBlank()
                && (value == null || value.trim().isEmpty())) {
            value = ".00";
        }

        String action = request.action();
        if (action == null) {
            return error(MSG_SEARCH_FIRST);
        }
        if (action.startsWith("edit")) {
            return handleEditSubmit(request, value);
        }
        if (action.startsWith("add")) {
            return handleAddSubmit(request, value);
        }
        return error(MSG_SEARCH_FIRST);
    }

    private AddEditServiceCodeResult handleEditSubmit(AddEditServiceCodeRequest request, String value) {
        String serviceCode = request.serviceCode();
        String action = request.action();
        if (serviceCode == null || !serviceCode.equals(action.substring("edit".length()))) {
            Properties prop = new Properties();
            if (serviceCode != null) {
                prop.setProperty("service_code", serviceCode);
            }
            return new AddEditServiceCodeResult("error",
                    "You can not save the service code - " + SafeEncode.forHtml(serviceCode)
                            + ". Please search the service code first.",
                    "search", "", prop, Map.of());
        }

        dao.lockForDatedFeeWrite();
        BillingService bs = findSubmittedBillingService(request);
        if (bs == null) {
            Properties prop = new Properties();
            populatePropFromRequest(prop, request, serviceCode);
            return new AddEditServiceCodeResult("error",
                    SafeEncode.forHtml(serviceCode) + " is not updated. Action failed! Try edit it again.",
                    "search", "", prop, Map.of());
        }
        Date issueDate = parseIssuedDate(request.billingserviceDate());
        String selectedIssueDate = MyDateFormat.getMyStandardDate(bs.getBillingserviceDate());
        boolean movingDate = issueDate != null && !MyDateFormat.getMyStandardDate(issueDate).equals(selectedIssueDate);
        String refusal = percentageValidationMessage(request);
        if (refusal.isEmpty() && issueDate == null) {
            String typedDate = request.billingserviceDate();
            boolean keepingUndated = bs.getBillingserviceDate() == null && (typedDate == null || typedDate.isBlank());
            if (!keepingUndated || hasPercentageLimits(request)) {
                refusal = MSG_INVALID_ISSUE_DATE;
            }
        }
        if (refusal.isEmpty()) refusal = terminationRefusal(request.terminationDate(), issueDate);
        if (refusal.isEmpty() && movingDate) {
            refusal = issueDateMoveRefusal(serviceCode, issueDate);
        }
        if (!refusal.isEmpty()) {
            return refuseServiceCodeChange(request, serviceCode, refusal,
                    Map.of(bs.getId().toString(), selectedIssueDate), "add" + serviceCode);
        }

        bs.setDescription(request.description());
        bs.setValue(value);
        bs.setPercentage(request.percentage());
        bs.setBillingserviceDate(issueDate);
        bs.setSliFlag(request.sliFlag());
        bs.setTerminationDate(parseIssuedDate(request.terminationDate()));
        applyDisplayStyle(bs, request.servicecodeStyle());

        upsertPercLimit(request, serviceCode, issueDate, movingDate);

        dao.merge(bs);
        Properties prop = new Properties();
        prop.setProperty("service_code", serviceCode);
        return new AddEditServiceCodeResult("success",
                SafeEncode.forHtml(serviceCode)
                        + " is updated.<br>Type in a service code and search first to see if it is available.",
                "search", "", prop, Map.of());
    }

    /**
     * The fee row an edit saves over, or {@code null} to refuse the edit.
     *
     * <p>A posted row id must name a row of the submitted code: a stale or
     * crafted id for another code's row is refused rather than overwriting it.
     * Without an id the edit is only unambiguous when the code has exactly one
     * row; with several rows, guessing one (the old "first row" fallback) saved
     * an older row's values over the newest one.</p>
     */
    private BillingService findSubmittedBillingService(AddEditServiceCodeRequest request) {
        if (request.billingserviceNo() != null && !request.billingserviceNo().isBlank()) {
            BillingService bs;
            try {
                bs = dao.find(Integer.parseInt(request.billingserviceNo()));
            } catch (NumberFormatException nfe) {
                throw new BillingValidationException("Invalid billingserviceNo: " + request.billingserviceNo(), nfe);
            }
            return bs != null && BillingOnConstants.isOntarioFeeForEditing(bs.getRegion(), bs.getServiceCode()) && request.serviceCode().equals(bs.getServiceCode()) ? bs : null;
        }
        List<BillingService> bsList = dao.findByServiceCode(request.serviceCode()).stream()
                .filter(row -> BillingOnConstants.isOntarioFeeForEditing(row.getRegion(), row.getServiceCode())).toList();
        return bsList.size() == 1 ? bsList.get(0) : null;
    }

    private AddEditServiceCodeResult handleAddSubmit(AddEditServiceCodeRequest request, String value) {
        String serviceCode = request.serviceCode();
        String action = request.action();
        if (serviceCode == null || !serviceCode.equals(action.substring("add".length()))) {
            Properties prop = new Properties();
            if (serviceCode != null) {
                prop.setProperty("service_code", serviceCode);
            }
            return new AddEditServiceCodeResult("error",
                    "You can not save the service code - " + SafeEncode.forHtml(serviceCode)
                            + ". Please search the service code first.",
                    "search", "", prop, Map.of());
        }
        String invalidLimits = percentageValidationMessage(request);
        if (!invalidLimits.isEmpty()) {
            return refuseServiceCodeChange(request, serviceCode, invalidLimits, Map.of(), "");
        }

        Date issueDate = parseIssuedDate(request.billingserviceDate());
        if (issueDate == null) {
            return refuseServiceCodeChange(request, serviceCode, MSG_INVALID_ISSUE_DATE, Map.of(), "");
        }
        String invalidEnd = terminationRefusal(request.terminationDate(), issueDate);
        if (!invalidEnd.isEmpty()) return refuseServiceCodeChange(request, serviceCode, invalidEnd, Map.of(), "");
        dao.lockForDatedFeeWrite();
        BillingService bs = new BillingService();
        bs.setServiceCompositecode("");
        bs.setServiceCode(serviceCode);
        bs.setDescription(request.description());
        bs.setValue(value);
        bs.setPercentage(request.percentage());
        bs.setBillingserviceDate(issueDate);
        bs.setSpecialty("");
        bs.setRegion("ON");
        bs.setAnaesthesia("00");
        bs.setTerminationDate(parseIssuedDate(request.terminationDate()));
        bs.setSliFlag(request.sliFlag());
        applyDisplayStyle(bs, request.servicecodeStyle());
        bs.setGstFlag(false);

        List<BillingService> scadList = dao.findByServiceCodeAndDate(bs.getServiceCode(), bs.getBillingserviceDate()).stream()
                .filter(row -> BillingOnConstants.isOntarioFeeForEditing(row.getRegion(), row.getServiceCode())).toList();
        if (scadList.size() > 1) {
            Properties prop = new Properties();
            prop.setProperty("service_code", serviceCode);
            return new AddEditServiceCodeResult("error", "Several fees have this issue date. Search and choose the entry to edit.",
                    "search", "", prop, Map.of());
        }
        if (!scadList.isEmpty()) {
            // Refused before anything is saved. The codes map names the
            // same-date row so the page posts its id and the next Save
            // updates that row, not the code's newest one.
            BillingService existing = scadList.get(0);
            Properties prop = new Properties();
            populatePropFromBillingService(prop, bs, serviceCode);
            prop.setProperty("billingservice_no", existing.getId().toString());
            // Nothing was saved, so render the typed limits again for that Save.
            setIfPresent(prop, "min", request.min());
            setIfPresent(prop, "max", request.max());
            return new AddEditServiceCodeResult("error", MSG_SAME_DATE_EXISTS,
                    "edit" + serviceCode, "add" + serviceCode, prop,
                    Map.of(existing.getId().toString(), MyDateFormat.getMyStandardDate(existing.getBillingserviceDate())));
        }
        if (billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode, issueDate) != null) {
            return refuseServiceCodeChange(request, serviceCode, MSG_LIMITS_DATE_EXISTS, Map.of(), "");
        }

        if (hasPercentageLimits(request)) {
            BillingPercLimit bpl = new BillingPercLimit();
            bpl.setService_code(serviceCode);
            bpl.setMin(request.min());
            bpl.setMax(request.max());
            bpl.setEffective_date(issueDate);
            billingPercLimitDao.persist(bpl);
        }

        dao.persist(bs);
        Properties prop = new Properties();
        prop.setProperty("service_code", serviceCode);
        return new AddEditServiceCodeResult("success",
                SafeEncode.forHtml(serviceCode)
                        + " is added.<br>Type in a service code and search first to see if it is available.",
                "search", "", prop, Map.of());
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
        if (dao.findByServiceCodeAndDate(serviceCode, issueDate).stream().anyMatch(row -> BillingOnConstants.isOntarioFeeForEditing(row.getRegion(), row.getServiceCode()))) {
            return MSG_EDIT_DATE_EXISTS;
        }
        // Historical limits can exist without a matching fee row. A move must not adopt or overwrite them.
        return billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode, issueDate) == null
                ? "" : MSG_LIMITS_DATE_EXISTS;
    }

    private void upsertPercLimit(AddEditServiceCodeRequest request, String serviceCode, Date effectiveDate, boolean movingDate) {
        if (!hasPercentageLimits(request)) {
            return;
        }
        // Limits are kept per code and effective date, one row per fee row's
        // issue date (the add path writes them that way and the page reads
        // them back by date). Update that date's limits, or create them when
        // the code has none for that date; dropping them while reporting
        // "is updated" lost what the user typed.
        BillingPercLimit pl = movingDate ? null : billingPercLimitDao.findByServiceCodeAndEffectiveDate(serviceCode, effectiveDate);
        if (pl == null) {
            pl = new BillingPercLimit();
            pl.setService_code(serviceCode);
            pl.setMin(request.min());
            pl.setMax(request.max());
            pl.setEffective_date(effectiveDate);
            billingPercLimitDao.persist(pl);
            return;
        }
        pl.setMin(request.min());
        pl.setMax(request.max());
        billingPercLimitDao.merge(pl);
    }

    private static String percentageValidationMessage(AddEditServiceCodeRequest request) {
        String percentage = StringUtils.noNull(request.percentage());
        String min = StringUtils.noNull(request.min());
        String max = StringUtils.noNull(request.max());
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
    private static boolean hasPercentageLimits(AddEditServiceCodeRequest request) {
        return !StringUtils.noNull(request.min()).isBlank();
    }

    private static AddEditServiceCodeResult refuseServiceCodeChange(AddEditServiceCodeRequest request,
            String serviceCode, String message, Map<String, String> codes, String addAction) {
        Properties prop = new Properties();
        populatePropFromRequest(prop, request, serviceCode);
        if (codes.size() == 1) prop.setProperty("billingservice_no", codes.keySet().iterator().next());
        return new AddEditServiceCodeResult("danger", message, request.action(), addAction, prop, codes);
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

    private static void populatePropFromRequest(Properties prop, AddEditServiceCodeRequest request, String serviceCode) {
        prop.setProperty("service_code", serviceCode);
        setIfPresent(prop, "description", request.description());
        setIfPresent(prop, "value", request.value());
        setIfPresent(prop, "percentage", request.percentage());
        setIfPresent(prop, "min", request.min());
        setIfPresent(prop, "max", request.max());
        setIfPresent(prop, "billingservice_date", request.billingserviceDate());
        setIfPresent(prop, "termination_date", request.terminationDate());
        prop.setProperty("sliFlag", String.valueOf(request.sliFlag()));
        // Keep the posted style selected on the refusal page; without it the
        // style list falls back to "None" and the next Save clears the style.
        String style = request.servicecodeStyle();
        if (style != null && !style.startsWith("-1")) {
            prop.setProperty("displaystyle", style.split(",", 2)[0]);
        }
    }

    private static void populatePropFromBillingService(Properties prop, BillingService bs, String serviceCode) {
        prop.setProperty("service_code", serviceCode);
        prop.setProperty("description", StringUtils.noNull(bs.getDescription()));
        prop.setProperty("value", StringUtils.noNull(bs.getValue()));
        prop.setProperty("percentage", StringUtils.noNull(bs.getPercentage()));
        prop.setProperty("billingservice_date",
                StringUtils.noNull(MyDateFormat.getMyStandardDate(bs.getBillingserviceDate())));
        prop.setProperty("sliFlag", StringUtils.noNull(String.valueOf(bs.getSliFlag())));
        prop.setProperty("termination_date",
                StringUtils.noNull(MyDateFormat.getMyStandardDate(bs.getTerminationDate())));
        if (bs.getDisplayStyle() != null) {
            prop.setProperty("displaystyle", StringUtils.noNull(bs.getDisplayStyle().toString()));
        }
    }

    private static void setIfPresent(Properties prop, String key, String value) {
        if (value != null) {
            prop.setProperty(key, value);
        }
    }

    private static AddEditServiceCodeResult error(String message) {
        return new AddEditServiceCodeResult("error", message, "search", "", new Properties(), Map.of());
    }

    public record AddEditServiceCodeRequest(String submitFrm, String action, String serviceCode,
                                            String billingserviceNo, String description, String value,
                                            String percentage, String billingserviceDate,
                                            String terminationDate, boolean sliFlag,
                                            String servicecodeStyle, String min, String max) {
    }

    public record AddEditServiceCodeResult(String alert, String message, String action, String action2,
                                           Properties prop, Map<String, String> codes) {
        public AddEditServiceCodeResult {
            prop = prop == null ? new Properties() : (Properties) prop.clone();
            codes = codes == null ? Map.of() : new LinkedHashMap<>(codes);
        }
    }

    public record PrivateCodeMutationRequest(String submit, String action, String serviceCode,
                                             String description, String value, String billingServiceDate,
                                             String gstFlag) {
    }

    public record PrivateCodeMutationResult(String alert, String message, String action,
                                            Map<String, String> formFields) {
        public PrivateCodeMutationResult {
            formFields = formFields == null ? Map.of() : new LinkedHashMap<>(formFields);
        }
    }
}
