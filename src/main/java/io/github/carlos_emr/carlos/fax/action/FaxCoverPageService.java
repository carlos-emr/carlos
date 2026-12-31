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
 *
 * Split off from FaxController.java.
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.dto.FaxJobParams;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxPreparationException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * What the cover page of a prepared fax offers: looking at the staged file, sending it, dropping it.
 *
 * @since 2026-12-31
 */
@Service
public class FaxCoverPageService {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NO_ACCESS = "You do not have access to this fax.";
    private static final String GONE = "This fax is no longer available to send. Open the item and try again.";

    private final SecurityInfoManager rights;
    private final FaxManager faxes;
    private final FaxConfigDao accounts;
    private final FaxSourceService sources;

    public FaxCoverPageService(SecurityInfoManager rights, FaxManager faxes, FaxConfigDao accounts,
            FaxSourceService sources) {
        this.rights = rights;
        this.faxes = faxes;
        this.accounts = accounts;
        this.sources = sources;
    }

    /** How sending ended. */
    public sealed interface Result {

        /** The faxes wait for the scheduler. */
        record Queued(List<FaxJob> faxes) implements Result {
        }

        /** Nothing is queued, and the user can correct what the message says. */
        record Correction(String message, List<FaxRecipient> copies) implements Result {
        }

        /** The database did not confirm the commit: the faxes may or may not be queued. */
        record Uncertain() implements Result {
        }

        /** Nothing is queued, and the staged file is gone. */
        record Rejected() implements Result {
        }
    }

    /**
     * Queues the staged file for the recipient and for those who get a copy: all of them or none.
     *
     * @throws SecurityException if the user has no access to the patient, or the file is not the one that this
     *                           session staged for the same record and patient
     */
    public Result send(LoggedInInfo user, FaxForm form, HttpServletRequest request) {
        requirePatientAccess(user, form.getDemographicNo());
        faxes.validateFilePath(form.getFaxFilePath());
        requirePlainName(form.getRecipient());
        List<FaxRecipient> copies = new ArrayList<>(FaxCoverForm.nativeCopies(request));
        copies.addAll(readCopies(form.getCopyToRecipients()));
        FaxPreviewClaim claim = claim(user, form);
        FaxJobParams.Builder fax;
        try {
            fax = addressed(form, copies);
        } catch (FaxNumberRefusedException refused) {
            return correction(user, form, claim, copies, request, refused.userMessage(request));
        } catch (FaxProviderException _) {
            return correction(user, form, claim, copies, request, FaxCoverForm.providerRefusal(request));
        }
        String refusedNote = Boolean.parseBoolean(form.getCoverpage())
                ? FaxCoverForm.noteRefusal(request, form.getComments()) : null;
        if (refusedNote != null) {
            return correction(user, form, claim, copies, request, refusedNote);
        }
        String file = FaxPreviewClaims.consume(request.getSession(), form.getFaxFilePath(), claim)
                .orElseThrow(() -> new FaxRefusedException(GONE));
        try {
            sources.requireSendable(user, claim);
        } catch (FaxRefusedException refused) {
            StagedFaxFile.discard(Path.of(file));
            throw refused;
        }
        // The texts are stored as they were typed: the cover sheet is no HTML, and the pages encode what they show.
        return queue(user, form, file, fax.faxFilePath(file).recipient(form.getRecipient())
                .senderFaxNumber(form.getSenderFaxNumber()).demographicNo(form.getDemographicNo())
                .comments(form.getComments()).coverpage(form.getCoverpage()).build());
    }

    private Result queue(LoggedInInfo user, FaxForm form, String file, FaxJobParams fax) {
        List<FaxJob> queued;
        try {
            queued = faxes.persistAndLogFaxJobs(user, fax.toMap(), form.getTransactionType(), form.getTransactionId());
        } catch (FaxPreparationException refused) {
            LOGGER.warn("A fax was not queued ({})", refused.getClass().getSimpleName());
            StagedFaxFile.discard(Path.of(file));
            return new Result.Rejected();
        } catch (RuntimeException failure) {
            // The commit may have reached the database. The user must not send the fax a second time.
            LOGGER.error("It is not known whether a fax is queued:{}", LogSafe.exceptionTrace(failure));
            return new Result.Uncertain();
        }
        if (queued.stream().anyMatch(job -> job.getStatus() == FaxJob.STATUS.ERROR)) {
            StagedFaxFile.discard(Path.of(file));
            return new Result.Rejected();
        }
        return new Result.Queued(queued);
    }

    private void requirePatientAccess(LoggedInInfo user, Integer patient) {
        // The number 0 stands for a document that no patient is linked to.
        if (patient != null && patient != 0
                && (patient < 0 || !rights.isAllowedAccessToPatientRecord(user, patient))) {
            throw new FaxRefusedException(NO_ACCESS);
        }
    }

    private static void requirePlainName(String recipient) {
        if (Strings.CS.containsAny(recipient, "<script", "javascript:", "onerror=")) {
            throw new FaxRefusedException("The name of the recipient has characters that are not allowed.");
        }
    }

