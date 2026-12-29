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
 * Modifications by CARLOS Contributors, 2026.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


// form_class - a part of class name
// c_lastVisited, formId - if the form has multiple pages
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.*;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public final class FrmController extends PageSupport {
    private static final String SAVE_SUCCESS = "saveSuccess";
    private static final String FORM_CLASS_PARAMETER = "form_class";
    private static final String PATIENT_PARAMETER = "demographic_no";
    private static final String FORM_PRIVILEGE = "_form";

    private static final String SAVE_ACTION_PREFIX = "save?";
    private final ObjectMapper objectMapper = new ObjectMapper();
    Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final RemovedForms removedForms;

    public FrmController(SecurityInfoManager securityInfoManager, RemovedForms removedForms) {
        this.securityInfoManager = securityInfoManager;
        this.removedForms = removedForms;
    }

    @RequestMapping(path = "/form/formname", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "exit", view = "/WEB-INF/jsp/encounter/close.jsp")
    // Legacy print requests, including save-and-print, share the package-required refusal.
    @Outcome(name = "printAll", forward = "/form/createpdf")
    @Outcome(name = "printAllJasperReport", forward = "/form/createpdf")
    @Outcome(name = "printLabReq", forward = "/form/createpdf")
    @Outcome(name = "print", forward = "/form/createpdf")
    @Outcome(name = "graph", forward = "/form/createpdf")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/error/errorpage.jsp")
    @SuppressWarnings("rawtypes")
    public String execute(HttpServletRequest request, HttpServletResponse response) {

        String submitType = request.getParameter("submit");
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request),
                FORM_PRIVILEGE, isReadOnlySubmit(submitType) ? "r" : "w", null)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        // Every save comes as the form page's POST. Only the read-only graph and print-all views
        // open by GET. Refuse before the record class is constructed or any identifier is parsed.
        if (!"POST".equals(request.getMethod()) && !isReadOnlySubmit(submitType)) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                log.error("Could not send 405 for a form save sent without POST", e);
            }
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        int newID = -1;
        FrmRecord rec = null;

        /* submission of this form is a failure by default */
        String where = "failure";
        String actionForward = where;
        boolean saveSuccess = Boolean.FALSE;
        String formClassName = request.getParameter(FORM_CLASS_PARAMETER);
        try {
            rec = new FrmRecordFactory().factory(formClassName);
        } catch (RuntimeException ex) {
            // factory() only absorbs the reflective checked exceptions, so a record whose
            // constructor or static initializer throws (e.g. a missing Spring bean) escapes it.
            // That used to be caught by the method-level catch and forwarded to "failure";
            // keep that outcome now that the lookup runs ahead of the try block.
            log.error("Could not instantiate form {}", LogSafe.sanitize(formClassName), ex); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            request.setAttribute(SAVE_SUCCESS, saveSuccess);
            return actionForward;
        }

        // factory() returns null by design: it is the guard on reflective instantiation and
        // refuses any class not on ALLOWED_FORM_CLASSES, as well as one that fails to
        // instantiate. Every use of rec below dereferences it, so a refused class raised a
        // NullPointerException that the catch at the end of this method downgraded to the
        // "failure" forward — surfacing to the clinician as "CARLOS Error: 500" for what is
        // really a request naming a form this build cannot service (ALPHA reached this until
        // FrmAlphaRecord was added, #4590; a registration left behind by a removed form still
        // can). Answer it as a client error and stop, rather than resolving a named result
        // after the response is written (see the direct-response contract in CLAUDE.md).
        // Issue #3735. This runs before formId / demographic_no are parsed so a malformed
        // request naming an unsupported class is still refused with 400 rather than a 500.
        if (rec == null) {
            log.warn("Unsupported form class {}", LogSafe.sanitize(formClassName)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            // The rejected class name is logged, not echoed: it is attacker-controllable
            // request input and the container renders this message into an error page.
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "unsupported form");
            } catch (IOException e) {
                log.error("Could not send 400 for unsupported form class", e);
            }
            return NONE;
        }

        PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                request.getParameter(PATIENT_PARAMETER), FORM_PRIVILEGE, isReadOnlySubmit(submitType) ? "r" : "w");
        // The retired letter command has no writer. Never claim an update or consume an editor.
        if ("saveFormLetter".equals(submitType)) {
            request.setAttribute(SAVE_SUCCESS, false);
            return "failure";
        }
        var coverageWarning = LabCoverage.warning(formClassName, request::getParameter);
        if (coverageWarning.isPresent()) {
            return refuseAnswers(response, coverageWarning.get());
        }
        // Old read-only print and graph requests only need the refusal. Do not copy any
        // saved answers into the request or let a print-only POST fall through to a save.
        if (isReadOnlySubmit(submitType)) {
            return submitType;
        }
        String id = request.getParameter("formId");
        Integer formId = null;

        if (id == null || id.isEmpty()) {
            id = request.getParameter("ID");
        }

        if (id != null && !id.isEmpty()) {
            try {
                formId = Integer.valueOf(id.trim());
            } catch (NumberFormatException invalidId) {
                LegacyFormRefusal.reject(request, response, invalidId);
                return NONE;
            }
        }

        try {

            Integer demographicNo = Integer.parseInt(request.getParameter(PATIENT_PARAMETER).trim());

            Properties props = new Properties();

            log.info("SUBMIT {}", LogSafe.sanitize(submitType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

            if ("true".equals(request.getParameter("update"))) {
                boolean bMulPage = request.getParameter("c_lastVisited") != null;
                String name;

                if (bMulPage) {
                    String curPageNum = request.getParameter("c_lastVisited");
                    String commonField = request.getParameter("commonField") != null ? request
                            .getParameter("commonField") : "&'";
                    curPageNum = curPageNum.length() > 3 ? ("" + curPageNum.charAt(0)) : curPageNum;
                    Properties currentParam = new Properties();
                    for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                        name = (String) varEnum.nextElement();
                        currentParam.setProperty(name, "");
                    }
                    for (Enumeration varEnum = props.propertyNames(); varEnum.hasMoreElements(); ) {
                        name = (String) varEnum.nextElement();
                        // kick off the current page elements, commonField on the current page
                        if (name.startsWith(curPageNum + "_") || (name.startsWith(commonField) && currentParam.containsKey(name))) {
                            props.remove(name);
                        }
                    }
                    props = currentParam;

                }
                //update the current record
                for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                    name = (String) varEnum.nextElement();
                    props.setProperty(name, request.getParameter(name));
                }

                props.setProperty("provider_no", loggedInInfo.getLoggedInProviderNo());
                newID = saveRecord(rec, loggedInInfo, props);
                LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.UPDATE, request
                        .getParameter(FORM_CLASS_PARAMETER), "" + newID, request.getRemoteAddr(), request.getParameter(PATIENT_PARAMETER));
            } else if ("autosaveAjax".equals(request.getParameter("submit"))) {
                quickSaveForm(rec, loggedInInfo, request, response);
                return null;
            } else {
                boolean bMulPage = request.getParameter("c_lastVisited") != null;
                String name;

                if (bMulPage) {
                    String curPageNum = request.getParameter("c_lastVisited");
                    String commonField = request.getParameter("commonField") != null ? request.getParameter("commonField") : "&'";
                    curPageNum = curPageNum.length() > 3 ? ("" + curPageNum.charAt(0)) : curPageNum;

                    //copy an old record
                    props = rec.getFormRecord(loggedInInfo, demographicNo, formId);

                    //empty the current page
                    Properties currentParam = new Properties();
                    for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                        name = (String) varEnum.nextElement();
                        currentParam.setProperty(name, "");
                    }
                    for (Enumeration varEnum = props.propertyNames(); varEnum.hasMoreElements(); ) {
                        name = (String) varEnum.nextElement();
                        // kick off the current page elements, commonField on the current page
                        if (name.startsWith(curPageNum + "_")
                                || (name.startsWith(commonField) && currentParam.containsKey(name))) {
                            props.remove(name);
                        }
                    }
                    // The loop above finds the answers of a page by its name in theirs. Many ticks have no page in their name.
                    ShownTicks.clearAbsent(props, request);
                }

                //update the current record
                for (Enumeration varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
                    name = (String) varEnum.nextElement();
                    props.setProperty(name, request.getParameter(name));
                }

                var mergedCoverageWarning = LabCoverage.warning(formClassName, props::getProperty);
                if (mergedCoverageWarning.isPresent()) {
                    return refuseAnswers(response, mergedCoverageWarning.get());
                }

                props.setProperty("provider_no", loggedInInfo.getLoggedInProviderNo());
                newID = saveRecord(rec, loggedInInfo, props);
                log.info("{} new form ID {} successfully saved.", LogSafe.sanitize(formClassName), LogSafe.sanitize(String.valueOf(newID))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                saveSuccess = Boolean.TRUE;

                String ip = request.getRemoteAddr();
                LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(),
                        LogConst.ADD,
                        formClassName,
                        "" + newID,
                        ip,
                        demographicNo + "");

            }

            /*
             * Forward to the proper link based on the submitType if this form validates
             * and is successfully saved.
             */
            if (newID > -1) {
                String strAction = rec.findActionValue(submitType);
                String actionUrl = rec.createActionURL(strAction, strAction, demographicNo + "", "" + newID);
                if (actionUrl.startsWith(SAVE_ACTION_PREFIX)) {
                    sendForwardNameRedirect(response, legacySaveUrl(request, actionUrl));
                    return null;
                }
                // An outcome is a name. Only the save redirect needs the URL above.
                actionForward = strAction;
            }

        } catch (StaleFormRevisionException stale) {
            if (!isExplained(request, response, formClassName)) LegacyFormRefusal.reject(request, response, stale);
            return NONE;
        } catch (FormStorageUnavailableException unavailable) {
            LegacyFormRefusal.reject(request, response, unavailable);
            return NONE;
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Exception for form {} Save failed.", LogSafe.sanitize(formClassName), ex); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        }

        log.info("Forwarding form {} to {}", LogSafe.sanitize(formClassName), LogSafe.sanitize(actionForward)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

        request.setAttribute(SAVE_SUCCESS, saveSuccess);

        return actionForward;
    }

    private static int saveRecord(FrmRecord record, LoggedInInfo actor, Properties properties) throws SQLException {
        int saved = record.saveFormRecord(actor, properties);
        if (saved <= 0) throw new SQLException("Form writer returned no saved record ID");
        return saved;
    }

    private String legacySaveUrl(HttpServletRequest request, String actionUrl) {
        return forwardNameRedirectUrl(request.getContextPath(), request.getParameter("form_link"), actionUrl);
    }

    static String forwardNameRedirectUrl(String contextPath, String formLink, String actionForward) {
        if (actionForward == null || !actionForward.startsWith(SAVE_ACTION_PREFIX)) {
            throw new IllegalArgumentException("Form forward action must be a save action");
        }

        String redirectUrl = StringUtils.defaultString(contextPath)
                + "/form/forwardname?form_link="
                + URLEncoder.encode(StringUtils.defaultString(formLink), StandardCharsets.UTF_8)
                + "&" + actionForward.substring(SAVE_ACTION_PREFIX.length()) + "&saved=true";
        if (!RedirectValidationUtils.isValidRelativeRedirect(redirectUrl)) {
            throw new IllegalArgumentException("Unsafe form forward redirect");
        }
        return redirectUrl;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is fixed to the same-origin /form/forwardname action; form_link is URL-encoded, the remaining query comes from server-generated save action parameters, and the final URL is validated as a safe relative redirect.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is fixed to same-origin /form/forwardname; form_link is URL-encoded, save action query is server-generated, and RedirectValidationUtils validates the final URL")
    private void sendForwardNameRedirect(HttpServletResponse response, String redirectUrl) throws IOException {
        response.sendRedirect(redirectUrl);
    }

    private void quickSaveForm(FrmRecord record, LoggedInInfo actor, HttpServletRequest request,
                               HttpServletResponse response) throws SQLException {
        Properties props = new Properties();
        for (Enumeration<String> varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
            String name = varEnum.nextElement();
            props.setProperty(name, request.getParameter(name));
        }
        props.setProperty("provider_no", actor.getLoggedInProviderNo());
        int newFormId = saveRecord(record, actor, props);
        LogAction.addLog(actor.getLoggedInProviderNo(),
                LogConst.ADD, request.getParameter(FORM_CLASS_PARAMETER), String.valueOf(newFormId),
                request.getRemoteAddr(), request.getParameter(PATIENT_PARAMETER));


        String newUrl = "?formname=" + props.getProperty(FORM_CLASS_PARAMETER) +
                "&demographic_no=" + props.getProperty(PATIENT_PARAMETER) +
                (StringUtils.isNotEmpty(props.getProperty("appointmentNo")) ? "&appointmentNo=" + props.getProperty("appointmentNo") : "") +
                "&formId=" + newFormId;

        ObjectNode jsonObject = objectMapper.createObjectNode();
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
            log.error("Could not explain why a form was not saved", unsent);
            return false;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private String refuseAnswers(HttpServletResponse response, String warning) {
        response.setStatus(422);
        try {
            response.sendError(422, warning);
        } catch (IOException e) {
            log.error("Could not send 422 for form answers that cannot be saved", e);
        }
        return NONE;
    }

    /**
     * Whether {@code submit} is a legacy print or growth graph request that must never save a form.
     * Every other submission saves.
     */
    private static boolean isReadOnlySubmit(String submit) {
        return "graph".equals(submit) || "printAll".equals(submit) || "printAllJasperReport".equals(submit);
    }
}
