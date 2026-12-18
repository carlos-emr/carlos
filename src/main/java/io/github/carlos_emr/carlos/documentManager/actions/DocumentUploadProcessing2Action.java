/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.service.DocumentUploadStorageService;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.UploadedFilesAware;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * Clean-room Struts 7 MVC action for {@code documentManager/documentUpload}.
 *
 * <p>Enforces POST-only HTTP method gating prior to authorization, handles authenticated
 * preference persistence ({@code setUploadDestination}, {@code setUploadIncomingDocumentFolder}),
 * validates multipart uploads via {@link UploadedFilesAware} and {@link PathValidationUtils}, and
 * emits a single-element JSON array response while guaranteeing temporary upload file cleanup.</p>
 *
 * @since 2026-12-18
 */
public final class DocumentUploadProcessing2Action extends ActionSupport implements UploadedFilesAware {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> ALLOWED_DESTINATIONS =
            Set.of(UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS);
    private static final Set<String> ALLOWED_INCOMING_FOLDERS =
            Set.of("Fax", "Mail", "File", "Refile");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient UserPropertyDAO userPropertyDao;
    private final transient NioFileManager nioFileManager;
    private final transient DocumentUploadStorageService storageService;

    private File filedata;
    private String filedataFileName;
    private String filedataContentType;
    private File docFile;
    private String docFileFileName;
    private String docFileContentType;

    private String method;
    private String destination;
    private String queue;
    private String destFolder;
    private String provider;
    private String source;
    private String function;
    private String functionId;
    private String docType;
    private String docDesc;
    private String docCreator;
    private String responsibleId;
    private String mode;
    private String docPublic;
    private String observationDate;
    private String reviewerId;
    private String reviewDateTime;
    private String reviewDoc;
    private String html;