    /** Each copy is sent as the members of a JSON object without its braces: {@code "name":"…","fax":"…"}. */
    private static List<FaxRecipient> readCopies(String[] sent) {
        List<FaxRecipient> copies = new ArrayList<>();
        for (String copy : sent == null ? new String[0] : sent) {
            int place = copies.size() + 1;
            if (StringUtils.isBlank(copy)) {
                throw new FaxRefusedException("Copy-to recipient entry " + place + " is empty");
            }
            JsonNode recipient;
            try {
                recipient = JSON.readTree("{" + copy + "}");
            } catch (JsonProcessingException _) {
                throw new FaxRefusedException("Copy-to recipient entry " + place + " is not in a valid format");
            }
            String number = recipient.path("fax").asText(null);
            if (StringUtils.isBlank(number)) {
                throw new FaxRefusedException("Copy-to recipient fax number is required");
            }
            copies.add(new FaxRecipient(recipient.path("name").asText(null), number));
        }
        return copies;
    }

    /**
     * @throws FaxNumberRefusedException if one of the numbers cannot be read
     * @throws FaxProviderException      if the account is not active, or its provider cannot dial one of them
     */
    private FaxJobParams.Builder addressed(FaxForm form, List<FaxRecipient> copies) throws FaxProviderException {
        PhoneNumber destination = FaxDestination.readTyped(form.getRecipientFaxNumber());
        FaxRecipient[] typedCopies = copies.stream()
                .map(copy -> FaxRecipient.typed(copy.getName(), FaxDestination.readTyped(copy.getRawFax())))
                .toArray(FaxRecipient[]::new);
        if (StringUtils.isNotBlank(form.getSenderFaxNumber())) {
            FaxConfig account = accounts.getActiveConfigByNumber(form.getSenderFaxNumber());
            if (account == null) {
                throw new FaxProviderException("Selected fax account is unavailable.");
            }
            FaxDestination.forQueue(destination, account.getProviderType());
            for (FaxRecipient copy : typedCopies) {
                FaxDestination.forQueue(copy.getTypedNumber(), account.getProviderType());
            }
        }
        return FaxJobParams.builder().recipientFaxNumber(destination).copyToRecipients(typedCopies);
    }

    /** The cover page is only shown again for a file that the user can still send. */
    private Result correction(LoggedInInfo user, FaxForm form, FaxPreviewClaim claim, List<FaxRecipient> copies,
            HttpServletRequest request, String message) {
        if (FaxPreviewClaims.open(request.getSession(), form.getFaxFilePath(), claim).isEmpty()
                || !sources.mayRead(user, claim)) {
            throw new FaxRefusedException(GONE);
        }
        return new Result.Correction(message, copies);
    }

    private static FaxPreviewClaim claim(LoggedInInfo user, FaxForm form) {
        return FaxPreviewClaim.of(user, form.getTransactionType(), form.getTransactionId(), form.getDemographicNo());
    }

    /**
     * Drops a prepared fax and removes its files.
     *
     * @return false if files are left; the user can try again, but not send the fax any more
     * @throws SecurityException if this session did not stage the file for this record and patient
     */
    public boolean drop(LoggedInInfo user, FaxForm form, HttpSession session) {
        if (StringUtils.isBlank(form.getFaxFilePath())) {
            return true;
        }
        FaxPreviewClaim claim = claim(user, form);
        String file = FaxPreviewClaims.cancel(session, form.getFaxFilePath(), claim)
                .orElseThrow(() -> new FaxRefusedException("This fax preview is not owned by the current session."));
        faxes.validateFilePath(file);
        try {
            if (!faxes.flush(user, file)) {
                LOGGER.warn("Files of a dropped fax are left");
                return false;
            }
        } catch (RuntimeException failure) {
            LOGGER.warn("The files of a dropped fax could not be removed:{}", LogSafe.exceptionTrace(failure));
            return false;
        }
        FaxPreviewClaims.forget(session, file, claim);
        return true;
    }

    /**
     * @return the path of the staged file
     * @throws SecurityException if the session did not stage it, or the user may not read it any more
     */
    public String requireReadable(LoggedInInfo user, String file, HttpSession session) {
        FaxPreviewClaim claim = FaxPreviewClaims.find(session, file, user.getLoggedInProviderNo())
                .filter(found -> sources.mayRead(user, found))
                .orElseThrow(() -> new FaxRefusedException(NO_ACCESS));
        String staged = FaxPreviewClaims.open(session, file, claim)
                .orElseThrow(() -> new FaxRefusedException(NO_ACCESS));
        PathValidationUtils.validateApplicationTempPath(Path.of(staged).toFile());
        return staged;
    }

    /**
     * @param staged an answer of {@link #requireReadable}
     * @throws IOException if the file is gone or no PDF
     */
    public int countPages(String staged) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(faxes.resolveAndValidateFilePath(staged).toFile())) {
            return pdf.getNumberOfPages();
        }
    }
}
