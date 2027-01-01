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
 * Modifications by CARLOS Contributors, 2026: converted to plain Spring MVC @Controller with
 * separate POST endpoints for save, save-and-close, save-and-print, and autosave, delegating
 * transactional persistence to LegacyFormRecordService.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


// form_class - a part of class name
// c_lastVisited, formId - if the form has multiple pages
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Enumeration;
import java.util.Properties;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;

/**
 * Handles legacy encounter form mutations through four explicit POST endpoints:
 * {@code /form/SaveForm}, {@code /form/SaveFormAndClose}, {@code /form/SaveFormAndPrint}, and
 * {@code /form/AutosaveForm}.
 *
 * <p>All writes delegate to {@link LegacyFormRecordService#saveRecord(FrmRecord, LoggedInInfo, Properties)}
 * so persistence executes inside a single Spring-managed transaction. Dead {@code update=true} and
 * retired {@code saveFormLetter} dispatch paths have been removed.</p>
 *
 * @since 2002-01-01
 */
@Controller
public final class FrmController {
    private static final String SAVE_SUCCESS = "saveSuccess";
    private static final String FORM_CLASS_PARAMETER = "form_class";
    private static final String PATIENT_PARAMETER = "demographic_no";
    private static final String FORM_PRIVILEGE = "_form";
    private static final String SAVE_ACTION_PREFIX = "save?";
    private static final String MANUAL_HEADER = "X-Native-Manual";
    private static final String MANUAL_HEADER_VALUE = "1";
    private static final String FORM_SAVED_PATH = "/form/FormSaved";
    private static final String CLOSE_VIEW = "encounter/close";
    private static final String FAILURE_VIEW = "error/errorpage";
    private static final String CREATE_PDF_FORWARD = "forward:/form/createpdf";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Logger log = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RemovedForms removedForms;
    private final LegacyFormRecordService legacyFormRecordService;

    private sealed interface SaveOutcome permits Saved, Failure, Responded { }

    private record Saved(FrmRecord record, int demographicNo, int formId) implements SaveOutcome { }

    private record Failure() implements SaveOutcome { }

    private record Responded() implements SaveOutcome { }

    private record FormLookup(FrmRecord record, SaveOutcome earlyOutcome) { }

    private record ParsedFormId(Integer value, boolean rejected) { }

    /**
     * Creates the legacy form controller with its authorization manager, removed-form explainer,
     * and transactional persistence service.
     *
     * @param securityInfoManager SecurityInfoManager manager enforcing form and patient record access
     * @param removedForms RemovedForms helper explaining removed package forms on stale saves
     * @param legacyFormRecordService LegacyFormRecordService transactional form record writer
     */
    public FrmController(SecurityInfoManager securityInfoManager, RemovedForms removedForms,
                         LegacyFormRecordService legacyFormRecordService) {
        this.securityInfoManager = securityInfoManager;
        this.removedForms = removedForms;
        this.legacyFormRecordService = legacyFormRecordService;
    }

