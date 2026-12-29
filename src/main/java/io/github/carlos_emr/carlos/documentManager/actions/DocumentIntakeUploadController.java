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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadCommand;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadOutcome;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadService;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 action handling {@code documentManager/documentUpload} multipart uploads
 * and per-user upload preference saves.
 *
 * @since 2026-12-19
 */
@PageController
public class DocumentIntakeUploadController extends PageSupport implements UploadReceiver {

    private static final String METHOD_EXECUTE_UPLOAD = "executeUpload";
    private static final String METHOD_SET_UPLOAD_DESTINATION = "setUploadDestination";
    private static final String METHOD_SET_UPLOAD_INCOMING_FOLDER = "setUploadIncomingDocumentFolder";
    private static final String PART_FILEDATA = "filedata";
    private static final String PART_DOC_FILE = "docFile";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentUploadService documentUploadService;
    private final transient NioFileManager nioFileManager;

    @FormField
    private String method;
    @FormField
    private String destination;
    @FormField
    private String queue;
    @FormField
    private String destFolder;
    @FormField
    private String provider;
    @FormField
    private String source;

    private File filedata;
    private String filedataFileName;
    private String filedataContentType;

    private File docFile;
    private String docFileFileName;
    private String docFileContentType;

    /**
     * Constructs the action with Spring-managed collaborators.
     *
     * @param securityInfoManager security privilege evaluator
     * @param documentUploadService clean-room document upload service
     * @param nioFileManager temporary file cleanup manager
     */
    @Autowired
    public DocumentIntakeUploadController(
            SecurityInfoManager securityInfoManager,
            DocumentUploadService documentUploadService,
            NioFileManager nioFileManager) {
        this.securityInfoManager = securityInfoManager;
        this.documentUploadService = documentUploadService;
        this.nioFileManager = nioFileManager;
    }

