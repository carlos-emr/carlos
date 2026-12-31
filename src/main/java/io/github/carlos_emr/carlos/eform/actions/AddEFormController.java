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

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormMeasurement;
import io.github.carlos_emr.carlos.eform.EFormOpenerLinks;
import io.github.carlos_emr.carlos.eform.EFormSubmission;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.CopySource;
import io.github.carlos_emr.carlos.eform.actions.EFormResultPageComposer.StoredEForm;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService;
import io.github.carlos_emr.carlos.eform.service.EFormSubmissionService;
import io.github.carlos_emr.carlos.eform.service.EFormSubmissionService.FilledEForm;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Stores a filled-in eForm and takes the next step that the user has chosen with it: into the chart, to the documents, to
 * the fax, as a download or into an email.
 *
 * <p>The page sends each rendering once ({@link EFormSubmissionGuard}). Until the form is stored, a refusal gives the
 * rendering back and answers with a text, because there is no stored form to show yet. After that nothing may be repeated:
 * the entries in the chart would be there twice.</p>
 */
@Controller
public class AddEFormController {

    private static final String PATIENT = "efmdemographic_no";
    private static final String FORM = "efmfid";
    private static final String LINK = "eform_link";
    private static final String FOLLOW_UP_NOTICE = "eform/EFormFollowUpNotice";
    private static final String NOT_STORABLE = "eForm submission refused before it was stored: {}";
    private static final Logger logger = MiscUtils.getLogger();

    /** What is being done with a stored form, by the name that the user reads if it fails there (#4424). */
    enum FollowOnStep {
        /** Work without a name of its own. */
        FOLLOW_ON("eform.submitStep.followOn"),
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

    /** One save on its way, for the methods below. */
    private static final class Save {
        private final HttpServletRequest request;
        private final HttpServletResponse response;
        private final LoggedInInfo user;
        private final PageMessages messages;
        private final EFormSubmissionGuard.Claim claim;
        private FollowOnStep step = FollowOnStep.FOLLOW_ON;

        private Save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, PageMessages messages,
                EFormSubmissionGuard.Claim claim) {
            this.request = request;
            this.response = response;
            this.user = user;
            this.messages = messages;
            this.claim = claim;
        }

        private String refuse(HttpStatus status, String messageKey) {
            return answer(response, status, messages.text(messageKey));
        }
    }

    private final SecurityInfoManager security;
    private final EFormSubmissionService submissions;
    private final EFormFollowUpTicklerService ticklers;
    private final EFormResultPageComposer results;

    public AddEFormController(SecurityInfoManager security, EFormSubmissionService submissions,
            EFormFollowUpTicklerService ticklers, EFormResultPageComposer results) {
        this.security = security;
        this.submissions = submissions;
        this.ticklers = ticklers;
        this.results = results;
    }

