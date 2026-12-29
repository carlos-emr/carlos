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

import java.io.File;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Hashtable;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.DocumentReviewService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ScheduleNav;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class AddEditHtmlController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;
    private final ProgramManager2 programManager2;
    private final DocumentReviewService documentReviewService;
    private final OscarAppointmentDao oscarAppointmentDao;

    public AddEditHtmlController(SecurityInfoManager securityInfoManager, ProgramManager2 programManager2,
            DocumentReviewService documentReviewService, OscarAppointmentDao oscarAppointmentDao) {
        this.securityInfoManager = securityInfoManager;
        this.programManager2 = programManager2;
        this.documentReviewService = documentReviewService;
        this.oscarAppointmentDao = oscarAppointmentDao;
    }

    @RequestMapping(path = "/documentManager/addLink", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failed", view = "/WEB-INF/jsp/documentManager/documentReport.jsp")
    public String addLink(HttpServletRequest request, HttpServletResponse response, @ModelAttribute AddEditHtmlForm form) {
        return execute(request, response, form);
    }

    @RequestMapping(path = "/documentManager/addEditHtml", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failed", view = "/WEB-INF/jsp/documentManager/addedithtmldocument.jsp")
    public String addEditHtml(HttpServletRequest request, HttpServletResponse response, @ModelAttribute AddEditHtmlForm form) {
        return execute(request, response, form);
    }

    /**
     * Creates a new instance of AddLinkAction
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response, AddEditHtmlForm form) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        boolean creating = "addLink".equals(form.getMode()) || "addHtml".equals(form.getMode());
        String module = form.getFunction() == null ? "" : com.google.common.base.Ascii.toLowerCase(form.getFunction().trim());
        if (!java.util.List.of("demographic", "provider", "providers").contains(module)) {
            throw new SecurityException("Invalid document target module");
        }
        form.setFunction(module);
        if (creating) {
            if ("demographic".equals(module)) io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .requirePatientDocumentWriteAccess(securityInfoManager, actor, form.getFunctionId());
        } else {
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .requireStoredDocumentWriteAccess(securityInfoManager, actor, form.getMode());
        }
        // Posted attestation fields are neither stored nor echoed as a successful review.
        form.setReviewerId(""); form.setReviewDateTime("");
        Hashtable errors = new Hashtable();
        String fileName = "";
        if ((form.getDocDesc().length() == 0) || (form.getDocDesc().equals("Enter Title"))) {
            errors.put("descmissing", "dms.error.descriptionInvalid");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", form.getMode());
            return "failed";
        }
        // document.docdesc holds Document.DESCRIPTION_MAX_LENGTH characters and the packaged database
        // cuts a longer description off without an error. Add Link stores the typed text with
        // DocumentLink.DESCRIPTION_SUFFIX after it, so the limit is measured on what is stored and
        // the message says how much a link description can hold.
        if (!Document.descriptionFits(storedDescription(form))) {
            errors.put("desctoolong", isAddLink(form) ? "dms.error.linkDescriptionTooLong" : "dms.error.descriptionTooLong");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", form.getMode());
            return "failed";
        }
        if (form.getDocType().length() == 0) {
            errors.put("typemissing", "dms.error.typeMissing");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", form.getMode());
            return "failed";
        }
        if (form.getHtml().length() == 0) {
            errors.put("urlmissing", "dms.error.htmlMissing");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));

            return "failed";
        }
        Integer parsedAppointment = validatedAppointmentNo(form);
        if (parsedAppointment == null) {
            errors.put("appointmentinvalid", "dms.addDocument.errorInvalidEntry");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            return "failed";
        }
        if (form.getMode().equals("addLink")) {
            // The 'html' field carries the URL. Only http/https links are stored; a schemeless
            // entry gets https:// (never http:// in front of an existing https://, issue #3949).
            Optional<String> url = DocumentLink.normalizeUrl(form.getHtml());
            if (url.isEmpty()) {
                errors.put("urlinvalid", "dms.error.urlInvalid");
                request.setAttribute("linkhtmlerrors", errors);
                request.setAttribute("completedForm", submittedForm(form));
                request.setAttribute("function", request.getParameter("function"));
                request.setAttribute("functionid", request.getParameter("functionid"));
                return "failed";
            }
            form.setDocDesc(form.getDocDesc() + DocumentLink.DESCRIPTION_SUFFIX);
            form.setHtml(DocumentLink.toRedirectHtml(url.get()));
            fileName = DocumentLink.FILE_NAME;
        } else if (form.getMode().equals("addHtml")) {
            fileName = "html";
        }

        String reviewerId = "";
        String reviewDateTime = "";
        try {
        EDoc currentDoc;
        MiscUtils.getLogger().debug("mode: " + form.getMode());
        if (creating) {
            currentDoc = new EDoc(form.getDocDesc(), form.getDocType(), fileName, form.getHtml(), form.getDocCreator(), form.getResponsibleId(), form.getSource(), 'H', form.getObservationDate(), reviewerId, reviewDateTime, form.getFunction(), form.getFunctionId());
            currentDoc.setContentType("text/html");
            currentDoc.setDocPublic(form.getDocPublic());
            currentDoc.setDocClass(form.getDocClass());
            currentDoc.setDocSubClass(form.getDocSubClass());
            currentDoc.setSourceFacility(form.getSourceFacility());

            // if the document was added in the context of a program
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                currentDoc.setProgramId(pp.getProgramId().intValue());
            }

            currentDoc.setAppointmentNo(parsedAppointment);
            documentReviewService.create(actor, currentDoc, form.getReviewDoc());
        } else {
            currentDoc = new EDoc(form.getDocDesc(), form.getDocType(), "", form.getHtml(), form.getDocCreator(), form.getResponsibleId(), form.getSource(), 'H', form.getObservationDate(), reviewerId, reviewDateTime, form.getFunction(), form.getFunctionId());
            currentDoc.setDocId(form.getMode());
            currentDoc.setContentType("text/html");
            currentDoc.setDocPublic(form.getDocPublic());
            currentDoc.setDocClass(form.getDocClass());
            currentDoc.setDocSubClass(form.getDocSubClass());
            currentDoc.setSourceFacility(form.getSourceFacility());
            documentReviewService
                    .edit(actor, currentDoc, form.getReviewDoc(), false, true,
                            request.getParameter("contentRevision"), request.getParameter("metadataRevision"));
        }
        } catch (io.github.carlos_emr.carlos.documentManager.DocumentReviewService.SaveFailure failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException denied) throw denied;
            String key = cause instanceof io.github.carlos_emr.carlos.documentManager.DocumentReviewService.MissingDocument
                    ? "dms.error.documentMissing" : cause instanceof io.github.carlos_emr.carlos.documentManager.DocumentReviewService.Conflict
                    ? "dms.error.documentChanged" : failure.rollbackConfirmed() ? "dms.error.saveFailed" : "dms.error.saveUnconfirmed";
            errors.put("savefailure", key);
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm(form));
            request.setAttribute("editDocumentNo", form.getMode());
            request.setAttribute("function", form.getFunction());
            request.setAttribute("functionid", form.getFunctionId());
            return "failed";
        }
        String contextPath = request.getContextPath();
        StringBuffer redirect = new StringBuffer(contextPath + "/documentManager/ViewDocumentReport");
        String functionParam = request.getParameter("function");
        String functionIdParam = request.getParameter("functionid");
        redirect.append("?function=").append(functionParam != null ? URLEncoder.encode(functionParam, StandardCharsets.UTF_8) : "");
        redirect.append("&functionid=").append(functionIdParam != null ? URLEncoder.encode(functionIdParam, StandardCharsets.UTF_8) : "");
        // The redirect is a fresh request: re-append the schedule-shell flag the Add Link form
        // posted, or the document list comes back without its navigation header tabs. The helper
        // is a no-op when the shell is not active.
        String target = ScheduleNav.append(redirect.toString(), request);
        try {
            response.sendRedirect(target);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return NONE;
    }

    private boolean isAddLink(AddEditHtmlForm form) {
        return "addLink".equals(form.getMode());
    }

    /** The description as {@link EDoc} will store it: trimmed, and for Add Link with its suffix. */
    private String storedDescription(AddEditHtmlForm form) {
        String typed = form.getDocDesc() == null ? "" : form.getDocDesc();
        return (isAddLink(form) ? typed + DocumentLink.DESCRIPTION_SUFFIX : typed).trim();
    }

    /** A new document can reference only an existing appointment for its patient; zero means no appointment. */
    private Integer validatedAppointmentNo(AddEditHtmlForm form) {
        if (!form.getMode().startsWith("add") || !filled(form.getAppointmentNo())) {
            return 0;
        }
        try {
            if (!form.getAppointmentNo().matches("[0-9]+")) {
                return null;
            }
            int number = Integer.parseInt(form.getAppointmentNo());
            if (number > 0) {
                if (!"demographic".equals(form.getFunction())) {
                    return null;
                }
                int patientNo = Integer.parseInt(form.getFunctionId());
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

    private boolean filled(String s) {
        return (s != null && s.trim().length() > 0);
    }

    private File docFile;

    private File filedata;

    /**
     * The form bean addedithtmldocument.jsp re-renders a failed submission from.
     *
     * <p>Every validation-failure branch below stashes this under the {@code completedForm} request
     * attribute, and the JSP casts it to {@link AddEditDocument2Form} — so a user who left the
     * description, the type or the URL blank got a ClassCastException and a 500 instead of the field
     * message the branch had just built. Populating it from the submitted values also means their
     * typing survives the round trip rather than being silently cleared.</p>
     *
     * <p>The retry bean must carry <em>every</em> value the JSP reads back, not just the field the
     * user was fixing. addedithtmldocument.jsp rebuilds the whole edit form — visible fields and
     * hidden inputs alike — from this bean, re-POSTing {@code docCreator}, {@code responsibleId},
     * {@code observationDate}, {@code source}, {@code sourceFacility}, {@code docClass},
     * {@code docSubClass}, {@code docPublic} and the reviewer fields as form inputs. Any submitted
     * field dropped here comes back blank, so the user's next (now valid) submission would persist
     * the eDoc with a blank creator/date/source and lost classification or public-visibility
     * metadata. Copying only function/type/description/html — as this method originally did —
     * silently discarded the rest; keep this in sync with the inputs the JSP renders.</p>
     *
     * <p>Package-private, not private, so {@code AddEditHtmlControllerUnitTest} can pin the
     * preserved-field set directly without invoking persistence.</p>
     */
    AddEditDocument2Form submittedForm(AddEditHtmlForm addEditHtmlForm) {
        AddEditDocument2Form form = new AddEditDocument2Form();
        form.setFunction(addEditHtmlForm.getFunction());
        form.setFunctionId(addEditHtmlForm.getFunctionId());
        form.setDocType(addEditHtmlForm.getDocType());
        form.setDocClass(addEditHtmlForm.getDocClass());
        form.setDocSubClass(addEditHtmlForm.getDocSubClass());
        form.setDocDesc(addEditHtmlForm.getDocDesc());
        form.setDocCreator(addEditHtmlForm.getDocCreator());
        form.setResponsibleId(addEditHtmlForm.getResponsibleId());
        form.setSource(addEditHtmlForm.getSource());
        form.setSourceFacility(addEditHtmlForm.getSourceFacility());
        form.setAppointmentNo(addEditHtmlForm.getAppointmentNo());
        form.setObservationDate(addEditHtmlForm.getObservationDate());
        form.setContentDateTime(addEditHtmlForm.getContentDateTime());
        form.setDocPublic(addEditHtmlForm.getDocPublic());
        form.setReviewerId(addEditHtmlForm.getReviewerId());
        form.setReviewDateTime(addEditHtmlForm.getReviewDateTime());
        form.setHtml(addEditHtmlForm.getHtml());
        return form;
    }

    public File getDocFile() {
        return docFile;
    }

    // Not a @StrutsParameter: Struts 7 never binds an uploaded file from request parameters, so the
    // annotation bound nothing, and a request value must never name a server-side file (#2212).
    public void setDocFile(File docFile) {
        this.docFile = docFile;
    }

    public File getFiledata() {
        return filedata;
    }

    // Not a @StrutsParameter: Struts 7 never binds an uploaded file from request parameters, so the
    // annotation bound nothing, and a request value must never name a server-side file (#2212).
    public void setFiledata(File Filedata) {
        this.filedata = Filedata;
    }
}
