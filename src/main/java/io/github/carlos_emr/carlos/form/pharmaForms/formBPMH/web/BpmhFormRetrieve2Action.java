/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Claim;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf.PDFController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class BpmhFormRetrieve2Action extends PageSupport {
    private static final Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private static final Pattern INDEXED_ROW_FIELD = Pattern.compile(
            "form\\.drugs\\[([0-9]{1,3})]\\.(id|reviewedVersion|instruction|patientReportedUse|reportedMedication)");
    /** The page of the refusal shows the text of this key. */
    private static final String REFUSAL_KEY = "formSubmissionMessageKey";
    private static final String BPMH_PDF_TEMPLATE = "/WEB-INF/classes/oscar/form/prop/bpmh_template_marked.pdf";
    private BpmhForm2Handler bpmhFormHandler;

    @RequestMapping(path = "/formBPMH", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    public String execute() {
        try {
            return executeForPatient();
        } catch (StaleFormRevisionException _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute(REFUSAL_KEY, "global.formSubmission.stale");
            return "submissionRefused";
        } catch (IOException unavailable) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            request.setAttribute(REFUSAL_KEY, "error.nativeForm.storageUnavailable");
            logger.error("BPMH release unavailable ({})", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(unavailable));
            return "submissionRefused";
        } catch (BpmhForm2Handler.UnreadableMedicationHistory unreadable) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute("bpmhUnreadableHistory", true);
            return SUCCESS;
        } catch (PatientDirectiveException denied) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
    }

    private String executeForPatient() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String patientText = org.apache.commons.lang3.StringUtils.firstNonBlank(request.getParameter("demographic_no"),
                form == null ? null : form.getDemographicNo());
        Integer requestedPatient = patientText == null ? null : org.apache.commons.lang3.math.NumberUtils.toInt(patientText, 0);
        if (requestedPatient == null || requestedPatient <= 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", requestedPatient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", requestedPatient)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        String method = request.getParameter("method");
        // Save and print both store the form (print saves a new one, formId 0, before streaming it), so they
        // come only as the form's POST, as the page sends them. Opening a form stays open to GET.
        boolean reload = "review".equals(method);
        if ((reload || "save".equals(method) || "print".equals(method)) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (IOException e) {
                logger.error("BPMH method refusal failed", e);
            }
            return NONE;
        }
        if (reload || "save".equals(method) || "print".equals(method)) {
            return handleSubmission(loggedInInfo, requestedPatient, method, reload);
        }
        return fetch(loggedInInfo);
    }

    private String handleSubmission(LoggedInInfo loggedInInfo, int requestedPatient, String method, boolean reload)
            throws IOException {
        if (form == null || org.apache.commons.lang3.math.NumberUtils.toInt(form.getDemographicNo(), -1) != requestedPatient
                || "print".equals(method) && org.apache.commons.lang3.math.NumberUtils.toInt(form.getFormId(), -1) < 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        List<BpmhDrug> earlierRows = indexedRows();
        if (!earlierRows.isEmpty()) {
            form.setDrugs(earlierRows);
        }
        if ("0".equals(form.getFormId()) && !readSubmittedRowText()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        int source = org.apache.commons.lang3.math.NumberUtils.toInt(form.getFormId(), -1);
        if (source < 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (reload) {
            if (!"0".equals(form.getFormId())) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            requirePatientRead(loggedInInfo, requestedPatient);
            request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, requestedPatient)));
            return redisplayDraft(loggedInInfo, requestedPatient, true);
        }
        return saveOrPrint(loggedInInfo, requestedPatient, method);
    }

    private String saveOrPrint(LoggedInInfo loggedInInfo, int requestedPatient, String method) throws IOException {
        String[] stage = {"prepare"};
        try {
            return submitReviewedForm(loggedInInfo, "print".equals(method), stage);
        } catch (MissingHistory missing) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        } catch (ReviewChanged changed) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute("bpmhReviewChanged", true);
            request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());
            return SUCCESS;
        } catch (BpmhForm2Handler.HistoryCapacityExceeded oversized) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("bpmhHistoryTooLarge", true);
            request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());
            return SUCCESS;
        } catch (BpmhForm2Handler.MissingHistoryProvider missing) {
            request.setAttribute("bpmhMissingProvider", true);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());
            return SUCCESS;
        } catch (InvalidReportedMedication invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute("bpmhInvalidReportedMedication", true);
            request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());
            return SUCCESS;
        } catch (SecurityException | PatientDirectiveException | BpmhForm2Handler.UnreadableMedicationHistory refusal) {
            throw refusal;
        } catch (StaleFormRevisionException conflicting) {
            throw conflicting;
        } catch (IOException | RuntimeException error) {
            return submissionFailure(loggedInInfo, requestedPatient, method, stage[0], error);
        }
    }

    private String submissionFailure(LoggedInInfo loggedInInfo, int requestedPatient, String method, String stage,
                                     Exception error) {
        if (io.github.carlos_emr.carlos.utility.DatabaseWriteConflict.isConflict(error)) {
            return redisplayDraft(loggedInInfo, requestedPatient, false);
        }
        Throwable cause = error instanceof UncheckedIOException wrapped && wrapped.getCause() != null
                ? wrapped.getCause() : error;
        logger.error("BPMH {} failed at stage {} ({})",
                "save".equals(method) ? "save" : "print", stage, io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(cause));
        try {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        } catch (IOException failure) {
            logger.error("BPMH error response failed ({})", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(failure));
        }
        return NONE;
    }

    /**
     * The medications of a draft page opened before they were sent as aligned lists, which names its fields
     * {@code form.drugs[0].id} and so on. A row the page skipped is null.
     */
    private List<BpmhDrug> indexedRows() {
        var rows = new ArrayList<BpmhDrug>();
        for (String name : request.getParameterMap().keySet()) {
            Matcher field = INDEXED_ROW_FIELD.matcher(name);
            if (!field.matches()) continue;
            int index = Integer.parseInt(field.group(1));
            if (index >= 256) continue;
            while (rows.size() <= index) rows.add(null);
            BpmhDrug row = rows.get(index);
            if (row == null) {
                row = new BpmhDrug();
                rows.set(index, row);
            }
            String value = request.getParameter(name);
            switch (field.group(2)) {
                case "id" -> row.setId(value);
                case "reviewedVersion" -> row.setReviewedVersion(value);
                case "instruction" -> row.setInstruction(value);
                case "patientReportedUse" -> row.setPatientReportedUse(value);
                default -> row.setReportedMedication(value);
            }
        }
        return rows;
    }

    /** Read aligned medication controls. Already-open drafts can still submit the indexed form. */
    private boolean readSubmittedRowText() {
        String[] indices = request.getParameterValues("bpmhRowIndex");
        String[] names = request.getParameterValues("bpmhReportedMedication");
        String[] uses = request.getParameterValues("bpmhReportedUse");
        String[] instructions = request.getParameterValues("bpmhInstruction");
        String[] ids = request.getParameterValues("bpmhMedicationId");
        String[] versions = request.getParameterValues("bpmhReviewedVersion");
        if (ids != null || versions != null) {
            if (indices != null || form.getDrugs() != null && !form.getDrugs().isEmpty()) return false;
            return readMedicationRows(ids, versions, names, uses, instructions);
        }
        if (indices == null) return names == null && uses == null && instructions == null;
        if (indices.length > 256 || names == null || uses == null || instructions == null
                || names.length != indices.length || uses.length != indices.length || instructions.length != indices.length) {
            return false;
        }
        List<BpmhDrug> bound = form.getDrugs();
        if (bound == null) bound = List.of();
        if (bound.size() > 256) return false;
        var seen = new java.util.BitSet(256);
        var rows = new ArrayList<BpmhDrug>(indices.length);
        for (int i = 0; i < indices.length; i++) {
            if (indices[i] == null || !indices[i].matches("[0-9]{1,3}")) return false;
            int index = Integer.parseInt(indices[i]);
            if (index >= 256 || seen.get(index)) return false;
            seen.set(index);
            BpmhDrug submitted = index < bound.size() ? bound.get(index) : null;
            BpmhDrug row = new BpmhDrug();
            if (submitted == null) {
                // Some binders omit a new patient-reported row whose sole indexed control is the empty ID.
                if (!"".equals(request.getParameter("form.drugs[" + index + "].id")) || StringUtils.isBlank(names[i])) return false;
            } else {
                if (submitted.getInstruction() != null || submitted.getPatientReportedUse() != null
                        || submitted.getReportedMedication() != null) return false;
                row.setId(submitted.getId());
                row.setReviewedVersion(submitted.getReviewedVersion());
            }
            if (StringUtils.isBlank(row.getId())) row.setReportedMedication(names[i]);
            else if (StringUtils.isNotEmpty(names[i])) return false;
            row.setPatientReportedUse(uses[i]);
            row.setInstruction(instructions[i]);
            rows.add(row);
        }
        for (int index = 0; index < bound.size(); index++) {
            if (!seen.get(index) && bound.get(index) != null && StringUtils.isNotBlank(bound.get(index).getId())) return false;
        }
        form.setDrugs(rows);
        return true;
    }

    private boolean readMedicationRows(String[] ids, String[] versions, String[] names, String[] uses, String[] instructions) {
        if (ids == null || versions == null || names == null || uses == null || instructions == null
                || ids.length != versions.length || ids.length != names.length || ids.length != uses.length
                || ids.length != instructions.length) return false;
        var rows = new ArrayList<BpmhDrug>(ids.length);
        var chartIds = new java.util.HashSet<String>();
        int reported = 0;
        for (int i = 0; i < ids.length; i++) {
            var row = new BpmhDrug();
            if ("".equals(ids[i])) {
                if (++reported > 256 || StringUtils.isNotEmpty(versions[i])) return false;
                row.setReportedMedication(names[i]);
            } else {
                int id = org.apache.commons.lang3.math.NumberUtils.toInt(ids[i], 0);
                if (id <= 0 || !Integer.toString(id).equals(ids[i]) || !chartIds.add(ids[i])
                        || StringUtils.isNotEmpty(names[i])) return false;
                row.setId(ids[i]);
                row.setReviewedVersion(versions[i]);
            }
            row.setPatientReportedUse(uses[i]);
            row.setInstruction(instructions[i]);
            rows.add(row);
        }
        form.setDrugs(rows);
        return true;
    }

    public String fetch(LoggedInInfo loggedInInfo) {
        // Built here as save() and print() build theirs: the field was never set for fetch(), so
        // opening any BPMH form, new or saved, threw NullPointerException (#4731). Opening takes no
        // posted fields: everything shown comes from the patient's record or the saved form.
        bpmhFormHandler = newHandler(new BpmhForm2Bean());
        int demographicNo = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("demographic_no"), -1);
        int formHistoryNumber = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("formId"), -1);
        if (demographicNo <= 0 || formHistoryNumber < 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (formHistoryNumber > 0) {
            bpmhFormHandler.setFormHistory(formHistoryNumber);
            if (!historyBelongsTo(demographicNo)) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
        } else {
            bpmhFormHandler.setDemographicNo(demographicNo);
        }

        requirePatientRead(loggedInInfo, demographicNo);
        bpmhFormHandler.populateFormBean();
        if (formHistoryNumber == 0) {
            bpmhFormHandler.getBpmhFormBean().setProvider(loggedInInfo.getLoggedInProvider());
            // A new form is id 0: the page offers Save only for formId 0, and print() parses the posted id.
            bpmhFormHandler.getBpmhFormBean().setFormId("0");
            request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, demographicNo)));
        }
        // The handler fills its own copy of the bean; formBPMH.jsp reads that copy under its Struts 1 bean name.
        request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());

        return SUCCESS;
    }

    /**
     * The fields the page edits, and nothing else the request may carry: which patient and form, the
     * note, the confirmation, and each drug row's id and instruction. Everything else on the form is
     * filled from the patient's record by the handler.
     */
    static BpmhForm2Bean editableFields(BpmhForm2Bean posted) {
        BpmhForm2Bean editable = new BpmhForm2Bean();
        if (posted == null) {
            return editable;
        }
        editable.setDemographicNo(posted.getDemographicNo());
        editable.setFormId(posted.getFormId());
        editable.setNote(posted.getNote());
        editable.setConfirm(posted.isConfirm());
        List<BpmhDrug> rows = new ArrayList<>();
        editable.setDrugs(rows);
        if (posted.getDrugs() != null) {
            for (BpmhDrug postedRow : posted.getDrugs()) {
                if (postedRow == null) continue;
                BpmhDrug row = new BpmhDrug();
                row.setInstruction(postedRow.getInstruction());
                row.setPatientReportedUse(postedRow.getPatientReportedUse());
                if (StringUtils.isNotBlank(postedRow.getId())) {
                    row.setId(postedRow.getId());
                    row.setReviewedVersion(postedRow.getReviewedVersion());
                } else if (postedRow.getReportedMedication() != null
                        || StringUtils.isNotBlank(postedRow.getPatientReportedUse())
                        || StringUtils.isNotBlank(postedRow.getInstruction())) {
                    row.setReportedMedication(postedRow.getReportedMedication());
                } else {
                    continue;
                }
                rows.add(row);
            }
        }
        return editable;
    }

    /** The form's handler; a seam so tests can stand in for its data-access lookups. */
    BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
        return new BpmhForm2Handler(bean);
    }

    /**
     * Checks both read privileges on the requested patient after a saved history has been matched to that patient.
     * Each refusal names the object that was missing, so a refused user's administrator grants the right one.
     */
    private void requirePatientRead(LoggedInInfo loggedInInfo, Integer requestedDemographicNo) {
        int patient = requestedDemographicNo;
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    private static String submissionBinding(LoggedInInfo loggedInInfo, int demographicNo) {
        return demographicNo + "/" + loggedInInfo.getLoggedInProviderNo();
    }

    /** Binds a completed submission to the ordered, editable values without storing clinical text in the session. */
    private String submittedContentDigest() {
        var editable = editableFields(form);
        StringBuilder values = new StringBuilder();
        appendSubmissionFields(values, form.getReviewToken(), editable.getNote(), Boolean.toString(editable.isConfirm()));
        for (BpmhDrug row : editable.getDrugs()) {
            appendSubmissionFields(values, row.getId(), row.getReviewedVersion(), row.getReportedMedication(),
                    row.getPatientReportedUse(), row.getInstruction());
        }
        return org.apache.commons.codec.digest.DigestUtils.sha256Hex(values.toString());
    }

    private static void appendSubmissionFields(StringBuilder result, String... fields) {
        for (String field : fields) {
            String text = StringUtils.defaultString(field);
            result.append(text.length()).append(':').append(text);
        }
    }

    public String save(LoggedInInfo loggedInInfo) throws IOException {
        return submitReviewedForm(loggedInInfo, false, new String[]{"prepare"});
    }

    public String print(LoggedInInfo loggedInInfo) throws IOException {
        return submitReviewedForm(loggedInInfo, true, new String[]{"prepare"});
    }

    private String submitReviewedForm(LoggedInInfo loggedInInfo, boolean printing, String[] stage) throws IOException {
        int patient = Integer.parseInt(form.getDemographicNo());
        int formId = org.apache.commons.lang3.math.NumberUtils.toInt(form.getFormId(), -1);
        if (formId < 0 || !Integer.toString(formId).equals(form.getFormId()) || !printing && formId != 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (formId > 0) return submitSnapshot(loggedInInfo, patient, formId, true, null, stage);
        requirePatientRead(loggedInInfo, patient);
        requireFormWrite(loggedInInfo, patient);
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.BPMH_REVIEW,
                submissionBinding(loggedInInfo, patient), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        if (attempt.verdict() == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            String[] receipt = attempt.result().split("/", 2);
            if (receipt.length != 2 || !submittedContentDigest().equals(receipt[1])) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                request.setAttribute("bpmhSavedDraftChanged", true);
                request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                        FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, patient)));
                return redisplayDraft(loggedInInfo, patient, true);
            }
            int savedId = Integer.parseInt(receipt[0]);
            return printing ? submitSnapshot(loggedInInfo, patient, savedId, true, null, stage) : redirectToHistory(patient, savedId);
        }
        if (attempt.verdict() != FormSubmissionGuard.Verdict.PROCEED) {
            return FormSubmissionGuard.refuse(request, response, attempt.verdict());
        }
        try (Claim claim = attempt.claim()) {
            // A chart conflict or a blank reported name re-renders this same reviewable draft.
            request.setAttribute("bpmhSubmissionToken", token);
            return submitSnapshot(loggedInInfo, patient, 0, printing, claim, stage);
        }
    }

    /** Read again after rollback so a failed read cannot publish a partial chart or erase the draft. */
    private String redisplayDraft(LoggedInInfo info, int patient, boolean requestedReload) {
        int id = org.apache.commons.lang3.math.NumberUtils.toInt(form.getFormId(), 0);
        if (!requestedReload) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute(id == 0 ? "bpmhReviewChanged" : "bpmhHistoryBusy", true);
        }
        try {
            var refreshed = inReviewTransaction(() -> prepareForm(info, patient, id));
            request.setAttribute("bpmh", refreshed.getBpmhFormBean());
        } catch (ReviewChanged | InvalidReportedMedication reviewed) {
            if (requestedReload && reviewed instanceof ReviewChanged) request.setAttribute("bpmhReviewChanged", true);
            request.setAttribute("bpmh", bpmhFormHandler.getBpmhFormBean());
        } catch (MissingHistory missing) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        } catch (RuntimeException unavailable) {
            if (!io.github.carlos_emr.carlos.utility.DatabaseWriteConflict.isConflict(unavailable)) throw unavailable;
            if (requestedReload) response.setStatus(HttpServletResponse.SC_CONFLICT);
            if (id != 0) {
                request.setAttribute("bpmhHistoryUnavailable", true);
                return SUCCESS;
            }
            var draft = editableFields(form);
            draft.setReviewToken(form.getReviewToken());
            draft.setFormId("0");
            request.setAttribute("bpmh", draft);
            request.setAttribute("bpmhReviewUnavailable", true);
        }
        return SUCCESS;
    }

    private void requireFormWrite(LoggedInInfo loggedInInfo, int patient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    private String submitSnapshot(LoggedInInfo loggedInInfo, int patient, int formId, boolean printing, Claim claim,
                                  String[] stage) throws IOException {
        String submittedDigest = claim == null ? null : submittedContentDigest();
        BpmhForm2Handler captured = printing
                ? inReviewTransaction(() -> prepareForm(loggedInInfo, patient, formId)) : null;
        var printHistory = captured != null && formId == 0 ? captured.prepareHistory() : null;
        PdfResult pdf = captured == null ? null : renderReviewedForm(captured.getBpmhFormBean(), stage);
        int historyId = inReviewTransaction(() -> {
            stage[0] = "prepare";
            if (formId > 0) {
                // Saved histories are immutable. Recheck ownership and authorization before delivering their bytes.
                bpmhFormHandler.setFormHistory(formId);
                if (!historyBelongsTo(patient)) throw new MissingHistory();
                requirePatientRead(loggedInInfo, patient);
                return formId;
            }
            // Re-read the chart under the write transaction. On print, persist exactly what was rendered.
            BpmhForm2Handler current = prepareForm(loggedInInfo, patient, 0);
            requireFormWrite(loggedInInfo, patient);
            var writer = captured == null ? current : captured;
            var snapshot = captured == null ? current.prepareHistory() : printHistory;
            stage[0] = "save";
            claim.storageStarted();
            Integer savedId = writer.savePreparedHistory(snapshot);
            if (savedId == null || savedId <= 0) throw new IllegalStateException("BPMH history was not saved");
            return savedId;
        });
        if (claim != null) claim.saved(historyId + "/" + submittedDigest);
        if (pdf == null) {
            stage[0] = "redirect";
            return redirectToHistory(patient, historyId);
        }
        stage[0] = "write";
        response.reset();
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setContentType("application/pdf");
        response.setContentLength(pdf.content().length);
        response.setHeader("Content-Disposition", "inline; filename=" + pdf.filename());
        try (var output = response.getOutputStream()) {
            output.write(pdf.content());
        }
        return NONE;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "The target is a local application path with two integer identifiers")
    private String redirectToHistory(int patient, int formId) throws IOException {
        response.sendRedirect(request.getContextPath() + "/formBPMH?method=fetch&demographic_no="
                + patient + "&formId=" + formId + "&provNo=");
        return NONE;
    }

    private BpmhForm2Handler prepareForm(LoggedInInfo loggedInInfo, int demographicNo, int formId) {
        if (formId < 0) {
            throw new IllegalArgumentException("BPMH formId must not be negative");
        }
        bpmhFormHandler = newHandler(editableFields(form));
        if (formId > 0) {
            bpmhFormHandler.setFormHistory(formId);
            if (!historyBelongsTo(demographicNo)) throw new MissingHistory();
        } else {
            bpmhFormHandler.setDemographicNo(demographicNo);
        }
        requirePatientRead(loggedInInfo, demographicNo);
        bpmhFormHandler.populateFormBean();
        if (formId == 0) {
            var reviewed = bpmhFormHandler.getBpmhFormBean();
            reviewed.setProvider(loggedInInfo.getLoggedInProvider());
            reviewed.setFormId("0");
            if (form.getReviewToken() == null || !Objects.equals(form.getReviewToken(), reviewed.getReviewToken())
                    || !reviewed.getRemovedReviewRows().isEmpty()
                    || reviewed.getDrugs() != null && reviewed.getDrugs().stream().anyMatch(BpmhDrug::isReviewChanged)) {
                throw new ReviewChanged();
            }
            if (hasBlankReportedMedication(reviewed)) {
                throw new InvalidReportedMedication();
            }
            Date now = new Date();
            reviewed.setFormDate(now);
            reviewed.setEditDate(now);
        }
        return bpmhFormHandler;
    }

    private static boolean hasBlankReportedMedication(BpmhForm2Bean bean) {
        if (bean == null || bean.getDrugs() == null) return false;
        for (BpmhDrug row : bean.getDrugs()) {
            if (row != null && StringUtils.isBlank(row.getId()) && StringUtils.isBlank(row.getReportedMedication())) {
                return true;
            }
        }
        return false;
    }

    <T> T inReviewTransaction(Supplier<T> action) {
        // MariaDB serializable reads hold the patient medication and indication
        // ranges through snapshot persistence, including inserts into either range.
        var transaction = new TransactionTemplate((PlatformTransactionManager) SpringUtils.getBean("transactionManager"));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        return transaction.execute(status -> action.get());
    }

    private static final class PdfResult {
        private final String filename;
        private final byte[] content;

        private PdfResult(String filename, byte[] content) {
            this.filename = filename;
            this.content = content;
        }

        String filename() {
            return filename;
        }

        byte[] content() {
            return content;
        }
    }

    private boolean historyBelongsTo(int patient) {
        var saved = bpmhFormHandler.getFormHistory();
        return saved != null && Objects.equals(saved.getDemographicNo(), patient);
    }

    private static class MissingHistory extends RuntimeException {}
    private static class ReviewChanged extends RuntimeException {}

    private static class InvalidReportedMedication extends RuntimeException {}

    // FindSecBugs PATH_TRAVERSAL_IN: Paths come from the configured DOCUMENT_DIR and the shipped PDF template. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "Paths come from the configured directory and the shipped PDF template")
    private PdfResult renderReviewedForm(BpmhForm2Bean reviewed, String[] stage) throws IOException {
        stage[0] = "render";
        PDFController controller = new PDFController(CurrentRequest.getServletContext().getRealPath(BPMH_PDF_TEMPLATE));
        controller.setContinueInstructions(true);
        controller.setOutputPath(CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"));
        Throwable primaryFailure = null;
        try {
            controller.writeDataToPDF(reviewed, new String[]{"1"}, "history");
            if (controller.getFileName() == null) throw new IOException("BPMH PDF was not generated");
            stage[0] = "read";
            var path = PathValidationUtils.resolveTrustedPath(new File(controller.getOutputPath())).toPath();
            byte[] pdf = Files.readAllBytes(path);
            if (pdf.length == 0) throw new IOException("BPMH PDF is empty");
            return new PdfResult(controller.getFileName(), pdf);
        } catch (IOException | RuntimeException error) {
            primaryFailure = error;
            throw error;
        } finally {
            if (controller.getFileName() != null) {
                try {
                    Files.deleteIfExists(PathValidationUtils.resolveTrustedPath(new File(controller.getOutputPath())).toPath());
                } catch (IOException | RuntimeException cleanupError) {
                    if (primaryFailure != null) {
                        primaryFailure.addSuppressed(cleanupError);
                    }
                    logger.warn("BPMH temporary PDF cleanup failed ({})", cleanupError.getClass().getSimpleName());
                }
            }
        }
    }

    @FormField
    private BpmhForm2Bean form;

    // Depth 3 accepts indexed row identifiers from drafts opened before the flat row controls were deployed.
    public BpmhForm2Bean getForm() {
        return form;
    }

    public void setForm(BpmhForm2Bean form) {
        this.form = form;
    }
}