    @PostMapping("/eform/addEForm")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, PageMessages messages) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter(PATIENT));
        if (patient == null) {
            return answer(response, HttpStatus.BAD_REQUEST, messages.text("eform.submitInvalidIdentity"));
        }
        PatientRecordAccess.require(security, user, patient, "_eform", SecurityInfoManager.WRITE);
        String fid = request.getParameter(FORM);
        EFormSubmissionGuard.Attempt attempt = EFormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(EFormSubmissionGuard.PARAMETER), fid, patient);
        EFormSubmissionGuard.Claim claim = attempt.claim();
        if (claim == null) {
            return answer(response, HttpStatus.CONFLICT,
                    messages.text(attempt.stale() ? "eform.submitStale" : "eform.submitUnavailable"));
        }
        Save save = new Save(request, response, user, messages, claim);
        try (claim) {
            int formId = NumberUtils.toInt(fid);
            return formId > 0 ? store(save, formId, Integer.parseInt(patient))
                    : save.refuse(HttpStatus.BAD_REQUEST, "eform.submitInvalidIdentity");
        } catch (RuntimeException failure) {
            if (claim.canRetry()) {
                throw failure;
            }
            return unfinished(save, failure);
        }
    }

    /**
     * Answers a save that failed after its storage had begun. The rendering stays used up. A confirmed commit means that the
     * form is stored, and the text names the step that is missing; without one it says that nobody knows (#4424).
     */
    private String unfinished(Save save, RuntimeException failure) {
        boolean stored = save.claim.storageCommitted();
        logger.error("eForm submission did not finish after storage started (saved={}, step={}):{}",
                stored ? "yes" : "unconfirmed", save.step, LogSafe.exceptionTrace(failure));
        if (!stored) {
            return save.refuse(HttpStatus.CONFLICT, "eform.submitOutcomeUnknown");
        }
        String message = save.messages.text("eform.submitSavedStepIncomplete", save.messages.text(save.step.labelKey));
        // This answer replaces the page that would have shown the warning of an earlier step.
        String warning = results.warning(save.request);
        return answer(save.response, HttpStatus.CONFLICT, warning == null ? message : message + "\n\n" + warning);
    }

    private String store(Save save, int formId, int patient) {
        HttpServletRequest request = save.request;
        EFormSubmission submission;
        try {
            submission = EFormSubmission.read(request);
        } catch (EFormSubmission.RefusedException refused) {
            logger.warn(NOT_STORABLE, refused.rule());
            return save.refuse(HttpStatus.BAD_REQUEST, refused.messageKey());
        }
        EFormFollowOnSteps steps = EFormFollowOnSteps.read(request);
        PromisedTickler tickler = PromisedTickler.read(request);
        CopySource source = save.claim.copySource();
        String provider = save.user.getLoggedInProviderNo();
        EForm form = new EForm(String.valueOf(formId), String.valueOf(patient), provider);
        String signer = submission.stampSigner();
        if (signer != null) {
            form.setStampSigner(submissions.verifiedSigner(signer, provider, source, formId, patient));
        }
        try {
            form.setFormFileName(validateTemplateFileName(form.getFormFileName()));
        } catch (FileValidationException _) {
            // The name comes from the library and not from the request, hence 500. It must not be an answer of 2xx: the
            // OSCAR 19 Rourke 2014 form sends in the background and then goes on to its next form.
            logger.warn(NOT_STORABLE, "file name of the template");
            return save.refuse(HttpStatus.INTERNAL_SERVER_ERROR, "dms.error.invalidFilename");
        }
        EFormOpenerLinks.Results linked = EFormOpenerLinks.results(request.getSession(), provider, patient, formId,
                form.getOpenerNames());
        fill(request, form, submission, linked, tickler);

        FilledEForm filled;
        int fdid;
        try {
            List<EFormMeasurement> readings = steps.previewOnly() ? List.of() : EFormMeasurement.changes(
                    save.claim.measurements(), submission.names(), submission.values(), submission.severalValues());
            if (!readings.isEmpty() && !mayMeasure(save.user, patient)) {
                return save.refuse(HttpStatus.FORBIDDEN, "eform.measurementDenied");
            }
            filled = new FilledEForm(form, submission, formId, patient, readings, attachments(request), source);
            fdid = submissions.store(save.user, filled, () -> {
                save.claim.storageStarted();
                linked.consumeOnCommit(request.getSession());
            });
        } catch (EFormMeasurement.InvalidReading | IllegalArgumentException | SecurityException refused) {
            if (!save.claim.canRetry()) {
                throw refused;
            }
            return refusal(save, refused);
        }

        if (steps.previewOnly()) {
            save.claim.previewStored(fdid);
        }
        EFormOpenerLinks.answer(request.getSession(), request.getParameter(LINK), provider, patient, formId, fdid);
        // Before the steps that can stop half way. The preview of a new form promises nothing yet, but a tickler that waits
        // for an earlier form must know that the page goes on from this one.
        if (tickler.isPromisedBy(form) && (!steps.previewOnly() || source != null)) {
            setPromisedTickler(save, filled, tickler, fdid, steps.previewOnly());
        }
        return goOn(save, filled, steps, fdid);
    }

    private static void fill(HttpServletRequest request, EForm form, EFormSubmission submission,
            EFormOpenerLinks.Results linked, PromisedTickler tickler) {
        form.setContextPath(request.getContextPath());
        form.setRealPath(request.getServletContext().getRealPath(File.separator));
        form.setImagePath(request.getContextPath());
        String subject = Objects.toString(request.getParameter("subject"), "");
        form.setFormSubject(subject);
        if ("Draft copy".equals(subject) && form.isOntarioPerinatalRecord()) {
            submission.clearSignedMark();
        }
        submission.fill(form);
        tickler.keepWeeks(form);
        linked.fill(form);
        String link = EFormOpenerLinks.checked(request.getParameter(LINK));
        if (link != null) {
            form.setEformLink(link);
        }
        form.setAction();
        form.setNowDateTime();
        try {
            form.addImagePathPlaceholders(submission.imageLinks());
        } catch (JsonProcessingException | RuntimeException failure) {
            // Only the pictures keep the address that the form had for them.
            logger.error("Unable to read the picture links of an eForm:{}", LogSafe.exceptionTrace(failure));
        }
    }

    static String validateTemplateFileName(String fileName) {
        return StringUtils.isEmpty(fileName) ? fileName : PathValidationUtils.validateFileName(fileName);
    }

    /** Both rights, besides the one for eForms. */
    private boolean mayMeasure(LoggedInInfo user, int patient) {
        return security.hasPrivilege(user, "_measurement", SecurityInfoManager.WRITE, null)
                && security.hasPrivilege(user, "_measurement", SecurityInfoManager.WRITE, String.valueOf(patient));
    }

    private static EFormSubmissionService.Attachments attachments(HttpServletRequest request) {
        return new EFormSubmissionService.Attachments(List.of(sent(request, "docNo")), List.of(sent(request, "labNo")),
                List.of(sent(request, "formNo")), List.of(sent(request, "eFormNo")), List.of(sent(request, "hrmNo")));
    }

    private static String[] sent(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? new String[0] : values;
    }

    /** The form has not been stored, and the same page can send it again. */
    private static String refusal(Save save, RuntimeException refused) {
        return switch (refused) {
            case EFormMeasurement.InvalidReading reading -> answer(save.response, HttpStatus.BAD_REQUEST,
                    save.messages.text("eform.measurementInvalid", reading.type()));
            case DocumentAttachmentManager.UnresolvedFormLinksException _ -> answer(save.response, HttpStatus.CONFLICT,
                    "The eForm was not saved. Reload and review the attached forms. "
                            + "If a form is still unavailable, ask your administrator to restore its report.");
            case DocumentAttachmentManager.AmbiguousLabLinksException _ -> answer(save.response, HttpStatus.CONFLICT,
                    "The eForm was not saved. " + DocumentAttachmentManager.AmbiguousLabLinksException.REVIEW_MESSAGE);
            case SecurityException _ -> answer(save.response, HttpStatus.FORBIDDEN, "The eForm was not saved because you do "
                    + "not have permission to use one or more selected attachments.");
            default -> answer(save.response, HttpStatus.BAD_REQUEST,
                    "The eForm was not saved. Reload and confirm the attachment selections.");
        };
    }

    /** A tickler that cannot be set is a warning, because the form is stored and its fax or PDF must not wait for it. */
    private void setPromisedTickler(Save save, FilledEForm filled, PromisedTickler tickler, int fdid, boolean previewOnly) {
        try {
            String subject = filled.form().getFormSubject();
            String message = MessageFormat.format(EFormRenderMessage.FOLLOW_UP_TICKLER.text(save.request),
                    StringUtils.isBlank(subject) ? filled.form().getFormName() : subject.trim(),
                    LocalDate.now(ZoneId.systemDefault()).toString());
            var followUp = new EFormFollowUpTicklerService.FollowUp(filled.patient(), fdid,
                    filled.source() == null ? null : filled.source().fdid(), tickler.chosenWeeks(), message);
            if (previewOnly) {
                ticklers.keepPendingTickler(save.user, followUp);
            } else if (ticklers.ensureTickler(save.user, followUp) == EFormFollowUpTicklerService.Outcome.NO_PROVIDER) {
                results.warn(save.request, EFormRenderMessage.FOLLOW_UP_NO_PROVIDER.text(save.request));
            }
        } catch (RuntimeException failure) {
            logger.error("eForm follow-up tickler was not set:{}", LogSafe.exceptionTrace(failure));
            if (!previewOnly) {
                results.warn(save.request, EFormRenderMessage.FOLLOW_UP_NOT_CREATED.text(save.request));
            }
        }
    }

    /** The steps after the form is stored. The order matters: a page for the documents ends the save before the others. */
    private String goOn(Save save, FilledEForm filled, EFormFollowOnSteps steps, int fdid) {
        HttpServletRequest request = save.request;
        int patient = filled.patient();
        if (steps.writeIntoTheChart()) {
            save.step = FollowOnStep.CHART_ENTRIES;
            submissions.writeIntoTheChart(save.user, filled, fdid,
                    new EctProgram(request.getSession()).getProgram(save.user.getLoggedInProviderNo()),
                    Objects.toString(request.getContextPath(), ""));
            save.step = FollowOnStep.FOLLOW_ON;
        }
        if (steps.addToDocuments()) {
            save.step = FollowOnStep.ADD_TO_DOCUMENTS;
            String unfiled = results.addToDocuments(request, save.response, save.user,
                    new StoredEForm(fdid, patient, String.valueOf(filled.formId()), null, true));
            if (unfiled != null) {
                return unfiled;
            }
            save.step = FollowOnStep.FOLLOW_ON;
        }
        StoredEForm stored = new StoredEForm(fdid, patient, String.valueOf(filled.formId()), null, steps.submitsWithPdf());
        if (steps.fax()) {
            save.step = FollowOnStep.FAX;
            return prepareFax(save, fdid, patient);
        }
        if (steps.download()) {
            save.step = FollowOnStep.DOWNLOAD;
            return results.download(request, save.response, save.user, stored);
        }
        if (steps.email()) {
            save.step = FollowOnStep.EMAIL;
            return prepareEmail(save, filled, fdid);
        }
        return results.close(request, save.response, save.user, stored);
    }

    /**
     * The page that follows posts to the fax. The form itself is not sent on: only the address of this save has the rules of
     * the firewall for signatures and rich text. A form can bring the recipient with it.
     */
    private String prepareFax(Save save, int fdid, int patient) {
        HttpServletRequest request = save.request;
        request.setAttribute("preparedFaxTarget", request.getContextPath() + LocalAddress.of("/fax/faxAction")
                .with("method", "prepareFax").with("transactionId", fdid)
                .with("transactionType", TransactionType.EFORM.name()).with("demographicNo", patient)
                .withOptional("recipient", request.getParameter("recipient"))
                .withOptional("recipientFaxNumber", request.getParameter("recipientFaxNumber"))
                .withOptional("letterheadFax", request.getParameter("letterheadFax")));
        save.response.setHeader("Cache-Control", "no-store");
        return results.warning(request) == null ? "eform/EFormFaxPreparation" : FOLLOW_UP_NOTICE;
    }

    /** Keeps the draft in the session under a key of its own, so that two windows do not mix their patients (#4101). */
    private String prepareEmail(Save save, FilledEForm filled, int fdid) {
        HttpServletRequest request = save.request;
        String fid = String.valueOf(filled.formId());
        EmailAttachmentSettings settings = EmailAttachmentSettings.of(request, String.valueOf(fdid),
                String.valueOf(filled.patient()), sent(request, "eFormNo"), sent(request, "docNo"), sent(request, "labNo"),
                sent(request, "hrmNo"), sent(request, "formNo"));
        String draft = EmailComposeStaging.stage(request.getSession(), fid, settings);
        LocalAddress compose = LocalAddress.of("/email/emailComposeAction").with("method", "prepareComposeEFormMailer")
                .with("fid", fid).with(EmailComposeStaging.DRAFT_PARAMETER, draft);
        if (results.warning(request) == null) {
            return "redirect:" + compose;
        }
        request.setAttribute("preparedEmailTarget", request.getContextPath() + compose);
        save.response.setHeader("Cache-Control", "no-store");
        return FOLLOW_UP_NOTICE;
    }

    /** @param message a text of CARLOS, never one of the request */
    private static String answer(HttpServletResponse response, HttpStatus status, String message) {
        response.setStatus(status.value());
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            response.getWriter().print(message);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return null;
    }
}