    /**
     * Saves a legacy form record and redirects to {@code /form/FormSaved}, or returns a JSON
     * receipt when {@code X-Native-Manual: 1} is present.
     *
     * @param request HttpServletRequest the submitted form POST request
     * @param response HttpServletResponse the active servlet response
     * @return String logical error view on failure, or {@code null} when a redirect, receipt, or error response was written
     */
    @PostMapping("/form/SaveForm")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveForm(HttpServletRequest request, HttpServletResponse response) {
        SaveOutcome outcome = saveSubmittedForm(request, response, "save");
        if (outcome instanceof Failure) {
            return FAILURE_VIEW;
        }
        if (outcome instanceof Responded) {
            return null;
        }
        Saved saved = (Saved) outcome;
        String formClassName = request.getParameter(FORM_CLASS_PARAMETER);
        try {
            String strAction = saved.record().findActionValue("save");
            String actionUrl = saved.record().createActionURL(
                    strAction, strAction, String.valueOf(saved.demographicNo()), String.valueOf(saved.formId()));
            if (actionUrl != null && actionUrl.startsWith(SAVE_ACTION_PREFIX)) {
                String redirectUrl = formSavedRedirectUrl(
                        request.getContextPath(), request.getParameter("form_link"), actionUrl);
                if (isManualRequest(request)) {
                    ObjectNode receipt = OBJECT_MAPPER.createObjectNode();
                    receipt.put("formId", saved.formId());
                    receipt.put("patient", saved.demographicNo());
                    receipt.put("action", "save");
                    receipt.put("redirect", redirectUrl);
                    JSONUtil.jsonResponse(response, receipt);
                } else {
                    sendFormSavedRedirect(response, redirectUrl);
                }
                return null;
            }
            log.warn("Unexpected save action outcome for form {}", LogSafe.sanitize(formClassName)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        } catch (Exception ex) {
            log.error("Exception for form {} Save redirect failed: {}",
                    LogSafe.sanitize(formClassName), LogSafe.exceptionTrace(ex)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        }
        return FAILURE_VIEW;
    }

    /**
     * Saves a legacy form record and closes the form window, or returns a JSON receipt without a
     * {@code redirect} key when {@code X-Native-Manual: 1} is present.
     *
     * @param request HttpServletRequest the submitted form POST request
     * @param response HttpServletResponse the active servlet response
     * @return String close view ({@code encounter/close}), error view ({@code error/errorpage}), or {@code null} when a direct response was written
     */
    @PostMapping("/form/SaveFormAndClose")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String saveFormAndClose(HttpServletRequest request, HttpServletResponse response) {
        SaveOutcome outcome = saveSubmittedForm(request, response, "exit");
        if (outcome instanceof Failure) {
            return FAILURE_VIEW;
        }
        if (outcome instanceof Responded) {
            return null;
        }
        Saved saved = (Saved) outcome;
        if (isManualRequest(request)) {
            ObjectNode receipt = OBJECT_MAPPER.createObjectNode();
            receipt.put("formId", saved.formId());
            receipt.put("patient", saved.demographicNo());
            receipt.put("action", "exit");
            JSONUtil.jsonResponse(response, receipt);
            return null;
        }
        return CLOSE_VIEW;
    }

    /**
     * Saves a legacy form record when required (for example lowercase {@code printall},
     * {@code print}, {@code printLabReq}, or no {@code submit} value) and forwards to
     * {@code /form/createpdf} preserving request attributes and parameters. Read-only
     * {@code printAll}, {@code printAllJasperReport}, and {@code graph} submissions forward
     * without saving and require only {@code _form} read access.
     *
     * @param request HttpServletRequest the submitted form POST request
     * @param response HttpServletResponse the active servlet response
     * @return String forward to {@code /form/createpdf}, error view, or {@code null} when a refusal response was written
     */
    @PostMapping("/form/SaveFormAndPrint")
    @RequiresPrivilege("_form")
    public String saveFormAndPrint(HttpServletRequest request, HttpServletResponse response) {
        String submitType = request.getParameter("submit");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (isReadOnlySubmit(submitType)) {
            String formClassName = request.getParameter(FORM_CLASS_PARAMETER);
            FormLookup lookup = resolveFormRecord(formClassName, request, response);
            if (lookup.earlyOutcome() instanceof Failure) {
                return FAILURE_VIEW;
            }
            if (lookup.earlyOutcome() instanceof Responded) {
                return null;
            }
            PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                    request.getParameter(PATIENT_PARAMETER), FORM_PRIVILEGE, SecurityInfoManager.READ);
            var coverageWarning = LabCoverage.warning(formClassName, request::getParameter);
            if (coverageWarning.isPresent()) {
                refuseAnswers(response, coverageWarning.get());
                return null;
            }
            return CREATE_PDF_FORWARD;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, FORM_PRIVILEGE, SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        SaveOutcome outcome = saveSubmittedForm(request, response, "print");
        if (outcome instanceof Failure) {
            return FAILURE_VIEW;
        }
        if (outcome instanceof Responded) {
            return null;
        }
        return CREATE_PDF_FORWARD;
    }

    /**
     * Saves a legacy form draft through {@link LegacyFormRecordService} without merging earlier
     * pages and writes the autosave JSON response ({@code success}, {@code newFormId},
     * {@code newNewUrl}, {@code formAutosaveDate}).
     *
     * @param request HttpServletRequest the autosave POST request
     * @param response HttpServletResponse the active servlet response
     * @return String error view on unexpected failure, or {@code null} when JSON or refusal response was written
     */
    @PostMapping("/form/AutosaveForm")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    public String autosaveForm(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String formClassName = request.getParameter(FORM_CLASS_PARAMETER);
        FormLookup lookup = resolveFormRecord(formClassName, request, response);
        if (lookup.earlyOutcome() instanceof Failure) {
            return FAILURE_VIEW;
        }
        if (lookup.earlyOutcome() instanceof Responded) {
            return null;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                request.getParameter(PATIENT_PARAMETER), FORM_PRIVILEGE, SecurityInfoManager.WRITE);
        var coverageWarning = LabCoverage.warning(formClassName, request::getParameter);
        if (coverageWarning.isPresent()) {
            refuseAnswers(response, coverageWarning.get());
            return null;
        }
        ParsedFormId parsedFormId = parseFormId(request, response);
        if (parsedFormId.rejected()) {
            return null;
        }
        try {
            int demographicNo = Integer.parseInt(request.getParameter(PATIENT_PARAMETER).trim());
            quickSaveForm(lookup.record(), loggedInInfo, request, response, formClassName, demographicNo);
            return null;
        } catch (StaleFormRevisionException stale) {
            if (!isExplained(request, response, formClassName)) {
                LegacyFormRefusal.reject(request, response, stale);
            }
            return null;
        } catch (FormStorageUnavailableException unavailable) {
            LegacyFormRefusal.reject(request, response, unavailable);
            return null;
        } catch (Exception ex) {
            log.error("Exception for form {} Autosave failed: {}",
                    LogSafe.sanitize(formClassName), LogSafe.exceptionTrace(ex)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute(SAVE_SUCCESS, Boolean.FALSE);
            return FAILURE_VIEW;
        }
    }

    @SuppressWarnings("rawtypes")
    private SaveOutcome saveSubmittedForm(HttpServletRequest request, HttpServletResponse response, String operation) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String formClassName = request.getParameter(FORM_CLASS_PARAMETER);
        FormLookup lookup = resolveFormRecord(formClassName, request, response);
        if (lookup.earlyOutcome() != null) {
            return lookup.earlyOutcome();
        }
        FrmRecord rec = lookup.record();

        PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                request.getParameter(PATIENT_PARAMETER), FORM_PRIVILEGE, SecurityInfoManager.WRITE);
        var coverageWarning = LabCoverage.warning(formClassName, request::getParameter);
        if (coverageWarning.isPresent()) {
            refuseAnswers(response, coverageWarning.get());
            return new Responded();
        }
        ParsedFormId parsedFormId = parseFormId(request, response);
        if (parsedFormId.rejected()) {
            return new Responded();
        }

        try {
            int demographicNo = Integer.parseInt(request.getParameter(PATIENT_PARAMETER).trim());
            Properties props = new Properties();
            log.info("SUBMIT {}", operation);

            boolean bMulPage = request.getParameter("c_lastVisited") != null;
            if (bMulPage && parsedFormId.value() == null) {
                LegacyFormRefusal.reject(request, response,
                        new IllegalArgumentException("Missing formId for multi-page form"));
                return new Responded();
            }
            String name;

            if (bMulPage) {
                String curPageNum = request.getParameter("c_lastVisited");
                String commonField = request.getParameter("commonField") != null
                        ? request.getParameter("commonField") : "&'";
                curPageNum = curPageNum.length() > 3 ? ("" + curPageNum.charAt(0)) : curPageNum;

                // Copy the previous record so answers from other pages are retained.
                props = rec.getFormRecord(loggedInInfo, demographicNo, parsedFormId.value());

                Properties currentParam = new Properties();
                for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                    name = (String) varEnum.nextElement();
                    currentParam.setProperty(name, "");
                }
                for (Enumeration varEnum = props.propertyNames(); varEnum.hasMoreElements(); ) {
                    name = (String) varEnum.nextElement();
                    // Clear elements from the current page and common fields re-submitted by this page.
                    if (name.startsWith(curPageNum + "_")
                            || (name.startsWith(commonField) && currentParam.containsKey(name))) {
                        props.remove(name);
                    }
                }
                // Many checkboxes omit a page prefix; clear absent boxes reported by the page.
                ShownTicks.clearAbsent(props, request);
            }

            for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                name = (String) varEnum.nextElement();
                props.setProperty(name, request.getParameter(name));
            }

            var mergedCoverageWarning = LabCoverage.warning(formClassName, props::getProperty);
            if (mergedCoverageWarning.isPresent()) {
                refuseAnswers(response, mergedCoverageWarning.get());
                return new Responded();
            }

            props.setProperty("provider_no", loggedInInfo.getLoggedInProviderNo());
            int newID = legacyFormRecordService.saveRecord(rec, loggedInInfo, props);
            log.info("{} new form ID {} successfully saved.",
                    LogSafe.sanitize(formClassName), LogSafe.sanitize(String.valueOf(newID))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute(SAVE_SUCCESS, Boolean.TRUE);

            LogAction.addLog(loggedInInfo.getLoggedInProviderNo(),
                    LogConst.ADD,
                    formClassName,
                    String.valueOf(newID),
                    request.getRemoteAddr(),
                    String.valueOf(demographicNo));
            return new Saved(rec, demographicNo, newID);
        } catch (StaleFormRevisionException stale) {
            if (!isExplained(request, response, formClassName)) {
                LegacyFormRefusal.reject(request, response, stale);
            }
            return new Responded();
        } catch (FormStorageUnavailableException unavailable) {
            LegacyFormRefusal.reject(request, response, unavailable);
            return new Responded();
        } catch (Exception ex) {
            log.error("Exception for form {} Save failed: {}",
                    LogSafe.sanitize(formClassName), LogSafe.exceptionTrace(ex)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute(SAVE_SUCCESS, Boolean.FALSE);
            return new Failure();
        }
    }

    private FormLookup resolveFormRecord(String formClassName, HttpServletRequest request,
                                         HttpServletResponse response) {
        FrmRecord rec;
        try {
            rec = new FrmRecordFactory().factory(formClassName);
        } catch (RuntimeException ex) {
            // factory() only absorbs reflective checked exceptions; constructor failures become failure view.
            log.error("Could not instantiate form {}: {}",
                    LogSafe.sanitize(formClassName), LogSafe.exceptionTrace(ex)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute(SAVE_SUCCESS, Boolean.FALSE);
            return new FormLookup(null, new Failure());
        }
        // factory() returns null for classes outside ALLOWED_FORM_CLASSES; return 400 before parsing IDs.
        if (rec == null) {
            log.warn("Unsupported form class {}", LogSafe.sanitize(formClassName)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "unsupported form");
            } catch (IOException e) {
                log.error("Could not send 400 for unsupported form class: {}", LogSafe.exceptionTrace(e));
            }
            return new FormLookup(null, new Responded());
        }
        return new FormLookup(rec, null);
    }

    private static ParsedFormId parseFormId(HttpServletRequest request, HttpServletResponse response) {
        String id = request.getParameter("formId");
        if (id == null || id.isEmpty()) {
            id = request.getParameter("ID");
        }
        if (id == null || id.isEmpty()) {
            return new ParsedFormId(null, false);
        }
        try {
            return new ParsedFormId(Integer.valueOf(id.trim()), false);
        } catch (NumberFormatException invalidId) {
            LegacyFormRefusal.reject(request, response, invalidId);
            return new ParsedFormId(null, true);
        }
    }

    private static boolean isManualRequest(HttpServletRequest request) {
        return MANUAL_HEADER_VALUE.equals(request.getHeader(MANUAL_HEADER));
    }

    static String formSavedRedirectUrl(String contextPath, String formLink, String actionForward) {
        if (actionForward == null || !actionForward.startsWith(SAVE_ACTION_PREFIX)) {
            throw new IllegalArgumentException("Form forward action must be a save action");
        }

        String redirectUrl = StringUtils.defaultString(contextPath)
                + FORM_SAVED_PATH + "?form_link="
                + URLEncoder.encode(StringUtils.defaultString(formLink), StandardCharsets.UTF_8)
                + "&" + actionForward.substring(SAVE_ACTION_PREFIX.length());
        if (!RedirectValidationUtils.isValidRelativeRedirect(redirectUrl)) {
            throw new IllegalArgumentException("Unsafe form forward redirect");
        }
        return redirectUrl;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is fixed to the same-origin /form/FormSaved action; form_link is URL-encoded, the remaining query comes from server-generated save action parameters, and the final URL is validated as a safe relative redirect.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is fixed to same-origin /form/FormSaved; form_link is URL-encoded, save action query is server-generated, and RedirectValidationUtils validates the final URL")
    private void sendFormSavedRedirect(HttpServletResponse response, String redirectUrl) throws IOException {
        response.sendRedirect(redirectUrl);
    }

    private void quickSaveForm(FrmRecord record, LoggedInInfo actor, HttpServletRequest request,
                               HttpServletResponse response, String formClassName,
                               int demographicNo) throws SQLException {
        Properties props = new Properties();
        for (Enumeration<String> varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
            String name = varEnum.nextElement();
            props.setProperty(name, request.getParameter(name));
        }
        props.setProperty("provider_no", actor.getLoggedInProviderNo());
        int newFormId = legacyFormRecordService.saveRecord(record, actor, props);
        LogAction.addLog(actor.getLoggedInProviderNo(),
                LogConst.ADD, formClassName, String.valueOf(newFormId),
                request.getRemoteAddr(), String.valueOf(demographicNo));

        String newUrl = "?formname=" + props.getProperty(FORM_CLASS_PARAMETER)
                + "&demographic_no=" + props.getProperty(PATIENT_PARAMETER)
                + (StringUtils.isNotEmpty(props.getProperty("appointmentNo"))
                        ? "&appointmentNo=" + props.getProperty("appointmentNo") : "")
                + "&formId=" + newFormId;

        ObjectNode jsonObject = OBJECT_MAPPER.createObjectNode();
        jsonObject.put("success", true);
        jsonObject.put("newFormId", newFormId);
        jsonObject.put("newNewUrl", newUrl);
        jsonObject.put("formAutosaveDate", new SimpleDateFormat("h:mm a").format(new Date()));
        JSONUtil.jsonResponse(response, jsonObject);
    }

    /** The form that took this page over was removed. What was typed is not saved, but still in the window. */
    private boolean isExplained(HttpServletRequest request, HttpServletResponse response, String formClassName) {
        try {
            return removedForms.explainUnsaved(request, response, formClassName);
        } catch (ServletException | IOException unsent) {
            log.error("Could not explain why a form was not saved: {}", LogSafe.exceptionTrace(unsent));
            return false;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private void refuseAnswers(HttpServletResponse response, String warning) {
        response.setStatus(422);
        try {
            response.sendError(422, warning);
        } catch (IOException e) {
            log.error("Could not send 422 for form answers that cannot be saved: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Whether {@code submit} is a legacy print or growth graph request that must never save a form.
     */
    private static boolean isReadOnlySubmit(String submit) {
        return "graph".equals(submit) || "printAll".equals(submit) || "printAllJasperReport".equals(submit);
    }
}
