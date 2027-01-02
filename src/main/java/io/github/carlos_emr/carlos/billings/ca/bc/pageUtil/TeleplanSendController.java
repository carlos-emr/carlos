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
 * Modifications by CARLOS Contributors, 2026: rewritten from ManageTeleplan2Action.java and
 * ViewBillingTeleplanGroupReport2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanLogOnException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanService;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanScopeResolver;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Send of the page Generate Teleplan File: hands one batch of claims over to Teleplan.
 *
 * @since 2026-12-29
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class TeleplanSendController {

    private static final Logger logger = MiscUtils.getLogger();

    private final TeleplanBatchSendService batches;
    private final BillActivityDao billActivityDao;
    private final TeleplanScopeResolver scopes;
    private final TeleplanAccountService account;
    private final TeleplanResponseLogDao responseLogDao;
    private final TeleplanSubmissionViewModelAssembler submissionViewModel;

    public TeleplanSendController(TeleplanBatchSendService batches, BillActivityDao billActivityDao,
            TeleplanScopeResolver scopes, TeleplanAccountService account, TeleplanResponseLogDao responseLogDao,
            TeleplanSubmissionViewModelAssembler submissionViewModel) {
        this.batches = batches;
        this.billActivityDao = billActivityDao;
        this.scopes = scopes;
        this.account = account;
        this.responseLogDao = responseLogDao;
        this.submissionViewModel = submissionViewModel;
    }

    /**
     * Sends one claim batch to Teleplan, at most once (issue #7011).
     *
     * <p>{@link TeleplanBatchSendService#sendOnce} claims the file for every batch of its export before
     * logging in to Teleplan. Another Send during the exchange gets the same message as one refused by
     * a busy batch lock. An uncertain outcome leaves a warning beside each batch. Only Send again from
     * that warning posts the matching {@code reconciledAttempt}.</p>
     */
    @PostMapping("/billing/CA/BC/ManageTeleplanSendFile")
    @RequiresPrivilege(value = {"_billing", "_admin.billing"}, level = SecurityInfoManager.WRITE)
    public String send(@RequestParam(name = "id", required = false) String id,
            @RequestParam(name = "reconciledAttempt", required = false) String reconciledAttempt,
            @RequestParam(name = "year", required = false) String year, LoggedInInfo user,
            Locale locale, Model model) {
        String problem = sendBatch(parseBatchId(id), parseAttempt(reconciledAttempt), user, locale);
        if (problem != null) {
            model.addAttribute("error", problem);
        }
        model.addAttribute("page", submissionViewModel.assemble(year, user, problem, false));
        return "billing/CA/BC/TeleplanSubmission";
    }

    /** @return why the batch is not marked sent, or {@code null} when it is */
    private String sendBatch(Integer batchId, Long reconciledAttempt, LoggedInInfo user, Locale locale) {
        String filename = batchId == null ? null : claimFileOf(batchId);
        if (filename == null) {
            return LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendBatchNotFound");
        }
        requireSendScope(user, filename);
        File claimFile = resolveClaimFile(filename);
        if (!claimFile.isFile() || !claimFile.canRead()) {
            // Checked before the send: the upload would fail on opening the file, before anything went to Teleplan,
            // and be reported as an upload of unknown outcome, asking the user to check with MSP for claims that
            // were never sent.
            logger.warn("Teleplan claim file for the batch is missing or unreadable; nothing was sent");
            return LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendFileMissing");
        }

        AtomicReference<Exception> loginFailure = new AtomicReference<>();
        AtomicBoolean uploadStarted = new AtomicBoolean(false);
        // This Send's upload number, once its records are committed: a failure after that settles this upload only.
        AtomicReference<Long> recordedAttempt = new AtomicReference<>();
        TeleplanBatchSendService.SendResult sent;
        try {
            sent = batches.sendOnce(batchId, reconciledAttempt,
                    loginAndUpload(claimFile, loginFailure, uploadStarted), recordedAttempt::set);
        } catch (TeleplanBatchSendService.BatchBusyException _) {
            // Another Send holds the batch or another batch naming its claim file (a double click, another window):
            // nothing went to Teleplan, and the other Send's page says what happened to the file.
            logger.info("Teleplan send refused: another Send of the batch or its claim file holds it");
            return LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendNotStarted");
        } catch (RuntimeException e) {
            // Thrown before the upload: the send could not start (the database unavailable, say) and nothing went to
            // Teleplan; no other Send is involved, so the page does not tell the user to wait for one. Thrown after
            // it: settling the upload failed (the commit that marks the batch sent, say), so Teleplan may hold the
            // claims while the batch still reads unsent. The upload's record was committed before it started and
            // stays, so the page warns beside the batch and refuses a plain Send of it.
            logger.warn("Teleplan send did not finish (upload started: {}): {}", uploadStarted.get(),
                    LogSafe.exceptionTrace(e));
            if (recordedAttempt.get() != null) {
                settleFailedSend(batchId, recordedAttempt.get(), uploadStarted.get());
            }
            return LocaleUtils.getMessage(locale, uploadStarted.get()
                    ? "billing.bc.manageTeleplan.sendOutcomeUnknown"
                    : "billing.bc.manageTeleplan.sendFailedBeforeUpload");
        }
        logger.debug("sendFile End {}", sent::outcome);
        return messageOf(sent, loginFailure.get(), locale);
    }

    /** @return the name of the claim file of the batch, or {@code null} when there is no such batch */
    private static String claimFileOf(int batchId) {
        List<?> found = new BillActivityDAO().getBillactivityByID(String.valueOf(batchId));
        return found.isEmpty() ? null : ((Billactivity) found.getFirst()).getOhipfilename();
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the name comes from the batch, and validatePath keeps it inside HOME_DIR.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the name comes from the batch, and validatePath keeps it inside HOME_DIR")
    private static File resolveClaimFile(String filename) {
        return PathValidationUtils.validatePath(filename,
                new File(CarlosProperties.getInstance().getProperty("HOME_DIR", "")));
    }

    /**
     * Settles the failed Send's own upload ({@link TeleplanBatchSendService#settleFailedSend}): marked ended when the
     * claim file may have gone out, so the page shows the warning and Send again at once rather than the upload as
     * under way, and removed when it never went out. A failure here is logged and left: the page then shows the upload
     * as under way until {@link TeleplanBatchSendService#ENDED_AFTER} has passed, and refuses every Send of the file
     * until then.
     */
    private void settleFailedSend(int batchId, long attempt, boolean uploadStarted) {
        try {
            batches.settleFailedSend(batchId, attempt, uploadStarted);
        } catch (RuntimeException e) {
            logger.warn("Could not settle the failed Teleplan upload: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Login and upload run after the claim commits and before settlement. A failed login sends no claims.
     * Set {@code uploadStarted} just before the claim file goes out so recovery can distinguish these cases.
     */
    private TeleplanBatchSendService.BatchUpload loginAndUpload(File claimFile,
            AtomicReference<Exception> loginFailure, AtomicBoolean uploadStarted) {
        return () -> {
            TeleplanAPI teleplan;
            try {
                TeleplanAccountService.LogOn stored = account.logOn();
                // Each request, the log on and the upload, is cancelled after TeleplanAPI.SEND_EXCHANGE_DEADLINE.
                teleplan = new TeleplanService(responseLogDao).getTeleplanAPIForSend(stored.userName(), stored.password());
            } catch (Exception e) {
                // The login sends no claims, so nothing of the batch reached Teleplan.
                loginFailure.set(e);
                throw new TeleplanNotSentException(e);
            }
            uploadStarted.set(true);
            logger.info("sending file");
            return teleplan.putMSPFileForSend(claimFile);
        };
    }

    /** What the page says about a finished Send, or {@code null} when the batch was sent. The page encodes it. */
    private static String messageOf(TeleplanBatchSendService.SendResult sent, Exception loginFailure, Locale locale) {
        return switch (sent.outcome()) {
            case SENT -> null;
            case ALREADY_SENT -> LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendAlreadySent");
            case NOT_FOUND -> LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendBatchNotFound");
            case REFUSED_BY_TELEPLAN -> StringUtils.defaultIfBlank(sent.teleplanMessages(),
                    LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendRefused"));
            case NOT_SENT -> notSent(loginFailure, locale);
            case EARLIER_SEND_UNCONFIRMED ->
                    LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendEarlierUnconfirmed");
            case UPLOAD_IN_PROGRESS -> LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendNotStarted");
            case OUTCOME_UNKNOWN -> LocaleUtils.getMessage(locale, "billing.bc.manageTeleplan.sendOutcomeUnknown");
        };
    }

    private static String notSent(Exception loginFailure, Locale locale) {
        if (loginFailure instanceof TeleplanLogOnException logOn && logOn.isRefusal()) {
            return TeleplanMessages.logOnFailed(logOn, locale);
        }
        return LocaleUtils.getMessage(locale, loginFailure == null
                ? "billing.bc.manageTeleplan.sendNotDelivered"
                : "billing.bc.manageTeleplan.sendLoginFailed");
    }

    /** The batch id a Send posts, or {@code null} when it is missing or not a whole number. */
    private static Integer parseBatchId(String id) {
        try {
            return id == null ? null : Integer.valueOf(id.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * The unconfirmed upload a Send again names, or {@code null} for a plain Send or a value that is not a number:
     * a {@code null} is never taken as reconciling an upload, so a mangled value sends nothing.
     */
    private static Long parseAttempt(String attempt) {
        try {
            return attempt == null ? null : Long.valueOf(attempt.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * Sending submits a batch's claims to MSP, so it is held to the generator's scope: a caller whose billing is
     * site- or team-restricted sends only a claim file whose every practitioner it may generate for, which is
     * when TeleplanSubmission.jsp offers Send. An unrestricted caller is not checked.
     */
    private void requireSendScope(LoggedInInfo user, String filename) {
        BcTeleplanAccessValidator.Scope scope = scopes.billable(user);
        if (!scope.unrestricted() && !BcTeleplanAccessValidator.permitsDownload(filename,
                billActivityDao.findCurrentByFilename(filename), BcTeleplanAccessValidator.ReportType.MSP, scope)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }
    }
}