    /**
     * Public no-argument fallback constructor resolving collaborators lazily via {@link SpringUtils}.
     */
    public DocumentIntakeUploadController() {
        this(null, null, null);
    }

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null || uploadedFiles.isEmpty()) {
            return;
        }
        for (UploadedFile uploaded : uploadedFiles) {
            if (uploaded == null) {
                continue;
            }
            String inputName = uploaded.getInputName();
            if (!PART_FILEDATA.equals(inputName) && !PART_DOC_FILE.equals(inputName)) {
                continue;
            }
            File validated;
            try {
                validated = PathValidationUtils.validateUploadContent(uploaded.getContent());
            } catch (SecurityException ex) {
                logger.warn("Rejected uploaded multipart content outside approved temporary upload root");
                clearUploadedPart(inputName);
                continue;
            }
            if (PART_FILEDATA.equals(inputName)) {
                this.filedata = validated;
                this.filedataFileName = uploaded.getOriginalName();
                this.filedataContentType = uploaded.getContentType();
            } else {
                this.docFile = validated;
                this.docFileFileName = uploaded.getOriginalName();
                this.docFileContentType = uploaded.getContentType();
            }
        }
    }

    @RequestMapping(path = "/documentManager/documentUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/documentManager/uploadRejected.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        try {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }

            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            SecurityInfoManager security = resolveSecurityInfoManager();
            if (loggedInInfo == null || !security.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
                throw new SecurityException("missing required sec object (_edoc)");
            }

            String op = resolveParam(method, request, "method");
            if (op == null || op.isBlank() || METHOD_EXECUTE_UPLOAD.equals(op)) {
                return handleUpload(request, response, loggedInInfo);
            }
            if (METHOD_SET_UPLOAD_DESTINATION.equals(op)) {
                String targetDestination = resolveParam(destination, request, "destination");
                if (!resolveUploadService().saveUploadDestination(loggedInInfo, targetDestination)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                }
                return NONE;
            }
            if (METHOD_SET_UPLOAD_INCOMING_FOLDER.equals(op)) {
                String targetFolder = resolveParam(destFolder, request, "destFolder");
                if (!resolveUploadService().saveIncomingDocumentFolder(loggedInInfo, targetFolder)) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                }
                return NONE;
            }

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        } finally {
            cleanupUploadedTempFiles();
        }
    }

    private String handleUpload(
            HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo)
            throws IOException {
        File activeFile = filedata != null ? filedata : docFile;
        String activeFilename = filedata != null ? filedataFileName : docFileFileName;
        String activeContentType = filedata != null ? filedataContentType : docFileContentType;

        DocumentUploadCommand command = new DocumentUploadCommand(
                activeFile,
                activeFilename,
                activeContentType,
                resolveParam(destination, request, "destination"),
                resolveParam(destFolder, request, "destFolder"),
                resolveParam(provider, request, "provider"),
                resolveParam(queue, request, "queue"),
                resolveParam(source, request, "source"),
                request.getRemoteAddr(),
                request.getLocale(),
                request.getSession(false),
                loggedInInfo);

        DocumentUploadOutcome outcome = resolveUploadService().storeUpload(command);
        response.setStatus(outcome.httpStatus());
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getWriter(), outcome.toJsonArray());
        return NONE;
    }

    private void cleanupUploadedTempFiles() {
        deleteUploadedTempFile(filedata);
        if (docFile != null && !docFile.equals(filedata)) {
            deleteUploadedTempFile(docFile);
        }
        this.filedata = null;
        this.docFile = null;
    }

    private void deleteUploadedTempFile(File tempFile) {
        if (tempFile == null) {
            return;
        }
        try {
            File validated = PathValidationUtils.validateUpload(tempFile);
            NioFileManager manager = resolveNioFileManager();
            if (manager != null) {
                manager.deleteTempFile(validated.getAbsolutePath());
            }
        } catch (RuntimeException ex) {
            logger.warn("Failed to delete temporary document upload file");
        }
    }

    private void clearUploadedPart(String inputName) {
        if (PART_FILEDATA.equals(inputName)) {
            this.filedata = null;
            this.filedataFileName = null;
            this.filedataContentType = null;
        } else if (PART_DOC_FILE.equals(inputName)) {
            this.docFile = null;
            this.docFileFileName = null;
            this.docFileContentType = null;
        }
    }

    private String resolveParam(String boundValue, HttpServletRequest request, String paramName) {
        return boundValue != null ? boundValue : request.getParameter(paramName);
    }

    private SecurityInfoManager resolveSecurityInfoManager() {
        return securityInfoManager != null ? securityInfoManager : SpringUtils.getBean(SecurityInfoManager.class);
    }

    private NioFileManager resolveNioFileManager() {
        return nioFileManager != null ? nioFileManager : SpringUtils.getBean(NioFileManager.class);
    }

    private DocumentUploadService resolveUploadService() {
        if (documentUploadService != null) {
            return documentUploadService;
        }
        try {
            DocumentUploadService springBean = SpringUtils.getBean(DocumentUploadService.class);
            if (springBean != null) {
                return springBean;
            }
        } catch (RuntimeException ignored) {
            // Unit tests register DAO mocks without registering the composite @Service bean.
        }
        return new DocumentUploadService(
                resolveSecurityInfoManager(),
                SpringUtils.getBean(UserPropertyDAO.class),
                SpringUtils.getBean(ProviderInboxRoutingDao.class),
                SpringUtils.getBean(QueueDocumentLinkDao.class),
                SpringUtils.getBean(ProgramManager2.class));
    }

    /**
     * Binds the requested upload operation method name.
     *
     * @param method operation identifier
     */
    public void setMethod(String method) {
        this.method = method;
    }

    /**
     * Binds the target upload destination.
     *
     * @param destination destination identifier
     */
    public void setDestination(String destination) {
        this.destination = destination;
    }

    /**
     * Binds the target queue identifier.
     *
     * @param queue queue identifier string
     */
    public void setQueue(String queue) {
        this.queue = queue;
    }

    /**
     * Binds the incoming document subfolder name.
     *
     * @param destFolder folder name
     */
    public void setDestFolder(String destFolder) {
        this.destFolder = destFolder;
    }

    /**
     * Binds the target provider number for standard upload routing.
     *
     * @param provider provider number
     */
    public void setProvider(String provider) {
        this.provider = provider;
    }

    /**
     * Binds optional upload source metadata.
     *
     * @param source upload source label
     */
    public void setSource(String source) {
        this.source = source;
    }
}
