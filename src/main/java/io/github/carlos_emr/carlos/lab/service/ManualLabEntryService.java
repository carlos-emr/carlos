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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.CMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.GDMLLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.MDSLabHL7Generator;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Stores the laboratory reports that staff type in. A report becomes the HL7 message that its laboratory would have
 * sent, and is read in like one.
 */
@Service
public class ManualLabEntryService {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Stored with every report. The reports of earlier years carry the same name, so that a search finds all of them.
     */
    private static final String SERVICE_NAME = "SubmitLabByForm2Action";

    private static final String NOT_STORED = "oscarMDS.createLab.submitError";
    private static final int STORAGE_NOT_STARTED = -1;

    private static final SecureRandom random = new SecureRandom();

    private final FileUploadCheckDao fileUploadCheckDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final PlatformTransactionManager transactionManager;
    private final MessageUploader messageUploader;
    private final RepeatedLabReport repeatedLabReport;
    private final PhsStarHandlerFactory phsStarHandlerFactory;

    /**
     * Creates the manual lab entry service backed by Spring-managed upload dependencies.
     *
     * @param fileUploadCheckDao FileUploadCheckDao upload checksum DAO
     * @param providerLabRoutingDao ProviderLabRoutingDao provider routing DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param messageUploader MessageUploader report uploader and cleaner
     * @param repeatedLabReport RepeatedLabReport duplicate detector
     * @param phsStarHandlerFactory PhsStarHandlerFactory PHS/STAR handler factory
     */
    public ManualLabEntryService(FileUploadCheckDao fileUploadCheckDao,
                                 ProviderLabRoutingDao providerLabRoutingDao,
                                 PlatformTransactionManager transactionManager,
                                 MessageUploader messageUploader,
                                 RepeatedLabReport repeatedLabReport,
                                 PhsStarHandlerFactory phsStarHandlerFactory) {
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.transactionManager = transactionManager;
        this.messageUploader = messageUploader;
        this.repeatedLabReport = repeatedLabReport;
        this.phsStarHandlerFactory = phsStarHandlerFactory;
    }

    /** What became of a report that got as far as the database. */
    public enum Outcome {
        /** The report is stored, and is in the inbox of its provider. */
        STORED,
        /** The same file was there already; nothing new was stored. */
        ALREADY_RECORDED,
        /** It may be stored or not: the user has to look into the inbox before trying again. */
        UNKNOWN
    }

    /**
     * @param outcome {@code null} if nothing was stored and the user may repair the form and send it again
     * @param problem the key of the text that says why, or {@code null}
     */
    public record Result(Outcome outcome, String problem) {
        private static Result of(Outcome outcome) {
            return new Result(outcome, null);
        }

        private static Result refused(String problem) {
            return new Result(null, problem);
        }
    }

    /**
     * Stores a report for the inbox of the user.
     *
     * @param address the user's computer, for the audit
     */
    public Result submit(Lab lab, LoggedInInfo user, String address) {
        String message = generateMessage(lab);
        // The readers accept a message that only the general one can open, and it would show an empty report.
        if (!ManualLabMessageValidator.isReadBack(lab, message)) {
            logger.error("The generated HL7 message does not read back every entered result; nothing was stored");
            return Result.refused("oscarMDS.createLab.validation.notReadBack");
        }
        String path = Utilities.saveFile(new ByteArrayInputStream(message.getBytes(StandardCharsets.UTF_8)),
                "Lab" + user.getLoggedInProviderNo() + random.nextInt(1000) + ".hl7");
        if (path == null) {
            logger.error("Lab file save returned no path; aborting lab submission");
            return Result.refused(NOT_STORED);
        }
        try {
            File folder = PathValidationUtils.getRequiredDocumentDirectory();
            File file = PathValidationUtils.validateExistingDocumentPath(path);
            MessageHandler reader = HandlerClassFactory.getHandler(lab.getLabName());
            if (reader != null) {
                return store(file, folder, reader, user, address);
            }
            FileUploadCheck.discardUnreferenced(file, folder);
        } catch (IOException unavailable) {
            logger.error("The folder of the documents is not available: {}", LogSafe.exceptionTrace(unavailable));
        }
        return Result.refused(NOT_STORED);
    }

    private Result store(File file, File folder, MessageHandler reader, LoggedInInfo user, String address) {
        AtomicInteger completion = new AtomicInteger(STORAGE_NOT_STARTED);
        try {
            return switch (FileUploadCheck.storeSavedFileIfNew(file, folder, file.getName(),
                    user.getLoggedInProviderNo(), fileUploadCheckDao, transactionManager, checksum -> {
                        observeCompletion(completion);
                        return readAndRoute(file, checksum, reader, user, address);
                    })) {
                case STORED -> Result.of(Outcome.STORED);
                case ALREADY_RECORDED -> Result.of(Outcome.ALREADY_RECORDED);
                case REJECTED -> Result.refused(NOT_STORED);
            };
        } catch (Exception failure) {
            logger.error("Lab submission storage raised an exception: {}", LogSafe.exceptionTrace(failure));
            // A commit can succeed and its confirmation be lost, so the kind of the exception does not tell whether the
            // report is stored.
            return switch (completion.get()) {
                case STORAGE_NOT_STARTED, TransactionSynchronization.STATUS_ROLLED_BACK -> Result.refused(NOT_STORED);
                case TransactionSynchronization.STATUS_COMMITTED -> Result.of(Outcome.STORED);
                default -> Result.of(Outcome.UNKNOWN);
            };
        }
    }

    /** Keeps the end of the current transaction in {@code completion}. */
    private static void observeCompletion(AtomicInteger completion) {
        completion.set(TransactionSynchronization.STATUS_UNKNOWN);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    completion.set(status);
                }
            });
        }
    }

    /** @return {@code false} if the reader did not take the report, so that nothing of it stays in the database */
    private boolean readAndRoute(File file, int checksum, MessageHandler reader, LoggedInInfo user,
                                 String address) {
        String parsed = reader.parse(user, SERVICE_NAME, file.getPath(), checksum, address,
                messageUploader, repeatedLabReport, phsStarHandlerFactory);
        Integer report = reader.getLastLabNo();
        if (parsed == null || report == null || report <= 0) {
            return false;
        }
        new ProviderLabRouting(providerLabRoutingDao, transactionManager)
                .routeMagic(report, user.getLoggedInProviderNo(), "HL7");
        return true;
    }

    /** An unknown laboratory gets a message of CML. */
    private static String generateMessage(Lab lab) {
        return switch (StringUtils.trimToEmpty(lab.getLabName()).toUpperCase(Locale.ROOT)) {
            case "MDS" -> MDSLabHL7Generator.generate(lab);
            case "GDML" -> GDMLLabHL7Generator.generate(lab);
            default -> CMLLabHL7Generator.generate(lab);
        };
    }
}
