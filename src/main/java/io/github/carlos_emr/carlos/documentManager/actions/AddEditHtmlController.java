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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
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
import io.github.carlos_emr.carlos.utility.SpringUtils;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class AddEditHtmlController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AddEditHtmlController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public AddEditHtmlController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/documentManager/addLink", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failed", view = "/WEB-INF/jsp/documentManager/documentReport.jsp")
    public String addLink() {
        return execute();
    }

    @RequestMapping(path = "/documentManager/addEditHtml", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failed", view = "/WEB-INF/jsp/documentManager/addedithtmldocument.jsp")
    public String addEditHtml() {
        return execute();
    }

    /**
     * Creates a new instance of AddLinkAction
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        boolean creating = "addLink".equals(this.getMode()) || "addHtml".equals(this.getMode());
        String module = this.getFunction() == null ? "" : com.google.common.base.Ascii.toLowerCase(this.getFunction().trim());
        if (!java.util.List.of("demographic", "provider", "providers").contains(module)) {
            throw new SecurityException("Invalid document target module");
        }
        this.setFunction(module);
        if (creating) {
            if ("demographic".equals(module)) io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .requirePatientDocumentWriteAccess(securityInfoManager, actor, this.getFunctionId());
        } else {
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                    .requireStoredDocumentWriteAccess(securityInfoManager, actor, this.getMode());
        }
        // Posted attestation fields are neither stored nor echoed as a successful review.
        this.setReviewerId(""); this.setReviewDateTime("");
        Hashtable errors = new Hashtable();
        String fileName = "";
        if ((this.getDocDesc().length() == 0) || (this.getDocDesc().equals("Enter Title"))) {
            errors.put("descmissing", "dms.error.descriptionInvalid");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", this.getMode());
            return "failed";
        }
        // document.docdesc holds Document.DESCRIPTION_MAX_LENGTH characters and the packaged database
        // cuts a longer description off without an error. Add Link stores the typed text with
        // DocumentLink.DESCRIPTION_SUFFIX after it, so the limit is measured on what is stored and
        // the message says how much a link description can hold.
        if (!Document.descriptionFits(storedDescription())) {
            errors.put("desctoolong", isAddLink() ? "dms.error.linkDescriptionTooLong" : "dms.error.descriptionTooLong");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", this.getMode());
            return "failed";
        }
        if (this.getDocType().length() == 0) {
            errors.put("typemissing", "dms.error.typeMissing");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            request.setAttribute("editDocumentNo", this.getMode());
            return "failed";
        }
        if (this.getHtml().length() == 0) {
            errors.put("urlmissing", "dms.error.htmlMissing");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));

            return "failed";
        }
        Integer parsedAppointment = validatedAppointmentNo();
        if (parsedAppointment == null) {
            errors.put("appointmentinvalid", "dms.addDocument.errorInvalidEntry");
            request.setAttribute("linkhtmlerrors", errors);
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("function", request.getParameter("function"));
            request.setAttribute("functionid", request.getParameter("functionid"));
            return "failed";
        }
        if (this.getMode().equals("addLink")) {
            // The 'html' field carries the URL. Only http/https links are stored; a schemeless
            // entry gets https:// (never http:// in front of an existing https://, issue #3949).
            Optional<String> url = DocumentLink.normalizeUrl(this.getHtml());
            if (url.isEmpty()) {
                errors.put("urlinvalid", "dms.error.urlInvalid");
                request.setAttribute("linkhtmlerrors", errors);
                request.setAttribute("completedForm", submittedForm());
                request.setAttribute("function", request.getParameter("function"));
                request.setAttribute("functionid", request.getParameter("functionid"));
                return "failed";
            }
            this.setDocDesc(this.getDocDesc() + DocumentLink.DESCRIPTION_SUFFIX);
            this.setHtml(DocumentLink.toRedirectHtml(url.get()));
            fileName = DocumentLink.FILE_NAME;
        } else if (this.getMode().equals("addHtml")) {
            fileName = "html";
        }

        String reviewerId = "";
        String reviewDateTime = "";
        try {
        EDoc currentDoc;
        MiscUtils.getLogger().debug("mode: " + this.getMode());
        if (creating) {
            currentDoc = new EDoc(this.getDocDesc(), this.getDocType(), fileName, this.getHtml(), this.getDocCreator(), this.getResponsibleId(), this.getSource(), 'H', this.getObservationDate(), reviewerId, reviewDateTime, this.getFunction(), this.getFunctionId());
            currentDoc.setContentType("text/html");
            currentDoc.setDocPublic(this.getDocPublic());
            currentDoc.setDocClass(this.getDocClass());
            currentDoc.setDocSubClass(this.getDocSubClass());
            currentDoc.setSourceFacility(this.getSourceFacility());

            // if the document was added in the context of a program
            ProgramManager2 programManager = SpringUtils.getBean(ProgramManager2.class);
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            ProgramProvider pp = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                currentDoc.setProgramId(pp.getProgramId().intValue());
            }

            currentDoc.setAppointmentNo(parsedAppointment);
            SpringUtils.getBean(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class)
                    .create(actor, currentDoc, this.getReviewDoc());
        } else {
            currentDoc = new EDoc(this.getDocDesc(), this.getDocType(), "", this.getHtml(), this.getDocCreator(), this.getResponsibleId(), this.getSource(), 'H', this.getObservationDate(), reviewerId, reviewDateTime, this.getFunction(), this.getFunctionId());
            currentDoc.setDocId(this.getMode());
            currentDoc.setContentType("text/html");
            currentDoc.setDocPublic(this.getDocPublic());
            currentDoc.setDocClass(this.getDocClass());
            currentDoc.setDocSubClass(this.getDocSubClass());
            currentDoc.setSourceFacility(this.getSourceFacility());
            SpringUtils.getBean(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class)
                    .edit(actor, currentDoc, this.getReviewDoc(), false, true,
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
            request.setAttribute("completedForm", submittedForm());
            request.setAttribute("editDocumentNo", this.getMode());
            request.setAttribute("function", this.getFunction());
            request.setAttribute("functionid", this.getFunctionId());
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

    private boolean isAddLink() {
        return "addLink".equals(this.getMode());
    }

    /** The description as {@link EDoc} will store it: trimmed, and for Add Link with its suffix. */
    private String storedDescription() {
        String typed = this.getDocDesc() == null ? "" : this.getDocDesc();
        return (isAddLink() ? typed + DocumentLink.DESCRIPTION_SUFFIX : typed).trim();
    }

    /** A new document can reference only an existing appointment for its patient; zero means no appointment. */
    private Integer validatedAppointmentNo() {
        if (!this.getMode().startsWith("add") || !filled(this.getAppointmentNo())) {
            return 0;
        }
        try {
            if (!this.getAppointmentNo().matches("[0-9]+")) {
                return null;
            }
            int number = Integer.parseInt(this.getAppointmentNo());
            if (number > 0) {
                if (!"demographic".equals(this.getFunction())) {
                    return null;
                }
                int patientNo = Integer.parseInt(this.getFunctionId());
                Appointment appointment = SpringUtils.getBean(OscarAppointmentDao.class).find(number);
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

    @FormField
    private String function = "";
    @FormField
    private String functionId = "";
    @FormField
    private String docType = "";
    @FormField
    private String docClass = "";
    @FormField
    private String docSubClass = "";
    @FormField
    private String docDesc = "";
    @FormField
    private String docCreator = "";
    @FormField
    private String responsibleId = "";
    @FormField
    private String source = "";
    @FormField
    private String sourceFacility = "";
    private File docFile;

    private File filedata;

    @FormField
    private String docPublic = "";
    @FormField
    private String mode = "";
    @FormField
    private String observationDate = "";
    @FormField
    private String reviewerId = "";
    @FormField
    private String reviewDateTime = "";
    @FormField
    private String contentDateTime = "";
    @FormField
    private boolean reviewDoc = false;
    @FormField
    private String html = "";

    @FormField
    private String appointmentNo = "0";

    @FormField
    private boolean restrictToProgram = false;
    @FormField
    private String receivedDate = "";
    @FormField
    private String abnormal = "";

    @FormField
    private String extraReviewerId = "";
    @FormField
    private boolean extraReviewDoc = false;

    public String getFunction() {
        return function;
    }

    public void setFunction(String function) {
        this.function = function;
    }

    public String getFunctionId() {
        return functionId;
    }

    public void setFunctionId(String functionId) {
        this.functionId = functionId;
    }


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
    AddEditDocument2Form submittedForm() {
        AddEditDocument2Form form = new AddEditDocument2Form();
        form.setFunction(this.getFunction());
        form.setFunctionId(this.getFunctionId());
        form.setDocType(this.getDocType());
        form.setDocClass(this.getDocClass());
        form.setDocSubClass(this.getDocSubClass());
        form.setDocDesc(this.getDocDesc());
        form.setDocCreator(this.getDocCreator());
        form.setResponsibleId(this.getResponsibleId());
        form.setSource(this.getSource());
        form.setSourceFacility(this.getSourceFacility());
        form.setAppointmentNo(this.getAppointmentNo());
        form.setObservationDate(this.getObservationDate());
        form.setContentDateTime(this.getContentDateTime());
        form.setDocPublic(this.getDocPublic());
        form.setReviewerId(this.getReviewerId());
        form.setReviewDateTime(this.getReviewDateTime());
        form.setHtml(this.getHtml());
        return form;
    }

    /**
     * Lowercase binding alias for {@code functionid} — same defect and same fix as
     * {@link AddEditDocumentController#setFunctionid(String)}: addDocument.jsp's Add-Link form and
     * addedithtmldocument.jsp post BOTH spellings, Struts 7's case-insensitive parameter map
     * collapses them into the lowercase key, and the case-sensitive {@code @StrutsParameter}
     * lookup dropped the value — so a link/HTML document saved attached to no patient.
     */
    public void setFunctionid(@FormField String functionId) {
        setFunctionId(functionId);
    }

    public String getDocType() {
        return docType;
    }

    public void setDocType(String docType) {
        this.docType = docType;
    }

    public String getDocClass() {
        return docClass;
    }

    public void setDocClass(String docClass) {
        this.docClass = docClass;
    }

    public String getDocSubClass() {
        return docSubClass;
    }

    public void setDocSubClass(String docSubClass) {
        this.docSubClass = docSubClass;
    }

    public String getDocDesc() {
        return docDesc;
    }

    public void setDocDesc(String docDesc) {
        this.docDesc = docDesc;
    }

    public String getDocCreator() {
        return docCreator;
    }

    public void setDocCreator(String docCreator) {
        this.docCreator = docCreator;
    }

    public String getResponsibleId() {
        return responsibleId;
    }

    public void setResponsibleId(String responsibleId) {
        this.responsibleId = responsibleId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    public File getDocFile() {
        return docFile;
    }

    // Not a @StrutsParameter: Struts 7 never binds an uploaded file from request parameters, so the
    // annotation bound nothing, and a request value must never name a server-side file (#2212).
    public void setDocFile(File docFile) {
        this.docFile = docFile;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getDocPublic() {
        return docPublic;
    }

    public void setDocPublic(String docPublic) {
        this.docPublic = docPublic;
    }

    public String getObservationDate() {
        return observationDate;
    }

    public void setObservationDate(String observationDate) {
        this.observationDate = observationDate;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getReviewDateTime() {
        return reviewDateTime;
    }

    public void setReviewDateTime(String reviewDateTime) {
        this.reviewDateTime = reviewDateTime;
    }

    public String getContentDateTime() {
        return contentDateTime;
    }

    public void setContentDateTime(String contentDateTime) {
        this.contentDateTime = contentDateTime;
    }

    public boolean getReviewDoc() {
        return reviewDoc;
    }

    public void setReviewDoc(boolean reviewDoc) {
        this.reviewDoc = reviewDoc;
    }

    public String getHtml() {
        return html;
    }

    public void setHtml(String html) {
        this.html = html;
    }

    public File getFiledata() {
        return filedata;
    }

    // Not a @StrutsParameter: Struts 7 never binds an uploaded file from request parameters, so the
    // annotation bound nothing, and a request value must never name a server-side file (#2212).
    public void setFiledata(File Filedata) {
        this.filedata = Filedata;
    }

    public String getAppointmentNo() {
        return appointmentNo;
    }

    public void setAppointmentNo(String appointment) {
        this.appointmentNo = appointment;
    }

    public boolean isRestrictToProgram() {
        return restrictToProgram;
    }

    public void setRestrictToProgram(boolean restrictToProgram) {
        this.restrictToProgram = restrictToProgram;
    }

    public String getReceivedDate() {
        return receivedDate;
    }

    public void setReceivedDate(String receivedDate) {
        this.receivedDate = receivedDate;
    }

    public String getAbnormal() {
        return abnormal;
    }

    public void setAbnormal(String abnormal) {
        this.abnormal = abnormal;
    }

    public String getExtraReviewerId() {
        return extraReviewerId;
    }

    public void setExtraReviewerId(String extraReviewerId) {
        this.extraReviewerId = extraReviewerId;
    }

    public boolean isExtraReviewDoc() {
        return extraReviewDoc;
    }

    public void setExtraReviewDoc(boolean extraReviewDoc) {
        this.extraReviewDoc = extraReviewDoc;
    }
}
