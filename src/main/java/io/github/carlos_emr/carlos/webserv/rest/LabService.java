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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.LogSafe;


import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.io.File;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.managers.LabManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.Hl7TextMessageConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.LabResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.Hl7TextMessageTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Component("labService")
@RequestMapping(value = "/labs", consumes = MediaType.APPLICATION_JSON_VALUE)
public class LabService extends AbstractServiceImpl {
	private static Logger logger = MiscUtils.getLogger();

    @Autowired
	private LabManager labManager;
	@Autowired
	private SecurityInfoManager securityInfoManager;
	@Autowired
	private FileUploadCheckDao fileUploadCheckDao;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private MessageUploader messageUploader;
	@Autowired
	private RepeatedLabReport repeatedLabReport;
	@Autowired
	private PhsStarHandlerFactory phsStarHandlerFactory;

    private io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService projections;

    /** Keeps the framework's public no-argument endpoint lifecycle and requires its projection guard. */
    @Autowired
    public void setCdsLegacyProjectionService(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService service) {
        this.projections = java.util.Objects.requireNonNull(service);
    }

    @GetMapping(value = "/hl7LabsByDemographicNo", produces = MediaType.APPLICATION_JSON_VALUE)
    public LabResponse getHl7LabsByDemographicNo(
            @RequestParam(value = "demographicNo", defaultValue = "0") int demographicNo,
            @RequestParam(value = "offset", defaultValue = "0") int offset,
            @RequestParam(value = "limit", defaultValue = "0") int limit) {
//	public LabResponse getHl7LabsByDemographicNo() {

        // A negative or oversized page reached the DAO and surfaced as a 500 (#6038).
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiPages.requireValidPage(offset, limit);
        LabResponse response = new LabResponse();

        List<Hl7TextMessage> hl7TextMessages = labManager.getHl7Messages(getLoggedInInfo(), demographicNo, offset, limit);

        projections.requireRestSupported(demographicNo, java.util.Set.of("LaboratoryResults"));
        Hl7TextMessageConverter converter = new Hl7TextMessageConverter();
        response.setMessages(converter.getAllAsTransferObjects(getLoggedInInfo(), hl7TextMessages));

        return response;
    }

