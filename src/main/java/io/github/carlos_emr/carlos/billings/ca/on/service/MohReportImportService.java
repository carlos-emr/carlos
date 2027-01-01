/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingObecOutputApplyService.ApplyResult;
import io.github.carlos_emr.carlos.commn.dao.BatchEligibilityDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Stores and reads the return files of the Ministry of Health. The first letter of the name says what a file is: {@code B} a
 * batch acknowledgement, {@code E} and {@code F} a claims error report, {@code R} the answer about eligibility, {@code X} a
 * rejected claim file and {@code L} an outside use report. The kinds {@code E}, {@code F} and {@code R} are imported when they
 * are read, each in one transaction of its own service.
 *
 * @since 2026-12-31
 */
@Service
public class MohReportImportService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final String INBOX = "ONEDT_INBOX";
    private static final String ARCHIVE = "ONEDT_ARCHIVE";
    private static final String DOCUMENTS = "DOCUMENT_DIR";

    /** The first letters, in upper case only, of the names that {@link #parse} reads. */
    private static final String KINDS = "EFBXRL";

    private static final String NOT_CONFIGURED = "MOH report directory is not configured.";
    private static final String NOT_READABLE = "MOH report file could not be read.";
    private static final String NOT_IMPORTED = "MOH report import failed; no rows were saved.";
    private static final String ROLLED_BACK = "Output specification apply rolled back";

    /** What became of a file. */
    public sealed interface Result permits Report, Refusal { }

    /**
     * A report to show. Of the last five values only those of its kind are there, the others are {@code null}.
     *
     * @param fileName       the name under which the file is stored
     * @param isInboxNameTaken whether the inbox holds a different file under this name, so that the upload was not copied to it
     */
    public record Report(String fileName, String title, boolean isInboxNameTaken, BillingClaimsErrorReportParser claimsErrors,
                         BillingClaimBatchAcknowledgementReportParser batchAcknowledgements, List<String> rejectedClaimFile,
                         BillingEdtObecOutputSpecificationParser eligibility, ApplyResult appliedEligibility)
            implements Result {

        /** An outside use report has a page of its own, which reads the file by its name. */
        public boolean isOutsideUseReport() {
            return fileName.startsWith("L");
        }

        private Report withInboxNameTaken() {
            return new Report(fileName, title, true, claimsErrors, batchAcknowledgements, rejectedClaimFile, eligibility,
                    appliedEligibility);
        }
    }

    /**
     * @param reason             the text for the user, or {@code null} if the file has not the form of its kind
     * @param appliedEligibility what became of the answer about eligibility, {@code null} for the other kinds
     */
    public record Refusal(Cause cause, String reason, ApplyResult appliedEligibility) implements Result, Lookup { }

    /** Why a file is refused; the later one says more if both directories refuse it. */
    public enum Cause { UNREADABLE, NOT_CONFIGURED, WRONG_FORMAT, NOT_IMPORTED, ELIGIBILITY_REFUSED }

    private final BatchEligibilityDao batchEligibilityDao;
    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;
    private final BillingClaimsErrorReportImportService claimsErrorReportImportService;
    private final BillingObecOutputApplyService obecOutputApplyService;

    public MohReportImportService(DemographicManager demographicManager, BatchEligibilityDao batchEligibilityDao,
                                  ProviderDao providerDao,
                                  BillingClaimsErrorReportImportService claimsErrorReportImportService,
                                  BillingObecOutputApplyService obecOutputApplyService) {
        this.demographicManager = demographicManager;
        this.batchEligibilityDao = batchEligibilityDao;
        this.providerDao = providerDao;
        this.claimsErrorReportImportService = claimsErrorReportImportService;
        this.obecOutputApplyService = obecOutputApplyService;
    }

    /** Stores an uploaded file in the document directory and in the inbox, and reads it. Nothing of a refused name is stored. */
    public Result importUploaded(MultipartFile upload, LoggedInInfo user) {
        String original = upload.getOriginalFilename();
        // Some browsers send the whole path of the file.
        String uploadedName = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1);
        if (uploadedName.isEmpty() || KINDS.indexOf(uploadedName.charAt(0)) < 0) {
            LOGGER.warn("Refused an MOH report upload with unsupported prefix: {}", () -> LogSafe.sanitize(uploadedName)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
            return wrongFormat();
        }
        Stored stored;
        Path copy = null;
        try {
            // A copy of its own, because the uploaded file can only be read, not named.
            copy = Files.createTempFile("moh-report", ".tmp");
            upload.transferTo(copy);
            stored = store(copy, original);
        } catch (DirectoryNotSetException _) {
            return refusal(Cause.NOT_CONFIGURED, NOT_CONFIGURED);
        } catch (IOException | SecurityException e) {
            LOGGER.error("MOH report upload could not be stored for {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(original), LogSafe.exceptionTrace(e));
            return refusal(Cause.UNREADABLE, NOT_READABLE);
        } finally {
            delete(copy);
        }
        return readStored(stored, user);
    }

    /**
     * Reads a file of the inbox or, if no regular file with that name is found in the inbox, of the archive.
     * Once a regular file exists in the inbox it is read directly and never replaced by an archive file of the same name,
     * even if parsing, reading, or import fails.
     *
     * @param fileName the name of the file, never a path to one
     */
    public Result importStored(String fileName, LoggedInInfo user) {
        PathValidationUtils.validateStrictFileName(fileName);
        Lookup fromInbox = locate(fileName, INBOX);
        if (fromInbox instanceof Located located) {
            return readFile(user, located.file(), located.setting());
        }
        Refusal inboxRefusal = (Refusal) fromInbox;
        Lookup fromArchive = locate(fileName, ARCHIVE);
        if (fromArchive instanceof Located located) {
            return readFile(user, located.file(), located.setting());
        }
        Refusal archiveRefusal = (Refusal) fromArchive;
        return inboxRefusal.cause().compareTo(archiveRefusal.cause()) >= 0 ? inboxRefusal : archiveRefusal;
    }

    private sealed interface Lookup permits Located, Refusal { }

    private record Located(File file, String setting) implements Lookup { }

    /** The name that an upload got in the document directory, and what became of its copy in the inbox. */
    private record Stored(String name, MohFileStore.InboxCopy inboxCopy) { }

    /**
     * Both directories are checked before anything is written. The document directory also holds the documents of patients and
     * the remittance advices, so a stored file is never overwritten: the upload may get a name with a number.
     */
    private static Stored store(Path upload, String originalName) throws IOException {
        File documents = directory(DOCUMENTS, originalName);
        File inbox = directory(INBOX, originalName);
        String requestedName = PathValidationUtils.validatePath(originalName, documents).getName();
        String storedName = MohFileStore.storeWithoutOverwriting(upload, requestedName, documents);
        return new Stored(storedName, MohFileStore.copyToInbox(upload, storedName, inbox));
    }

    private Result readStored(Stored stored, LoggedInInfo user) {
        if (stored.inboxCopy() == MohFileStore.InboxCopy.FAILED) {
            // MohFileStore has logged the reason; the file stays in the document directory.
            return refusal(Cause.UNREADABLE, NOT_READABLE);
        }
        boolean isInboxNameTaken = stored.inboxCopy() == MohFileStore.InboxCopy.NAME_TAKEN;
        if (isInboxNameTaken && stored.name().startsWith("L")) {
            // The page of an outside use report reads the inbox by this name and would show the other file.
            return refusal(Cause.UNREADABLE, "This outside use report was not opened: the MOH inbox already holds a different"
                    + " file named " + stored.name() + ". Nothing was overwritten.");
        }
        Result result = read(user, stored.name(), DOCUMENTS);
        return isInboxNameTaken && result instanceof Report report ? report.withInboxNameTaken() : result;
    }

    /** The setting for a directory is missing or names none. */
    private static final class DirectoryNotSetException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the path is one of three settings of the clinic, never a value of a request
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "The path is one of three settings of the clinic, never a value of a request")
    private static File directory(String setting, String fileName) throws IOException {
        String path = CarlosProperties.getInstance().getProperty(setting);
        if (StringUtils.isBlank(path)) {
            LOGGER.error("{} property is not configured for MOH report file {}", () -> setting, () -> LogSafe.sanitize(fileName)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
            throw new DirectoryNotSetException();
        }
        File directory = new File(path).getCanonicalFile();
        if (!directory.isDirectory()) {
            LOGGER.error("{} does not exist or is not a directory for MOH report file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    () -> setting, () -> LogSafe.sanitize(fileName), () -> LogSafe.sanitize(path));
            throw new DirectoryNotSetException();
        }
        return directory;
    }

    private static Lookup locate(String fileName, String setting) {
        try {
            File report = report(fileName, setting);
            if (!report.isFile()) {
                LOGGER.error("MOH report file {} could not be read from {}: not a regular file", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        () -> LogSafe.sanitize(fileName), () -> setting);
                return refusal(Cause.UNREADABLE, NOT_READABLE);
            }
            return new Located(report, setting);
        } catch (DirectoryNotSetException _) {
            return refusal(Cause.NOT_CONFIGURED, NOT_CONFIGURED);
        } catch (IOException unreadable) {
            LOGGER.error("MOH report file {} could not be read from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), setting, LogSafe.exceptionTrace(unreadable));
            return refusal(Cause.UNREADABLE, NOT_READABLE);
        }
    }

    private Result read(LoggedInInfo user, String fileName, String setting) {
        try {
            return readFile(user, report(fileName, setting), setting);
        } catch (DirectoryNotSetException _) {
            return refusal(Cause.NOT_CONFIGURED, NOT_CONFIGURED);
        } catch (IOException unreadable) {
            LOGGER.error("MOH report file {} could not be read from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), setting, LogSafe.exceptionTrace(unreadable));
            return refusal(Cause.UNREADABLE, NOT_READABLE);
        }
    }

    private Result readFile(LoggedInInfo user, File report, String setting) {
        String fileName = report.getName();
        try (FileInputStream content = new FileInputStream(report)) {
            Result result = parse(user, content, fileName);
            if (result instanceof Refusal refusal && refusal.cause() == Cause.WRONG_FORMAT) {
                LOGGER.warn("MOH report file {} from {} has not the form of its kind", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        () -> LogSafe.sanitize(fileName), () -> setting);
            }
            return result;
        } catch (BillingFileImportException importFailure) {
            LOGGER.error("MOH report import failed for {} from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), setting, LogSafe.exceptionTrace(importFailure));
            return refusal(Cause.NOT_IMPORTED, NOT_IMPORTED);
        } catch (IOException unreadable) {
            LOGGER.error("MOH report file {} could not be read from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), setting, LogSafe.exceptionTrace(unreadable));
            return refusal(Cause.UNREADABLE, NOT_READABLE);
        }
    }

    private static File report(String fileName, String setting) throws IOException {
        File directory = directory(setting, fileName);
        try {
            return PathValidationUtils.validatePath(fileName, directory);
        } catch (SecurityException e) {
            // Not a refused right: the name does not fit a file of the directory.
            throw new IOException("The name of the report is not valid", e);
        }
    }

    private Result parse(LoggedInInfo user, FileInputStream content, String name) {
        switch (name.charAt(0)) {
            case 'E', 'F' -> {
                boolean isImported = "true".equals(CarlosProperties.getInstance().getProperty("isNewONbilling", ""));
                BillingClaimsErrorReportParser errors = isImported
                        ? claimsErrorReportImportService.importStream(content, name)
                        : new BillingClaimsErrorReportParser(content, name);
                return errors.isVerdict()
                        ? new Report(name, "Claims Error Report", false, errors, null, null, null, null) : wrongFormat();
            }
            case 'B' -> {
                var batches = new BillingClaimBatchAcknowledgementReportParser(content, name);
                return batches.verdict
                        ? new Report(name, "Claim Batch Acknowledgement Report", false, null, batches, null, null, null)
                        : wrongFormat();
            }
            case 'X' -> {
                RejectedClaimFileParser rejected = RejectedClaimFileParser.parse(content);
                return rejected.isComplete()
                        ? new Report(name, "Claim File Rejection Report", false, null, null, rejected.lines(), null, null)
                        : wrongFormat();
            }
            case 'R' -> {
                return applyEligibility(user, content, name);
            }
            case 'L' -> {
                return new Report(name, "OUTSIDE USE REPORT", false, null, null, null, null, null);
            }
            default -> {
                return wrongFormat();
            }
        }
    }

    /** Changes the records of the patients only if the whole file can be read, and then all of them or none. */
    private Result applyEligibility(LoggedInInfo user, FileInputStream content, String name) {
        var answers = new BillingEdtObecOutputSpecificationParser(user, content, batchEligibilityDao, demographicManager,
                providerDao, name);
        int count = answers.getAttemptedRecordCount();
        if (!answers.verdict) {
            return eligibilityRefused(answers.getFailureReason(), new ApplyResult(0, count, List.of(answers.getFailureReason())));
        }
        try {
            return new Report(name, "EDT OBEC Output Specification", false, null, null, null, answers,
                    obecOutputApplyService.applyOutputSpec(user, answers.getEdtObecOutputSpecificationRecords()));
        } catch (RuntimeException e) {
            LOGGER.error("OBEC output-spec apply rolled back; demographic graph unchanged: {}", LogSafe.exceptionTrace(e));
            return eligibilityRefused(ROLLED_BACK,
                    new ApplyResult(0, count, List.of(ROLLED_BACK + "; demographic graph unchanged")));
        }
    }

    private static Refusal eligibilityRefused(String reason, ApplyResult result) {
        return new Refusal(Cause.ELIGIBILITY_REFUSED,
                reason + ". No records applied (" + result.getSkippedCount() + " read).", result);
    }

    private static Refusal wrongFormat() {
        return refusal(Cause.WRONG_FORMAT, null);
    }

    private static Refusal refusal(Cause cause, String reason) {
        return new Refusal(cause, reason, null);
    }

    private static void delete(Path copy) {
        if (copy == null) {
            return;
        }
        try {
            Files.deleteIfExists(copy);
        } catch (IOException e) {
            LOGGER.warn("The copy of an uploaded MOH report could not be deleted: {}", LogSafe.exceptionTrace(e));
        }
    }
}
