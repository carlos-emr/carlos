/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Split off from FaxDocumentController.java.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Whether a stored document can be faxed as it is: only a PDF whose file is there.
 *
 * @since 2026-12-31
 */
@Service
public class DocumentFaxValidator {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final CtlDocumentDao documentLinks;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final DocumentDao documentDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProgramManager2 programManager2;

    public DocumentFaxValidator(SecurityInfoManager rights, CtlDocumentDao documentLinks,
            PatientLabRoutingDao patientLabRoutingDao, DocumentDao documentDao,
            QueueDocumentLinkDao queueDocumentLinkDao, ProgramManager2 programManager2) {
        this.rights = rights;
        this.documentLinks = documentLinks;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.documentDao = documentDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
    }

    /**
     * @param demographicNo the patient of the document, 0 if it is linked to none
     * @param problem       why it cannot be faxed, for the user; {@code null} if it can
     */
    public record Result(int demographicNo, String problem) {
    }

    /** @throws SecurityException if the user may not read the document; nothing about it is told then */
    public Result check(LoggedInInfo user, int docId) {
        DocumentPatientLink.requireAccess(user, docId, rights, documentLinks,
                patientLabRoutingDao, documentDao, queueDocumentLinkDao, programManager2);
        EDoc document = EDocUtil.getDoc(String.valueOf(docId));
        int patient = document == null ? 0 : DocumentPatientLink.demographicNoOf(document);
        if (patient > 0 && !rights.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("Unauthorized access to patient record");
        }
        return new Result(patient, problemOf(document, docId));
    }

    private static String problemOf(EDoc document, int docId) {
        // For an unknown number EDocUtil makes a document without a file.
        if (document == null || StringUtils.isBlank(document.getFileName())) {
            return "Document not found.";
        }
        String type = StringUtils.trimToEmpty(document.getContentType());
        if (!Strings.CI.equals(type, "application/pdf")) {
            // Imported documents often have no type.
            return "Only PDF documents can be faxed directly. This document is a "
                    + StringUtils.defaultIfBlank(type, "unknown")
                    + " file. Please convert it to PDF before faxing.";
        }
        if (StringUtils.isBlank(document.getFilePath())) {
            return "Document file path is not available.";
        }
        try {
            File directory = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
            Path file = Path.of(document.getFilePath());
            PathValidationUtils.validateExistingPath(file.toFile(), directory);
            if (Files.isRegularFile(file)) {
                return null;
            }
        } catch (InvalidPathException | SecurityException _) {
            LOGGER.error("The path of document {} is not in the document directory", docId);
            return "Invalid document path.";
        }
        LOGGER.error("The file of document {} is missing", docId);
        return "Document file is not available on the server.";
    }
}
