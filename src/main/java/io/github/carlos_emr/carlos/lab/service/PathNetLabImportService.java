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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.StoreOutcome;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.Connection;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.Message;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores a batch of reports from PathNet and keeps the file in the document directory. The answer is one of the words below, for which
 * the page has its sentences.
 */
@Service
public class PathNetLabImportService {

    public static final String EXCEPTION = "exception";
    static final String SUCCESS = "success";
    static final String UPLOADED_PREVIOUSLY = "uploadedPreviously";

    private static final Logger LOG = MiscUtils.getLogger();

    private final Hl7MessageDao hl7MessageDao;
    private final Hl7MshDao hl7MshDao;
    private final Hl7PidDao hl7PidDao;
    private final Hl7OrcDao hl7OrcDao;
    private final Hl7ObrDao hl7ObrDao;
    private final Hl7ObxDao hl7ObxDao;
    private final Hl7LinkDao hl7LinkDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final MrpRoutingService mrpRoutingService;
    private final FileUploadCheckDao fileUploadCheckDao;
    private final PlatformTransactionManager transactionManager;

    @Autowired
    public PathNetLabImportService(
            Hl7MessageDao hl7MessageDao,
            Hl7MshDao hl7MshDao,
            Hl7PidDao hl7PidDao,
            Hl7OrcDao hl7OrcDao,
            Hl7ObrDao hl7ObrDao,
            Hl7ObxDao hl7ObxDao,
            Hl7LinkDao hl7LinkDao,
            PatientLabRoutingDao patientLabRoutingDao,
            ProviderLabRoutingDao providerLabRoutingDao,
            ProviderDao providerDao,
            DemographicDao demographicDao,
            MrpRoutingService mrpRoutingService,
            FileUploadCheckDao fileUploadCheckDao,
            PlatformTransactionManager transactionManager) {
        this.hl7MessageDao = hl7MessageDao;
        this.hl7MshDao = hl7MshDao;
        this.hl7PidDao = hl7PidDao;
        this.hl7OrcDao = hl7OrcDao;
        this.hl7ObrDao = hl7ObrDao;
        this.hl7ObxDao = hl7ObxDao;
        this.hl7LinkDao = hl7LinkDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.mrpRoutingService = mrpRoutingService;
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.transactionManager = transactionManager;
    }

    /**
     * @throws io.github.carlos_emr.carlos.utility.FileValidationException if the name of the file cannot be used
     */
    public String receive(String provider, MultipartFile sent) {
        String name = PathValidationUtils.validateStrictFileName(sent.getOriginalFilename());
        try {
            // Read once, so that the checksum, the reports and the kept file are all of the same bytes.
            return new Batch(this, name, sent.getBytes()).store(provider);
        } catch (IOException failure) {
            LOG.error("A PathNet upload could not be read: {}", LogSafe.exceptionTrace(failure));
            return EXCEPTION;
        }
    }

    /** One upload on its way into the database and into the document directory. */
    private static final class Batch {

        private final PathNetLabImportService owner;
        private final String name;
        private final byte[] content;
        /** The file in the document directory, unless a confirmed rollback has removed it. */
        private File kept;

        private Batch(PathNetLabImportService owner, String name, byte[] content) {
            this.owner = owner;
            this.name = name;
            this.content = content;
        }

        /**
         * The checksum is recorded in the transaction of the reports, so a failure leaves neither and the next attempt stores them.
         */
        private String store(String provider) {
            try {
                StoreOutcome stored = FileUploadCheck.storeIfNew(name, () -> new ByteArrayInputStream(content), provider,
                        owner.fileUploadCheckDao, owner.transactionManager,
                        _ -> storeMessages() && keepUnlessRolledBack());
                if (stored == StoreOutcome.STORED) {
                    return SUCCESS;
                }
                if (stored == StoreOutcome.ALREADY_RECORDED) {
                    return UPLOADED_PREVIOUSLY;
                }
            } catch (FileUploadCheck.LookupFailedException unknown) {
                LOG.error("Could not check a PathNet upload's checksum: {}", LogSafe.exceptionTrace(unknown.getCause()));
            } catch (Exception failure) {
                LOG.error("PathNet upload could not be stored: {}", LogSafe.exceptionTrace(failure));
            }
            // What was not stored is kept as well, so that somebody can find out why. If a file is there already, nobody knows
            // whether the commit has reached the database, and a second copy would not help.
            if (kept == null) {
                keep();
            }
            return EXCEPTION;
        }

        /** @return {@code false} if there is nothing in the batch: it is refused, and may be sent again */
        private boolean storeMessages() throws Exception {
            List<String> messages = new Connection().Retrieve(new ByteArrayInputStream(content));
            if (messages == null || messages.isEmpty()) {
                return false;
            }
            String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            for (String text : messages) {
                Message message = new Message(
                        now,
                        owner.hl7MessageDao,
                        owner.hl7MshDao,
                        owner.hl7PidDao,
                        owner.hl7OrcDao,
                        owner.hl7ObrDao,
                        owner.hl7ObxDao,
                        owner.hl7LinkDao,
                        owner.patientLabRoutingDao,
                        owner.providerLabRoutingDao,
                        owner.providerDao,
                        owner.demographicDao,
                        owner.mrpRoutingService,
                        owner.transactionManager);
                message.Parse(text);
                message.ToDatabase();
            }
            return true;
        }

        /** A batch whose file cannot be written is not stored either: afterwards it would be refused as known. */
        private boolean keepUnlessRolledBack() {
            if (!keep()) {
                return false;
            }
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        if (status == STATUS_ROLLED_BACK) {
                            remove();
                        }
                    }
                });
            }
            return true;
        }

        /** @return whether the whole file is written */
        private boolean keep() {
            try {
                File directory = PathValidationUtils.resolveConfiguredDirectory(
                        CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "PathNet lab upload directory");
                File target = PathValidationUtils.validateGeneratedChildPath(PathValidationUtils.validateGeneratedFileName(
                        "LabUpload." + name + "." + new Date().getTime()), directory);
                // The time is all that makes the name unique, so a file of this name can belong to another upload.
                try (OutputStream out = Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    kept = target;
                    out.write(content);
                }
                return true;
            } catch (FileAlreadyExistsException _) {
                LOG.error("Generated lab upload name is already in use; upload not written");
            } catch (IOException | SecurityException failure) {
                // The text of the exception is the path, and that contains the name the sender gave the file.
                LOG.error("Error writing PathNet lab upload: {}", LogSafe.exceptionTrace(failure));
                remove();
            }
            return false;
        }

        /** What cannot be deleted still counts as kept, so that no second copy is written beside it. */
        private void remove() {
            if (kept == null) {
                return;
            }
            try {
                Files.deleteIfExists(kept.toPath());
                kept = null;
            } catch (IOException | SecurityException failure) {
                LOG.error("Error deleting partial lab upload output ({})", failure.getClass().getSimpleName());
            }
        }
    }
}
