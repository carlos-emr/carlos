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


package io.github.carlos_emr.carlos.eform.actions;

import org.springframework.http.ContentDisposition;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.eform.EFormExportZip;
import io.github.carlos_emr.carlos.eform.EFormImportHtmlMissingException;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@PageController
public class ManageEFormController extends PageSupport implements UploadReceiver {
    private static final String IMPORT_ERRORS = "importErrors";

    private final SecurityInfoManager securityInfoManager;

    public ManageEFormController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/eform/manageEForm")
    @RequiresSignIn("which right it needs depends on the request: _admin.eform, _admin or _eform")
    @Outcome(name = "input", view = "/WEB-INF/jsp/eform/partials/import.jsp")
    @Outcome(name = "fail", view = "/WEB-INF/jsp/eform/partials/import.jsp")
    @Outcome(view = "/WEB-INF/jsp/eform/partials/import.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if ("importEForm".equals(request.getParameter("method"))) {
            return importEForm(request, response);
        }
        return exportEForm(request, response);
    }

    public String exportEForm(HttpServletRequest request, HttpServletResponse response) throws Exception {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_eform", "r", null)) {
            throw new SecurityException("missing required sec object (_eform)");
        }

        String fid = request.getParameter("fid");
        MiscUtils.getLogger().debug("fid: " + fid);
        response.setContentType("application/zip");  //octet-stream
        EForm eForm = new EForm(fid, "1");
        response.setHeader("Content-Disposition", ContentDisposition.attachment()
                .filename(EFormExportZip.exportNameComponent(eForm.getFormName()) + ".zip", StandardCharsets.UTF_8)
                .build().toString());
        EFormExportZip eFormExportZip = new EFormExportZip();
        List<EForm> eForms = new ArrayList<EForm>();
        eForms.add(eForm);
        eFormExportZip.exportForms(eForms, response.getOutputStream());
        return null;
    }

    public String importEForm(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        EFormLibraryAccess.requireWrite(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));

        request.setAttribute("input", "import");
        if (zippedForm == null) {
            MiscUtils.getLogger().error("importEForm() called with no uploaded file; returning fail.");
            request.setAttribute(IMPORT_ERRORS, Collections.singletonList("No file was uploaded."));
            return "fail";
        }

        List<String> errors = Collections.emptyList();
        try (InputStream zippedFormStream = PathValidationUtils.openValidatedUploadInputStream(zippedForm)) {
            EFormExportZip eFormExportZip = new EFormExportZip();
            errors = eFormExportZip.importForm(zippedFormStream);
        } catch (EFormImportHtmlMissingException missing) {
            // The archive is readable; its eform.properties names an HTML file it does not hold.
            // Say which form and which file, so the administrator can correct the archive.
            MiscUtils.getLogger().warn("eForm ZIP import names an HTML entry that is not in the archive");
            request.setAttribute(IMPORT_ERRORS, Collections.singletonList(getText("eform.importHtmlMissing",
                    new String[] {missing.getFormName(), missing.getHtmlFileName()})));
            return "fail";
        } catch (IOException e) {
            MiscUtils.getLogger().warn("eForm ZIP import could not be read: {}", LogSafe.exceptionTrace(e));
            request.setAttribute(IMPORT_ERRORS, Collections.singletonList(getText("eform.importReadFailed")));
            return "fail";
        }
        if (!errors.isEmpty()) {
            request.setAttribute(IMPORT_ERRORS, errors);
            return "fail";
        } else {
            request.setAttribute("status", "success");
            return SUCCESS;
        }
    }

    private File zippedForm;

    /**
     * Receives uploaded files from the Struts 7.x {@code ActionFileUploadInterceptor}.
     */
    @Override
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.zippedForm = PathValidationUtils.validateUpload(new File(uploaded.getAbsolutePath()));
        }
    }

    public File getZippedForm() {
        return zippedForm;
    }

    // The multipart interceptor supplies the upload. This Java setter must not be request-bindable.
    public void setZippedForm(File zippedForm) {
        this.zippedForm = zippedForm;
    }
}