	@PostMapping(value = "/hl7LabUpload",
			produces = MediaType.APPLICATION_JSON_VALUE,
			consumes = MediaType.APPLICATION_JSON_VALUE)
	// FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
	@SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
	public ResponseEntity<?> uploadHl7Lab(@RequestBody(required = false) Hl7TextMessageTo1 labT, HttpServletRequest request) {
		LoggedInInfo loggedInInfo = getLoggedInInfo();

		String type = labT == null ? null : labT.getType();
		if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.WRITE, "")) {
			logger.error("Write Access Denied _lab for provider {}", loggedInInfo.getLoggedInProviderNo());
			return ResponseEntity.status(HttpStatus.FORBIDDEN).body(createResponseMap(labT == null ? null : labT.getFileName(), "Failed", "Access Denied", null, type));
		}

		// Validate input
        if (isInvalidHl7TextMessageTo1(labT)) { return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(labT == null ? null : labT.getFileName(), "Failed", "Missing required fields: fileName, message, or type", null, type)); }

		String filePath;
		try (InputStream inputStream = new ByteArrayInputStream(Base64.getDecoder().decode(labT.getBase64EncodedeMessage()))) {
			filePath = Utilities.saveFile(inputStream, labT.getFileName());
		} catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(labT.getFileName(), "Failed", "Invalid encoded file", null, type));
        } catch (IOException e) {
			logger.error("Lab file could not be saved");
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(createResponseMap(labT.getFileName(), "Failed", "File save failed due to server error", null, type));
		}

		if (filePath == null) {
			// Utilities.saveFile returns null when the write failed and the partial file was removed.
			logger.error("Lab file save returned no path; aborting lab import");
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(createResponseMap(labT.getFileName(), "Failed", "File save failed due to server error", null, type));
		}

        File savedLabFile;
        File documentDir;
        try {
            savedLabFile = PathValidationUtils.validateExistingDocumentPath(filePath);
            documentDir = PathValidationUtils.getRequiredDocumentDirectory();
            // Use the containment-validated path for all downstream consumers (e.g. msgHandler.parse below).
            filePath = savedLabFile.getPath();
        } catch (IOException | SecurityException e) {
            logger.error("Invalid saved lab file path: {}", LogSafe.exceptionTrace(e));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(createResponseMap(labT.getFileName(), "Failed", "Error occurred while processing the file", null, type));
        }
        MessageHandler msgHandler = HandlerClassFactory.getHandler(type);
        if (msgHandler == null) {
            FileUploadCheck.discardUnreferenced(savedLabFile, documentDir);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(labT.getFileName(), "Failed", "Unsupported lab type", null, type));
        }
        AtomicReference<Hl7TextMessageTo1> responseBody = new AtomicReference<>(labT);
        try {
            // The saved copy is removed unless the stored lab may reference it, so a duplicate or a
            // failed upload does not leave an orphan in DOCUMENT_DIR for every client retry.
            FileUploadCheck.StoreOutcome outcome = FileUploadCheck.storeSavedFileIfNew(savedLabFile, documentDir,
                    savedLabFile.getName(), loggedInInfo.getLoggedInProviderNo(),
                    fileUploadCheckDao, transactionManager,
                    checksumId -> {
                        if (msgHandler.parse(loggedInInfo, getClass().getSimpleName(),
                                savedLabFile.getPath(), checksumId, request.getRemoteAddr(),
                                messageUploader, repeatedLabReport, phsStarHandlerFactory) == null) return false;
                        Integer lastLabNo = Optional.ofNullable(msgHandler.getLastLabNo()).filter(n -> n > 0).orElse(null);
                        if (lastLabNo != null) {
                            // Prepare the response before committing. A failed lookup/conversion
                            // must not report a retryable error after permanently claiming the bytes.
                            Hl7TextMessage message = labManager.getHl7Message(loggedInInfo, lastLabNo);
                            Hl7TextMessageTo1 result = new Hl7TextMessageConverter().getAsTransferObject(loggedInInfo, message);
                            result.setFileName(savedLabFile.getName());
                            responseBody.set(result);
                        }
                        return true;
                    });
            if (outcome == FileUploadCheck.StoreOutcome.ALREADY_RECORDED) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(createResponseMap(labT.getFileName(), "Failed", "The lab already exists", null, type));
            }
            if (outcome != FileUploadCheck.StoreOutcome.STORED) {
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(createResponseMap(labT.getFileName(), "Failed", java.util.Objects.requireNonNullElse(msgHandler.getRejectionReason(), "File processing failed. Invalid file"), null, type));
            }
        } catch (Exception e) {
            logger.error("Lab import failed: {}", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(createResponseMap(labT.getFileName(), "Failed", "Error occurred while processing the file", null, type));
        }

        return ResponseEntity.ok(responseBody.get());
	}

	private Map<String, Object> createResponseMap(String fileName, String status, String message, Integer labNo, String type) {
		Map<String, Object> responseMap = new HashMap<>();
		if (fileName != null) responseMap.put("fileName", fileName);
		if (labNo != null) responseMap.put("labNo", labNo);
		if (type != null) responseMap.put("type", type);
		responseMap.put("status", status);
		responseMap.put("message", message);
		return responseMap;
	}

	private boolean isInvalidHl7TextMessageTo1(Hl7TextMessageTo1 labT) {
		return labT == null ||
			   StringUtils.isEmpty(labT.getFileName()) ||
			   StringUtils.isEmpty(labT.getBase64EncodedeMessage()) ||
			   StringUtils.isEmpty(labT.getType());
	}

}
