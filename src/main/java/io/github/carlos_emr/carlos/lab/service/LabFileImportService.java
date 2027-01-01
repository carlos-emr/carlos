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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

import org.apache.logging.log4j.Logger;
import org.springframework.core.io.InputStreamSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.FirstUpload;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.StoreOutcome;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/** Reads in the laboratory files that staff upload. */
@Service
public class LabFileImportService {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Stored with every report. The reports of earlier years carry the same name, so that a search finds all of them.
     */
    private static final String SERVICE_NAME = "InsideLabUpload2Action";

    private final FileUploadCheckDao fileUploadCheckDao;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final PlatformTransactionManager transactionManager;
    private final MessageUploader messageUploader;
    private final RepeatedLabReport repeatedLabReport;
    private final PhsStarHandlerFactory phsStarHandlerFactory;

    /**
     * Creates the file import service backed by Spring-managed upload dependencies.
     *
     * @param fileUploadCheckDao FileUploadCheckDao upload checksum DAO
     * @param hl7TextMessageDao Hl7TextMessageDao stored HL7 message DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param messageUploader MessageUploader report uploader and cleaner
     * @param repeatedLabReport RepeatedLabReport duplicate detector
     * @param phsStarHandlerFactory PhsStarHandlerFactory PHS/STAR handler factory
     */
    public LabFileImportService(FileUploadCheckDao fileUploadCheckDao,
                                Hl7TextMessageDao hl7TextMessageDao,
                                PlatformTransactionManager transactionManager,
                                MessageUploader messageUploader,
                                RepeatedLabReport repeatedLabReport,
                                PhsStarHandlerFactory phsStarHandlerFactory) {
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.hl7TextMessageDao = hl7TextMessageDao;
        this.transactionManager = transactionManager;
        this.messageUploader = messageUploader;
        this.repeatedLabReport = repeatedLabReport;
        this.phsStarHandlerFactory = phsStarHandlerFactory;
    }

    public enum Outcome {
        COMPLETED,
        FAILED,
        INVALID,
        /** The file is in order, but the patient it updates is not on file. */
        NOT_APPLIED,
        EXISTS
    }

    /**
     * @param reason why an invalid file was refused, in words for the user; {@code null} if its reader does not say
     * @param first  how a file that exists already came in; {@code null} if that is not known
     */
    public record Result(Outcome outcome, String reason, FirstUpload first) {
        private static Result of(Outcome outcome) {
            return new Result(outcome, null, null);
        }
    }

    /**
     * Finds a type that staff typed, in any letter case. A file must not be read in under an unknown one: the general
     * reader would take it, and what it made of it would keep the file from being uploaded again under its right type.
     */
    public Optional<String> findType(String typed) {
        String wanted = typed.trim();
        return Stream.concat(listedTypes(), HandlerClassFactory.configuredTypes().stream())
                .filter(known -> String.CASE_INSENSITIVE_ORDER.compare(known, wanted) == 0).findFirst();
    }

    /**
     * Stores the reports of a file together with its checksum. A file that fails leaves nothing behind, so it can be
     * uploaded again.
     *
     * @param type    {@code null} leaves the file to the general reader
     * @param address the user's computer, for the audit
     */
    public Result importFile(InputStreamSource content, String name, String type, LoggedInInfo user, String address) {
        try {
            String path = Utilities.saveFile(content.getInputStream(), name);
            if (path == null) {
                logger.error("Unable to save uploaded lab file");
                return Result.of(Outcome.FAILED);
            }
            File saved = PathValidationUtils.validateExistingDocumentPath(path);
            MessageHandler reader = HandlerClassFactory.getHandler(type);
            StoreOutcome stored = FileUploadCheck.storeSavedFileIfNew(saved,
                    PathValidationUtils.getRequiredDocumentDirectory(), saved.getName(), user.getLoggedInProviderNo(),
                    fileUploadCheckDao, transactionManager,
                    checksum -> reader.parse(user, SERVICE_NAME, path, checksum, address,
                            messageUploader, repeatedLabReport, phsStarHandlerFactory) != null);
            return switch (stored) {
                case STORED -> Result.of(Outcome.COMPLETED);
                case ALREADY_RECORDED -> new Result(Outcome.EXISTS, null, findFirstUpload(content));
                case REJECTED -> reader.isNotApplied() ? Result.of(Outcome.NOT_APPLIED)
                        : new Result(Outcome.INVALID, reader.getRejectionReason(), null);
            };
        } catch (Exception failure) {
            // The other files of the upload may be fine. The text of the exception can hold the name of the file, and
            // with it that of a patient.
            logger.error("Error occurred while processing uploaded lab file: {}", LogSafe.exceptionTrace(failure));
            return Result.of(Outcome.FAILED);
        }
    }

    /**
     * Names the type only if it is one of the list: for a typed one, and for those the general reader takes, an
     * internal name is stored.
     */
    private FirstUpload findFirstUpload(InputStreamSource content) {
        try (InputStream stream = content.getInputStream()) {
            return FileUploadCheck.findFirstUpload(stream, fileUploadCheckDao, hl7TextMessageDao)
                    .filter(first -> first.uploadedOn() != null)
                    .map(first -> new FirstUpload(first.uploadedOn(),
                            listedTypes().filter(type -> type.equals(first.labType())).findFirst().orElse(null)))
                    .orElse(null);
        } catch (IOException | RuntimeException failure) {
            logger.warn("Could not look up the first upload of a duplicate lab file: {}",
                    LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    private static Stream<String> listedTypes() {
        return Arrays.stream(LabType.values()).map(LabType::name);
    }
}
