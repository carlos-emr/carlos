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


package io.github.carlos_emr.carlos.eform.upload;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7.x action for uploading HTML eForm files.
 *
 * <p>Implements {@link UploadedFilesAware} as required by Struts 7.x's
 * {@code ActionFileUploadInterceptor}.</p>
 */
@PageController
public class HtmlUploadController extends PageSupport implements UploadReceiver {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final String INVALID_FILENAME_MESSAGE_KEY = "dms.error.invalidFilename";

    private final SecurityInfoManager securityInfoManager;

    public HtmlUploadController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/eform/uploadHtml", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/eform/partials/upload.jsp")
    @Outcome(view = "/WEB-INF/jsp/eform/partials/upload.jsp")
    @Outcome(name = "fail", view = "/WEB-INF/jsp/eform/partials/upload.jsp")
    public String execute() {
        validate();
        if (hasErrors()) {
            return INPUT;
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        EFormLibraryAccess.requireWrite(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));
        if (uploadValidationError != null) {
            request.setAttribute("errorMessage", uploadValidationError);
            return "fail";
        }
        try {
            File validatedFormHtml = PathValidationUtils.validateUpload(formHtml);
            String fileName = formHtmlFileName != null ? formHtmlFileName : formHtml.getName();
            fileName = PathValidationUtils.validateFileName(fileName);
            String formHtmlStr = new String(Files.readAllBytes(validatedFormHtml.toPath()));
            formHtmlStr = formHtmlStr.replaceAll("\\\\n", "\\\\\\\\n");
            EFormUtil.saveEForm(formName, subject, fileName, formHtmlStr, showLatestFormOnly, patientIndependent, roleType);
            request.setAttribute("status", "success");
            return SUCCESS;
        } catch (FileValidationException e) {
            request.setAttribute("errorMessage", getInvalidFilenameMessage());
            MiscUtils.getLogger().warn("Rejected invalid eForm HTML filename");
            return "fail";
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return "fail";
        }

    }

    private File formHtml;
    private String formHtmlContentType;
    private String formHtmlFileName;
    private String uploadValidationError;
    @FormField
    private String formName;
    @FormField
    private String subject;
    @FormField
    private boolean showLatestFormOnly;
    @FormField
    private boolean patientIndependent;
    @FormField
    private String roleType;

    /**
     * Receives uploaded files from the Struts 7.x {@code ActionFileUploadInterceptor}.
     * Extracts the first uploaded file (the eForm HTML) and stores it for processing.
     */
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.formHtml = PathValidationUtils.validateUploadContent(uploaded.getContent());
            this.formHtmlContentType = uploaded.getContentType();
            String rawName = uploaded.getOriginalName();
            if (rawName == null) {
                this.formHtmlFileName = null;
                return;
            }
            try {
                this.formHtmlFileName = PathValidationUtils.validateStrictFileName(rawName);
            } catch (FileValidationException e) {
                this.uploadValidationError = getInvalidFilenameMessage();
                this.formHtmlFileName = null;
            }
        }
    }

    private String getInvalidFilenameMessage() {
        try {
            return ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString(INVALID_FILENAME_MESSAGE_KEY);
        } catch (MissingResourceException e) {
            return "Invalid filename";
        }
    }

    public File getFormHtml() {
        return formHtml;
    }

    public void setFormHtml(File formHtml) {
        this.formHtml = formHtml;
    }

    public String getFormHtmlContentType() {
        return formHtmlContentType;
    }

    public void setFormHtmlContentType(String formHtmlContentType) {
        this.formHtmlContentType = formHtmlContentType;
    }

    public String getFormHtmlFileName() {
        return formHtmlFileName;
    }

    public void setFormHtmlFileName(String formHtmlFileName) {
        this.formHtmlFileName = formHtmlFileName;
    }

    public String getFormName() {
        return formName;
    }

    public void setFormName(String formName) {
        this.formName = formName;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public boolean isShowLatestFormOnly() {
        return showLatestFormOnly;
    }

    public void setShowLatestFormOnly(boolean showLatestFormOnly) {
        this.showLatestFormOnly = showLatestFormOnly;
    }

    public boolean isPatientIndependent() {
        return patientIndependent;
    }

    public void setPatientIndependent(boolean patientIndependent) {
        this.patientIndependent = patientIndependent;
    }

    public String getRoleType() {
        return roleType;
    }

    public void setRoleType(String roleType) {
        this.roleType = roleType;
    }

    public void validate() {
        if (!"POST".equals(request.getMethod())) {
            return;
        }
        EFormLibraryAccess.requireWrite(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));
        if (formName == null || formName.isEmpty()) {
            addFieldError("formName", "Form name is required.");
        }
        if (formHtml == null || formHtml.length() == 0) {
            addFieldError("formHtml", "Form HTML file is required.");
        }
        if (EFormUtil.formExistsInDB(formName)) {
            addFieldError("formName", "Form name already exists: " + formName);
        }
    }
}
