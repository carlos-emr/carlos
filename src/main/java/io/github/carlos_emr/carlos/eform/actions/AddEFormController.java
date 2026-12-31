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
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.eform.EFormStampSigner;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer;
import io.github.carlos_emr.carlos.eform.util.EFormSavedRenderResponse;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.EFormOpenerLinks;
import io.github.carlos_emr.carlos.eform.EFormChoiceState;
import io.github.carlos_emr.carlos.eform.EFormDataUriCarrier;
import io.github.carlos_emr.carlos.eform.EFormProseCarrier;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.util.WebUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class AddEFormController extends PageSupport {
    private static final String FORM_ID_PARAMETER = "efmfid";
    private static final String DEMOGRAPHIC_NO_PARAMETER = "efmdemographic_no";
    private static final String PARENT_AJAX_ID = "parentAjaxId";
    private static final Logger logger = MiscUtils.getLogger();
    private static final String INVALID_FILENAME_MESSAGE_KEY = "dms.error.invalidFilename";
    private static final String ERROR_ATTRIBUTE = "error";
    private static final String ERROR_MESSAGE_ATTRIBUTE = "errorMessage";
    private static final String WARNING_MESSAGE_ATTRIBUTE = "warningMessage";
    private static final String PDF_PREVIEW_FALLBACK_SUFFIX = "_eform.pdf";
    /** Shows a warning before a fax or an email goes on, because those steps leave the eForm page. */
    private static final String FOLLOW_UP_NOTICE = "followUpNotice";

    /** Fields the visual eForm editor writes into a form with its "Include Set Tickler" option. */
    private static final String TICKLER_ASSIGNEE_FIELD = "tickler_send_to";
    private static final String TICKLER_PATIENT_FIELD = "tickler_patient_id";
    private static final String TICKLER_WEEKS_FIELD = "tickler_weeks";
    /** The number the editor puts in the weeks box; forms made before the box had a name send none. */
    private static final int DEFAULT_TICKLER_WEEKS = 5;
    private static final int MAX_TICKLER_WEEKS = 520;

    /**
     * Validates the eform_link parameter format to prevent session attribute injection (CWE-501).
     * Expected format: {providerNo}_{demographicNo}_{fid}_{fieldName}
     * Example: "999998_12345_67_referralForm"
     *
     * <p>Demographic number allows {@code -1} for admin-view eform linking
     * (see {@link io.github.carlos_emr.carlos.eform.EFormLoader#getOpenEform}).</p>
     */
    static final Pattern EFORM_LINK_PATTERN = EFormOpenerLinks.LINK_PATTERN;
    private final PlatformTransactionManager platformTransactionManager;
    private final EFormFollowUpTicklerService eFormFollowUpTicklerService;
    private final DemographicManager demographicManager;
    private final EFormRenderApprovalService approvalService;
    private final EFormDataDao eFormDataDao;
    private final EFormValueDao eFormValueDao;

    public AddEFormController(SecurityInfoManager securityInfoManager, EformDataManager eformDataManager,
            DocumentAttachmentManager documentAttachmentManager, PlatformTransactionManager platformTransactionManager,
            EFormFollowUpTicklerService eFormFollowUpTicklerService, DemographicManager demographicManager,
            EFormRenderApprovalService approvalService, EFormDataDao eFormDataDao, EFormValueDao eFormValueDao) {
        this.securityInfoManager = securityInfoManager;
        this.eformDataManager = eformDataManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.platformTransactionManager = platformTransactionManager;
        this.eFormFollowUpTicklerService = eFormFollowUpTicklerService;
        this.demographicManager = demographicManager;
        this.approvalService = approvalService;
        this.eFormDataDao = eFormDataDao;
        this.eFormValueDao = eFormValueDao;
    }

    /**
     * Validates an eform_link value against the expected key format.
     *
     * <p>Returns the value unchanged if it matches the expected format, or {@code null}
     * if the value is invalid or null. Non-null invalid values produce a bounded warning without echoing the value.</p>
     *
     * @param eformLink the raw eform_link parameter value (may be null)
     * @return the validated eform_link, or null if invalid
     */
    static String validateEformLink(String eformLink) {
        if (eformLink != null && !EFORM_LINK_PATTERN.matcher(eformLink).matches()) {
            logger.warn("Invalid eform_link parameter rejected");
            return null;
        }
        return eformLink;
    }

    static String validateTemplateFileName(String rawFileName) {
        if (rawFileName == null || rawFileName.isEmpty()) {
            return rawFileName;
        }
        return PathValidationUtils.validateFileName(rawFileName);
    }

    private final SecurityInfoManager securityInfoManager;
    private final EformDataManager eformDataManager;
    private final DocumentAttachmentManager documentAttachmentManager;

    /**
     * The workflow step a submission runs once its eForm may be stored, by the name the clinician
     * is given if it fails there ({@code eform.submitSavedStepIncomplete}, #4424).
     */
    enum FollowOnStep {
        /** Work with no name of its own: commit callbacks, the opener link and patient matching. */
        FOLLOW_ON("eform.submitStep.followOn"),
        /** The template write: CPP and encounter notes, ticklers, preventions, messages, consults. */
        CHART_ENTRIES("eform.submitStep.chartEntries"),
        ADD_TO_DOCUMENTS("eform.submitStep.addToDocuments"),
        FAX("eform.submitStep.fax"),
        DOWNLOAD("eform.submitStep.download"),
        EMAIL("eform.submitStep.email");

        private final String labelKey;

        FollowOnStep(String labelKey) {
            this.labelKey = labelKey;
        }
    }

    /** The step in progress. Each step sets it and hands back to FOLLOW_ON, so a later failure is not misnamed. */
    private FollowOnStep followOnStep = FollowOnStep.FOLLOW_ON;

    @PostMapping("/eform/addEForm")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    @Outcome(name = "renderBusy", view = "/WEB-INF/jsp/eform/EFormRenderCapacity.jsp")
    @Outcome(name = "faxPreparation", view = "/WEB-INF/jsp/eform/EFormFaxPreparation.jsp")
    @Outcome(name = "followUpNotice", view = "/WEB-INF/jsp/eform/EFormFollowUpNotice.jsp")
    @Outcome(name = "close", view = "/WEB-INF/jsp/eform/efmshowform_data.jsp")
    @Outcome(name = "download", view = "/WEB-INF/jsp/eform/efmshowform_data.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/eform/efmshowform_data.jsp")
    @Outcome(name = "missingContent", view = "/WEB-INF/jsp/eform/EFormRenderMissingContent.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {

        // Read the signed-in user once: the privilege check and every save step below act for
        // the same user, and a request without one is refused here rather than failing midway.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter(DEMOGRAPHIC_NO_PARAMETER));
        if (patient == null) return invalidSubmissionIdentity(response, messages);
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_eform", "w");
        String fid = request.getParameter(FORM_ID_PARAMETER);
        EFormSubmissionGuard.Attempt attempt = EFormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(EFormSubmissionGuard.PARAMETER), fid, patient);
        EFormSubmissionGuard.Claim claim = attempt.claim();
        if (claim == null) {
            return rejectSubmission(response, messages, attempt.stale());
        }
        try (claim) {
            try {
                return executeSubmission(request, response, messages, claim, loggedInInfo, fid, patient);
            } catch (RuntimeException e) {
                if (claim.canRetry()) throw e;
                // A commit acknowledgement or later clinical side effect failed. The token stays
                // spent: re-running the submission could store the eForm, and the notes, ticklers
                // and requests its template writes, a second time. Never tell the clinician "not
                // saved", and never answer with the replay refusal either (#4424): this was the
                // first submission, and that text hides that a step did not complete.
                return reportFailureAfterStorage(request, response, messages, claim.storageCommitted(), e);
            }
        }
    }

    private String invalidSubmissionIdentity(HttpServletResponse response, PageMessages messages) {
        return answerPlainText(response, HttpServletResponse.SC_BAD_REQUEST, messages.text("eform.submitInvalidIdentity"));
    }

    private String rejectSubmission(HttpServletResponse response, PageMessages messages, boolean stale) {
        return answerConflict(response, messages.text(stale ? "eform.submitStale" : "eform.submitUnavailable"));
    }

    /**
     * Answers a submission that failed after its storage transaction started, without the replay
     * refusal. A confirmed commit means the eForm is saved and {@link #followOnStep} is what did not
     * complete, so the message names it. An unconfirmed commit may or may not have saved the form,
     * so the message says neither and sends the clinician to the patient's eForms.
     *
     * <p>The log keeps the step and {@link LogSafe#exceptionTrace} (types and code locations). The
     * exception's message is never logged, nor the throwable attached: {@code moveDocument}'s
     * refusal names the provider, and clinical code can carry patient values in messages and
     * causes. No patient or eForm id is logged either.</p>
     */
    private String reportFailureAfterStorage(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, boolean saved, RuntimeException failure) {
        logger.error("eForm submission did not finish after storage started (saved={}, step={}):{}",
                saved ? "yes" : "unconfirmed", followOnStep, LogSafe.exceptionTrace(failure));
        if (!saved) {
            return answerConflict(response, messages.text("eform.submitOutcomeUnknown"));
        }
        String message = messages.text("eform.submitSavedStepIncomplete",
                messages.text(followOnStep.labelKey));
        // This answer replaces the page that would have shown an earlier step's warning.
        Object warning = request.getAttribute(WARNING_MESSAGE_ATTRIBUTE);
        return answerConflict(response, warning == null ? message : message + "\n\n" + warning);
    }

    private String answerConflict(HttpServletResponse response, String message) {
        return answerPlainText(response, HttpServletResponse.SC_CONFLICT, message);
    }

    /**
     * Drops this server's own name from the addresses of stored signatures and clinic pictures in a
     * Rich Text Letter. A browser writes the full address when a picture of the letter is copied or
     * dragged, and such an address stops working for the PDF, a copied database or a renamed server.
     */
    private String withRelativePictureAddresses(HttpServletRequest request, String letter) {
        String host = request.getServerName();
        if (letter == null || host == null) {
            return letter;
        }
        int port = request.getServerPort();
        String bareHost = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
        String ownServer = "https?://" + Pattern.quote(bareHost.contains(":") ? "[" + bareHost + "]" : bareHost)
                + (port == 80 || port == 443 ? "(?::" + port + ")?" : ":" + port);
        // The editor stores its markup with escaped quotes; the context path keeps its case.
        return Pattern.compile("((?i:src=(?:&quot;|&#39;|[\"'])))(?i:" + ownServer + ")(?="
                        + Pattern.quote(request.getContextPath()) + "/(?:imageRenderingServlet|eform/displayImage(?:\\.do)?)\\?)")
                .matcher(letter).replaceAll("$1");
    }

    /**
     * Whether a submitted {@code signatureValue} is a local reference to a stored signature. It is
     * accepted exactly when the PDF composer can use it: this deployment's own pad URL, or the same URL
     * under another application path, which an imported OSCAR 19 eForm keeps
     * ({@code /oscar/imageRenderingServlet?...digitalSignatureId=N}). Any scheme, host, fragment, HTML
     * metacharacter or non-numeric id is refused.
     */
    static boolean isLocalSignatureReference(String value, String contextPath) {
        return EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(value, contextPath) != null;
    }

    // FindSecBugs XSS_SERVLET: only fixed resource-bundle messages, served as non-sniffable plain text.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Only constant-key localized messages; UTF-8 text/plain and nosniff; no request values are written")
    private String answerPlainText(HttpServletResponse response, int status, String message) {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            response.getWriter().print(message);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return NONE;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    // Sonar S3776: Preserve the established clinical workflow order while guarding submissions.
    // This method contains the existing save workflow with its clinical side effects.
    // Refactoring that workflow belongs in a separate change.
    @SuppressWarnings("java:S3776")
    private String executeSubmission(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, EFormSubmissionGuard.Claim claim, LoggedInInfo loggedInInfo,
                                     String fid, String demographicNo) {
        // Reuse the exact identifiers checked against the rendered form, before any template work or writes.
        final int formId;
        final int patientId;
        try {
            formId = Integer.parseInt(fid);
            patientId = Integer.parseInt(demographicNo);
        } catch (NumberFormatException invalid) {
            return invalidSubmissionIdentity(response, messages);
        }

        logger.debug("==================SAVING ==============");
        HttpSession se = request.getSession();

        String providerNo = loggedInInfo.getLoggedInProviderNo();

        boolean fax = "true".equals(request.getParameter("faxEForm"));
        // `print=true` is the legacy contract of library/eforms/printControl.js: the "PDF" and
        // "Submit & PDF" buttons it injects beside SubmitButton (the Rich Text Letter loads it, and
        // the eForm Generator / Visual Editor emit it into every generated clinic eForm). Before
        // this alias the flag resolved to a `print` result that struts-eform.xml never mapped — a
        // latent error page, masked in practice by a printControl.js bug that never appended the
        // input at all, so those buttons were a plain Save with no PDF. It is folded into the
        // save-and-download workflow below, which is what the toolbar's Download PDF button does.
        // The accompanying `skipSave` flag cannot mean "no save": every render works from a stored
        // fdid, so there is no "PDF without saving" path to route it to. It still carries the
        // clinician's intent — "PDF" (skipSave=true) is a preview, "Submit & PDF" (skipSave=false)
        // is a submission — and that is what decides the template side effects below.
        boolean print = "true".equals(request.getParameter("print"));
        boolean printPreviewOnly = print && "true".equals(request.getParameter("skipSave"));
        // "Submit & PDF": a submission, so it writes the template and closes its window afterwards.
        boolean submitAndPdf = print && !printPreviewOnly;
        boolean saveAsEdoc = "true".equals(request.getParameter("saveAsEdoc"));
        boolean isDownloadEForm = "true".equals(request.getParameter("saveAndDownloadEForm")) || print;
        boolean isEmailEForm = "true".equals(request.getParameter("emailEForm"));

        String[] attachedDocuments = (request.getParameterValues("docNo") != null ? request.getParameterValues("docNo") : new String[0]);
        String[] attachedLabs = (request.getParameterValues("labNo") != null ? request.getParameterValues("labNo") : new String[0]);
        String[] attachedForms = (request.getParameterValues("formNo") != null ? request.getParameterValues("formNo") : new String[0]);
        String[] attachedEForms = (request.getParameterValues("eFormNo") != null ? request.getParameterValues("eFormNo") : new String[0]);
        String[] attachedHRMDocuments = (request.getParameterValues("hrmNo") != null ? request.getParameterValues("hrmNo") : new String[0]);

        @SuppressWarnings("unchecked")
        Enumeration<String> paramNamesE = request.getParameterNames();
        //for each name="fieldname" value="myval"
        ArrayList<String> paramNames = new ArrayList<String>();  //holds "fieldname, ...."
        ArrayList<String> paramValues = new ArrayList<String>(); //holds "myval, ...."
        Map<String, List<String>> submittedValues = new HashMap<>(); //every value of a field submitted more than once
        String eform_link = validateEformLink(request.getParameter("eform_link"));

        String subject = request.getParameter("subject");

        /*
         * Part 2 of "counter hack for a hack" initialized in Javascript file
         * eform_floating_toolbar.js
         */
        String[] imagePathPlaceHolders = request.getParameterValues("carlos-image-link");

        /*
         * Signature and drawing data URIs the page moved out of the form's own fields so the WAF can
         * exclude one known argument instead of the whole save (#3552); restored below.
         */
        String[] carriedDataUris = request.getParameterValues(EFormDataUriCarrier.PARAMETER);
        String carriedDataUriNonce = request.getParameter(EFormDataUriCarrier.NONCE_PARAMETER);

        /*
         * Clinical prose the page moved out of author-named fields so WAF rule 1168 can exclude
         * clinical-prose signatures on one fixed argument while keeping attack-xss active (#7058).
         */
        String[] carriedProse = request.getParameterValues(EFormProseCarrier.PARAMETER);
        String carriedProseNonce = request.getParameter(EFormProseCarrier.NONCE_PARAMETER);

        // What the page showed of its checkboxes and multiple selects; see EFormChoiceState.
        String[] postedChoiceState = request.getParameterValues(EFormChoiceState.PARAMETER);

        /*
         * An eform developer may add these to the eForm in order to auto
         * populate fax information.
         */
        String recipient = request.getParameter("recipient");
        String recipientFaxNumber = request.getParameter("recipientFaxNumber");
        String letterheadFax = request.getParameter("letterheadFax");

        if (subject == null) subject = "";
        String curField = "";
        while (paramNamesE.hasMoreElements()) {
            curField = paramNamesE.nextElement();
            // CSRFGuard adds its session token to the posted form. It is not a field of the eForm,
            // and every save stored it as a value row in the patient's record (#6909).
            if (curField.equalsIgnoreCase(PARENT_AJAX_ID)
                    || curField.equals(EFormSubmissionGuard.PARAMETER)
                    || curField.equals("CSRF-TOKEN")) {
                continue;
            }

            /*
             * Remove these parameters from the request after the imagePathPlaceHolders variable is set.
             * These values do not need to be saved into the eform_values table.
             */
            if (curField.equalsIgnoreCase("carlos-image-link")
                    || curField.equals(EFormDataUriCarrier.PARAMETER)
                    || curField.equals(EFormDataUriCarrier.NONCE_PARAMETER)
                    || curField.equals(EFormProseCarrier.PARAMETER)
                    || curField.equals(EFormProseCarrier.NONCE_PARAMETER)
                    || curField.equals(EFormChoiceState.PARAMETER)) {
                continue;
            }

            // Explicitly submitted empty values clear template defaults; absence remains distinct. For
            // boxes and lists, which post nothing when empty, the choice state says which were cleared.
            if (request.getParameter(curField) != null) {
                paramNames.add(curField);
                paramValues.add(request.getParameter(curField));
                // paramValues holds one value per field, which is what the value rows and the
                // chart templates use. A <select multiple> submits one value per chosen option
                // under the same name; keep them all for the rendered form only.
                String[] submitted = request.getParameterValues(curField);
                if (submitted != null && submitted.length > 1) {
                    submittedValues.put(curField, List.of(submitted));
                }
            }

        }

        // Before anything reads paramValues: the stored values, the rendered form and the template's
        // chart writes must all see the signature itself, never the reference the page left behind.
        try {
            EFormDataUriCarrier.restore(paramValues, carriedDataUris, carriedDataUriNonce);
        } catch (EFormDataUriCarrier.InvalidCarriedValueException e) {
            // Nothing is stored yet, so the claim stays retryable. The reason names the failed rule
            // only; the value is a signature and is never logged. Answered directly, not through the
            // error result: efmshowform_data.jsp renders a SAVED eForm and fails without an fdid.
            logger.warn("Rejected eForm submission: {}", e.getMessage());
            return answerPlainText(response, HttpServletResponse.SC_BAD_REQUEST, messages.text("eform.submitDataUriRefused"));
        }

        // Restore carried prose after data URIs so carried prose can never forge a data-URI reference
        // and structural parameters read above can never be influenced by it.
        try {
            EFormProseCarrier.restore(paramNames, paramValues, submittedValues, carriedProse, carriedProseNonce);
        } catch (EFormProseCarrier.InvalidCarriedProseException e) {
            logger.warn("Rejected eForm submission: {}", e.getMessage());
            return answerPlainText(response, HttpServletResponse.SC_BAD_REQUEST, messages.text("eform.submitProseRefused"));
        }

        int letterIndex = paramNames.indexOf("Letter");
        if (letterIndex >= 0) {
            paramValues.set(letterIndex, withRelativePictureAddresses(request, paramValues.get(letterIndex)));
        }

        EFormChoiceState shownChoices;
        try {
            shownChoices = EFormChoiceState.read(postedChoiceState);
        } catch (EFormChoiceState.InvalidChoiceStateException e) {
            logger.warn("Rejected eForm submission: {}", e.getMessage());
            return answerPlainText(response, HttpServletResponse.SC_BAD_REQUEST, messages.text("eform.submitProseRefused"));
        }

        // A pad stores one local signature reference. Validate the restored field before any template writes.
        int signatureIndex = paramNames.indexOf("signatureValue");
        if (signatureIndex >= 0) {
            String value = paramValues.get(signatureIndex);
            if (submittedValues.containsKey("signatureValue")
                    || (value != null && !value.isBlank() && !isLocalSignatureReference(value, request.getContextPath()))) {
                return answerPlainText(response,
                        HttpServletResponse.SC_BAD_REQUEST, messages.text("eform.submitDataUriRefused"));
            }
        }

        EForm curForm = new EForm(fid, demographicNo, providerNo);
        int signerIndex = paramNames.indexOf(EFormStampSigner.FIELD);
        if (signerIndex >= 0) {
            if (submittedValues.getOrDefault(EFormStampSigner.FIELD, List.of()).stream().distinct().count() > 1) {
                throw new SecurityException("Ambiguous eForm signature stamp");
            }
            curForm.setStampSigner(verifiedSigner(paramValues.get(signerIndex), providerNo, claim.copySource(),
                    formId, patientId));
        }
        curForm.setContextPath(request.getContextPath());
		curForm.setRealPath(request.getServletContext().getRealPath(File.separator));
		curForm.setImagePath(request.getContextPath());
        String validatedTemplateFileName;
        try {
            validatedTemplateFileName = validateTemplateFileName(curForm.getFormFileName());
        } catch (FileValidationException e) {
            // Refused before anything is stored, so the status must say so, not only the page. A
            // scripted save (the OSCAR 19 Rourke 2014 Sign & Save) posts in the background and takes
            // any 2xx answer as a completed save, then moves on to the next form; if that form is
            // not installed, its notice tells the clinician the save is safe. The stored template's
            // file name is the server's problem, not the request's, hence 500 rather than 400.
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            request.setAttribute(ERROR_ATTRIBUTE, "true");
            request.setAttribute(ERROR_MESSAGE_ATTRIBUTE, getInvalidFilenameMessage(request));
            logger.warn("Rejected invalid eForm template filename");
            return ERROR;
        }
        if (validatedTemplateFileName != null && !validatedTemplateFileName.isEmpty()) {
            curForm.setFormFileName(validatedTemplateFileName);
        }

        //add eform_link value from session attribute
        ArrayList<String> openerNames = curForm.getOpenerNames();
        ArrayList<String> openerValues = new ArrayList<String>();
        Map<String, String> usedOpenerValues = new LinkedHashMap<>();
        for (String name : openerNames) {
            String lnk = providerNo + "_" + demographicNo + "_" + fid + "_" + name;
            // Validate constructed key before session access (CWE-501 read-path)
            if (validateEformLink(lnk) == null) {
                openerValues.add(null);
                continue;
            }
            String val = (String) se.getAttribute(lnk); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- key is validated by validateEformLink()
            openerValues.add(val);
            if (val != null) usedOpenerValues.put(lnk, val);
        }

        curForm.setFormSubject(subject);
        // OPR-2017 v1.55 changes only the subject on Save Draft. A signed record posts
        // its hidden Yes again (#7405). Clear it before rendering and storing the new copy.
        if ("Draft copy".equals(subject)) {
            int signed = paramNames.indexOf("frm_signSaved");
            if (signed >= 0 && curForm.isOntarioPerinatalRecord()) {
                paramValues.set(signed, "");
                submittedValues.remove("frm_signSaved");
            }
        }
        curForm.setValues(paramNames, paramValues, submittedValues, shownChoices);
        // Rendering must see explicit clears, while value rows and chart-template substitutions
        // retain the historical nonblank-only contract used by existing eForm consumers.
        for (int i = paramValues.size() - 1; i >= 0; i--) {
            if (paramValues.get(i).trim().isEmpty()) {
                paramNames.remove(i);
                paramValues.remove(i);
            }
        }
        keepTicklerWeeks(request, curForm);
        if (!openerNames.isEmpty()) curForm.setOpenerValues(openerNames, openerValues);
        if (eform_link != null) curForm.setEformLink(eform_link);
        curForm.setAction();
        curForm.setNowDateTime();
        /*
         * Part 2 of "counter hack for a hack" initialized in Javascript file
         * eform_floating_toolbar.js
         * Grab the image path placeholders from the form submission and then
         * feed them into the EForm object.
         * Doing this ensures the image links get saved correctly into the HTML
         * of the eform_data database table.
         */
        try {
            curForm.addImagePathPlaceholders(imagePathPlaceHolders);
        } catch (Exception e) {
            logger.error("Unable to process eForm image placeholders ({})", e.getClass().getSimpleName());
        }

        String fdid;
        try {
            List<EFormMeasurement> readings = printPreviewOnly ? List.of()
                    : EFormMeasurement.changes(claim.measurements(), paramNames, paramValues, submittedValues);
            // Patient record access was checked at entry. Both measurement privileges are additional.
            if (!readings.isEmpty() && (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", null)
                    || !securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", demographicNo))) {
                return answerPlainText(response, HttpServletResponse.SC_FORBIDDEN, messages.text("eform.measurementDenied"));
            }
            fdid = new org.springframework.transaction.support.TransactionTemplate(
                    platformTransactionManager).execute(tx -> {
                claim.storageStarted();
                for (EFormMeasurement reading : readings) {
                    reading.persist(patientId, providerNo);
                }
                var retained = documentAttachmentManager.prepareLabCopy(loggedInInfo, claim.copySource(),
                        patientId, formId, attachedLabs);
                consumeOpenersOnCommit(se, usedOpenerValues);
                int savedFdid = eformDataManager.saveEformData(loggedInInfo, curForm);
                retained.forEach(marker -> marker.copyTo(savedFdid));
                EFormUtil.addEFormValues(paramNames, paramValues, savedFdid, formId, patientId);
                attachToEForm(loggedInInfo, attachedEForms, attachedDocuments, attachedLabs, attachedHRMDocuments,
                        attachedForms, savedFdid, patientId, providerNo);
                return Integer.toString(savedFdid);
            });
        } catch (EFormMeasurement.InvalidReading e) {
            if (!claim.canRetry()) throw e;
            return answerPlainText(response, HttpServletResponse.SC_BAD_REQUEST,
                    messages.text("eform.measurementInvalid", e.getMessage()));
        } catch (IllegalArgumentException e) {
            if (!claim.canRetry()) throw e;
            if (e instanceof DocumentAttachmentManager.UnresolvedFormLinksException) {
                return answerConflict(response, "The eForm was not saved. Reload and review the attached forms. "
                        + "If a form is still unavailable, ask your administrator to restore its report.");
            }
            if (e instanceof DocumentAttachmentManager.AmbiguousLabLinksException) {
                return answerConflict(response, "The eForm was not saved. "
                        + DocumentAttachmentManager.AmbiguousLabLinksException.REVIEW_MESSAGE);
            }
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            request.setAttribute(ERROR_ATTRIBUTE, "true");
            request.setAttribute(ERROR_MESSAGE_ATTRIBUTE, "The eForm was not saved. Reload and confirm the attachment selections.");
            return ERROR;
        } catch (SecurityException e) {
            if (!claim.canRetry()) throw e;
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            request.setAttribute(ERROR_ATTRIBUTE, "true");
            request.setAttribute(ERROR_MESSAGE_ATTRIBUTE,
                    "The eForm was not saved because you do not have permission to use one or more selected attachments.");
            return ERROR;
        }

        if (printPreviewOnly) claim.previewStored(Integer.parseInt(fdid));

        //post fdid to {eform_link} attribute
        if (eform_link != null) {
            // The link names the opener (providerNo_demographicNo_openerFid_buttonName), not this eForm,
            // so it is matched against the links this session issued to opener buttons that open this
            // eForm, for this provider and patient.
            if (EFormOpenerLinks.wasIssued(se, eform_link, providerNo, demographicNo, fid)) {
                se.setAttribute(eform_link, fdid); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): fdid is Integer.parseInt-validated queue document ID; key validated by validateEformLink() and EFormOpenerLinks.wasIssued()
            } else {
                logger.warn("Invalid eform_link rejected");
            }
        }

        request.setAttribute("fdid", fdid);
        request.setAttribute("demographicId", demographicNo);

        // The form is saved. Every way of sending it below can still stop half way, so the reminder
        // its page promises comes first. The PDF preview is not yet a submission: it creates none, but the
        // page goes on from the form stored for it, so a reminder that is already waiting must know that form.
        if (promisesTickler(request, curForm) && (!printPreviewOnly || claim.copySource() != null)) {
            setPromisedTickler(request, loggedInInfo, curForm, claim.copySource(), patientId, Integer.parseInt(fdid),
                    printPreviewOnly);
        }

        // Runs BEFORE the saveAsEdoc block below, and that ordering is the whole point.
        //
        // This is the eForm's template write: the CPP and encounter notes (EncounterNote,
        // SocHistory, FamHistory, MedHistory, OngoingConcerns, RiskFactors, Reminders, OMeds)
        // plus any template-declared document, prevention, message, tickler or consult request.
        // It used to sit in the final `else` of the workflow chain below, which the eDoc branch's
        // approval return jumped straight over — so an eForm saved as an eDoc, refused by the
        // completeness gate and then approved by the clinician, created the eDoc, reported
        // success, auto-closed, and left the chart notes permanently unwritten. Nothing re-runs
        // them: writeEformTemplate assigns a fresh UUID and persists unconditionally, so it is
        // not idempotent and a later retry would duplicate rather than reconcile.
        //
        // The condition reproduces that `else` — fax, download and email each return before
        // reaching it, and each has its own reason not to write the template. Hoisting this
        // WITHOUT the condition would run it on those paths too and duplicate every note, which
        // is a worse defect than the one being fixed here.
        //
        // The printControl.js buttons are the exception. Until the alias above, "PDF" and
        // "Submit & PDF" reached this block as a plain save (their print flag never arrived),
        // so a generated eForm's chart notes, ticklers, preventions and consults were created.
        // "Submit & PDF" is still a submission and keeps that behaviour; only the "PDF" preview
        // (skipSave=true) skips it, matching what its label promises.
        if (!fax && !isEmailEForm && (!isDownloadEForm || submitAndPdf)) {
            followOnStep = FollowOnStep.CHART_ENTRIES;
            //write template message to echart
            String program_no = new EctProgram(se).getProgram(providerNo);
            String path = Objects.toString(request.getContextPath(), "");

            EFormUtil.writeEformTemplate(loggedInInfo, paramNames, paramValues, curForm, fdid, program_no, path);
            followOnStep = FollowOnStep.FOLLOW_ON;
        }

        if (saveAsEdoc) {
            // A RuntimeException here (moveDocument refuses a user without _edoc x) reaches
            // execute()'s catch, which reports this step by name rather than as a replay (#4424).
            followOnStep = FollowOnStep.ADD_TO_DOCUMENTS;
            try {
                documentAttachmentManager.saveEFormAsEDoc(request, response);
            } catch (EformContentUnavailableException e) {
                // Subclass before superclass, same as the download branch: swallowed by the
                // general handler this was a dead end with no way to review and proceed.
                return offerEDocApproval(request,
                        loggedInInfo, e, (String) request.getAttribute("fdid"), demographicNo);
            } catch (PDFGenerationException e) {
                if (e.isRetryable()) {
                    return offerSavedRenderCapacity(request, response,
                            loggedInInfo, (String) request.getAttribute("fdid"),
                            demographicNo, EFormRenderApprovalService.Operation.EDOC, true);
                }
                setPdfError(request, EFormRenderMessage.EDOC_FAILURE.text(request), e);
                return "error";
            }
            followOnStep = FollowOnStep.FOLLOW_ON;
        }

        if (fax) {
            followOnStep = FollowOnStep.FAX;
            prepareFaxHandoff(request, response, fdid, demographicNo, recipient, recipientFaxNumber, letterheadFax);
            return request.getAttribute(WARNING_MESSAGE_ATTRIBUTE) == null ? "faxPreparation" : FOLLOW_UP_NOTICE;
        } else if (isDownloadEForm) {
            followOnStep = FollowOnStep.DOWNLOAD;
            /*
             * For now, this download code is added here and will be moved to the appropriate place after refactoring is done.
             */
            String fileName = generateFileName(loggedInInfo, patientId);
            String pdfBase64 = "";
            try {
                EformDataManager.EformPdfRender rendered = documentAttachmentManager
                        .renderEFormPacketWithCompleteness(request, response, null);
                pdfBase64 = documentAttachmentManager.convertPDFToBase64(rendered.path());
                // Advisory conditions deliver the PDF rather than blocking it, so the reader
                // must still be told the render reported something. Count only: console and
                // dialog text are form-authored and can carry PHI.
                request.setAttribute("advisoryIssues", rendered.completeness().advisoryIssueCount());
            } catch (EformContentUnavailableException e) {
                // MUST precede the PDFGenerationException catch below: this is a subclass, and
                // being swallowed by the general handler is exactly why an incomplete download
                // was a dead end with no way for the clinician to review the omissions and
                // decide. Mirrors the fax path.
                return offerDownloadApproval(request, loggedInInfo, e, fdid, demographicNo, submitAndPdf);
            } catch (PDFGenerationException e) {
                if (e.isRetryable()) {
                    return offerSavedRenderCapacity(request, response, loggedInInfo, fdid, demographicNo,
                            EFormRenderApprovalService.Operation.DOWNLOAD, submitAndPdf);
                }
                setPdfError(request, EFormRenderMessage.DOWNLOAD_FAILURE.text(request), e);
                return "error";
            }

            request.setAttribute("eFormPDF", pdfBase64);
            request.setAttribute("eFormPDFName", fileName);
            request.setAttribute("isDownload", "true");
            flagSubmissionAutoClose(request, submitAndPdf);

            request.setAttribute("fdid", fdid);
            request.setAttribute(PARENT_AJAX_ID, "eforms");

            return "download";
        } else if (isEmailEForm) {
            followOnStep = FollowOnStep.EMAIL;
            EmailAttachmentSettings settings = EmailAttachmentSettings.of(
                request,
                fdid,
                demographicNo,
                attachedEForms,
                attachedDocuments,
                attachedLabs,
                attachedHRMDocuments,
                attachedForms
            );
            String draftKey = addEmailAttachmentsToSession(request, fid, settings);
            if (request.getAttribute(WARNING_MESSAGE_ATTRIBUTE) != null) {
                request.setAttribute("preparedEmailTarget", emailComposePath(request, fid, draftKey));
                response.setHeader("Cache-Control", "no-store");
                return FOLLOW_UP_NOTICE;
            }
            redirectToEmailCompose(request, response, fid, draftKey);
            return NONE;
        }
        // No trailing `else`: the template write it used to hold now runs above, before the
        // saveAsEdoc block, so no early return can skip it.


        return closeWithPdfPreview(request, response, loggedInInfo, demographicNo, fdid);
	}
	
    private String verifiedSigner(String requested, String actor, EFormSubmissionGuard.CopySource source,
                                  int formId, int patientId) {
        if (source == null || requested == null || requested.isBlank() || requested.equals(actor)) {
            return EFormStampSigner.verify(requested, actor, null, null);
        }
        // Only the server-issued submission claim identifies the prior revision.
        var prior = eFormDataDao.find(source.fdid());
        if (prior == null || !Integer.valueOf(formId).equals(prior.getFormId())
                || !Integer.valueOf(patientId).equals(prior.getDemographicId())) {
            throw new SecurityException("Invalid eForm signature source");
        }
        var value = eFormValueDao.findByFormDataIdAndKey(source.fdid(), EFormStampSigner.FIELD);
        String priorValue = value != null && EFormStampSigner.FIELD.equals(value.getVarName()) ? value.getVarValue() : null;
        return EFormStampSigner.verify(requested, actor, prior, priorValue);
    }

    /**
     * Whether the submitted form tells its reader that a tickler will be set. Both of the visual
     * editor's named fields must have been sent, blank or not. The forms of the older generator post their
     * own tickler request, as a form written by hand may do too; a second tickler from here would double
     * theirs.
     */
    private boolean promisesTickler(HttpServletRequest request, EForm savedForm) {
        return request.getParameter(TICKLER_ASSIGNEE_FIELD) != null
                && request.getParameter(TICKLER_PATIENT_FIELD) != null
                && !Objects.toString(savedForm.getFormHtml(), "").contains("/tickler/add");
    }

    /**
     * Creates the tickler the form promises, or for a preview keeps the one already waiting. The eForm is
     * already saved, and its fax or PDF must not wait for this step, so a tickler that cannot be created
     * becomes a warning rather than a failure.
     */
    private void setPromisedTickler(HttpServletRequest request, LoggedInInfo loggedInInfo, EForm savedForm,
                                    EFormSubmissionGuard.CopySource source, int patientId, int fdid,
                                    boolean previewOnly) {
        try {
            String subject = savedForm.getFormSubject();
            String message = MessageFormat.format(EFormRenderMessage.FOLLOW_UP_TICKLER.text(request),
                    subject == null || subject.isBlank() ? savedForm.getFormName() : subject.trim(),
                    LocalDate.now(ZoneId.systemDefault()).toString());
            var followUp = new EFormFollowUpTicklerService.FollowUp(patientId, fdid,
                    source == null ? null : source.fdid(), ticklerWeeks(request), message);
            if (previewOnly) {
                eFormFollowUpTicklerService.keepPendingTickler(loggedInInfo, followUp);
            } else if (eFormFollowUpTicklerService.ensureTickler(loggedInInfo, followUp) == EFormFollowUpTicklerService.Outcome.NO_PROVIDER) {
                addWarning(request, EFormRenderMessage.FOLLOW_UP_NO_PROVIDER.text(request));
            }
        } catch (RuntimeException e) {
            // Types and code locations only: clinical code can carry patient values in its messages.
            logger.error("eForm follow-up tickler was not set:{}", LogSafe.exceptionTrace(e));
            if (!previewOnly) {
                addWarning(request, EFormRenderMessage.FOLLOW_UP_NOT_CREATED.text(request));
            }
        }
    }

    /**
     * Keeps the weeks that were sent in the stored form. Its PDF must not state another day than the tickler,
     * and the page after the save is drawn from it: with the template's number, sending that page again
     * would ask for a second tickler.
     */
    private void keepTicklerWeeks(HttpServletRequest request, EForm form) {
        String weeks = request.getParameter(TICKLER_WEEKS_FIELD);
        if (weeks != null && promisesTickler(request, form)) {
            form.setTicklerWeeks(weeks.isBlank() ? String.valueOf(DEFAULT_TICKLER_WEEKS) : weeks.trim());
        }
    }

    /** The weeks the clinician chose. A number that cannot be meant is refused, never replaced by a guess. */
    private int ticklerWeeks(HttpServletRequest request) {
        String weeks = request.getParameter(TICKLER_WEEKS_FIELD);
        if (weeks == null || weeks.isBlank()) {
            return DEFAULT_TICKLER_WEEKS;
        }
        int chosen = Integer.parseInt(weeks.trim());
        if (chosen < 0 || chosen > MAX_TICKLER_WEEKS) {
            throw new IllegalArgumentException("Tickler weeks out of range");
        }
        return chosen;
    }

    /** Keeps opener input available after rollback, without deleting a newer value from another window. */
    private static void consumeOpenersOnCommit(HttpSession session, Map<String, String> usedValues) {
        if (usedValues.isEmpty()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != TransactionSynchronization.STATUS_COMMITTED) return;
                synchronized (WebUtils.getSessionMutex(session)) {
                    for (Map.Entry<String, String> used : usedValues.entrySet()) {
                        // Keys were validated before capture; only the value actually saved is consumed.
                        if (Objects.equals(used.getValue(), session.getAttribute(used.getKey()))) {
                            session.removeAttribute(used.getKey());
                        }
                    }
                }
            }
        });
    }

    /** Prepares a narrow POST handoff only after the original protected eForm save. */
    private void prepareFaxHandoff(HttpServletRequest request, HttpServletResponse response,
            String fdid, String demographicNo, String recipient, String recipientFaxNumber, String letterheadFax) {
        StringBuilder faxForward = new StringBuilder(request.getContextPath()).append("/fax/faxAction");
        faxForward.append("?method=").append("prepareFax");
        faxForward.append("&transactionId=").append(URLEncoder.encode(fdid, StandardCharsets.UTF_8));
        faxForward.append("&transactionType=").append(URLEncoder.encode(TransactionType.EFORM.name(), StandardCharsets.UTF_8));
        faxForward.append("&demographicNo=").append(URLEncoder.encode(demographicNo, StandardCharsets.UTF_8));

        if (recipient != null && !recipient.isEmpty()) {
            faxForward.append("&recipient=").append(URLEncoder.encode(recipient, StandardCharsets.UTF_8));
        }
        if (recipientFaxNumber != null && !recipientFaxNumber.isEmpty()) {
            faxForward.append("&recipientFaxNumber=").append(URLEncoder.encode(recipientFaxNumber, StandardCharsets.UTF_8));
        }
        if (letterheadFax != null && !letterheadFax.isEmpty()) {
            faxForward.append("&letterheadFax=").append(URLEncoder.encode(letterheadFax, StandardCharsets.UTF_8));
        }
        // Do not replay the saved form body with a 307: signatures and rich text have
        // save-route-specific WAF allowances and are not inputs to fax preparation.
        request.setAttribute("preparedFaxTarget", faxForward.toString());
        response.setHeader("Cache-Control", "no-store");
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin email compose path built from the current context path with an encoded eForm id.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin email compose path built from the current context path with an encoded eForm id")
    private void redirectToEmailCompose(HttpServletRequest request, HttpServletResponse response,
            String fid, String draftKey) {
        try {
            response.sendRedirect(emailComposePath(request, fid, draftKey));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private String emailComposePath(HttpServletRequest request, String fid, String draftKey) {
        return request.getContextPath() + "/email/emailComposeAction?method=prepareComposeEFormMailer&fid="
                + SafeEncode.forUriComponent(fid) + "&" + EmailComposeStaging.DRAFT_PARAMETER + "="
                + SafeEncode.forUriComponent(draftKey);
    }

	private String generateFileName(LoggedInInfo loggedInInfo, int demographicNo) {
		// Null-tolerant: getDemographicFormattedName returns null when the demographic row is
		// missing, and this runs after the eForm has already been saved and rendered — an NPE here
		// would discard a completed save over a filename.
		String formattedName = demographicManager.getDemographicFormattedName(loggedInInfo, demographicNo);
		String demographicLastName = formattedName == null || formattedName.isBlank()
				? "eform"
				: formattedName.split(", ")[0];

        Date currentDate = new Date();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy_MM_dd");
        String formattedDate = dateFormat.format(currentDate);

        return formattedDate + "_" + demographicLastName + ".pdf";
    }

    String closeWithPdfPreview(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, String demographicNo, String fdid) {
        String pdfBase64 = "";
        try {
            Path eFormPdfPath = documentAttachmentManager.renderEFormWithAttachments(request, response);
            if (eFormPdfPath == null) {
                throw new PDFGenerationException("eForm PDF preview path was not generated");
            }
            pdfBase64 = documentAttachmentManager.convertPDFToBase64(eFormPdfPath);
        } catch (Exception e) {
            setPdfWarning(request, EFormRenderMessage.PREVIEW_NOT_GENERATED.text(request), e);
        }

        request.setAttribute("eFormPDF", pdfBase64);
        request.setAttribute("eFormPDFName", buildPdfPreviewName(loggedInInfo, demographicNo));
        request.setAttribute("isSuccess_Autoclose", "true");
        request.setAttribute("fdid", fdid);
        request.setAttribute(PARENT_AJAX_ID, "eforms");
        return "close";
    }

    private String buildPdfPreviewName(LoggedInInfo loggedInInfo, String demographicNo) {
        try {
            return generateFileName(loggedInInfo, Integer.parseInt(demographicNo));
        } catch (RuntimeException e) {
            logger.warn("Using a generic eForm PDF preview filename ({})", e.getClass().getSimpleName());
            return new SimpleDateFormat("yyyy_MM_dd").format(new Date()) + PDF_PREVIEW_FALLBACK_SUFFIX;
        }
    }

    /**
     * Marks the download result page for auto-close when the download was a "Submit & PDF"
     * submission (the {@code print} flag without {@code skipSave}).
     *
     * <p>A submission closes its window once the result page has started the download and shown
     * the saved alert, exactly as the floating toolbar does after a plain Submit.
     * {@code printControl.js} used to do this with a blind 3 s timer that could fire before the
     * server-rendered PDF arrived. The "PDF" preview and the toolbar's own Download PDF keep the
     * window open, so they pass {@code false}.</p>
     */
    private void flagSubmissionAutoClose(HttpServletRequest request, boolean submission) {
        if (submission) {
            request.setAttribute("isSuccess_Autoclose", "true");
        }
    }

    /**
     * Offers the clinician an exact, one-time approval for a download the completeness gate refused.
     *
     * <p>Mirrors the fax path. The retry deliberately targets {@code eform/downloadEFormPdf} rather
     * than resubmitting this action: the eForm is already saved and its submission identity is
     * consumed. Only rendering failed. A render-only retry also avoids placing the clinical form
     * fields in the approval page as hidden inputs.</p>
     *
     * <p>Every category the report carries is surfaced. The approval digest binds to the complete
     * issue set, so a category the clinician was never shown is one they cannot meaningfully have
     * approved.</p>
     *
     * @param autoClose whether the refused download was a "Submit & PDF" submission. The approval
     *     page posts to a render-only route, so the intent has to travel with it: without this the
     *     approved download would arrive without the auto-close the submission promised.
     */
    private String offerDownloadApproval(HttpServletRequest request,
            LoggedInInfo loggedInInfo, EformContentUnavailableException e,
            String fdid, String demographicNo, boolean autoClose) {
        String result = offerRenderApproval(request, loggedInInfo, e, fdid, demographicNo,
                EFormRenderApprovalService.Operation.DOWNLOAD, EFormRenderMessage.NOT_DOWNLOADED.text(request),
                "eform/downloadEFormPdf", "eform.renderMissingContent.btnApproveAndDownload");
        if (autoClose && "missingContent".equals(result)) {
            request.setAttribute("approvalAutoClose", "true");
        }
        return result;
    }

    /**
     * Offers the clinician an exact, one-time approval for a render the completeness gate refused.
     *
     * <p>Shared by the download and save-as-eDoc paths. The retry always targets a render-only or
     * archive-only route rather than resubmitting this action. The eForm is already saved and its
     * submission identity is consumed; only rendering failed. The approval page therefore does
     * not need to carry the clinical form fields as hidden inputs.</p>
     *
     * <p>Every category the report carries is published. The approval digest binds to the complete
     * issue set, so a category the clinician was never shown is one they cannot meaningfully have
     * approved — which is also why the page listing them exists once rather than per path.</p>
     */
    private String offerRenderApproval(HttpServletRequest request,
            LoggedInInfo loggedInInfo, EformContentUnavailableException e,
            String fdid, String demographicNo, EFormRenderApprovalService.Operation operation,
            String message, String approvalAction, String approvalButtonLabelKey) {
        logger.warn("eForm render incomplete: offering exact-issue approval (operation={} issues={})",
                operation, e.getIssueCount());
        int requestFdid;
        try {
            requestFdid = Integer.parseInt(fdid);
        } catch (NumberFormatException | NullPointerException parseFailure) {
            // This helper is shared by the download and the save-as-eDoc paths, so the fallback
            // has to follow the operation. It used to be hardcoded to the download wording, which
            // told a clinician who had clicked "Add to documents" that the eForm "could not be
            // downloaded" -- naming an action they never took and leaving them unsure whether the
            // document had been filed.
            setPdfError(request, (operation == EFormRenderApprovalService.Operation.EDOC
                    ? EFormRenderMessage.EDOC_FAILURE
                    : EFormRenderMessage.DOWNLOAD_FAILURE).text(request), e);
            return "error";
        }
        // efmfid: the template this submission was made from (read the same way the save path reads it).
        return EFormSavedRenderResponse.missing(request, approvalService, loggedInInfo, e,
                requestFdid, demographicNo, request.getParameter(FORM_ID_PARAMETER), operation, null, false,
                message, approvalAction, approvalButtonLabelKey);
    }

    private String offerSavedRenderCapacity(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo user, String fdid, String patient,
            EFormRenderApprovalService.Operation operation, boolean autoClose) {
        return EFormSavedRenderResponse.busy(request, response,
                approvalService, user, Integer.parseInt(fdid),
                patient, operation, null, autoClose);
    }

    /** Offers approval for an eForm the completeness gate refused to archive as an eDoc. */
    private String offerEDocApproval(HttpServletRequest request,
            LoggedInInfo loggedInInfo, EformContentUnavailableException e,
            String fdid, String demographicNo) {
        String result = offerRenderApproval(request, loggedInInfo, e, fdid, demographicNo,
                EFormRenderApprovalService.Operation.EDOC,
                EFormRenderMessage.NOT_ADDED_TO_DOCUMENTS.text(request),
                "eform/saveEFormAsEDoc", "eform.renderMissingContent.btnApproveAndAddToDocuments");
        return result;
    }

    /** The eForm page shows the message in an alert; callers pass bundle text in the page's language (#6162). */
    private void setPdfError(HttpServletRequest request, String message, Exception e) {
        logger.error("eForm PDF preparation failed ({})", e.getClass().getSimpleName());
        request.setAttribute(ERROR_ATTRIBUTE, "true");
        request.setAttribute(ERROR_MESSAGE_ATTRIBUTE, EFormRenderMessage.withOverflowAdvice(request, message, e));
    }

    private void setPdfWarning(HttpServletRequest request, String message, Exception e) {
        logger.warn("eForm PDF preview unavailable ({})", e.getClass().getSimpleName());
        addWarning(request, EFormRenderMessage.withOverflowAdvice(request, message, e));
    }

    /** The pages after a save have room for one warning, so a second one joins the first. */
    private void addWarning(HttpServletRequest request, String message) {
        Object earlier = request.getAttribute(WARNING_MESSAGE_ATTRIBUTE);
        request.setAttribute(WARNING_MESSAGE_ATTRIBUTE, earlier == null ? message : earlier + " " + message);
    }

    private String getInvalidFilenameMessage(HttpServletRequest request) {
        try {
            return ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString(INVALID_FILENAME_MESSAGE_KEY);
        } catch (MissingResourceException e) {
            return "Invalid filename";
        }
    }

    /**
     * Stages one immutable email draft in the session, under its own one-time key, for use after
     * the redirect (#4101). Session attributes survive redirects, unlike request attributes; the key
     * ties the redirect to this draft, so two windows saving close together each open their own.
     *
     * <p>All boolean values are pre-validated via {@code "true".equals()} in
     * {@link EmailAttachmentSettings#of}. String values (email fields) are sanitized
     * via {@link EmailAttachmentSettings#of} before storage.</p>
     *
     * @param request HTTP request
     * @param fid saved eForm template identifier, kept with the draft
     * @param settings EmailAttachmentSettings containing all attachment configuration
     * @return the draft's one-time key, for the redirect
     */
    private String addEmailAttachmentsToSession(HttpServletRequest request, String fid, EmailAttachmentSettings settings) {
        // Publish the template, patient, message and selections together; separate session writes
        // can mix two patients when saves overlap. The settings own their attachment ID arrays.
        return EmailComposeStaging.stage(request.getSession(), fid, settings);
    }

    /**
     * Stores email attachment data in request attributes.
     * Used for non-redirect scenarios where request scope is sufficient.
     *
     * @param request HTTP request
     * @param settings EmailAttachmentSettings containing all attachment configuration
     */
    private void addEmailAttachments(HttpServletRequest request, EmailAttachmentSettings settings) {
        request.setAttribute("deleteEFormAfterEmail", settings.deleteEFormAfterEmail());
        request.setAttribute("isEmailEncrypted", settings.isEmailEncrypted());
        request.setAttribute("isEmailAttachmentEncrypted", settings.isEmailAttachmentEncrypted());
        request.setAttribute("isEmailAutoSend", settings.isEmailAutoSend());
        request.setAttribute("openEFormAfterEmail", settings.openAfterEmail());
        request.setAttribute("attachEFormItSelf", settings.attachEFormItSelf());
        request.setAttribute("fdid", settings.fdid());
        request.setAttribute("demographicId", settings.demographicNo());
        request.setAttribute("attachedEForms", settings.attachedEForms());
        request.setAttribute("attachedDocuments", settings.attachedDocuments());
        request.setAttribute("attachedLabs", settings.attachedLabs());
        request.setAttribute("attachedHRMDocuments", settings.attachedHRMDocuments());
        request.setAttribute("attachedForms", settings.attachedForms());
        request.setAttribute("emailPDFPassword", settings.emailPDFPassword());
        request.setAttribute("emailPDFPasswordClue", settings.emailPDFPasswordClue());
        request.setAttribute("senderEmail", settings.senderEmail());
        request.setAttribute("subjectEmail", settings.subjectEmail());
        request.setAttribute("bodyEmail", settings.bodyEmail());
        request.setAttribute("encryptedMessageEmail", settings.encryptedMessageEmail());
        request.setAttribute("emailPatientChartOption", settings.emailPatientChartOption());
    }

    private void attachToEForm(LoggedInInfo loggedInInfo, String[] attachedEForms, String[] attachedDocuments, String[] attachedLabs, String[] attachedHRMDocuments, String[] attachedForms, int fdid, int patientId, String providerNo) {
        new org.springframework.transaction.support.TransactionTemplate(
                platformTransactionManager).executeWithoutResult(tx -> {
            documentAttachmentManager.attachToEForm(loggedInInfo, DocumentType.DOC, attachedDocuments, providerNo, fdid, patientId);
            documentAttachmentManager.attachToEForm(loggedInInfo, DocumentType.LAB, attachedLabs, providerNo, fdid, patientId);
            documentAttachmentManager.attachToEForm(loggedInInfo, DocumentType.FORM, attachedForms, providerNo, fdid, patientId);
            documentAttachmentManager.attachToEForm(loggedInInfo, DocumentType.EFORM, attachedEForms, providerNo, fdid, patientId);
            documentAttachmentManager.attachToEForm(loggedInInfo, DocumentType.HRM, attachedHRMDocuments, providerNo, fdid, patientId);
        });
    }

}
