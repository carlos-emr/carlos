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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.webserv.rest.conversion.DocumentConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DocumentTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestStreamingOutput;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

@Service
@Component("documentService")
@RequestMapping(value = "/document", consumes = MediaType.APPLICATION_JSON_VALUE)
public class DocumentService extends AbstractServiceImpl {
    private static final String INVALID_FILENAME_RESPONSE = "Invalid filename.";
    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    private DocumentManager documentManager;
    @Autowired
    private ProgramManager2 programManager2;
    @Autowired
    private SecurityInfoManager securityInfoManager;

    /** Explicit content retrieval, streamed with bounded memory after role and patient checks. */
    @GetMapping(value = "/{id}/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public ResponseEntity<RestStreamingOutput> getContent(@PathVariable("id") Integer id) throws IOException {
        LoggedInInfo actor = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(actor, "_edoc", SecurityInfoManager.READ, "")) {
            throw new RestForbiddenException();
        }
        if (id == null || id <= 0) throw new RestBadRequestException("Invalid document identifier");
        Document document = documentManager.getDocument(actor, id);
        if (document == null) throw new RestNotFoundException();
        // A first ctl_document row cannot authorize bytes shared by other charts.
        // Reuse the stored-owner policy, including DOC routes, programs, queues
        // and supported unassigned sentinels, before resolving any file path.
        var patients = IncomingDocumentCapacityResponse.authorizedDownloadPatients(securityInfoManager, actor, id);
        java.nio.file.Path path = io.github.carlos_emr.carlos.utility.PathValidationUtils
                .validateExistingDocumentPath(document.getDocumentFileFullPath()).toPath();
        if (!java.nio.file.Files.isRegularFile(path) || !java.nio.file.Files.isReadable(path)) {
            throw new IOException("Document content is unavailable");
        }
        // getDocument audits the metadata lookup, which precedes patient authorization.
        for (Integer patient : patients) {
            LogAction.addLog(actor, "DocumentService.getContent", "id=" + id, "", patient.toString(), "");
        }
        RestStreamingOutput content = output -> {
            try (var input = java.nio.file.Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                input.transferTo(output);
            }
        };
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("Content-Disposition", "attachment")
                .header("Cache-Control", "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .body(content);
    }

