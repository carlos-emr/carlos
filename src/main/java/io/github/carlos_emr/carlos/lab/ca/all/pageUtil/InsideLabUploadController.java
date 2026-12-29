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


/*
 * InsideLabUploadController.java
 *
 * Created on June 28, 2007, 1:11 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.File;

import java.io.IOException;
import java.io.InputStream;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;

import org.apache.logging.log4j.CloseableThreadContext;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class InsideLabUploadController extends PageSupport implements UploadReceiver {
    /** Stored with every lab this page imports ({@code hl7TextMessage.serviceName}): the name earlier imports carry. */
    private static final String SERVICE_NAME = "InsideLabUpload2Action";

    static final String UPLOAD_REFERENCE_HEADER = "X-Carlos-Lab-Upload-Reference";
    static final String UPLOAD_LOG_CONTEXT = "labUploadReference";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private enum FileStatus {
        COMPLETED,
        FAILED,
        INVALID,
        NOT_APPLIED,
        EXISTS
    }

    private List<File> importFiles;
    private List<String> importFilesFileName;
    private List<String> importFilesContentType;
    private String uploadValidationError;
    private final SecurityInfoManager securityInfoManager;

    public InsideLabUploadController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            this.importFiles = new ArrayList<>();
            this.importFilesFileName = new ArrayList<>();
            this.importFilesContentType = new ArrayList<>();
            for (UploadedFile uploaded : uploadedFiles) {
                this.importFiles.add(PathValidationUtils.validateUploadContent(uploaded.getContent()));
                try {
                    this.importFilesFileName.add(PathValidationUtils.validateStrictFileName(uploaded.getOriginalName()));
                } catch (FileValidationException e) {
                    this.uploadValidationError = PathValidationUtils.INVALID_FILENAME_MESSAGE;
                    this.importFilesFileName.add(null);
                }
                this.importFilesContentType.add(uploaded.getContentType());
            }
        }
    }

    @RequestMapping(path = "/lab/CA/ALL/insideLabUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp")
    @Outcome(name = "input", view = "/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(CurrentRequest.getRequest());
        checkUserPrivilege(loggedInInfo);

        if (importFiles == null || importFiles.isEmpty()) {
            addActionError("No files were uploaded");
            return INPUT;
        }
        if (uploadValidationError != null) {
            addActionError(uploadValidationError);
            return INPUT;
        }

        HttpServletRequest upload = CurrentRequest.getRequest();
        String fileType = getFileType(upload);
        if (isTypedByHand(upload)) {
            Optional<String> known = findKnownType(fileType);
            if (known.isEmpty()) {
                addActionError(ResourceBundle.getBundle("oscarResources", upload.getLocale())
                        .getString("lab.ca.all.testUploader.unknownOtherLabType"));
                return INPUT;
            }
            fileType = known.get();
        }

        String reference = UUID.randomUUID().toString();
        response.setHeader(UPLOAD_REFERENCE_HEADER, reference);
        Map<String, FileStatus> filesStatusMap = new HashMap<>();
        Map<String, String> firstUploadNotes = new HashMap<>();
        try (var _ = CloseableThreadContext.put(UPLOAD_LOG_CONTEXT, reference)) {
            for (int i = 0; i < importFiles.size(); i++) {
                String fileName = importFilesFileName.get(i);
                FileStatus status = processUploadedFile(loggedInInfo, importFiles.get(i), fileName, fileType);
                filesStatusMap.put(fileName, status);
                if (status == FileStatus.EXISTS) {
                    firstUploadNote(importFiles.get(i)).ifPresent(note -> firstUploadNotes.put(fileName, note));
                }
            }
        }
        
        CurrentRequest.getRequest().setAttribute("filesStatusMap", filesStatusMap);
        CurrentRequest.getRequest().setAttribute("firstUploadNotes", firstUploadNotes);
        return SUCCESS;
    }

    private void checkUserPrivilege(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
    }

    private FileStatus processUploadedFile(LoggedInInfo loggedInInfo, File file, String fileName, String fileType) {
        // Convert File to InputStream and process
        try (InputStream inputStream = PathValidationUtils.openValidatedUploadInputStream(file)) {
            String filePath = Utilities.saveFile(inputStream, fileName);
            if (filePath == null) {
                MiscUtils.getLogger().error("Unable to save uploaded lab file");
                return FileStatus.FAILED;
            }
            // Continue with your existing processing logic
            return processFile(loggedInInfo, CurrentRequest.getRequest(), filePath, fileType);
        } catch (IOException | SecurityException e) {
            // SecurityException covers PathValidationUtils rejecting a misconfigured DOCUMENT_DIR or a
            // bad saved path; fail just this file (like an IOException) instead of aborting the batch.
            MiscUtils.getLogger().error("Error processing uploaded lab file: {}", LogSafe.exceptionTrace(e));
            return FileStatus.FAILED;
        }
    }

    /** Says when a duplicate was first uploaded, and under which lab type, so staff can tell a wrong choice. */
    private Optional<String> firstUploadNote(File file) {
        try (InputStream content = PathValidationUtils.openValidatedUploadInputStream(file)) {
            return FileUploadCheck.findFirstUpload(content).filter(first -> first.uploadedOn() != null).map(first -> {
                ResourceBundle messages = ResourceBundle.getBundle("oscarResources",
                        CurrentRequest.getRequest().getLocale());
                String date = UtilDateUtilities.DateToString(first.uploadedOn(), "yyyy-MM-dd HH:mm");
                // For "Other" and for a listed type without a reader of its own an internal name is stored,
                // not the choice, so no type is named.
                return Arrays.stream(LabType.values()).map(LabType::name).filter(type -> type.equals(first.labType()))
                        .findFirst()
                        .map(type -> MessageFormat.format(
                                messages.getString("lab.ca.all.testUploader.firstUploadedAsTypeOnDate"), type, date))
                        .orElseGet(() -> MessageFormat.format(
                                messages.getString("lab.ca.all.testUploader.firstUploadedOnDate"), date));
            });
        } catch (IOException | RuntimeException e) {
            // The file is a duplicate either way; only this extra line is missing.
            MiscUtils.getLogger().warn("Could not look up the first upload of a duplicate lab file: {}",
                    LogSafe.exceptionTrace(e));
            return Optional.empty();
        }
    }

    private String getFileType(HttpServletRequest request) {
        String fileType = request.getParameter("type");
        String otherFileType = request.getParameter("otherType");
        if (fileType != null && !fileType.equals("OTHER")) {
            return fileType;
        }
        if (otherFileType != null) {
            return otherFileType;
        }

        return null;
    }

    /** Whether the lab type comes from the box under "Other" instead of the list. */
    private static boolean isTypedByHand(HttpServletRequest request) {
        String listed = request.getParameter("type");
        return (listed == null || listed.equals("OTHER")) && request.getParameter("otherType") != null;
    }

    /**
     * Finds the lab type staff typed, in any letter case. An unknown one would be read by the general
     * reader, and the wrong reading would then keep the file from being uploaded under its right type.
     * Listed types without a reader of their own are known: the general reader is meant for them.
     */
    private static Optional<String> findKnownType(String typed) {
        String wanted = typed.trim();
        return Stream.concat(Arrays.stream(LabType.values()).map(LabType::name),
                        HandlerClassFactory.configuredTypes().stream())
                .filter(known -> String.CASE_INSENSITIVE_ORDER.compare(known, wanted) == 0).findFirst();
    }

    private FileStatus processFile(LoggedInInfo loggedInInfo, HttpServletRequest request, String filePath, String fileType) {
        File savedFile;
        File documentDir;
        String fileName;
        try {
            savedFile = PathValidationUtils.validateExistingDocumentPath(filePath);
            documentDir = PathValidationUtils.getRequiredDocumentDirectory();
            fileName = savedFile.getName();
        } catch (IOException | SecurityException e) {
            MiscUtils.getLogger().error("Invalid saved lab file path: {}", LogSafe.exceptionTrace(e));
            return FileStatus.FAILED;
        }
        String providerNumber = (String) request.getSession().getAttribute("user");
        FileUploadCheck.StoreOutcome stored;
        AtomicBoolean notApplied = new AtomicBoolean();
        try {
            // The handler stores the lab inside storeIfNew's transaction, with the checksum it links
            // its rows to. A handler that fails or returns null rolls both back, so the file can be
            // uploaded again instead of being reported "Already uploaded" forever; a concurrent upload
            // of the same file waits on the checksum lock instead of seeing this one in flight. The
            // saved copy is removed unless the stored lab may reference it.
            stored = FileUploadCheck.storeSavedFileIfNew(savedFile, documentDir, fileName, providerNumber,
                    checksumId -> {
                        MessageHandler msgHandler = HandlerClassFactory.getHandler(fileType);
                        String audit = msgHandler.parse(loggedInInfo, SERVICE_NAME, filePath, checksumId,
                                request.getRemoteAddr());
                        // The page explains a file that was not applied beside its name.
                        notApplied.set(audit == null && msgHandler.isNotApplied());
                        if (audit == null && !notApplied.get() && msgHandler.getRejectionReason() != null) addActionError(msgHandler.getRejectionReason());
                        return audit != null;
                    });
        } catch (Exception e) {
            // exceptionTrace: content-read failures carry the validated path, whose
            // basename comes from the uploaded lab filename.
            MiscUtils.getLogger().error("Error occurred while processing uploaded lab file: {}", LogSafe.exceptionTrace(e));
            return FileStatus.FAILED;
        }
        switch (stored) {
            case ALREADY_RECORDED:
                return FileStatus.EXISTS;
            case STORED:
                return FileStatus.COMPLETED;
            default:
                return notApplied.get() ? FileStatus.NOT_APPLIED : FileStatus.INVALID;
        }
    }

    public List<File> getImportFiles() 
    { 
        return importFiles; 
    }
    public void setImportFiles(List<File> importFiles) 
    { 
        this.importFiles = importFiles; 
    }
    
    public List<String> getImportFilesFileName() 
    { 
        return importFilesFileName; 
    }
    public void setImportFilesFileName(List<String> importFilesFileName) 
    { 
        this.importFilesFileName = importFilesFileName; 
    }
    
    public List<String> getImportFilesContentType() 
    { 
        return importFilesContentType; 
    }
    public void setImportFilesContentType(List<String> importFilesContentType) 
    { 
        this.importFilesContentType = importFilesContentType; 
    }
}
