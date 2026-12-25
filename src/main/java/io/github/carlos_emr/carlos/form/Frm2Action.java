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

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import org.apache.struts2.ActionSupport;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.rourke.LegacyRourkeRevision;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport.RenderingException;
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

public final class Frm2Action extends ActionSupport {
    private static final String SAVE_SUCCESS = "saveSuccess";
    private static final String FORM_CLASS_PARAMETER = "form_class";
    private static final String PATIENT_PARAMETER = "demographic_no";
    private static final String FORM_PRIVILEGE = "_form";

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();
    private static final String SAVE_ACTION_PREFIX = "save?";
    private final ObjectMapper objectMapper = new ObjectMapper();
    Logger log = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @SuppressWarnings("rawtypes")
    public String execute() {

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
        if (request.getParameter("structuredEditor") != null || request.getParameter("nativePatch") != null) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, request.getParameter(PATIENT_PARAMETER),
                    FORM_PRIVILEGE, "w");
            try {
                var saved = NativeFormController.submit(request, response, loggedInInfo);
                if (saved.appended()) {
                    LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD,
                            request.getParameter(FORM_CLASS_PARAMETER), Integer.toString(saved.id()),
                            request.getRemoteAddr(), Integer.toString(saved.patient()));
                }
                if (saved.responseWritten()) return NONE;
                return completeStructuredSave(saved);
            } catch (SecurityException denied) {
                throw denied;
            } catch (IOException | RuntimeException failure) {
                NativeFormController.reject(request, response, failure);
            }
            return NONE;
        }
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
            return sendLabCoverageConflict(coverageWarning.get());
        }
        NativeFormController.LegacyWriter writer;
        try {
            if (rec instanceof FrmRourke2017Record) {
                LegacyRourkeRevision.check2017Parameters(request::getParameterValues);
            }
            writer = NativeFormController.checkLegacy(request, loggedInInfo, rec);
        } catch (SecurityException denied) {
            throw denied;
        } catch (IOException | RuntimeException failure) {
            if (!isExplained(failure, formClassName)) NativeFormController.reject(request, response, failure);
            return NONE;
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
                NativeFormController.reject(request, response, invalidId);
                return NONE;
            }
        }

        try {

            Integer demographicNo = Integer.parseInt(request.getParameter(PATIENT_PARAMETER).trim());

            Properties props = new Properties();

            log.info("SUBMIT {}", LogSafe.sanitize(submitType)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

            //if we are graphing, we need to grab info from db and add it to request object
            if ("graph".equals(submitType)) {
                //Rourke needs to know what type of graph is being plotted
                String graphType = request.getParameter("__graphType");
                if (graphType != null) {
                    rec.setGraphType(graphType);
                }

                props = rec.getGraph(loggedInInfo, demographicNo, formId);

                for (Enumeration e = props.propertyNames(); e.hasMoreElements(); ) {
                    String name = (String) e.nextElement();
                    request.setAttribute(name, props.getProperty(name));
                }
                newID = formId;
            }
            //if we are printing all pages of form, grab info from db and merge with current page info
            else if ("printAll".equals(request.getParameter("submit")) || "printAllJasperReport".equals(request.getParameter("submit"))) {

                if (rec instanceof JasperReportPdfPrint report) {
                    if (formId == null) {
                        NativeFormController.reject(request, response, new IllegalArgumentException("Missing report ID"));
                        return NONE;
                    }
                    List<Integer> pagesToPrint = jasperPages(formClassName, request.getParameterValues("__cfgfile"));
                    if (pagesToPrint.isEmpty()) {
                        rejectReportPage();
                        return NONE;
                    }
                    response.setContentType("application/pdf");
                    if ("Rourke2020".equals(formClassName)) {
                        // Replace the print-progress popup with the PDF viewer.
                        response.setHeader("Content-Disposition", "inline; filename=\"Rourke2020_" + formId + ".pdf\"");
                    } else {
                        response.setHeader("Content-Disposition", "attachment; filename=\"Rourke2017_" + formId + ".pdf\"");
                    }
                    writeJasperPdf(report, loggedInInfo, demographicNo, formId, pagesToPrint);
                    return NONE;
                } else {
                    props = rec.getFormRecord(loggedInInfo, Integer.parseInt(request.getParameter(PATIENT_PARAMETER)), formId);
                    ShownTicks.clearAbsent(props, request);

                    String name;
                    for (Enumeration e = props.propertyNames(); e.hasMoreElements(); ) {
                        name = (String) e.nextElement();
                        if (request.getParameter(name) == null) {
                            request.setAttribute(name, props.getProperty(name));
                        }
                    }
                    newID = formId;
                }
            } else if ("true".equals(request.getParameter("update"))) {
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
                newID = writer.save(props);
                LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.UPDATE, request
                        .getParameter(FORM_CLASS_PARAMETER), "" + newID, request.getRemoteAddr(), request.getParameter(PATIENT_PARAMETER));
            } else if ("autosaveAjax".equals(request.getParameter("submit"))) {
                quickSaveForm(writer, request, response);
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
                    return sendLabCoverageConflict(mergedCoverageWarning.get());
                }

                props.setProperty("provider_no", loggedInInfo.getLoggedInProviderNo());
                newID = writer.save(props);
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
                if (wantsLegacyReceipt(formClassName, submitType)) {
                    return writeManualReceipt(newID, demographicNo, "exit".equals(strAction) ? null : legacySaveUrl(actionUrl));
                }
                if (actionUrl.startsWith(SAVE_ACTION_PREFIX)) {
                    sendForwardNameRedirect(legacySaveUrl(actionUrl));
                    return null;
                }
                // A STRUTS 2 RESULT IS A NAME, NOT A PATH. createActionURL() builds a Struts 1
                // style forward -- "printAll?demographic_no=1&formId=6" -- which was returned
                // verbatim as the result name. No <result> is called that, so every print ended
                // as "No result defined for action ... and result printAll?demographic_no=..."
                // and the clinician got the error page instead of the PDF (issue #3735). The
                // save branch above is the one case that still needs the built URL, because it
                // redirects through /form/forwardname; every other action forwards internally,
                // and the forward carries this request's own parameters -- demographic_no,
                // formId, form_class, __title, __template and __cfgfile are all in the POST that
                // FrmPDFServlet reads -- so the identifiers in the discarded query string were
                // never what carried them.
                actionForward = strAction;
                // THE FORWARD CARRIES THE POST'S OWN formId, AND ON A FIRST SAVE THAT IS STILL 0.
                // FrmPDFServlet reads the record by req.getParameter("formId") and only then
                // overlays the posted fields, so printing a brand-new form loaded the blank
                // defaults: anything the JSP does not post -- an unchecked box, and
                // FrmLabReq07Record's clientRefNo, which it generates only for a positive id --
                // came out of the printer wrong. The result locations append ${savedFormId}, and a
                // forward's own query string takes precedence over the request's parameters of the
                // same name, so the servlet sees the row that was just written.
                savedFormId = newID;
            }

        } catch (RehabSubmission.Stale | StorageUnavailable failure) {
            NativeFormController.reject(request, response, failure);
            return NONE;
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Exception for form {} Save failed.", LogSafe.sanitize(formClassName), ex); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        }

        log.info("Forwarding form {} to {}", LogSafe.sanitize(formClassName), LogSafe.sanitize(actionForward)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

        request.setAttribute(SAVE_SUCCESS, saveSuccess);

        return actionForward;
    }

    /**
     * Both native print-all links send four repeated configuration parameters. A subset must
     * never print unrequested pages. Preserve document order and collapse repeated selections.
     * The 2017 link uses a lower-case initial and the 2020 link uses an upper-case initial.
     * An empty result rejects missing, unknown or mixed-edition selections before rendering.
     */
    private static List<Integer> jasperPages(String formClass, String[] configurations) {
        if (configurations == null || !isRourkeGuide(formClass)) {
            return List.of();
        }
        var remaining = new HashSet<>(Arrays.asList(configurations));
        var pages = new ArrayList<Integer>(4);
        String legacyPrefix = formClass.toLowerCase(Locale.ROOT) + "printCfgPg";
        for (int page = 1; page <= 4; page++) {
            boolean current = remaining.remove(formClass + "printCfgPg" + page);
            boolean legacy = remaining.remove(legacyPrefix + page);
            if (current || legacy) pages.add(page);
        }
        return remaining.isEmpty() ? List.copyOf(pages) : List.of();
    }

    private void writeJasperPdf(JasperReportPdfPrint report, LoggedInInfo loggedInInfo,
                               Integer demographicNo, Integer formId, List<Integer> pagesToPrint) {
        try {
            report.PrintJasperPdf(response.getOutputStream(), loggedInInfo, demographicNo, formId, pagesToPrint);
        } catch (RuntimeException | IOException ex) {
            sendPdfError(ex);
        }
    }

    private void sendPdfError(Exception failure) {
        log.error("Could not generate form PDF", failure);
        // Never forward an HTML result over a configured or partial PDF response.
        if (response.isCommitted()) return;
        response.reset();
        try {
            if (failure instanceof RenderingException) {
                // The generic error JSP hides sendError messages in production. These
                // enum-backed messages contain no record data and must remain actionable.
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.setContentType("text/plain;charset=UTF-8");
                response.getOutputStream().write(failure.getMessage().getBytes(StandardCharsets.UTF_8));
            } else {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Could not generate form PDF");
            }
        } catch (IOException sendError) {
            log.error("Could not send PDF generation error response", sendError);
        }
    }

    /**
     * The id of the record this request wrote, for the result locations to forward with.
     *
     * <p>Zero until a save happens, which is the same value the request already carries, so a path
     * that saves nothing forwards unchanged.</p>
     */
    private int savedFormId;

    /** Read by the {@code ${savedFormId}} in struts-form.xml's print and graph result locations. */
    public int getSavedFormId() {
        return savedFormId;
    }

    private String legacySaveUrl(String actionUrl) {
        return forwardNameRedirectUrl(request.getContextPath(), request.getParameter("form_link"), actionUrl);
    }

    private static boolean isRourkeGuide(String formClassName) {
        return "Rourke2017".equals(formClassName) || "Rourke2020".equals(formClassName);
    }

    /** Only these two legacy editors support a refusal without replacing the clinician's unsaved document. */
    private boolean wantsLegacyReceipt(String formClassName, String operation) {
        return ("save".equals(operation) || "exit".equals(operation))
                && isRourkeGuide(formClassName)
                && wantsManualReceipt();
    }

    private boolean wantsManualReceipt() {
        return "1".equals(request.getHeader("X-Native-Manual"));
    }

    /** Both editors use the same post-commit receipt. A null redirect is the exit command. */
    private String writeManualReceipt(int formId, int patient, String redirect) throws IOException {
        if (formId <= 0 || patient <= 0) throw new IllegalStateException("Incomplete manual save receipt");
        var receipt = objectMapper.createObjectNode()
                .put("formId", formId)
                .put("patient", patient)
                .put("action", redirect == null ? "exit" : "save");
        if (redirect != null) receipt.put("redirect", redirect);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(), receipt);
        return NONE;
    }

    /** Acknowledge only a committed manual save or its exact replay. Other clients keep the document response. */
    private String completeStructuredSave(NativeFormController.Saved saved) throws IOException {
        if (wantsManualReceipt()) {
            return writeManualReceipt(saved.id(), saved.patient(), saved.exit() ? null : structuredSaveUrl(saved));
        }
        if (saved.exit()) {
            request.setAttribute(SAVE_SUCCESS, true);
            return "exit";
        }
        sendForwardNameRedirect(structuredSaveUrl(saved));
        return NONE;
    }

    private String structuredSaveUrl(NativeFormController.Saved saved) {
        return forwardNameRedirectUrl(request.getContextPath(), saved.link(),
                "save?demographic_no=" + saved.patient() + "&formId=" + saved.id() + saved.appointmentQuery());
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
    private void sendForwardNameRedirect(String redirectUrl) throws IOException {
        response.sendRedirect(redirectUrl);
    }

    private void quickSaveForm(NativeFormController.LegacyWriter writer, HttpServletRequest request,
                               HttpServletResponse response) throws SQLException {
        Properties props = new Properties();
        for (Enumeration<String> varEnum = request.getParameterNames(); varEnum.hasMoreElements(); ) {
            String name = varEnum.nextElement();
            props.setProperty(name, request.getParameter(name));
        }
        props.setProperty("provider_no", LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        int newFormId = writer.save(props);
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(),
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
    private boolean isExplained(Exception failure, String formClassName) {
        if (!(failure instanceof IOException)) return false;
        try {
            return SpringUtils.getBean(RemovedForms.class).explainUnsaved(request, response, formClassName);
        } catch (ServletException | IOException unsent) {
            log.error("Could not explain why a form was not saved", unsent);
            return false;
        }
    }

    private String sendLabCoverageConflict(String warning) {
        response.setStatus(422);
        try {
            response.sendError(422, warning);
        } catch (IOException e) {
            log.error("Could not send 422 for conflicting lab coverage", e);
        }
        return NONE;
    }

    /**
     * Whether {@code submit} names a view that only reads the form record: the growth graph and the print-all views.
     * Every other submission saves.
     */
    private static boolean isReadOnlySubmit(String submit) {
        return "graph".equals(submit) || "printAll".equals(submit) || "printAllJasperReport".equals(submit);
    }

    private void rejectReportPage() {
        try {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report page selection");
        } catch (IOException sendError) {
            log.error("Could not send invalid report selection response", sendError);
        }
    }
}