    /** Requires {@code _edoc} write and permission to file documents in the patient's chart. */
    @PostMapping(value = "/saveDocumentToDemographic",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> saveDocumentToDemographic(@RequestBody(required = false) DocumentTo1 documentT) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, "")) {
            throw new RestForbiddenException();
        }
        ResponseEntity<?> response;

        if (documentT != null && StringUtils.isNotEmpty(documentT.getFileName()) && documentT.getFileContents() != null && documentT.getFileContents().length > 0 && documentT.getDemographicNo() != null) {
            try {
                DocumentConverter documentConverter = new DocumentConverter();
                if (StringUtils.isEmpty(documentT.getSource())) {
                    documentT.setSource("REST API");
                }
                Document document = documentConverter.getAsDomainObject(loggedInInfo, documentT);
                document = documentManager.createDocument(loggedInInfo, document, documentT.getDemographicNo(), documentT.getProviderNo(), documentT.getFileContents());
                response = ResponseEntity.ok(documentConverter.getAsTransferObject(loggedInInfo, document));
            } catch (FileValidationException e) {
                response = responseForFileValidation();
            } catch (IOException e) {
                if (isFileValidationFailure(e)) {
                    response = responseForFileValidation();
                } else {
                    response = ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("The document could not be saved.");
                }
            }
        } else {
            response = ResponseEntity.status(HttpStatus.BAD_REQUEST).body("The request body must contain a title, encoded documentData, a fileType (png, jpg, pdf, etc.), and a demographicNo");
        }

        return response;
    }

    /*
     * The existing front-end GUI does not enforce any file upload limits.
     * To maintain consistency, no explicit limit has been applied to this REST endpoint either.
     * However, global system constraints (such as server configurations, memory limits,
     * or API rate-limiting) ensure protection against excessive resource usage.
     */
    @PostMapping(value = "/uploadPendingDocuments",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> uploadPendingDocuments(
            @RequestBody(required = false) DocumentTo1 documentTo1,
            HttpServletRequest request) {
        if (documentTo1 == null) {
            return ResponseEntity.badRequest().body(createResponseMap(null, "Failed", "Missing document"));
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();

        // Validate access
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, "")) {
            logger.error("Write Access Denied _edoc for provider {}", loggedInInfo.getLoggedInProviderNo());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(createResponseMap(documentTo1.getFileName(), "Failed", "Access Denied"));
        }

        // Validate input
        if (isInvalidDocument(documentTo1)) { return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(documentTo1.getFileName(), "Failed", "Missing required fields: fileName, fileContent, contentType, or queue")); }
        if (documentTo1.getQueue() < 1) { return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(documentTo1.getFileName(), "Failed", "Invalid queue: must be 1 or greater")); }

        if (StringUtils.isEmpty(documentTo1.getSource())) { documentTo1.setSource("REST API"); }

        DocumentConverter documentConverter = new DocumentConverter();
        Document document = documentConverter.getAsDomainObject(loggedInInfo, documentTo1);

        // Set program ID if available
        ProgramProvider programProvider = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        if (programProvider != null && programProvider.getProgramId() != null) { document.setProgramId(programProvider.getProgramId().intValue()); }

        try {
            document = documentManager.createDocument(loggedInInfo, document, documentTo1.getDemographicNo(), documentTo1.getProviderNo(), documentTo1.getFileContents());
        } catch (FileValidationException e) {
            return responseForFileValidation();
        } catch (IOException e) {
            if (isFileValidationFailure(e)) {
                return responseForFileValidation();
            }
            logger.error("Document could not be saved: {}", LogSafe.exceptionTrace(e));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(createResponseMap(null, "Failed", "The document could not be saved."));
        }

        Integer queueId = documentManager.addDocumentToQueue(loggedInInfo, document.getDocumentNo(), documentTo1.getQueue());

        documentTo1 = documentConverter.getAsTransferObject(loggedInInfo, document);
        if (queueId != null) { documentTo1.setQueue(queueId); }

        return ResponseEntity.ok(documentTo1);
    }

    private boolean isInvalidDocument(DocumentTo1 doc) {
        if (doc == null ||
            doc.getFileName() == null || doc.getFileName().isEmpty() ||
            doc.getFileContents() == null || doc.getFileContents().length == 0 ||
            doc.getContentType() == null || doc.getContentType().isEmpty() ||
            doc.getQueue() == null) {
            return true;
        }

        String providerNo = doc.getProviderNo();
        if (StringUtils.isEmpty(providerNo)) {
            doc.setProviderNo("0");
        } else if ("-1".equals(providerNo.strip())) {
            // Unassigned uploads belong to the shared inbox. Stripping the minus routes them to provider 1.
            doc.setProviderNo("-1");
        } else {
            // Keep only alphanumeric characters (A–Z, a–z, 0–9)
            providerNo = providerNo.replaceAll("[^A-Za-z0-9]", "");
            doc.setProviderNo(providerNo.isEmpty() ? "0" : providerNo);
        }

        return false;
    }

    private Map<String, String> createResponseMap(String fileName, String status, String message) {
        Map<String, String> responseMap = new HashMap<>();
        responseMap.put("status", status);
        responseMap.put("message", message);
        if (fileName != null) {
            responseMap.put("fileName", fileName);
        }
        return responseMap;
    }

    private static ResponseEntity<String> responseForFileValidation() {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(INVALID_FILENAME_RESPONSE);
    }

    private static boolean isFileValidationFailure(Throwable throwable) {
        while (throwable != null) {
            if (throwable instanceof FileValidationException) {
                return true;
            }
            throwable = throwable.getCause();
        }
        return false;
    }
}
