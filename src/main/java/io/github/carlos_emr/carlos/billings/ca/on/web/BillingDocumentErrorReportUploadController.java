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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimBatchAcknowledgementReportParser;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimsErrorReportImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimsErrorReportParser;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingEdtObecOutputSpecificationParser;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileImportException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingObecOutputApplyService;
import io.github.carlos_emr.carlos.commn.dao.BatchEligibilityDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Shows a return file of the Ministry of Health, either one that is uploaded or one that lies in the MOH inbox or
 * archive already. The first letter of its name says what it is: {@code B} a batch acknowledgement
 * ({@link BillingClaimBatchAcknowledgementReportParser}), {@code E} and {@code F} a claims error report
 * ({@link BillingClaimsErrorReportImportService}), {@code R} the answer about eligibility
 * ({@link BillingEdtObecOutputSpecificationParser}), {@code X} a rejected claim file and {@code L} an outside use
 * report, which has a page of its own.
 *
 * <p>Both ways can write, also the opening of a stored file: a report of the kind {@code E}, {@code F} or {@code R} is
 * imported. The right is {@code _billing w}, less than for the pages that lead here ({@code _admin.billing w}, because
 * they show other files too): those who bill reconcile with these reports.</p>
 */
@Controller
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BillingDocumentErrorReportUploadController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final String REPORT = "billing/CA/ON/billingEAreport";
    /** The form for another file, with the reason why this one is not shown. */
    private static final String FORM = "billing/CA/ON/billingOBECEA";
    private static final String OUTSIDE_USE_REPORT = "forward:/billing/CA/ON/billingLreport";

    private static final String CONFIG_ERROR_MESSAGE = "MOH report directory is not configured.";
    private static final String FILE_ACCESS_ERROR_MESSAGE = "MOH report file could not be read.";
    private static final String IMPORT_ERROR_MESSAGE = "MOH report import failed; no rows were saved.";
    /** The report kinds {@code getData} reads, by leading file-name letter (case-sensitive). */
    private static final String SUPPORTED_REPORT_PREFIXES = "EFBXRL";
    /**
     * Request attribute {@code billingEAreport.jsp} reads: the stored name of an upload that was
     * not copied to the MOH inbox because the inbox holds a different file under that name.
     */
    static final String INBOX_NAME_TAKEN_ATTRIBUTE = "reportInboxNameTaken";

    private final BatchEligibilityDao batchEligibilityDao;
    private final DemographicManager demographicManager;
    private final ProviderDao providerDao;
    private final BillingClaimsErrorReportImportService claimsErrorReportImportService;
    private final BillingObecOutputApplyService obecOutputApplyService;

    public BillingDocumentErrorReportUploadController(DemographicManager demographicManager,
                                                   BatchEligibilityDao batchEligibilityDao,
                                                   ProviderDao providerDao,
                                                   BillingClaimsErrorReportImportService claimsErrorReportImportService,
                                                   BillingObecOutputApplyService obecOutputApplyService) {
        this.demographicManager = demographicManager;
        this.batchEligibilityDao = batchEligibilityDao;
        this.providerDao = providerDao;
        this.claimsErrorReportImportService = claimsErrorReportImportService;
        this.obecOutputApplyService = obecOutputApplyService;
    }

    /** Stores the uploaded report in the document directory and in the MOH inbox, and shows it. */
    @PostMapping(value = "/oscarBilling/DocumentErrorReportUpload", params = "!filename")
    public String upload(@RequestParam(name = "file1", required = false) MultipartFile report, LoggedInInfo user,
            Model model, PageMessages messages) {
        if (report == null || StringUtils.isBlank(report.getOriginalFilename())) {
            return refuse("No report file was uploaded.", messages);
        }
        // Only a supported report is written: an unsupported name used to be stored in
        // DOCUMENT_DIR and the inbox before getData refused it. Case-sensitive, as getData is.
        String uploadedName = FilenameUtils.getName(report.getOriginalFilename());
        if (StringUtils.isEmpty(uploadedName) || SUPPORTED_REPORT_PREFIXES.indexOf(uploadedName.charAt(0)) < 0) {
            LOGGER.warn("Refused an MOH report upload with unsupported prefix: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(uploadedName));
            return refuse(messages.text("errors.incorrectFileFormat"), messages);
        }
        SaveReportFileResult saveResult = save(report);
        if (!saveResult.success()) {
            return refuse(saveResult.operatorMessage(), messages);
        }
        String storedName = saveResult.storedName();
        if (saveResult.inboxCopy() == MohFileStore.InboxCopy.NAME_TAKEN) {
            if (isOutsideUseReport(storedName)) {
                // The billingLreport chain reads the inbox by this name and would show the other file.
                return refuse("This outside use report was not opened: the MOH inbox already holds a different file named "
                        + storedName + ". Nothing was overwritten.", messages);
            }
            model.addAttribute(INBOX_NAME_TAKEN_ATTRIBUTE, storedName);
        }
        MohReportReadResult readResult = getData(user, storedName, "DOCUMENT_DIR", model, messages);
        return readResult.success() ? page(storedName) : refuse(readResult.operatorMessage(), messages);
    }

    /**
     * Shows a report of the MOH inbox or, if it is not there, of the archive.
     *
     * @param filename the name of the file, never a path to one
     */
    @PostMapping("/oscarBilling/DocumentErrorReportOpen")
    public String open(@RequestParam String filename, LoggedInInfo user, Model model, PageMessages messages) {
        PathValidationUtils.validateStrictFileName(filename);
        MohReportReadResult inboxResult = getData(user, filename, "ONEDT_INBOX", model, messages);
        if (inboxResult.success()) {
            return page(filename);
        }
        // An OBEC report was found and refused. A different, same-named
        // archive file must never replace it and update charts instead.
        if (inboxResult.failureCategory() == ReadFailureCategory.OBEC_REJECTED) {
            return refuse(inboxResult.operatorMessage(), messages);
        }
        MohReportReadResult archiveResult = getData(user, filename, "ONEDT_ARCHIVE", model, messages);
        return archiveResult.success() ? page(filename)
                : refuse(preferredFailure(inboxResult, archiveResult).operatorMessage(), messages);
    }

    /** An empty file, or a form whose files cannot be used. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return FORM;
    }

    private static String refuse(String reason, PageMessages messages) {
        messages.addErrorText(reason);
        return FORM;
    }

    private static String page(String reportName) {
        return isOutsideUseReport(reportName) ? OUTSIDE_USE_REPORT : REPORT;
    }

    private static boolean isOutsideUseReport(String reportName) {
        return reportName.startsWith("L");
    }

    /** Stores a copy of its own, because the uploaded file can only be read, not named. */
    private static SaveReportFileResult save(MultipartFile report) {
        Path copy = null;
        try {
            copy = Files.createTempFile("moh-report", ".tmp");
            report.transferTo(copy);
            return saveFileDetailed(copy.toFile(), report.getOriginalFilename());
        } catch (IOException e) {
            LOGGER.error("An uploaded MOH report could not be copied: {}", LogSafe.exceptionTrace(e));
            return SaveReportFileResult.failure(FILE_ACCESS_ERROR_MESSAGE);
        } finally {
            delete(copy);
        }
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

    /**
     * Checks both folders before anything is written, stores the upload in {@code DOCUMENT_DIR}
     * under its name or a numbered form of it ({@link MohFileStore#storeWithoutOverwriting}), and
     * copies it to {@code ONEDT_INBOX} under the stored name ({@link MohFileStore#copyToInbox}).
     * {@code DOCUMENT_DIR} also holds patient documents and stored RA files, so a stored file is
     * never overwritten. Every target is validated by {@link PathValidationUtils} inside
     * {@link MohFileStore}.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the directories are configuration; the file name is validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the directories are configuration; the file name is validated for directory containment via PathValidationUtils before use")
    private static SaveReportFileResult saveFileDetailed(File file, String fileName) {
        try {
            CarlosProperties props = CarlosProperties.getInstance();

            String place = props.getProperty("DOCUMENT_DIR");
            if (place == null || place.trim().isEmpty()) {
                LOGGER.error("DOCUMENT_DIR property is not configured for MOH report upload file {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(fileName));
                return SaveReportFileResult.failure(CONFIG_ERROR_MESSAGE);
            }
            File placeDir = new File(place).getCanonicalFile();
            if (!placeDir.exists() || !placeDir.isDirectory()) {
                LOGGER.error("DOCUMENT_DIR does not exist or is not a directory for MOH report upload file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(fileName), LogSafe.sanitize(place));
                return SaveReportFileResult.failure(CONFIG_ERROR_MESSAGE);
            }

            // Checked before the store: a missing inbox used to be found only after the
            // upload had been written to DOCUMENT_DIR.
            String inboxDir = props.getProperty("ONEDT_INBOX");
            if (inboxDir == null || inboxDir.trim().isEmpty()) {
                LOGGER.error("ONEDT_INBOX property is not configured for MOH report upload file {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(fileName));
                return SaveReportFileResult.failure(CONFIG_ERROR_MESSAGE);
            }
            File inboxDirFile = new File(inboxDir).getCanonicalFile();
            if (!inboxDirFile.exists() || !inboxDirFile.isDirectory()) {
                LOGGER.error("ONEDT_INBOX does not exist or is not a directory for MOH report upload file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(fileName), LogSafe.sanitize(inboxDir));
                return SaveReportFileResult.failure(CONFIG_ERROR_MESSAGE);
            }

            String requestedName;
            try {
                requestedName = PathValidationUtils.validatePath(fileName, placeDir).getName();
            } catch (SecurityException e) {
                LOGGER.error("Invalid MOH report upload filename provided: {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(fileName), LogSafe.exceptionTrace(e));
                return SaveReportFileResult.failure(FILE_ACCESS_ERROR_MESSAGE);
            }

            String storedName = MohFileStore.storeWithoutOverwriting(file.toPath(), requestedName, placeDir);
            MohFileStore.InboxCopy inboxCopy = MohFileStore.copyToInbox(file.toPath(), storedName, inboxDirFile);
            if (inboxCopy == MohFileStore.InboxCopy.FAILED) {
                // MohFileStore logged the reason; the stored upload stays in DOCUMENT_DIR.
                return SaveReportFileResult.failure(FILE_ACCESS_ERROR_MESSAGE);
            }
            return SaveReportFileResult.ok(storedName, inboxCopy);
        } catch (IOException | SecurityException e) {
            LOGGER.error("MOH report upload could not be stored for {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), LogSafe.exceptionTrace(e));
            return SaveReportFileResult.failure(FILE_ACCESS_ERROR_MESSAGE);
        }
    }

    /**
     * Read the uploaded MOH report file, dispatch to the right parser by
     * filename prefix, and stash the parser result in the model for the
     * view JSP.
     *
     * @param loggedInInfo logged-in user (passed through to {@code generateReportR})
     * @param fileName the source filename inside {@code pathDir}
     * @param pathDir the {@code carlos.properties} key holding the base directory
     * @param model receives what the page shows
     * @return success when the parser reports a clean read; a failure
     *         on missing file, validation failure, or partial-read mid-parse
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private MohReportReadResult getData(LoggedInInfo loggedInInfo, String fileName, String pathDir, Model model,
            PageMessages texts) {
        boolean isGot = false;

        try {
            CarlosProperties props = CarlosProperties.getInstance();
            String filepath = props.getProperty(pathDir);
            boolean bNewBilling = "true".equals(props.getProperty("isNewONbilling", ""));

            if (filepath == null || filepath.isBlank()) {
                LOGGER.error("{} property is not configured for MOH report file {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(pathDir), LogSafe.sanitize(fileName));
                return MohReportReadResult.failure(ReadFailureCategory.CONFIGURATION, CONFIG_ERROR_MESSAGE);
            }

            // Use PathValidationUtils to validate and get safe file path
            File safeDir = new File(filepath).getCanonicalFile();
            if (!safeDir.exists() || !safeDir.isDirectory()) {
                LOGGER.error("{} does not exist or is not a directory for MOH report file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(pathDir), LogSafe.sanitize(fileName),
                        LogSafe.sanitize(filepath));
                return MohReportReadResult.failure(ReadFailureCategory.CONFIGURATION, CONFIG_ERROR_MESSAGE);
            }
            File inputFile;
            try {
                inputFile = PathValidationUtils.validatePath(fileName, safeDir);
            } catch (SecurityException e) {
                LOGGER.error("Invalid MOH report filename provided for {}: {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(pathDir), LogSafe.sanitize(fileName), LogSafe.exceptionTrace(e));
                return MohReportReadResult.failure(ReadFailureCategory.FILE_ACCESS, FILE_ACCESS_ERROR_MESSAGE);
            }

            // Get the sanitized filename from the validated path
            String sanitizedFileName = inputFile.getName();
            if (sanitizedFileName.isEmpty()) {
                LOGGER.warn("MOH report filename empty after sanitization for {}", LogSafe.sanitize(fileName)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                return MohReportReadResult.failure(ReadFailureCategory.FILE_ACCESS, FILE_ACCESS_ERROR_MESSAGE);
            }

            String prefix = sanitizedFileName.substring(0, 1);
            String ReportName = "";

            // try-with-resources to close the FileInputStream on every exit path.
            try (FileInputStream file = new FileInputStream(inputFile)) {
                LOGGER.debug("File path: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(inputFile.getAbsolutePath()));

                if (prefix.compareTo("E") == 0 || prefix.compareTo("F") == 0) {
                    ReportName = "Claims Error Report";
                    BillingClaimsErrorReportParser hd = generateReportE(file, bNewBilling, sanitizedFileName);
                    model.addAttribute("claimsErrors", hd);
                    isGot = hd.isVerdict();
                } else if (prefix.compareTo("B") == 0) {
                    ReportName = "Claim Batch Acknowledgement Report";
                    BillingClaimBatchAcknowledgementReportParser hd = generateReportB(file, sanitizedFileName);
                    model.addAttribute("batchAcks", hd);
                    isGot = hd.verdict;
                } else if (prefix.compareTo("X") == 0) {
                    ReportName = "Claim File Rejection Report";
                    RejectedClaimFile rejected = generateReportX(file);
                    model.addAttribute("messages", rejected.messages());
                    isGot = rejected.complete();
                } else if (prefix.compareTo("R") == 0) {
                    ReportName = "EDT OBEC Output Specification";
                    BillingEdtObecOutputSpecificationParser hd = generateReportR(loggedInInfo, file, model, sanitizedFileName);
                    model.addAttribute("outputSpecs", hd);
                    if (!hd.verdict) {
                        // The error route does not render the success JSP's apply summary.
                        String reason = hd.getFailureReason();
                        if (reason == null) {
                            return MohReportReadResult.failure(ReadFailureCategory.OBEC_REJECTED,
                                    "Output specification apply rolled back. No records applied ("
                                            + hd.getAttemptedRecordCount() + " read).");
                        }
                        return MohReportReadResult.failure(ReadFailureCategory.OBEC_REJECTED,
                                reason + ". No records applied (" + hd.getAttemptedRecordCount() + " read).");
                    }
                    isGot = true;
                } else if (prefix.compareTo("L") == 0) {
                    ReportName = "OUTSIDE USE REPORT";
                    model.addAttribute("filename", sanitizedFileName);
                    isGot = true;
                } else {
                    // Unrecognized prefix — supported set is E/F/B/X/R/L. The
                    // caller renders errors.incorrectFileFormat; without this
                    // log the operator can't see what prefix actually arrived.
                    LOGGER.warn( // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                            "Unrecognized MOH report prefix [{}] for file {} — supported prefixes are E/F/B/X/R/L",
                            LogSafe.sanitize(prefix),
                            LogSafe.sanitize(sanitizedFileName));
                    return MohReportReadResult.failure(ReadFailureCategory.FORMAT, texts.text("errors.incorrectFileFormat"));
                }
            }

            model.addAttribute("ReportName", ReportName);
            if (!isGot) {
                LOGGER.warn("MOH report parser returned unsuccessful verdict for file {} from {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(sanitizedFileName), LogSafe.sanitize(pathDir));
                return MohReportReadResult.failure(ReadFailureCategory.FORMAT, texts.text("errors.incorrectFileFormat"));
            }
        } catch (FileNotFoundException fnfe) {
            LOGGER.error("MOH report upload - file not found at validated path for {}: {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(pathDir), LogSafe.sanitize(fileName), LogSafe.exceptionTrace(fnfe));
            return MohReportReadResult.failure(ReadFailureCategory.FILE_ACCESS, FILE_ACCESS_ERROR_MESSAGE);
        } catch (BillingFileImportException importFailure) {
            LOGGER.error("MOH report import failed for {} from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), LogSafe.sanitize(pathDir), LogSafe.exceptionTrace(importFailure));
            return MohReportReadResult.failure(ReadFailureCategory.IMPORT, IMPORT_ERROR_MESSAGE);
        } catch (IOException ioe) {
            LOGGER.error("MOH report upload - IO error reading {} from {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(fileName), LogSafe.sanitize(pathDir), LogSafe.exceptionTrace(ioe));
            return MohReportReadResult.failure(ReadFailureCategory.FILE_ACCESS, FILE_ACCESS_ERROR_MESSAGE);
        }

        return MohReportReadResult.ok();
    }

    /**
     * Generate the Claims Error Report (E-prefix files).
     *
     * @param file open input stream over the uploaded report
     * @param bB {@code true} when the new ON-billing import path is enabled
     *           (routes through {@link BillingClaimsErrorReportImportService}),
     *           {@code false} for the legacy parse-only path
     * @param filename original filename — used by the import service for audit
     * @return populated parser carrying parsed records and a {@code verdict}
     *         flag indicating whether the read completed cleanly
     */
    private BillingClaimsErrorReportParser generateReportE(FileInputStream file, boolean bB, String filename) {
        BillingClaimsErrorReportParser hd = null;
        if (bB) {
            hd = claimsErrorReportImportService.importStream(file, filename);
        } else {
            hd = new BillingClaimsErrorReportParser(file, filename);
        }

        return hd;
    }

    private static MohReportReadResult preferredFailure(MohReportReadResult first, MohReportReadResult second) {
        if (first.success()) return first;
        if (second.success()) return second;
        return first.failureCategory().priority() >= second.failureCategory().priority() ? first : second;
    }

    private enum ReadFailureCategory {
        NONE(0),
        FILE_ACCESS(1),
        CONFIGURATION(2),
        FORMAT(3),
        IMPORT(4),
        OBEC_REJECTED(5);

        private final int priority;

        ReadFailureCategory(int priority) {
            this.priority = priority;
        }

        int priority() {
            return priority;
        }
    }

    private record MohReportReadResult(boolean success, ReadFailureCategory failureCategory,
                                       String operatorMessage) {
        static MohReportReadResult ok() {
            return new MohReportReadResult(true, ReadFailureCategory.NONE, "");
        }

        static MohReportReadResult failure(ReadFailureCategory failureCategory, String operatorMessage) {
            return new MohReportReadResult(false, failureCategory, operatorMessage);
        }
    }

    /**
     * Outcome of storing an upload: on success, the name it is stored under in
     * {@code DOCUMENT_DIR} (its own or a numbered form) and what became of its inbox copy.
     */
    private record SaveReportFileResult(boolean success, String operatorMessage, String storedName,
                                        MohFileStore.InboxCopy inboxCopy) {
        static SaveReportFileResult ok(String storedName, MohFileStore.InboxCopy inboxCopy) {
            return new SaveReportFileResult(true, "", storedName, inboxCopy);
        }

        static SaveReportFileResult failure(String operatorMessage) {
            return new SaveReportFileResult(false, operatorMessage, null, null);
        }
    }

    /**
     * Generate Claim Batch Acknowledgement Report (B).
     *
     * @param file
     * @return batch acknowledgement report parser
     */
    private BillingClaimBatchAcknowledgementReportParser generateReportB(FileInputStream file, String filename) {
        BillingClaimBatchAcknowledgementReportParser hd = new BillingClaimBatchAcknowledgementReportParser(
                file, filename);

        return hd;
    }

    /** @param complete {@code false} if the file could not be read to its end */
    private record RejectedClaimFile(List<String> messages, boolean complete) {
    }

    /**
     * Generate Claim File Rejection Report (X).
     *
     * @param file the file input stream to process
     * @return the lines of the report
     */
    private static RejectedClaimFile generateReportX(FileInputStream file) {
        List<String> messages = new ArrayList<>();
        messages.add("M01 | Message Reason         Length     Msg Type   Filler  Record Image");
        messages.add("M02 | File:    File Name    Date:   Mail Date   Time: Mail Time     Process Date");
        InputStreamReader reader = new InputStreamReader(file);
        BufferedReader input = new BufferedReader(reader);
        String nextline = null;
        int rowNumber = 0;
        try {
            while ((nextline = input.readLine()) != null) {
                rowNumber++;
                String headerCount = nextline.substring(2, 3);

                if (headerCount.compareTo("1") == 0) {
                    String recordLength = nextline.substring(23, 28);
                    String msgType = nextline.substring(28, 31);
                    String filler = nextline.substring(32, 39);
                    String error = nextline.substring(39, 76);
                    String explain = nextline.substring(3, 23);
                    String msg = "M01 | " + explain + "   " + recordLength + "   " + msgType + "   " + filler + "   "
                            + URLEncoder.encode(error, "UTF-8");
                    messages.add(msg);

                }
                if (headerCount.compareTo("2") == 0) {
                    String mailFile = nextline.substring(8, 20);
                    String mailDate = nextline.substring(25, 33);
                    String mailTime = nextline.substring(38, 44);
                    String batchProcessDate = nextline.substring(50, 58);
                    String msg = "M02 | File:   " + mailFile + "    " + "Date:   " + mailDate + "   " + "Time: "
                            + mailTime + "     PDate: " + batchProcessDate;
                    messages.add(msg);
                }
            }

        } catch (IOException ioe) {
            LOGGER.error("I/O error parsing MOH X-report claim-rejection file: {}", LogSafe.exceptionTrace(ioe));
            return new RejectedClaimFile(messages, false);
        } catch (StringIndexOutOfBoundsException ioe) {
            LOGGER.warn("Malformed MOH X-report row (row={}, length={}): {}",
                    rowNumber, nextline == null ? 0 : nextline.length(), LogSafe.exceptionTrace(ioe));
            return new RejectedClaimFile(messages, false);
        }
        return new RejectedClaimFile(messages, true);
    }

    /**
     * Generate the EDT OBEC Output Specification report (R-prefix files).
     *
     * @param loggedInInfo logged-in user — recorded as the eligibility-check
     *                     audit subject by the parser
     * @param file open input stream over the uploaded report
     * @return populated parser carrying the spec records and a {@code verdict}
     *         flag indicating whether the read completed cleanly
     */
    private BillingEdtObecOutputSpecificationParser generateReportR(LoggedInInfo loggedInInfo,
                                                                    FileInputStream file,
                                                                    Model model,
                                                                    String filename) {
        BillingEdtObecOutputSpecificationParser hd =
                new BillingEdtObecOutputSpecificationParser(loggedInInfo, file,
                        batchEligibilityDao, demographicManager, providerDao, filename);

        if (!hd.verdict) {
            // Never apply a prefix of a malformed eligibility file.
            model.addAttribute("obecApplyResult",
                    new BillingObecOutputApplyService.ApplyResult(
                            0, hd.getAttemptedRecordCount(), List.of(hd.getFailureReason())));
            return hd;
        }

        // Atomic apply: any per-row failure rolls back every prior
        // ver="##" (HIN-flagged-invalid) mark in this file. The
        // injected service is the @Transactional proxy (direct
        // construction would bypass it).
        try {
            BillingObecOutputApplyService.ApplyResult applyResult =
                    obecOutputApplyService.applyOutputSpec(loggedInInfo, hd.getEdtObecOutputSpecificationRecords());
            model.addAttribute("obecApplyResult", applyResult);
        } catch (RuntimeException e) {
            LOGGER.error("OBEC output-spec apply rolled back; demographic graph unchanged: {}",
                    LogSafe.exceptionTrace(e));
            model.addAttribute("obecApplyResult",
                    new BillingObecOutputApplyService.ApplyResult(
                            0, hd.getAttemptedRecordCount(),
                            List.of("Output specification apply rolled back; demographic graph unchanged")));
            hd.verdict = false;
        }

        return hd;
    }
}