    public DocumentUploadProcessing2Action(
            SecurityInfoManager securityInfoManager,
            UserPropertyDAO userPropertyDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            NioFileManager nioFileManager,
            ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDao = userPropertyDao;
        this.nioFileManager = nioFileManager;
        this.storageService = new DocumentUploadStorageService(
                securityInfoManager, providerInboxRoutingDao, queueDocumentLinkDao, programManager2);
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // Step 1: HTTP POST-only gate BEFORE checking privileges or invoking collaborators.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        String op = firstNonNull(method, request.getParameter("method"));
        if (op == null || op.isBlank() || "executeUpload".equals(op)) {
            return handleExecuteUpload(request, response);
        }
        if ("setUploadDestination".equals(op)) {
            return handleSetUploadDestination(request, response);
        }
        if ("setUploadIncomingDocumentFolder".equals(op)) {
            return handleSetUploadIncomingDocumentFolder(request, response);
        }

        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null) {
            return;
        }
        for (UploadedFile uploaded : uploadedFiles) {
            if (uploaded == null) {
                continue;
            }
            String inputName = uploaded.getInputName();
            if ("filedata".equals(inputName)) {
                try {
                    this.filedata = PathValidationUtils.validateUploadContent(uploaded.getContent());
                    this.filedataFileName = uploaded.getOriginalName();
                    this.filedataContentType = uploaded.getContentType();
                } catch (SecurityException e) {
                    logger.warn("Rejected invalid multipart upload content for primary file field");
                    this.filedata = null;
                    this.filedataFileName = null;
                    this.filedataContentType = null;
                }
            } else if ("docFile".equals(inputName)) {
                try {
                    this.docFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
                    this.docFileFileName = uploaded.getOriginalName();
                    this.docFileContentType = uploaded.getContentType();
                } catch (SecurityException e) {
                    logger.warn("Rejected invalid multipart upload content for legacy docFile field");
                    this.docFile = null;
                    this.docFileFileName = null;
                    this.docFileContentType = null;
                }
            }
        }
    }

    private String handleSetUploadDestination(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        LoggedInInfo loggedInInfo = requireEdocWrite(request);
        String requestedDest = firstNonNull(destination, request.getParameter("destination"));
        if (requestedDest == null || !ALLOWED_DESTINATIONS.contains(requestedDest)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        persistPreferenceIfChanged(
                loggedInInfo.getLoggedInProviderNo(),
                UserProperty.UPLOAD_DOCUMENT_DESTINATION,
                requestedDest);
        response.setStatus(HttpServletResponse.SC_OK);
        return NONE;
    }

    private String handleSetUploadIncomingDocumentFolder(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = requireEdocWrite(request);
        String requestedFolder = firstNonNull(destFolder, request.getParameter("destFolder"));
        if (requestedFolder == null || !ALLOWED_INCOMING_FOLDERS.contains(requestedFolder)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        persistPreferenceIfChanged(
                loggedInInfo.getLoggedInProviderNo(),
                UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER,
                requestedFolder);
        response.setStatus(HttpServletResponse.SC_OK);
        return NONE;
    }

    private String handleExecuteUpload(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        LoggedInInfo loggedInInfo = requireEdocWrite(request);
        try {
            File activeFile = filedata != null ? filedata : docFile;
            String activeName = filedata != null ? filedataFileName : docFileFileName;
            String activeContentType = filedata != null ? filedataContentType : docFileContentType;
            String resolvedDest = firstNonNull(destination, request.getParameter("destination"));

            if (activeFile != null && activeName != null && !activeName.isBlank()
                    && !UserProperty.INCOMINGDOCS.equals(resolvedDest)) {
                try {
                    activeName = PathValidationUtils.validateFileName(activeName);
                } catch (IllegalArgumentException | SecurityException invalidName) {
                    java.util.ResourceBundle bundle = java.util.ResourceBundle.getBundle(
                            "oscarResources",
                            request.getLocale() == null ? java.util.Locale.ENGLISH : request.getLocale());
                    writeUploadJsonArray(response, DocumentUploadStorageService.UploadOutcome.fail(
                            bundle.getString("dms.error.invalidFilename")));
                    return NONE;
                }
            }

            DocumentUploadStorageService.UploadRequest uploadRequest =
                    new DocumentUploadStorageService.UploadRequest(
                            activeFile,
                            activeName,
                            activeContentType,
                            resolvedDest,
                            firstNonNull(queue, request.getParameter("queue")),
                            firstNonNull(destFolder, request.getParameter("destFolder")),
                            firstNonNull(provider, request.getParameter("provider")),
                            firstNonNull(source, request.getParameter("source")),
                            firstNonNull(docDesc, request.getParameter("docDesc")),
                            firstNonNull(docType, request.getParameter("docType")),
                            firstNonNull(observationDate, request.getParameter("observationDate")),
                            firstNonNull(html, request.getParameter("html")));

            DocumentUploadStorageService.UploadOutcome outcome =
                    storageService.store(loggedInInfo, request, uploadRequest);
            writeUploadJsonArray(response, outcome);
            return NONE;
        } finally {
            cleanupTempUpload(filedata);
            cleanupTempUpload(docFile);
        }
    }

    private LoggedInInfo requireEdocWrite(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        return loggedInInfo;
    }

    private void persistPreferenceIfChanged(String providerNo, String propName, String newValue) {
        UserProperty existing = userPropertyDao.getProp(providerNo, propName);
        if (existing != null && newValue.equals(existing.getValue())) {
            return;
        }
        UserProperty toSave = existing != null ? existing : new UserProperty();
        toSave.setProviderNo(providerNo);
        toSave.setName(propName);
        toSave.setValue(newValue);
        userPropertyDao.saveProp(toSave);
    }

    private void writeUploadJsonArray(
            HttpServletResponse response, DocumentUploadStorageService.UploadOutcome outcome)
            throws IOException {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/json;charset=UTF-8");
        ArrayNode array = JSON.createArrayNode();
        ObjectNode item = JSON.createObjectNode();
        if (outcome.success()) {
            item.put("name", outcome.name());
            item.put("size", outcome.size());
        } else {
            item.put("error", outcome.error());
        }
        array.add(item);
        JSON.writeValue(response.getWriter(), array);
    }

    private void cleanupTempUpload(File uploadedTemp) {
        if (uploadedTemp == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateUpload(uploadedTemp);
            nioFileManager.deleteTempFile(validated.getName());
        } catch (RuntimeException e) {
            logger.warn("Unable to clean up uploaded temp file ({})", e.getClass().getSimpleName());
        }
    }

    private static String firstNonNull(String primary, String fallback) {
        return primary != null ? primary : fallback;
    }

    public String getMethod() {
        return method;
    }

    @StrutsParameter
    public void setMethod(String method) {
        this.method = method;
    }

    public String getDestination() {
        return destination;
    }

    @StrutsParameter
    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getQueue() {
        return queue;
    }

    @StrutsParameter
    public void setQueue(String queue) {
        this.queue = queue;
    }

    public String getDestFolder() {
        return destFolder;
    }

    @StrutsParameter
    public void setDestFolder(String destFolder) {
        this.destFolder = destFolder;
    }

    public String getProvider() {
        return provider;
    }

    @StrutsParameter
    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getSource() {
        return source;
    }

    @StrutsParameter
    public void setSource(String source) {
        this.source = source;
    }

    public String getFunction() {
        return function;
    }

    @StrutsParameter
    public void setFunction(String function) {
        this.function = function;
    }

    public String getFunctionId() {
        return functionId;
    }

    @StrutsParameter
    public void setFunctionId(String functionId) {
        this.functionId = functionId;
    }

    public String getDocType() {
        return docType;
    }

    @StrutsParameter
    public void setDocType(String docType) {
        this.docType = docType;
    }

    public String getDocDesc() {
        return docDesc;
    }

    @StrutsParameter
    public void setDocDesc(String docDesc) {
        this.docDesc = docDesc;
    }

    public String getDocCreator() {
        return docCreator;
    }

    @StrutsParameter
    public void setDocCreator(String docCreator) {
        this.docCreator = docCreator;
    }

    public String getResponsibleId() {
        return responsibleId;
    }

    @StrutsParameter
    public void setResponsibleId(String responsibleId) {
        this.responsibleId = responsibleId;
    }

    public String getMode() {
        return mode;
    }

    @StrutsParameter
    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getDocPublic() {
        return docPublic;
    }

    @StrutsParameter
    public void setDocPublic(String docPublic) {
        this.docPublic = docPublic;
    }

    public String getObservationDate() {
        return observationDate;
    }

    @StrutsParameter
    public void setObservationDate(String observationDate) {
        this.observationDate = observationDate;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    @StrutsParameter
    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getReviewDateTime() {
        return reviewDateTime;
    }

    @StrutsParameter
    public void setReviewDateTime(String reviewDateTime) {
        this.reviewDateTime = reviewDateTime;
    }

    public String getReviewDoc() {
        return reviewDoc;
    }

    @StrutsParameter
    public void setReviewDoc(String reviewDoc) {
        this.reviewDoc = reviewDoc;
    }

    public String getHtml() {
        return html;
    }

    @StrutsParameter
    public void setHtml(String html) {
        this.html = html;
    }
}
