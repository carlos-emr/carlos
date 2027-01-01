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
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.util.Hashtable;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.google.common.base.Ascii;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.DocumentReviewService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ScheduleNav;

/**
 * Spring MVC controller for creating web links and creating or updating HTML documents.
 *
 * <p>Exposes three explicit POST endpoints without mode multiplexing:
 * <ul>
 *   <li>{@code /documentManager/addLink} — creates an external link document</li>
 *   <li>{@code /documentManager/addHtmlDocument} — creates a new HTML document</li>
 *   <li>{@code /documentManager/updateHtmlDocument} — updates an existing HTML document by {@code documentNo}</li>
 * </ul>
 *
 * @since 2006-07-27
 */
@Controller
@RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
public class AddEditHtmlController {
    private static final List<String> ALLOWED_MODULES = List.of("demographic", "provider", "providers");
    private static final String VIEW_DOCUMENT_REPORT = "documentManager/documentReport";
    private static final String VIEW_HTML_EDITOR = "documentManager/addedithtmldocument";
    private static final String ATTR_ERRORS = "linkhtmlerrors";
    private static final String ATTR_COMPLETED_FORM = "completedForm";
    private static final String ATTR_EDIT_DOCUMENT_NO = "editDocumentNo";
    private static final String ATTR_FUNCTION = "function";
    private static final String ATTR_FUNCTION_ID = "functionid";

    private final SecurityInfoManager securityInfoManager;
    private final ProgramManager2 programManager2;
    private final DocumentReviewService documentReviewService;
    private final OscarAppointmentDao oscarAppointmentDao;
    private final AddEditHtmlViewModelAssembler addEditHtmlAssembler;
    private final DocumentReportViewModelAssembler documentReportAssembler;

    /**
     * Constructs the controller with its required collaborators.
     *
     * @param securityInfoManager SecurityInfoManager role and patient access enforcement
     * @param programManager2 ProgramManager2 active program lookup for new documents
     * @param documentReviewService DocumentReviewService transactional HTML/link persistence
     * @param oscarAppointmentDao OscarAppointmentDao appointment ownership lookup
     * @param addEditHtmlAssembler AddEditHtmlViewModelAssembler building {@code addedithtmldocument.jsp} on refusal
     * @param documentReportAssembler DocumentReportViewModelAssembler building {@code documentReport.jsp} on refusal
     */
    public AddEditHtmlController(SecurityInfoManager securityInfoManager,
            ProgramManager2 programManager2,
            DocumentReviewService documentReviewService,
            OscarAppointmentDao oscarAppointmentDao,
            AddEditHtmlViewModelAssembler addEditHtmlAssembler,
            DocumentReportViewModelAssembler documentReportAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.programManager2 = programManager2;
        this.documentReviewService = documentReviewService;
        this.oscarAppointmentDao = oscarAppointmentDao;
        this.addEditHtmlAssembler = addEditHtmlAssembler;
        this.documentReportAssembler = documentReportAssembler;
    }

    /**
     * Creates a link document under a patient or provider module.
     *
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response for post-save redirect
     * @param form AddEditHtmlForm bound request fields
     * @return String {@code documentManager/documentReport} on refusal, or {@code null} after redirect
     * @throws IOException if sending the redirect fails
     */
    @PostMapping("/documentManager/addLink")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String addLink(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute AddEditHtmlForm form) throws IOException {
        return save(request, response, form, true, true, VIEW_DOCUMENT_REPORT);
    }

    /**
     * Creates a new HTML document under a patient or provider module.
     *
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response for post-save redirect
     * @param form AddEditHtmlForm bound request fields
     * @return String {@code documentManager/addedithtmldocument} on refusal, or {@code null} after redirect
     * @throws IOException if sending the redirect fails
     */
    @PostMapping("/documentManager/addHtmlDocument")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String addHtmlDocument(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute AddEditHtmlForm form) throws IOException {
        return save(request, response, form, true, false, VIEW_HTML_EDITOR);
    }

    /**
     * Updates an existing HTML document identified by {@code form.getDocumentNo()}.
     *
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response for 400 error or post-save redirect
     * @param form AddEditHtmlForm bound request fields including {@code documentNo}
     * @return String {@code documentManager/addedithtmldocument} on refusal, or {@code null} after redirect or 400
     * @throws IOException if sending the error or redirect fails
     */
    @PostMapping("/documentManager/updateHtmlDocument")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String updateHtmlDocument(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute AddEditHtmlForm form) throws IOException {
        return save(request, response, form, false, false, VIEW_HTML_EDITOR);
    }

    private String save(HttpServletRequest request, HttpServletResponse response,
            AddEditHtmlForm form, boolean creating, boolean addLink, String failureView) throws IOException {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        String module = nullToEmpty(form.getFunction()).trim();
        module = Ascii.toLowerCase(module);
        if (!ALLOWED_MODULES.contains(module)) {
            throw new SecurityException("Invalid document target module");
        }
        form.setFunction(module);
        form.setFunctionId(nullToEmpty(form.getFunctionId()).trim());

        String documentNo = nullToEmpty(form.getDocumentNo()).trim();
        if (creating) {
            if ("demographic".equals(module)) {
                IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(
                        securityInfoManager, actor, form.getFunctionId());
            }
        } else {
            if (!IncomingDocumentCapacityResponse.positiveId(documentNo)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid documentNo");
                return null;
            }
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, actor, documentNo);
        }

