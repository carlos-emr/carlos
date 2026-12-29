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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.ScheduleNav;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.eform.EFormImagePublicationLock;
import io.github.carlos_emr.carlos.eform.EFormPdfPages;

import io.github.carlos_emr.CarlosProperties;


import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class DelImageController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;
    private final EFormDao eFormDao;

    public DelImageController(SecurityInfoManager securityInfoManager, EFormDao eFormDao) {
        this.securityInfoManager = securityInfoManager;
        this.eFormDao = eFormDao;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use.
    @RequestMapping(path = "/eform/deleteImage", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public String execute() throws IOException {

        // Require a CSRF-protected method before the privilege check and file operations.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        EFormLibraryAccess.requireWrite(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request));

        String imgname = request.getParameter("filename");
        
        // Report a refusal on the response directly (direct-response contract).
        if (imgname == null || imgname.trim().isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "filename is required");
            return NONE;
        }
        
        try {
            String sanitizedFilename = PathValidationUtils.validatePathComponent(imgname, "image name");
            File imageDir = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getEformImageDirectory(), "eForm images");
            File image = PathValidationUtils.validateGeneratedChildPath(sanitizedFilename, imageDir);
            String pdfPage = EFormPdfPages.canonicalPageName(sanitizedFilename);
            if (pdfPage == null) {
                try (var _ = EFormImagePublicationLock.acquire(imageDir)) {
                    deleteRegularImage(image, imageDir);
                }
                return REDIRECT + redirectTarget();
            }

            // Scan templates and date-bounded filed snapshots outside the publication lock so large
            // eform_data tables do not stall concurrent image uploads or imports.
            EFormDao.ImageReferenceStatus refStatus = eFormDao.checkImageReferences(
                    pdfPage, EFormPdfPages.pageDate(pdfPage), EFormDao.DEFAULT_MAX_SYNC_IMAGE_SCAN_ROWS);
            if (refStatus == EFormDao.ImageReferenceStatus.REFERENCED) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "An eForm still uses this PDF page");
                return NONE;
            }
            if (refStatus == EFormDao.ImageReferenceStatus.SCAN_LIMIT_EXCEEDED) {
                response.sendError(HttpServletResponse.SC_CONFLICT,
                        "Too many filed eForms since this PDF page was created to verify deletion synchronously");
                return NONE;
            }
            boolean inUse;
            try (var _ = EFormImagePublicationLock.acquire(imageDir)) {
                // Re-validate and re-check templates under the lock; a concurrent PDF save
                // holds the same lock until its template commit or rollback.
                image = PathValidationUtils.validateExistingPath(image, imageDir);
                inUse = eFormDao.referencesTemplateImage(pdfPage);
                if (!inUse) {
                    deleteRegularImage(image, imageDir);
                }
            }
            if (inUse) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "An eForm still uses this PDF page");
                return NONE;
            }

        } catch (SecurityException _) {
            // Path validation failed: the name did not resolve inside the image directory.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid image name");
            return NONE;
        } catch (IOException e) {
            MiscUtils.getLogger().error("Image deletion failed ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "the image could not be deleted");
            return NONE;
        }
        
        return REDIRECT + redirectTarget();
    }

    private static void deleteRegularImage(File image, File directory) throws IOException {
        var validated = PathValidationUtils.validateExistingPath(image, directory).toPath();
        if (!Files.isRegularFile(validated, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new SecurityException("Expected a regular image file");
        }
        Files.delete(validated);
    }

    /**
     * Returns schedule-navigation requests to the Administration shell, which renders the
     * schedule header and loads Image Library. The standalone JSP does not render that header.
     * Other callers retain their standalone Image Library destination.
     *
     * @return the application-relative destination for the POST/redirect/GET result
     */
    String redirectTarget() {
        return ScheduleNav.isActive(request)
                ? ScheduleNav.append("/administration?show=ImageUpload", request)
                : "/eform/efmimagemanager";
    }

}
