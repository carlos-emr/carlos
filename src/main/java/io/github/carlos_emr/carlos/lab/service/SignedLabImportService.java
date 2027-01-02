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
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.StoreOutcome;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.HHSEmrDownloadHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.lab.service.LabSenderLoader.Sender;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Takes an encrypted report from a registered laboratory interface: decrypts it, checks the signature of the sender and stores the
 * report. The answer is written for a program, which sends the report again unless it reads that it has arrived.
 */
@Service
public class SignedLabImportService {

    private static final String UPLOADED = "uploaded";
    private static final Logger LOG = MiscUtils.getLogger();

    private final LabSenderLoader senders;
    private final FileUploadCheckDao fileUploadCheckDao;
    private final PlatformTransactionManager transactionManager;
    private final MessageUploader messageUploader;
    private final RepeatedLabReport repeatedLabReport;
    private final PhsStarHandlerFactory phsStarHandlerFactory;

    /**
     * Creates the signed lab import service backed by Spring-managed upload dependencies.
     *
     * @param senders LabSenderLoader sender key loader
     * @param fileUploadCheckDao FileUploadCheckDao upload checksum DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param messageUploader MessageUploader report uploader and cleaner
     * @param repeatedLabReport RepeatedLabReport duplicate detector
     * @param phsStarHandlerFactory PhsStarHandlerFactory PHS/STAR handler factory
     */
    public SignedLabImportService(LabSenderLoader senders,
                                  FileUploadCheckDao fileUploadCheckDao,
                                  PlatformTransactionManager transactionManager,
                                  MessageUploader messageUploader,
                                  RepeatedLabReport repeatedLabReport,
                                  PhsStarHandlerFactory phsStarHandlerFactory) {
        this.senders = senders;
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.transactionManager = transactionManager;
        this.messageUploader = messageUploader;
        this.repeatedLabReport = repeatedLabReport;
        this.phsStarHandlerFactory = phsStarHandlerFactory;
    }

    /**
     * What the interface has sent.
     *
     * @param key the key of the message, encrypted for this server
     * @param signature the signature of the sender over the decrypted message
     * @param address where the request came from
     */
    public record Delivery(MultipartFile file, String service, String key, String signature, String address) {
    }

    /**
     * @param outcome the word the sender reads
     * @param audit what the handler of the format says about it; {@code null} if it was not asked
     * @param status the HTTP status for a sender that wants one
     * @param reasonNamed whether {@code audit} says which part of the message was refused, so that the sender has to get it
     */
    public record Answer(String outcome, String audit, int status, boolean reasonNamed) {

        /** For a request without a usable file. The status stays 200, which is what senders get for it. */
        public static Answer withoutFile() {
            return new Answer("exception", "", HttpServletResponse.SC_OK, false);
        }

        private static Answer failure() {
            return new Answer("exception", "", HttpServletResponse.SC_INTERNAL_SERVER_ERROR, false);
        }
    }

    public Answer receive(LoggedInInfo user, Delivery delivery) {
        if (delivery.file() == null) {
            LOG.error("No file provided for upload");
            return Answer.withoutFile();
        }
        try {
            PathValidationUtils.validateStrictFileName(delivery.file().getOriginalFilename());
        } catch (FileValidationException _) {
            return Answer.withoutFile();
        }
        File staged = null;
        try {
            Sender sender = senders.load(delivery.service());
            // Until the signature is checked nothing of the message lies in the document directory.
            staged = PathValidationUtils.createSecureTempFile("LabUploadVerify", ".tmp");
            if (staged.getCanonicalFile().toPath().startsWith(
                    PathValidationUtils.getRequiredDocumentDirectory().getCanonicalFile().toPath())) {
                throw new IOException("Lab verification temporary file must be outside DOCUMENT_DIR");
            }
            decrypt(delivery, staged);
            return SignedLabMessage.isSignedBy(sender.publicKey(), delivery.signature(), staged)
                    ? save(user, delivery, sender, staged) : notSigned();
        } catch (Exception failure) {
            LOG.error("Error: {}", LogSafe.exceptionTrace(failure));
            return Answer.failure();
        } finally {
            deleteStaged(staged);
        }
    }

    private void decrypt(Delivery delivery, File staged) throws IOException, GeneralSecurityException {
        try (InputStream encrypted = delivery.file().getInputStream()) {
            stage(SignedLabMessage.decrypt(encrypted, delivery.key(), senders.receiverKey()), staged);
        }
    }

