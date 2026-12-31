/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageAttribute;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.utility.LogSafe;

import ca.ontario.health.edt.*;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.CarlosProperties;

import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

@PageController
@RequiresPrivilege("_admin.billing")
public class UploadController extends PageSupport implements UploadReceiver {
    private static Logger logger = MiscUtils.getLogger();

    @GetOrPostMapping("/mcedt/autoUpload")
    // Not the page of this address: it reports a finished upload.
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp?connection=failed")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String autoUpload(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @GetOrPostMapping("/mcedt/upload")
    @Outcome(name = "input", view = "/WEB-INF/jsp/common/uploadRejected.jsp")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=upload")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=upload")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String upload(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @PostMapping("/mcedt/addUpload")
    @RequiresPrivilege(value = McedtSecurity.PRIVILEGE, level = SecurityInfoManager.WRITE)
    @Outcome(name = "input", view = "/WEB-INF/jsp/mcedt/mailbox/addUpload.jsp")
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/index.jsp?tab=upload")
    @Outcome(name = "failure", view = "/WEB-INF/jsp/mcedt/mailbox/addUpload.jsp")
    @Outcome(name = "cancel", forward = "/mcedt/kaimcedt")
    public String mcedtAddUpload(HttpServletRequest request) throws Exception {
        if (!"addUpload".equals(request.getParameter("method"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return execute(request);
    }

    public String execute(HttpServletRequest request) throws Exception {
        String[] operations = request.getParameterValues("method");
        if (operations != null && operations.length != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String method = request.getParameter("method");
        if ("cancelUpload".equals(method) || "removeSelected".equals(method) || "uploadToMcedt".equals(method)
                || "submitToMcedt".equals(method) || "uploadSubmitToMcedt".equals(method)
                || "deleteUpload".equals(method) || "addUpload".equals(method)) {
            McedtSecurity.requireWrite(request);
            McedtSecurity.requirePost(request);
        }
        if ("cancelUpload".equals(method)) {
            return cancelUpload(request);
        } else if ("removeSelected".equals(method)) {
            return removeSelected();
        } else if ("uploadToMcedt".equals(method)) {
            return uploadToMcedt(request);
        } else if ("submitToMcedt".equals(method)) {
            return submitToMcedt(request);
        } else if ("uploadSubmitToMcedt".equals(method)) {
            return uploadSubmitToMcedt(request);
        } else if ("deleteUpload".equals(method)) {
            return deleteUpload(request);
        } else if ("addUpload".equals(method)) {
            return addUpload();
        } else if (method != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        ActionUtils.removeSuccessfulUploads(request);
        ActionUtils.removeUploadResponseResults(request);
        ActionUtils.removeSubmitResponseResults(request);
        // Copies the claim files generated since the last open into the outbox; a file that
        // fails to copy is retried on the next open. The failure itself is only in the server
        // log, so the tab says when the list may be missing a file.
        if (!ActionUtils.stageGeneratedClaimFiles()) {
            addActionError(getText("uploadAction.stage.failure"));
        }
        /*
         * The method ActionUtils.moveObecToOutBox is slow with many files in 'OscarDocument/oscar/document/'.
         * To optimize, we will move OBEC files during generation rather than during MCEDT mailbox opening.
         * See ObecData.writeFile() for details on the updated process.
         */
        ActionUtils.setUploadResourceId(request, new BigInteger("-1"));

        return SUCCESS;
    }

    public String cancelUpload(HttpServletRequest request) throws Exception {
        ActionUtils.removeUploadResourceId(request);
        ActionUtils.removeUploadFileName(request);
        List<File> files = ActionUtils.getSuccessfulUploads(request);
        CarlosProperties props = CarlosProperties.getInstance();
        // ONEDT_SENT may be unconfigured (blank); resolveConfiguredDirectory rejects a blank path
        // with a SecurityException, so skip archiving rather than letting that escape cancelUpload().
        String sentDir = props.getProperty("ONEDT_SENT", "");
        if (sentDir.trim().isEmpty()) {
            logger.warn("ONEDT_SENT is not configured; cancelled uploads were not moved to the sent directory");
        } else {
            File sent = PathValidationUtils.resolveConfiguredDirectory(sentDir, "ONEDT_SENT");
            if (!sent.exists())
                Files.createDirectories(sent.toPath());

            try {
                if (files != null && files.size() > 0) {
                    for (File file : files) {
                        ActionUtils.moveFileToDirectory(file, sent, false, true);
                    }
                }
            } catch (IOException e) {
                logger.error("A exception has occured while moving files at " + new Date());

                String errorMessage = McedtMessageCreator.exceptionToString(e);
                addActionError(getText("uploadAction.upload.faultException", new String[]{errorMessage}));
                return "failure";
            }
        }
        ActionUtils.removeSuccessfulUploads(request);
        ActionUtils.removeUploadResponseResults(request);
        ActionUtils.removeSubmitResponseResults(request);

        return "cancel";
    }

    public String removeSelected() throws Exception {
        return SUCCESS;
    }

    public String uploadToMcedt(HttpServletRequest request) {
        if (this.getResourceId().equals(new BigInteger("-1"))) {
            List<UploadData> uploads = new ArrayList<UploadData>();

            try {
                // toUpload() resolves ONEDT_OUTBOX and can throw (blank/misconfigured outbox →
                // SecurityException, or unreadable file → RuntimeException). Build it inside the try so
                // the outer catch returns a graceful "failure" instead of escaping as an unhandled 500.
                uploads.add(toUpload(request));
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(ActionUtils.getServiceId(this.getDescription()));
                ResourceResult result;

                try {
                    result = delegate.upload(uploads);
                } catch (Faultexception e) {
                    logger.error("A fault exception has occured while auto uploading MCEDT files at " + new Date());

                    String errorMessage = McedtMessageCreator.exceptionToString(e);
                    addActionError(getText("uploadAction.upload.failure", new String[]{errorMessage}));
                    return "failure";
                }

                String submittedFileName = validatedStrictOutboxName(resolveOutboxFileName(request));
                if (result.getResponse().get(0).getResult().getCode().equals("IEDTS0001")) {
                    ActionUtils.setUploadResourceId(request, result.getResponse().get(0).getResourceID());

                } else {
                    ActionUtils.setUploadResourceId(request, new BigInteger("-2"));
                    result.getResponse().get(0).setDescription(submittedFileName); //this is done because error response has null description
                    ActionUtils.setSubmitResponseResults(request, result.getResponse().get(0)); // if upload fails, submission is also assumed failed

                }
                ActionUtils.setUploadedFileName(request, submittedFileName);
                ActionUtils.setUploadResponseResults(request, result.getResponse().get(0));

                return SUCCESS;

            } catch (Exception e) {
                logger.error("Unable to upload to MCEDT: {}", LogSafe.exceptionTrace(e));

                String errorMessage = McedtMessageCreator.exceptionToString(e);
                addActionError(getText("uploadAction.upload.failure", new String[]{errorMessage}));
                return "failure";
            }

        }
        return SUCCESS;
    }

    public String submitToMcedt(HttpServletRequest request) {
        if (!this.getResourceId().equals(new BigInteger("-2"))) {
            List<BigInteger> ids = new ArrayList<BigInteger>();
            ids.add(this.getResourceId());
            try {
                String submittedFileName = validatedStrictOutboxName(resolveOutboxFileName(request));
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(ActionUtils.getServiceId(submittedFileName));
                ResourceResult result;

                try {
                    result = delegate.submit(ids);
                } catch (Faultexception e) {
                    logger.error("A fault exception has occured while auto submitting MCEDT files at " + new Date());

                    String errorMessage = McedtMessageCreator.exceptionToString(e);
                    addActionError(getText("uploadAction.submit.failure", new String[]{errorMessage}));
                    return "failure";
                }

                ResponseResult receipt = requireSingleReceipt(result, getResourceId());
                if ("IEDTS0001".equals(receipt.getResult().getCode())) {
                    File outbox = PathValidationUtils.resolveConfiguredDirectory(
                            CarlosProperties.getInstance().getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
                    ActionUtils.setSuccessfulUploads(request, validatedOutboxFile(submittedFileName, outbox));
                } else {
                    receipt.setDescription(submittedFileName);
                }
                ActionUtils.setSubmitResponseResults(request, result.getResponse().get(0));
                ActionUtils.setUploadResourceId(request, new BigInteger("-1"));
                return SUCCESS;
            } catch (Exception e) {
                logger.error("Unable to submit: {}", LogSafe.exceptionTrace(e));

                String errorMessage = McedtMessageCreator.exceptionToString(e);
                addActionError(getText("uploadAction.submit.failure", new String[]{errorMessage}));
                return "failure";
            }

        } else {//if file has failed at upload level, no need to try submit
            ActionUtils.setUploadResourceId(request, new BigInteger("-1"));
            return SUCCESS;
        }
    }

    /** A sent file needs a single Ministry disposition for the exact resource submitted. */
    private static ResponseResult requireSingleReceipt(ResourceResult result, BigInteger resourceId) {
        if (result == null || result.getResponse().size() != 1 || resourceId == null) {
            throw new IllegalStateException("MCEDT returned an incomplete submission receipt");
        }
        ResponseResult receipt = result.getResponse().get(0);
        if (receipt == null || !resourceId.equals(receipt.getResourceID()) || receipt.getResult() == null) {
            throw new IllegalStateException("MCEDT did not confirm the submitted resource ID");
        }
        return receipt;
    }

    public String uploadSubmitToMcedt(HttpServletRequest request) {
        try {
            List<String> successUploads = new ArrayList<String>();
            List<String> failUploads = new ArrayList<String>();
            List<String> successSubmits = new ArrayList<String>();
            List<String> failSubmits = new ArrayList<String>();
            List<UploadData> uploads = toUploadMultipe(request);
            for (UploadData upload : uploads) {
                List<UploadData> uploadData = new ArrayList<UploadData>();
                uploadData.add(upload);
                EDTDelegate delegate = DelegateFactory.getEDTDelegateInstance(ActionUtils.getServiceId(upload.getDescription()));
                ResourceResult result;

                try {
                    result = delegate.upload(uploadData);
                } catch (Faultexception e) {
                    logger.error("A fault exception has occured while manually uploading MCEDT files at " + new Date());

                    String errorMessage = McedtMessageCreator.exceptionToString(e);
                    addActionError(getText("uploadAction.submit.failure", new String[]{errorMessage}));
                    return "failure";
                }

                List<BigInteger> ids = new ArrayList<BigInteger>();
                CarlosProperties props = CarlosProperties.getInstance();
                File sent = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_SENT", ""), "ONEDT_SENT");
                if (!sent.exists())
                    Files.createDirectories(sent.toPath());
                for (ResponseResult edtResponse : result.getResponse()) {
                    if (edtResponse.getResult().getCode().equals("IEDTS0001")) {
                        ids.add(edtResponse.getResourceID());
                        successUploads.add(McedtMessageCreator.resourceResultToString(result));
                    } else {
                        edtResponse.setDescription(upload.getDescription());
                        failUploads.add(edtResponse.getDescription() + ": " + edtResponse.getResult().getMsg());
                    }
                }
                if (!ids.isEmpty()) {
                    if (ids.size() != 1 || ids.get(0) == null) {
                        throw new IllegalStateException("MCEDT returned an incomplete upload receipt");
                    }

                    try {
                        result = delegate.submit(ids);
                    } catch (Faultexception e) {
                        logger.error("A fault exception has occured while manually submitting MCEDT files at " + new Date());

                        String errorMessage = McedtMessageCreator.exceptionToString(e);
                        addActionError(getText("uploadAction.submit.failure", new String[]{errorMessage}));
                        return "failure";
                    }

                    ResponseResult receipt = requireSingleReceipt(result, ids.get(0));
                    if ("IEDTS0001".equals(receipt.getResult().getCode())) {
                        File outbox = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
                        File file = validatedOutboxFile(upload.getDescription(), outbox);
                        ActionUtils.moveFileToDirectory(file, sent, false, false);
                        successSubmits.add(McedtMessageCreator.resourceResultToString(result));
                    } else {
                        failSubmits.add(upload.getDescription() + ": " + receipt.getResult().getMsg());
                    }
                }
            }
            // Finally save all the messages/errors
            // we don't need to find out if upload is successful, we rather get info about submit status of that file
            //if ( successUploads!=null && successUploads.size()>0 ) messages = ActionUtils.addMoreMessage(messages, "uploadAction.upload.success", McedtMessageCreator.stringListToString(successUploads));
            if (successSubmits != null && successSubmits.size() > 0) {
                addActionMessage(getText("uploadAction.submit.success", new String[]{McedtMessageCreator.stringListToString(successSubmits)}));
            }

            String key = "";
            String val = "";
            if (failUploads != null && failUploads.size() > 0)
                addActionError(getText("uploadAction.upload.failure", new String[]{McedtMessageCreator.stringListToString(failUploads)}));
            if (failSubmits != null && failSubmits.size() > 0)
                addActionError(getText("uploadAction.submit.failure", new String[]{McedtMessageCreator.stringListToString(failSubmits)}));

        } catch (IOException e) {
            logger.error("I/O failure moving files to the sent folder: {}", LogSafe.exceptionTrace(e));

            String errorMessage = McedtMessageCreator.exceptionToString(e);
            addActionError(getText("uploadAction.upload.submit.failure", new String[]{errorMessage}));
        } catch (Exception e) {
            logger.error("Unable to Upload/Submit file: {}", LogSafe.exceptionTrace(e));

            String errorMessage = McedtMessageCreator.exceptionToString(e);
            addActionError(getText("uploadAction.upload.submit.failure", new String[]{errorMessage}));
        }
        return SUCCESS;
    }

    public String deleteUpload(HttpServletRequest request) {
        try {
            String submittedFileName = resolveOutboxFileName(request);
            if (submittedFileName == null || submittedFileName.isBlank()) {
                throw new IllegalArgumentException(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            }
            List<String> fileNames = Arrays.asList(submittedFileName.trim().split(","));
            CarlosProperties props = CarlosProperties.getInstance();
            File outboxDir = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
            List<String> notDeleted = new ArrayList<>();
            for (String fileName : fileNames) {
                File file = validatedOutboxFile(fileName, outboxDir);
                // A file that is gone already, as after a second click, is no failure.
                if (!file.delete() && file.exists()) {
                    notDeleted.add(file.getName());
                }
            }
            if (!notDeleted.isEmpty()) {
                throw new IOException("Could not delete " + String.join(", ", notDeleted));
            }

        } catch (Exception e) {
            logger.error("Unable to Delete file: {}", LogSafe.exceptionTrace(e));

            String errorMessage = McedtMessageCreator.exceptionToString(e);
            addActionError(getText("uploadAction.upload.submit.failure", new String[]{errorMessage}));
        }
        return SUCCESS;
    }

    public String addUpload() {
        if (addUploadValidationError != null) {
            addActionError(addUploadValidationError);
            return "failure";
        }
        String uploadedName = this.getAddUploadFileFileName();
        if (this.getAddUploadFile() == null || uploadedName == null || uploadedName.isBlank()) {
            addActionError(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            return "failure";
        }
        if (!ActionUtils.isOBECFile(uploadedName) && !ActionUtils.isOHIPFile(uploadedName)) {
            addActionError(getText("uploadAction.upload.add.failure", new String[]{uploadedName + " is not a supported file Name. Please upload only claim/OBEC files"}));
            return "failure";
        } else {
            CarlosProperties props = CarlosProperties.getInstance();
            String outboxPath = props.getProperty("ONEDT_OUTBOX", "");
            if (outboxPath.trim().isEmpty()) {
                // ONEDT_OUTBOX must be configured to stage an upload; resolveConfiguredDirectory rejects a
                // blank path with an unchecked SecurityException, which would otherwise escape addUpload().
                // Fail gracefully with the standard add-failure result instead.
                logger.warn("ONEDT_OUTBOX is not configured; cannot add upload");
                addActionError(getText("uploadAction.upload.add.failure", new String[]{"ONEDT_OUTBOX is not configured"}));
                return "failure";
            }
            File outboxDir = PathValidationUtils.resolveConfiguredDirectory(outboxPath, "ONEDT_OUTBOX");
            File myFile = validatedOutboxFile(uploadedName, outboxDir);
            try (FileOutputStream outputStream = new FileOutputStream(myFile)) {
                outputStream.write(Files.readAllBytes(this.getAddUploadFile().toPath()));
                outputStream.close();
                addActionMessage(getText("uploadAction.upload.add.success", new String[]{uploadedName + " is succesfully added to the uploads list!"}));
            } catch (IOException e) {
                logger.error("An error has occured with the addUpload file at  {}" + new Date(), LogSafe.exceptionTrace(e));

                String errorMessage = McedtMessageCreator.exceptionToString(e);
                addActionError(getText("uploadAction.upload.add.failure", new String[]{errorMessage}));
                return "failure";
            } catch (Exception e) {
                logger.error("Unable to Add file upload: {}", LogSafe.exceptionTrace(e));

                String errorMessage = McedtMessageCreator.exceptionToString(e);
                addActionError(getText("uploadAction.upload.add.failure", new String[]{errorMessage}));
                return "failure";
            }
        }

        return SUCCESS;

    }

    public UploadData toUpload(HttpServletRequest request) {
        UploadData result = new UploadData();
        result.setDescription(this.getDescription());
        result.setResourceType(this.getResourceType());
        CarlosProperties props = CarlosProperties.getInstance();
        File outboxDir = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
        File file = validatedOutboxFile(resolveOutboxFileName(request), outboxDir);
        try (FileInputStream fis = new FileInputStream(file)) {
            // available() is only an estimate and one read may stop short; an MCEDT upload must
            // carry the whole outbox file (#3027).
            byte[] data = fis.readAllBytes();
            result.setContent(data);
        } catch (Exception e) {
            logger.error("Unable to read upload file: {}", LogSafe.exceptionTrace(e));

            throw new RuntimeException("Unable to read upload file", e);
        }
        return result;
    }

    public List<UploadData> toUploadMultipe(HttpServletRequest request) {
        List<UploadData> results = new ArrayList<UploadData>();
        String rawFileNames = resolveOutboxFileName(request);
        String rawResourceTypes = this.getResourceType();
        if (rawFileNames == null || rawFileNames.isBlank() || rawResourceTypes == null || rawResourceTypes.isBlank()) {
            throw new IllegalArgumentException(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        }
        List<String> fileNames = Arrays.asList(rawFileNames.trim().split(","));
        List<String> resourceTypes = Arrays.asList(rawResourceTypes.trim().split(","));
        if (fileNames.size() == resourceTypes.size()) {
            CarlosProperties props = CarlosProperties.getInstance();
            File outboxDir = PathValidationUtils.resolveConfiguredDirectory(props.getProperty("ONEDT_OUTBOX", ""), "ONEDT_OUTBOX");
            for (int i = 0; i < fileNames.size(); i++) {
                UploadData result = new UploadData();
                String safeName = validatedStrictOutboxName(fileNames.get(i));
                result.setDescription(safeName);
                result.setResourceType(resourceTypes.get(i));
                File file = PathValidationUtils.validatePath(safeName, outboxDir);
                try (FileInputStream fis = new FileInputStream(file);) {
                    // Whole file, not an available()-sized single read (#3027).
                    byte[] data = fis.readAllBytes();
                    result.setContent(data);
                    results.add(result);
                } catch (Exception e) {
                    logger.error("Unable to read upload file: {}", LogSafe.exceptionTrace(e));

                    throw new RuntimeException("Unable to read upload file", e);
                }
            }
        }
        return results;
    }

    private String validatedStrictOutboxName(String rawFileName) {
        return PathValidationUtils.validateStrictFileName(rawFileName == null ? null : rawFileName.trim());
    }

    private File validatedOutboxFile(String rawFileName, File outboxDir) {
        String safeFileName = validatedStrictOutboxName(rawFileName);
        return PathValidationUtils.validatePath(safeFileName, outboxDir);
    }

    @FormField
    private String description;
    @FormField
    private String resourceType;
    private String fileName;
    @FormField
    private BigInteger resourceId;
    private File addUploadFile;
    private String addUploadFileFileName;
    private String addUploadFileContentType;
    private String addUploadValidationError;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.addUploadFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
            this.addUploadFileContentType = uploaded.getContentType();
            try {
                this.addUploadFileFileName = PathValidationUtils.validateStrictFileName(uploaded.getOriginalName());
            } catch (FileValidationException e) {
                this.addUploadValidationError = PathValidationUtils.INVALID_FILENAME_MESSAGE;
                this.addUploadFileFileName = null;
            }
            // Replicate side effects from the original setters
            this.setFileName(this.addUploadFileFileName);
            this.setResourceType(uploaded.getContentType());
        }
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @PageAttribute
    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    private String resolveOutboxFileName(HttpServletRequest request) {
        return this.fileName != null ? this.fileName : request.getParameter("fileName");
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public BigInteger getResourceId() {
        return resourceId;
    }

    public void setResourceId(BigInteger resourceId) {
        this.resourceId = resourceId;
    }

    public File getAddUploadFile() {
        return addUploadFile;
    }

    public void setAddUploadFile(File addUploadFile) {
        this.addUploadFile = addUploadFile;
    }

    public String getAddUploadFileFileName() {
        return addUploadFileFileName;
    }
    public void setAddUploadFileFileName(String addUploadFileFileName) {
        this.addUploadFileFileName = addUploadFileFileName;
        this.setFileName(addUploadFileFileName); // set the file name to the upload file name
    }

    public String getAddUploadFileContentType() {
        return addUploadFileContentType;
    }
    public void setAddUploadFileContentType(String addUploadFileContentType) {
        this.addUploadFileContentType = addUploadFileContentType;
        this.setResourceType(addUploadFileContentType); // set the resource type to the upload file content type
    }
}
