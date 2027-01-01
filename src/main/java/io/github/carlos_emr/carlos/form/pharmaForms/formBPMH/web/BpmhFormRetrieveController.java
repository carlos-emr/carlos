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
 * Modifications by CARLOS Contributors, 2027: converted to a stateless Spring MVC @Controller
 * with separate GET/POST endpoints (/formBPMH, /formBPMHSave, /formBPMHReview, /formBPMHPrint)
 * delegating serializable persistence to BpmhSubmissionService.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service.BpmhSubmissionService;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service.BpmhSubmissionService.RefreshResult;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service.BpmhSubmissionService.SubmitResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DatabaseWriteConflict;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Claim;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Serves the Best Possible Medication History (BPMH) form across explicit endpoints:
 * {@code GET /formBPMH} to open a new or saved history, {@code POST /formBPMHSave} to save a
 * reviewed draft, {@code POST /formBPMHReview} to reload the chart and redisplay a draft, and
 * {@code POST /formBPMHPrint} to return the missing-printed-page refusal without writing.
 *
 * @since 2015-01-01
 */
@Controller
public class BpmhFormRetrieveController {

    /** Logical view name for the BPMH form JSP. */
    static final String BPMH_VIEW = "form/pharmaForms/formBPMH";
    /** Logical view name for refused or stale form submissions. */
    static final String REFUSED_VIEW = "common/formSubmissionRefused";

    private static final Logger logger = MiscUtils.getLogger();
    private static final Pattern INDEXED_ROW_FIELD = Pattern.compile(
            "form\\.drugs\\[([0-9]{1,3})]\\.(id|reviewedVersion|instruction|patientReportedUse|reportedMedication)");
    /** The page of the refusal shows the text of this key. */
    private static final String REFUSAL_KEY = "formSubmissionMessageKey";

    private final SecurityInfoManager securityInfoManager;
    private final BpmhSubmissionService submissionService;

    /**
     * Creates the stateless BPMH controller.
     *
     * @param securityInfoManager SecurityInfoManager enforcing patient-scoped read/write privileges
     * @param submissionService BpmhSubmissionService handling serializable review reloads and snapshot persistence
     */
    public BpmhFormRetrieveController(SecurityInfoManager securityInfoManager,
            BpmhSubmissionService submissionService) {
        this.securityInfoManager = securityInfoManager;
        this.submissionService = submissionService;
    }

