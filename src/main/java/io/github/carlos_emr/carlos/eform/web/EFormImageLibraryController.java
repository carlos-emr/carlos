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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.eform.service.EFormImageLibraryService;
import io.github.carlos_emr.carlos.eform.service.EFormImageLibraryService.Deletion;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.ScheduleNav;

/**
 * Administration &gt; Forms/eForms &gt; Upload an Image: uploads and deletes the files that eForms load.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
public class EFormImageLibraryController {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String UPLOAD = "eform/partials/upload_image";

    private final EFormImageLibraryService images;

    public EFormImageLibraryController(EFormImageLibraryService images) {
        this.images = images;
    }

    /** Stores the file, or says why not. */
    @PostMapping("/eform/imageUpload")
    public String upload(@RequestParam(required = false) MultipartFile image, PageMessages messages, Model model) {
        if (image == null || StringUtils.isEmpty(image.getOriginalFilename())) {
            messages.addErrorText("Upload failed: no file was selected.");
            return UPLOAD;
        }
        try {
            String fileName = PathValidationUtils.validateStrictFileName(image.getOriginalFilename());
            String refusal = switch (images.store(image, fileName)) {
                case STORED -> null;
                case IS_PDF_PAGE -> "Cannot replace a generated PDF page. Import the new page in the Visual eForm Editor.";
                case UNREADABLE_ORIGINAL ->
                        "Replacing this image requires read and write access to preserve its permissions and attributes.";
                case OTHER_OWNER -> "Cannot replace this image because CARLOS cannot preserve its owner or group. Ask an administrator "
                        + "to review the image's ownership and permissions for the CARLOS service account.";
            };
            if (refusal != null) {
                messages.addErrorText(refusal);
                return UPLOAD;
            }
            model.addAttribute("status", "uploaded");
            // A form finds its files by their names, so the user has to know the new one.
            if (!fileName.equals(image.getOriginalFilename())) {
                model.addAttribute("sanitizedFileName", fileName);
            }
        } catch (FileValidationException _) {
            LOG.warn("An uploaded eForm image was refused: the name of its file is not allowed");
            messages.addError("dms.error.invalidFilename");
        } catch (SecurityException failure) {
            LOG.warn("An uploaded eForm image was refused: {}", LogSafe.exceptionTrace(failure));
            messages.addErrorText("Upload failed: invalid file or security policy violation");
        } catch (IOException failure) {
            LOG.error("An uploaded eForm image could not be stored: {}", LogSafe.exceptionTrace(failure));
            messages.addErrorText(
                    "Upload failed: an error occurred while saving the image. Please try again or contact support.");
        }
        return UPLOAD;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return UPLOAD;
    }

    /**
     * Deletes a file and shows the library again: in Administration, if it was opened from the schedule, because only that
     * page has the navigation bar of the schedule.
     */
    @PostMapping("/eform/deleteImage")
    public String delete(@RequestParam(required = false) String filename, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (StringUtils.isBlank(filename)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "filename is required");
            return null;
        }
        Deletion result;
        try {
            result = images.delete(filename);
        } catch (SecurityException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid image name");
            return null;
        } catch (IOException failure) {
            LOG.error("An eForm image could not be deleted: {}", LogSafe.exceptionTrace(failure));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "the image could not be deleted");
            return null;
        }
        if (result == Deletion.DELETED) {
            if (ScheduleNav.isActive(request)) {
                return "redirect:" + LocalAddress.of("/administration").with("show", "ImageUpload")
                        .with(ScheduleNav.PARAM, ScheduleNav.ENABLED);
            }
            return "redirect:/eform/efmimagemanager";
        }
        response.sendError(HttpServletResponse.SC_CONFLICT, result == Deletion.USED_BY_A_FORM
                ? "An eForm still uses this PDF page"
                : "Too many filed eForms since this PDF page was created to verify deletion synchronously");
        return null;
    }
}