        // Posted attestation fields are neither stored nor echoed as a successful review.
        form.setReviewerId("");
        form.setReviewDateTime("");

        Hashtable<String, String> errors = new Hashtable<>();
        String docDesc = nullToEmpty(form.getDocDesc());
        String docType = nullToEmpty(form.getDocType());
        String html = nullToEmpty(form.getHtml());

        if (docDesc.isEmpty() || "Enter Title".equals(docDesc)) {
            errors.put("descmissing", "dms.error.descriptionInvalid");
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }
        if (!Document.descriptionFits(storedDescription(docDesc, addLink))) {
            errors.put("desctoolong", addLink ? "dms.error.linkDescriptionTooLong" : "dms.error.descriptionTooLong");
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }
        if (docType.isEmpty()) {
            errors.put("typemissing", "dms.error.typeMissing");
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }
        if (html.isEmpty()) {
            errors.put("urlmissing", "dms.error.htmlMissing");
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }

        Integer parsedAppointment = validatedAppointmentNo(form, creating, module);
        if (parsedAppointment == null) {
            errors.put("appointmentinvalid", "dms.addDocument.errorInvalidEntry");
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }

        // Keep transformed link values in local variables so a save failure echoes the user's original input.
        String storedDesc = docDesc;
        String storedHtml = html;
        String fileName = "";
        if (addLink) {
            Optional<String> url = DocumentLink.normalizeUrl(html);
            if (url.isEmpty()) {
                errors.put("urlinvalid", "dms.error.urlInvalid");
                return failure(request, form, errors, module, "", failureView);
            }
            storedDesc = docDesc + DocumentLink.DESCRIPTION_SUFFIX;
            storedHtml = DocumentLink.toRedirectHtml(url.get());
            fileName = DocumentLink.FILE_NAME;
        } else if (creating) {
            fileName = "html";
        }