    /** Writes into the temporary file that is there already, so that it keeps its permissions. */
    static void stage(InputStream decrypted, File staged) throws IOException {
        try (InputStream in = decrypted;
                OutputStream out = Files.newOutputStream(staged.toPath(),
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            in.transferTo(out);
        }
    }

    private Answer save(LoggedInInfo user, Delivery delivery, Sender sender, File staged) throws Exception {
        String path;
        try (InputStream verified = new BufferedInputStream(Files.newInputStream(staged.toPath()))) {
            path = "PDFDOC".equals(sender.type())
                    ? Utilities.savePdfFile(verified, staged.getName()) : Utilities.saveFile(verified, staged.getName());
        }
        if (path == null) {
            throw new IOException("Lab file save returned no path");
        }
        File saved = PathValidationUtils.validateExistingDocumentPath(path);
        // Nothing refers to this file before it is handed over, and each attempt of the sender writes another one.
        boolean ours = true;
        try {
            // The bytes that are stored are the ones that have to be signed.
            if (!SignedLabMessage.isSignedBy(sender.publicKey(), delivery.signature(), saved)) {
                return notSigned();
            }
            MessageHandler handler = HandlerClassFactory.getHandler(sender.type());
            if ("HHSEMR".equals(sender.type()) && isForNobodyHere(saved)) {
                LOG.info("Filtering out HHS EMR lab: client reference has no matching provider");
                // The file stays: the clinic has the report, it is only not in an inbox.
                ours = false;
                return new Answer(UPLOADED, null, HttpServletResponse.SC_OK, false);
            }
            File directory = PathValidationUtils.getRequiredDocumentDirectory();
            ours = false;
            return store(user, delivery, handler, saved, directory);
        } finally {
            if (ours) {
                discard(saved);
            }
        }
    }

    /** From here the file belongs to {@link FileUploadCheck}, which removes it unless a stored report may use it. */
    private Answer store(LoggedInInfo user, Delivery delivery, MessageHandler handler, File saved, File directory)
            throws Exception {
        AtomicReference<String> audit = new AtomicReference<>();
        // A failed look for an earlier upload throws. "uploaded previously" would tell the sender that the report has arrived.
        StoreOutcome stored = FileUploadCheck.storeSavedFileIfNew(saved, directory, saved.getName(), "0",
                fileUploadCheckDao, transactionManager, checksumId -> {
                    if (handler == null) {
                        return false;
                    }
                    audit.set(handler.parse(user, delivery.service(), saved.getPath(), checksumId, delivery.address(),
                            messageUploader, repeatedLabReport, phsStarHandlerFactory));
                    return audit.get() != null;
                });
        if (stored == StoreOutcome.STORED) {
            return new Answer(UPLOADED, audit.get(), HttpServletResponse.SC_OK, false);
        }
        if (stored == StoreOutcome.ALREADY_RECORDED) {
            return new Answer("uploaded previously", "", HttpServletResponse.SC_CONFLICT, false);
        }
        return notStored(handler);
    }

    private static Answer notStored(MessageHandler handler) {
        String reason = handler == null ? null : handler.getRejectionReason();
        if (handler != null && handler.isNotApplied()) {
            // The word says that nothing was stored and that the same file is still accepted. The status is no failure: the
            // interface of a hospital also names patients whom the clinic never had, and a failure would hold it up.
            return new Answer("not applied", reason, HttpServletResponse.SC_OK, false);
        }
        return new Answer("upload failed", reason == null ? "" : reason, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, reason != null);
    }

    private static Answer notSigned() {
        LOG.info("failed to validate");
        return new Answer("validation failed", "", HttpServletResponse.SC_NOT_ACCEPTABLE, false);
    }

    /** Whether the clinic wants only the reports of its own providers and this one was ordered by somebody else. */
    private static boolean isForNobodyHere(File saved) throws Exception {
        if (!"true".equals(CarlosProperties.getInstance().getProperty("lab.hhsemr.filter_ordering_provider", "false"))) {
            return false;
        }
        LOG.info("Applying filter to HHS EMR lab");
        HHSEmrDownloadHandler report = new HHSEmrDownloadHandler();
        report.init(FileUtils.readFileToString(saved, StandardCharsets.UTF_8));
        return OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", report.getClientRef()) == null;
    }

    /** The answer is decided already, so a failure is only logged. */
    private static void deleteStaged(File staged) {
        if (staged == null) {
            return;
        }
        try {
            Files.deleteIfExists(staged.toPath());
        } catch (IOException | RuntimeException failure) {
            LOG.error("Could not remove staged lab upload; temporary copy requires cleanup: {}", LogSafe.exceptionTrace(failure));
        }
    }

    private static void discard(File saved) {
        try {
            FileUploadCheck.discardUnreferenced(saved, PathValidationUtils.getRequiredDocumentDirectory());
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Could not resolve DOCUMENT_DIR to remove an unstored lab upload: {}", LogSafe.exceptionTrace(failure));
        }
    }
}