    /**
     * Opens a new BPMH draft ({@code formId=0}) or a saved immutable history ({@code formId&gt;0}).
     * Optional {@code method=fetch} is accepted and ignored for existing bookmarks and redirects.
     *
     * @param request HttpServletRequest incoming GET request carrying {@code demographic_no} and {@code formId}
     * @param response HttpServletResponse response receiving error statuses when refused or invalid
     * @return String logical view name, or {@code null} when only a status code is returned
     */
    @GetMapping(value = "/formBPMH", params = {"method!=save", "method!=print", "method!=review"})
    @RequiresSignIn("checks _demographic and _form, for the patient when the request names one")
    public String open(HttpServletRequest request, HttpServletResponse response) {
        return withRefusalMapping(request, response, () -> {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            Integer requestedPatient = parseRequestedPatient(request.getParameter("demographic_no"));
            if (requestedPatient == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            requirePatientRead(loggedInInfo, requestedPatient);
            return fetch(request, response, loggedInInfo);
        });
    }

    /**
     * Validates and saves a reviewed new BPMH draft ({@code form.formId=0}).
     *
     * @param request HttpServletRequest incoming POST request with {@code form.*} and medication row fields
     * @param response HttpServletResponse response receiving redirects, conflict statuses, or errors
     * @return String logical view name, or {@code null} after sending a redirect or bare status
     */
    @PostMapping(value = "/formBPMHSave", params = "!method")
    @RequiresSignIn("checks _demographic read and _form read/write, for the patient when the request names one")
    public String save(HttpServletRequest request, HttpServletResponse response) {
        return withRefusalMapping(request, response, () -> {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            BpmhForm2Bean form = readPostedForm(request);
            Integer requestedPatient = parseRequestedPatient(
                    StringUtils.firstNonBlank(request.getParameter("demographic_no"), form.getDemographicNo()));
            if (requestedPatient == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            requirePatientRead(loggedInInfo, requestedPatient);
            return handleSubmission(request, response, loggedInInfo, requestedPatient, form, false);
        });
    }

    /**
     * Reloads the patient's chart inside a serializable transaction and redisplays the clinician's unsaved draft.
     *
     * @param request HttpServletRequest incoming POST request with {@code form.*} and medication row fields
     * @param response HttpServletResponse response receiving conflict or error statuses when applicable
     * @return String logical view name, or {@code null} when only a status code is returned
     */
    @PostMapping(value = "/formBPMHReview", params = "!method")
    @RequiresSignIn("checks _demographic and _form read, for the patient when the request names one")
    public String review(HttpServletRequest request, HttpServletResponse response) {
        return withRefusalMapping(request, response, () -> {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            BpmhForm2Bean form = readPostedForm(request);
            Integer requestedPatient = parseRequestedPatient(
                    StringUtils.firstNonBlank(request.getParameter("demographic_no"), form.getDemographicNo()));
            if (requestedPatient == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            requirePatientRead(loggedInInfo, requestedPatient);
            return handleSubmission(request, response, loggedInInfo, requestedPatient, form, true);
        });
    }

    /**
     * Refuses printing because the printed BPMH page ships with its form package; never reads or saves a history.
     *
     * @param request HttpServletRequest incoming POST request naming the patient
     * @param response HttpServletResponse response receiving the missing-printed-page refusal
     * @return String logical view name on mapped exception, or {@code null} after sending the refusal
     */
    @PostMapping(value = "/formBPMHPrint", params = "!method")
    @RequiresSignIn("checks _demographic and _form read, for the patient when the request names one")
    public String print(HttpServletRequest request, HttpServletResponse response) {
        return withRefusalMapping(request, response, () -> {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            BpmhForm2Bean form = readPostedForm(request);
            Integer requestedPatient = parseRequestedPatient(
                    StringUtils.firstNonBlank(request.getParameter("demographic_no"), form.getDemographicNo()));
            if (requestedPatient == null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            requirePatientRead(loggedInInfo, requestedPatient);
            // The paper of this form travels with its package, which prints it and then answers this address itself.
            LegacyFormRefusal.withoutPrintedPage(request, response);
            return null;
        });
    }

    /**
     * Reads the exact editable fields posted by the form into a per-request bean.
     * Manual extraction is required because the page servlet's binder disallows dotted and indexed names.
     *
     * @param request HttpServletRequest incoming POST request
     * @return BpmhForm2Bean fresh per-request bean containing only posted editable scalar fields
     */
    static BpmhForm2Bean readPostedForm(HttpServletRequest request) {
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo(joinedParameter(request, "form.demographicNo"));
        posted.setFormId(joinedParameter(request, "form.formId"));
        posted.setNote(joinedParameter(request, "form.note"));
        posted.setReviewToken(joinedParameter(request, "form.reviewToken"));
        String[] confirm = request.getParameterValues("form.confirm");
        if (confirm != null && confirm.length > 0 && confirm[0] != null) {
            posted.setConfirm(Boolean.parseBoolean(confirm[0].trim()));
        }
        return posted;
    }

    /**
     * Delegates to {@link BpmhSubmissionService#editableFields(BpmhForm2Bean)}.
     *
     * @param posted BpmhForm2Bean submitted draft bean
     * @return BpmhForm2Bean copy containing only editable fields
     */
    static BpmhForm2Bean editableFields(BpmhForm2Bean posted) {
        return BpmhSubmissionService.editableFields(posted);
    }

    private String withRefusalMapping(HttpServletRequest request, HttpServletResponse response,
            HandlerAction action) {
        try {
            return action.run();
        } catch (StaleFormRevisionException _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute(REFUSAL_KEY, "global.formSubmission.stale");
            return REFUSED_VIEW;
        } catch (IOException unavailable) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            request.setAttribute(REFUSAL_KEY, "error.nativeForm.storageUnavailable");
            logger.error("BPMH release unavailable ({})", LogSafe.exceptionTrace(unavailable));
            return REFUSED_VIEW;
        } catch (BpmhForm2Handler.UnreadableMedicationHistory _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute("bpmhUnreadableHistory", true);
            return BPMH_VIEW;
        } catch (PatientDirectiveException _) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
    }

    private static Integer parseRequestedPatient(String patientText) {
        if (patientText == null) {
            return null;
        }
        int parsed = NumberUtils.toInt(patientText, 0);
        return parsed > 0 ? parsed : null;
    }

    private static String joinedParameter(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null || values.length == 0 ? null : String.join(", ", values);
    }

    private String handleSubmission(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, int requestedPatient, BpmhForm2Bean form, boolean reload) throws IOException {
        // Saved histories are immutable: only a new one, which has the number 0, can be submitted.
        if (NumberUtils.toInt(form.getDemographicNo(), -1) != requestedPatient
                || !"0".equals(form.getFormId())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        List<BpmhDrug> earlierRows = indexedRows(request);
        if (!earlierRows.isEmpty()) {
            form.setDrugs(earlierRows);
        }
        if (!readSubmittedRowText(request, form)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (reload) {
            requirePatientRead(loggedInInfo, requestedPatient);
            request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, requestedPatient)));
            return redisplayDraft(request, response, loggedInInfo, requestedPatient, form, true);
        }
        return saveDraft(request, response, loggedInInfo, requestedPatient, form);
    }

    private String saveDraft(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, int requestedPatient, BpmhForm2Bean form) {
        String[] stage = {"prepare"};
        try {
            return submitReviewedForm(request, response, loggedInInfo, requestedPatient, form, stage);
        } catch (SecurityException | PatientDirectiveException | BpmhForm2Handler.UnreadableMedicationHistory
                | StaleFormRevisionException refusal) {
            throw refusal;
        } catch (IOException | RuntimeException error) {
            return submissionFailure(request, response, loggedInInfo, requestedPatient, form, stage[0], error);
        }
    }

    private String submissionFailure(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, int requestedPatient, BpmhForm2Bean form, String stage, Exception error) {
        if (DatabaseWriteConflict.isConflict(error)) {
            return redisplayDraft(request, response, loggedInInfo, requestedPatient, form, false);
        }
        Throwable cause = error instanceof UncheckedIOException wrapped && wrapped.getCause() != null
                ? wrapped.getCause() : error;
        logger.error("BPMH save failed at stage {} ({})", stage, LogSafe.exceptionTrace(cause));
        try {
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } catch (IOException failure) {
            logger.error("BPMH error response failed ({})", LogSafe.exceptionTrace(failure));
        }
        return null;
    }

    /**
     * The medications of a draft page opened before they were sent as aligned lists, which names its fields
     * {@code form.drugs[0].id} and so on. A row the page skipped is null.
     */
    private List<BpmhDrug> indexedRows(HttpServletRequest request) {
        var rows = new ArrayList<BpmhDrug>();
        for (String name : request.getParameterMap().keySet()) {
            Matcher field = INDEXED_ROW_FIELD.matcher(name);
            if (!field.matches()) {
                continue;
            }
            int index = Integer.parseInt(field.group(1));
            if (index >= 256) {
                continue;
            }
            while (rows.size() <= index) {
                rows.add(null);
            }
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
    private boolean readSubmittedRowText(HttpServletRequest request, BpmhForm2Bean form) {
        String[] indices = request.getParameterValues("bpmhRowIndex");
        String[] names = request.getParameterValues("bpmhReportedMedication");
        String[] uses = request.getParameterValues("bpmhReportedUse");
        String[] instructions = request.getParameterValues("bpmhInstruction");
        String[] ids = request.getParameterValues("bpmhMedicationId");
        String[] versions = request.getParameterValues("bpmhReviewedVersion");
        if (ids != null || versions != null) {
            if (indices != null || form.getDrugs() != null && !form.getDrugs().isEmpty()) {
                return false;
            }
            return readMedicationRows(form, ids, versions, names, uses, instructions);
        }
        if (indices == null) {
            return names == null && uses == null && instructions == null;
        }
        if (indices.length > 256 || names == null || uses == null || instructions == null
                || names.length != indices.length || uses.length != indices.length || instructions.length != indices.length) {
            return false;
        }
        List<BpmhDrug> bound = form.getDrugs();
        if (bound == null) {
            bound = List.of();
        }
        if (bound.size() > 256) {
            return false;
        }
        var seen = new BitSet(256);
        var rows = new ArrayList<BpmhDrug>(indices.length);
        for (int i = 0; i < indices.length; i++) {
            if (indices[i] == null || !indices[i].matches("[0-9]{1,3}")) {
                return false;
            }
            int index = Integer.parseInt(indices[i]);
            if (index >= 256 || seen.get(index)) {
                return false;
            }
            seen.set(index);
            BpmhDrug submitted = index < bound.size() ? bound.get(index) : null;
            BpmhDrug row = new BpmhDrug();
            if (submitted == null) {
                // Some binders omit a new patient-reported row whose sole indexed control is the empty ID.
                if (!"".equals(request.getParameter("form.drugs[" + index + "].id")) || StringUtils.isBlank(names[i])) {
                    return false;
                }
            } else {
                if (submitted.getInstruction() != null || submitted.getPatientReportedUse() != null
                        || submitted.getReportedMedication() != null) {
                    return false;
                }
                row.setId(submitted.getId());
                row.setReviewedVersion(submitted.getReviewedVersion());
            }
            if (StringUtils.isBlank(row.getId())) {
                row.setReportedMedication(names[i]);
            } else if (StringUtils.isNotEmpty(names[i])) {
                return false;
            }
            row.setPatientReportedUse(uses[i]);
            row.setInstruction(instructions[i]);
            rows.add(row);
        }
        for (int index = 0; index < bound.size(); index++) {
            if (!seen.get(index) && bound.get(index) != null && StringUtils.isNotBlank(bound.get(index).getId())) {
                return false;
            }
        }
        form.setDrugs(rows);
        return true;
    }

    private boolean readMedicationRows(BpmhForm2Bean form, String[] ids, String[] versions,
            String[] names, String[] uses, String[] instructions) {
        if (ids == null || versions == null || names == null || uses == null || instructions == null
                || ids.length != versions.length || ids.length != names.length || ids.length != uses.length
                || ids.length != instructions.length) {
            return false;
        }
        var rows = new ArrayList<BpmhDrug>(ids.length);
        var chartIds = new HashSet<String>();
        int reported = 0;
        for (int i = 0; i < ids.length; i++) {
            var row = new BpmhDrug();
            if ("".equals(ids[i])) {
                if (++reported > 256 || StringUtils.isNotEmpty(versions[i])) {
                    return false;
                }
                row.setReportedMedication(names[i]);
            } else {
                int id = NumberUtils.toInt(ids[i], 0);
                if (id <= 0 || !Integer.toString(id).equals(ids[i]) || !chartIds.add(ids[i])
                        || StringUtils.isNotEmpty(names[i])) {
                    return false;
                }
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

    private String fetch(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo) {
        // Opening takes no posted fields: everything shown comes from the patient's record or the saved form.
        BpmhForm2Handler handler = submissionService.newHandler(new BpmhForm2Bean());
        int demographicNo = NumberUtils.toInt(request.getParameter("demographic_no"), -1);
        int formHistoryNumber = NumberUtils.toInt(request.getParameter("formId"), -1);
        if (demographicNo <= 0 || formHistoryNumber < 0) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        if (formHistoryNumber > 0) {
            handler.setFormHistory(formHistoryNumber);
            if (!historyBelongsTo(handler, demographicNo)) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
        } else {
            handler.setDemographicNo(demographicNo);
        }

        requirePatientRead(loggedInInfo, demographicNo);
        handler.populateFormBean();
        if (formHistoryNumber == 0) {
            handler.getBpmhFormBean().setProvider(loggedInInfo.getLoggedInProvider());
            // A new form is id 0: the page offers Save only for formId 0.
            handler.getBpmhFormBean().setFormId("0");
            request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, demographicNo)));
        }
        // The handler fills its own copy of the bean; formBPMH.jsp reads that copy under its bean name.
        request.setAttribute("bpmh", handler.getBpmhFormBean());

        return BPMH_VIEW;
    }

    /**
     * Checks both read privileges on the requested patient after a saved history has been matched to that patient.
     * Each refusal names the object that was missing, so a refused user's administrator grants the right one.
     */
    private void requirePatientRead(LoggedInInfo loggedInInfo, int patient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    private void requireFormWrite(LoggedInInfo loggedInInfo, int patient) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", patient)) {
            throw new SecurityException("missing required sec object (_form)");
        }
    }

    private static String submissionBinding(LoggedInInfo loggedInInfo, int demographicNo) {
        return demographicNo + "/" + loggedInInfo.getLoggedInProviderNo();
    }

    /** Binds a completed submission to the ordered, editable values without storing clinical text in the session. */
    private static String submittedContentDigest(BpmhForm2Bean form) {
        var editable = editableFields(form);
        StringBuilder values = new StringBuilder();
        appendSubmissionFields(values, form.getReviewToken(), editable.getNote(), Boolean.toString(editable.isConfirm()));
        for (BpmhDrug row : editable.getDrugs()) {
            appendSubmissionFields(values, row.getId(), row.getReviewedVersion(), row.getReportedMedication(),
                    row.getPatientReportedUse(), row.getInstruction());
        }
        return DigestUtils.sha256Hex(values.toString());
    }

    private static void appendSubmissionFields(StringBuilder result, String... fields) {
        for (String field : fields) {
            String text = StringUtils.defaultString(field);
            result.append(text.length()).append(':').append(text);
        }
    }

    private String submitReviewedForm(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, int patient, BpmhForm2Bean form, String[] stage) throws IOException {
        if (!"0".equals(form.getFormId())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        requirePatientRead(loggedInInfo, patient);
        requireFormWrite(loggedInInfo, patient);
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.BPMH_REVIEW,
                submissionBinding(loggedInInfo, patient), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        if (attempt.verdict() == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            String[] receipt = attempt.result().split("/", 2);
            if (receipt.length != 2 || !submittedContentDigest(form).equals(receipt[1])) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                request.setAttribute("bpmhSavedDraftChanged", true);
                request.setAttribute("bpmhSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                        FormSubmissionGuard.Scope.BPMH_REVIEW, submissionBinding(loggedInInfo, patient)));
                return redisplayDraft(request, response, loggedInInfo, patient, form, true);
            }
            return redirectToHistory(request, response, patient, Integer.parseInt(receipt[0]));
        }
        if (attempt.verdict() != FormSubmissionGuard.Verdict.PROCEED) {
            FormSubmissionGuard.refuse(request, response, attempt.verdict());
            return REFUSED_VIEW;
        }
        try (Claim claim = attempt.claim()) {
            // A chart conflict or a blank reported name re-renders this same reviewable draft.
            request.setAttribute("bpmhSubmissionToken", token);
            return submitSnapshot(request, response, loggedInInfo, patient, form, claim, stage);
        }
    }

    /** Read again after rollback so a failed read cannot publish a partial chart or erase the draft. */
    private String redisplayDraft(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo info, int patient, BpmhForm2Bean form, boolean requestedReload) {
        if (!requestedReload) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            request.setAttribute("bpmhReviewChanged", true);
        }
        try {
            RefreshResult result = submissionService.refreshDraft(form, info, patient);
            switch (result) {
                case RefreshResult.Refreshed refreshed -> request.setAttribute("bpmh", refreshed.bean());
                case RefreshResult.ReviewChanged changed -> {
                    if (requestedReload) {
                        request.setAttribute("bpmhReviewChanged", true);
                    }
                    request.setAttribute("bpmh", changed.bean());
                }
                case RefreshResult.InvalidReportedMedication invalid -> request.setAttribute("bpmh", invalid.bean());
            }
        } catch (RuntimeException unavailable) {
            if (!DatabaseWriteConflict.isConflict(unavailable)) {
                throw unavailable;
            }
            if (requestedReload) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
            }
            var draft = editableFields(form);
            draft.setReviewToken(form.getReviewToken());
            draft.setFormId("0");
            request.setAttribute("bpmh", draft);
            request.setAttribute("bpmhReviewUnavailable", true);
        }
        return BPMH_VIEW;
    }

    private String submitSnapshot(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, int patient, BpmhForm2Bean form, Claim claim, String[] stage)
            throws IOException {
        String submittedDigest = submittedContentDigest(form);
        SubmitResult result = submissionService.submitSnapshot(form, loggedInInfo, patient, claim, stage);
        return switch (result) {
            case SubmitResult.Saved saved -> {
                claim.saved(saved.historyId() + "/" + submittedDigest);
                stage[0] = "redirect";
                yield redirectToHistory(request, response, patient, saved.historyId());
            }
            case SubmitResult.ReviewChanged changed -> {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                request.setAttribute("bpmhReviewChanged", true);
                request.setAttribute("bpmh", changed.bean());
                yield BPMH_VIEW;
            }
            case SubmitResult.HistoryTooLarge oversized -> {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                request.setAttribute("bpmhHistoryTooLarge", true);
                request.setAttribute("bpmh", oversized.bean());
                yield BPMH_VIEW;
            }
            case SubmitResult.MissingProvider missing -> {
                request.setAttribute("bpmhMissingProvider", true);
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                request.setAttribute("bpmh", missing.bean());
                yield BPMH_VIEW;
            }
            case SubmitResult.InvalidReportedMedication invalid -> {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                request.setAttribute("bpmhInvalidReportedMedication", true);
                request.setAttribute("bpmh", invalid.bean());
                yield BPMH_VIEW;
            }
        };
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "The target is a local application path with two integer identifiers")
    private String redirectToHistory(HttpServletRequest request, HttpServletResponse response,
            int patient, int formId) throws IOException {
        response.sendRedirect(request.getContextPath() + "/formBPMH?method=fetch&demographic_no="
                + patient + "&formId=" + formId + "&provNo=");
        return null;
    }

    private static boolean historyBelongsTo(BpmhForm2Handler handler, int patient) {
        var saved = handler.getFormHistory();
        return saved != null && Objects.equals(saved.getDemographicNo(), patient);
    }

    @FunctionalInterface
    private interface HandlerAction {
        String run() throws IOException;
    }
}
