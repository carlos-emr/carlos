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


package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.LabPatientPhysicianInfoDao;
import io.github.carlos_emr.carlos.commn.dao.LabReportInformationDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.LabTestResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabFileText;
import io.github.carlos_emr.carlos.lab.ca.on.CML.ABCDParser;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.transaction.PlatformTransactionManager;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Date;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Takes a report file from the program of CML Healthcare: checks its key, keeps the file and stores the reports in it. The answer is
 * one of the words below, which that program reads.
 */
@Service
public class CmlLabImportService {

    public static final String ACCESS_DENIED = "accessDenied";
    static final String UPLOADED = "uploaded";
    static final String UPLOADED_PREVIOUSLY = "uploadedPreviously";
    /** Nothing is known about this file, so the program may send it again. */
    static final String DATABASE_NOT_STARTED = "databaseNotStarted";
    static final String EXCEPTION = "exception";

    private static final Logger LOG = MiscUtils.getLogger();

    private final FileUploadCheckDao fileUploadCheckDao;
    private final PlatformTransactionManager transactionManager;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final LabReportInformationDao labReportInformationDao;
    private final LabPatientPhysicianInfoDao labPatientPhysicianInfoDao;
    private final LabTestResultsDao labTestResultsDao;
    private final LabRoutingLookupDao labRoutingLookupDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;

    /**
     * Creates the CML import service backed by Spring-managed DAOs and transactions.
     *
     * @param fileUploadCheckDao FileUploadCheckDao upload checksum DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param patientLabRoutingDao PatientLabRoutingDao patient routing DAO
     * @param labReportInformationDao LabReportInformationDao report header DAO
     * @param labPatientPhysicianInfoDao LabPatientPhysicianInfoDao patient/physician info DAO
     * @param labTestResultsDao LabTestResultsDao test results DAO
     * @param labRoutingLookupDao LabRoutingLookupDao patient and provider lookup DAO
     * @param providerLabRoutingDao ProviderLabRoutingDao provider routing DAO
     */
    public CmlLabImportService(FileUploadCheckDao fileUploadCheckDao,
                               PlatformTransactionManager transactionManager,
                               PatientLabRoutingDao patientLabRoutingDao,
                               LabReportInformationDao labReportInformationDao,
                               LabPatientPhysicianInfoDao labPatientPhysicianInfoDao,
                               LabTestResultsDao labTestResultsDao,
                               LabRoutingLookupDao labRoutingLookupDao,
                               ProviderLabRoutingDao providerLabRoutingDao) {
        this.fileUploadCheckDao = fileUploadCheckDao;
        this.transactionManager = transactionManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.labReportInformationDao = labReportInformationDao;
        this.labPatientPhysicianInfoDao = labPatientPhysicianInfoDao;
        this.labTestResultsDao = labTestResultsDao;
        this.labRoutingLookupDao = labRoutingLookupDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
    }

    /** @param provider the user in whose name the program has signed in */
    public String receive(String provider, String key, MultipartFile sent) {
        if (sent == null || !isKey(key, CarlosProperties.getInstance().getProperty("CML_UPLOAD_KEY"))) {
            return ACCESS_DENIED;
        }
        try {
            String name = PathValidationUtils.validateStrictFileName(sent.getOriginalFilename());
            File kept = keep(sent, name);
            return kept == null ? ACCESS_DENIED : store(kept, name, provider);
        } catch (FileValidationException _) {
            return ACCESS_DENIED;
        } catch (FileUploadCheck.LookupFailedException unknown) {
            LOG.error("Could not check a CML upload's checksum: {}", LogSafe.exceptionTrace(unknown.getCause()));
            return DATABASE_NOT_STARTED;
        } catch (Exception failure) {
            LOG.error("A CML upload was not stored: {}", LogSafe.exceptionTrace(failure));
            return EXCEPTION;
        }
    }

    /**
     * The checksum of the file is recorded in the transaction of the reports, so a failure leaves neither and the next attempt stores
     * them. The kept file goes away again unless a stored report may use it.
     */
    private String store(File kept, String name, String provider) throws Exception {
        FileUploadCheck.StoreOutcome stored = FileUploadCheck.storeSavedFileIfNew(kept,
                PathValidationUtils.getRequiredDocumentDirectory(), name, provider,
                fileUploadCheckDao, transactionManager, _ -> {
                    ABCDParser reports = new ABCDParser(patientLabRoutingDao, labReportInformationDao,
                            labPatientPhysicianInfoDao, labTestResultsDao, labRoutingLookupDao,
                            new ProviderLabRouting(providerLabRoutingDao, transactionManager));
                    try (BufferedReader content = new BufferedReader(new StringReader(LabFileText.read(kept)))) {
                        reports.parse(content);
                    }
                    reports.save();
                    return true;
                });
        return stored == FileUploadCheck.StoreOutcome.ALREADY_RECORDED ? UPLOADED_PREVIOUSLY : UPLOADED;
    }

    /** @return the file in the document directory, or {@code null} if it could not be written */
    private static File keep(MultipartFile sent, String name) {
        File own = null;
        try (InputStream content = sent.getInputStream()) {
            File target = PathValidationUtils.validatePath("LabUpload." + name + "." + new Date().getTime(),
                    PathValidationUtils.getRequiredDocumentDirectory());
            // The time is all that makes the name unique, so a file of this name can belong to another upload.
            try (OutputStream out = Files.newOutputStream(target.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                own = target;
                content.transferTo(out);
            }
            return PathValidationUtils.validateExistingDocumentPath(target.getCanonicalPath());
        } catch (FileAlreadyExistsException _) {
            LOG.error("The generated name of a CML upload is already in use; upload not written");
        } catch (IOException | SecurityException failure) {
            // The text of the exception is the path, and that contains the name the sender gave the file.
            LOG.error("Error writing CML lab upload: {}", LogSafe.exceptionTrace(failure));
            delete(own);
        }
        return null;
    }

    private static void delete(File own) {
        if (own == null) {
            return;
        }
        try {
            Files.deleteIfExists(own.toPath());
        } catch (IOException | SecurityException failure) {
            LOG.error("Error deleting partial lab upload output ({})", failure.getClass().getSimpleName());
        }
    }

    /**
     * Takes the same time wherever the first difference is, so that the key cannot be guessed from the time of the answer. Without a
     * configured key nothing is accepted.
     */
    static boolean isKey(String key, String configured) {
        return key != null && configured != null && !configured.isBlank() && MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8), configured.getBytes(StandardCharsets.UTF_8));
    }
}
