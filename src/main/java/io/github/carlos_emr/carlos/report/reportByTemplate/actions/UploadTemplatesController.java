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

//Action that takes place when uploading an XML template file


/*
 * UploadTemplate.java
 *
 * Created on March 24/2007, 10:47 AM
 *
 */

package io.github.carlos_emr.carlos.report.reportByTemplate.actions;


import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.PostMapping;

@PageController
public class UploadTemplatesController extends PageSupport implements UploadReceiver {
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (the ReportManager outcome prefix "Error"/"Exception"); not a security or authorization decision. See docs/static-analysis-workflows.md
    @PostMapping("/oscarReport/reportByTemplate/uploadTemplates")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    @Outcome(name = "input", view = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (the ReportManager outcome prefix); not a security or authorization decision")
    public String execute(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String action = request.getParameter("action");
        String message = "Error: Improper request - Action param missing";
        String xml = "";
        
        if (templateFile != null) {
            try {
                // Validate the uploaded temp file is from an allowed source
                File validatedTemplateFile = PathValidationUtils.validateUpload(templateFile);

                // The upload interceptor supplies this temporary file (reviewed CodeQL alert 27453).
                // Struts does not bind request parameters to the unannotated setter.
                // The read uses the canonical validated file; arbitrary client paths remain untrusted.
                // See docs/static-analysis-workflows.md (CodeQL exceptions).
                byte[] bytes = Files.readAllBytes(validatedTemplateFile.toPath());
                xml = new String(bytes);
                if (xml.isBlank()) {
                    message = "Error: The uploaded template file is empty";
                }
            } catch (SecurityException se) {
                MiscUtils.getLogger().warn("SecurityException during file upload: " + se.getMessage(), se);
                message = "Error: File upload failed due to security policy violation.";
                request.setAttribute("message", message);
                request.setAttribute("action", action);
                return SUCCESS;
            } catch (IOException ioe) {
                message = "Exception: File Not Found";
                MiscUtils.getLogger().error("Error reading uploaded file", ioe);
            }
        } else {
            message = "Error: No file uploaded";
        }
        ReportManager reportManager = new ReportManager();
        // An empty xml means nothing readable was uploaded: keep the message set above instead
        // of handing an empty document to the parser.
        if (!xml.isBlank() && "add".equals(action)) {
            message = reportManager.saveUploadedTemplate(null, xml, loggedInInfo);
        } else if (!xml.isBlank() && "edit".equals(action)) {
            String templateId = request.getParameter("templateid");
            message = reportManager.saveUploadedTemplate(templateId, xml, loggedInInfo);
        }
        request.setAttribute("message", message);
        request.setAttribute("action", action);
        request.setAttribute("templateid", request.getParameter("templateid"));
        request.setAttribute("opentext", request.getParameter("opentext"));
        String outcome = message.toLowerCase(Locale.ROOT);
        if (!xml.isBlank() && (outcome.startsWith("error") || outcome.startsWith("exception"))) {
            // As in the editor: a refused upload is shown in the textarea, so the author can
            // fix the statement the message names instead of starting over.
            request.setAttribute("submittedXml", xml);
        }
        return SUCCESS;
    }

    private File templateFile;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.templateFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
        }
    }

    public File getTemplateFile() {
        return templateFile;
    }

    public void setTemplateFile(File templateFile) {
        this.templateFile = templateFile;
    }
}