        try {
            if (creating) {
                EDoc currentDoc = new EDoc(storedDesc, docType, fileName, storedHtml,
                        nullToEmpty(form.getDocCreator()), nullToEmpty(form.getResponsibleId()),
                        nullToEmpty(form.getSource()), 'H', nullToEmpty(form.getObservationDate()),
                        "", "", module, nullToEmpty(form.getFunctionId()));
                currentDoc.setContentType("text/html");
                currentDoc.setDocPublic(nullToEmpty(form.getDocPublic()));
                currentDoc.setDocClass(nullToEmpty(form.getDocClass()));
                currentDoc.setDocSubClass(nullToEmpty(form.getDocSubClass()));
                currentDoc.setSourceFacility(nullToEmpty(form.getSourceFacility()));

                ProgramProvider pp = programManager2.getCurrentProgramInDomain(actor, actor.getLoggedInProviderNo());
                if (pp != null && pp.getProgramId() != null) {
                    currentDoc.setProgramId(pp.getProgramId().intValue());
                }
                currentDoc.setAppointmentNo(parsedAppointment);
                documentReviewService.create(actor, currentDoc, form.getReviewDoc());
            } else {
                EDoc currentDoc = new EDoc(storedDesc, docType, "", storedHtml,
                        nullToEmpty(form.getDocCreator()), nullToEmpty(form.getResponsibleId()),
                        nullToEmpty(form.getSource()), 'H', nullToEmpty(form.getObservationDate()),
                        "", "", module, nullToEmpty(form.getFunctionId()));
                currentDoc.setDocId(documentNo);
                currentDoc.setContentType("text/html");
                currentDoc.setDocPublic(nullToEmpty(form.getDocPublic()));
                currentDoc.setDocClass(nullToEmpty(form.getDocClass()));
                currentDoc.setDocSubClass(nullToEmpty(form.getDocSubClass()));
                currentDoc.setSourceFacility(nullToEmpty(form.getSourceFacility()));
                documentReviewService.edit(
                        actor, currentDoc, form.getReviewDoc(), false, true,
                        request.getParameter("contentRevision"), request.getParameter("metadataRevision"));
            }
        } catch (DocumentReviewService.SaveFailure failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException denied) {
                throw denied;
            }
            String key = cause instanceof DocumentReviewService.MissingDocument
                    ? "dms.error.documentMissing"
                    : cause instanceof DocumentReviewService.Conflict
                            ? "dms.error.documentChanged"
                            : failure.rollbackConfirmed() ? "dms.error.saveFailed" : "dms.error.saveUnconfirmed";
            errors.put("savefailure", key);
            return failure(request, form, errors, module, creating ? "" : documentNo, failureView);
        }

        String redirect = request.getContextPath() + LocalAddress.of("/documentManager/ViewDocumentReport")
                .with("function", module)
                .with("functionid", nullToEmpty(form.getFunctionId()));
        response.sendRedirect(ScheduleNav.append(redirect, request));
        return null;
    }

    private String failure(HttpServletRequest request, AddEditHtmlForm form, Hashtable<String, String> errors,
            String module, String editDocumentNo, String failureView) {
        AddEditDocument2Form retry = submittedForm(form);
        request.setAttribute(ATTR_ERRORS, errors);
        request.setAttribute(ATTR_COMPLETED_FORM, retry);
        request.setAttribute(ATTR_FUNCTION, module);
        request.setAttribute(ATTR_FUNCTION_ID, nullToEmpty(form.getFunctionId()));
        request.setAttribute(ATTR_EDIT_DOCUMENT_NO, editDocumentNo);
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (VIEW_DOCUMENT_REPORT.equals(failureView)) {
            DocumentReportViewModelAssembler.Criteria criteria = new DocumentReportViewModelAssembler.Criteria(
                    request.getContextPath(),
                    module,
                    nullToEmpty(form.getFunctionId()),
                    request.getParameter("view"),
                    request.getParameter("viewstatus"),
                    nullToEmpty(form.getAppointmentNo()),
                    request.getParameter("mode"),
                    request.getParameter("defaultDocType"),
                    request.getParameter("parentAjaxId"),
                    request.getParameter("updateParent"),
                    ScheduleNav.isActive(request),
                    retry,
                    null,
                    errors);
            request.setAttribute("page", documentReportAssembler.assemble(
                    actor, LocaleUtils.resolveBundleLocale(request), criteria));
        } else {
            request.setAttribute("page", addEditHtmlAssembler.assemble(
                    actor,
                    editDocumentNo,
                    module,
                    nullToEmpty(form.getFunctionId()),
                    retry,
                    null,
                    errors,
                    request.getParameter("contentRevision"),
                    request.getParameter("metadataRevision")));
        }
        return failureView;
    }

    /** The description as {@link EDoc} will store it: trimmed, and for Add Link with its suffix. */
    private static String storedDescription(String typed, boolean addLink) {
        return (addLink ? typed + DocumentLink.DESCRIPTION_SUFFIX : typed).trim();
    }

    /** A new document can reference only an existing appointment for its patient; zero means no appointment. */
    private Integer validatedAppointmentNo(AddEditHtmlForm form, boolean creating, String module) {
        if (!creating || !filled(form.getAppointmentNo())) {
            return 0;
        }
        try {
            if (!form.getAppointmentNo().matches("[0-9]+")) {
                return null;
            }
            int number = Integer.parseInt(form.getAppointmentNo());
            if (number > 0) {
                if (!"demographic".equals(module)) {
                    return null;
                }
                int patientNo = Integer.parseInt(nullToEmpty(form.getFunctionId()));
                Appointment appointment = oscarAppointmentDao.find(number);
                if (patientNo <= 0 || appointment == null || appointment.getDemographicNo() != patientNo) {
                    return null;
                }
            }
            return number;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Builds the retry bean {@code addedithtmldocument.jsp} and {@code addDocument.jsp} render
     * after a validation or save refusal. Keeps every visible and hidden input synced so valid
     * retries do not silently overwrite omitted metadata.
     *
     * @param addEditHtmlForm AddEditHtmlForm the submitted form values
     * @return AddEditDocument2Form populated retry bean with null strings coalesced to empty
     */
    AddEditDocument2Form submittedForm(AddEditHtmlForm addEditHtmlForm) {
        AddEditDocument2Form form = new AddEditDocument2Form();
        form.setFunction(nullToEmpty(addEditHtmlForm.getFunction()));
        form.setFunctionId(nullToEmpty(addEditHtmlForm.getFunctionId()));
        form.setDocType(nullToEmpty(addEditHtmlForm.getDocType()));
        form.setDocClass(nullToEmpty(addEditHtmlForm.getDocClass()));
        form.setDocSubClass(nullToEmpty(addEditHtmlForm.getDocSubClass()));
        form.setDocDesc(nullToEmpty(addEditHtmlForm.getDocDesc()));
        form.setDocCreator(nullToEmpty(addEditHtmlForm.getDocCreator()));
        form.setResponsibleId(nullToEmpty(addEditHtmlForm.getResponsibleId()));
        form.setSource(nullToEmpty(addEditHtmlForm.getSource()));
        form.setSourceFacility(nullToEmpty(addEditHtmlForm.getSourceFacility()));
        form.setAppointmentNo(nullToEmpty(addEditHtmlForm.getAppointmentNo()));
        form.setObservationDate(nullToEmpty(addEditHtmlForm.getObservationDate()));
        form.setContentDateTime(nullToEmpty(addEditHtmlForm.getContentDateTime()));
        form.setDocPublic(nullToEmpty(addEditHtmlForm.getDocPublic()));
        form.setReviewerId(nullToEmpty(addEditHtmlForm.getReviewerId()));
        form.setReviewDateTime(nullToEmpty(addEditHtmlForm.getReviewDateTime()));
        form.setHtml(nullToEmpty(addEditHtmlForm.getHtml()));
        return form;
    }

    private static boolean filled(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
