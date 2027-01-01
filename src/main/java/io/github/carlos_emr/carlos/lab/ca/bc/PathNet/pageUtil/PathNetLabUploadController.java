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
package io.github.carlos_emr.carlos.lab.ca.bc.PathNet.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.lab.service.PathNetLabImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/** The page on which somebody hands in a file with reports of PathNet. */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class PathNetLabUploadController {

    private static final String PAGE = "lab/CA/BC/LabUpload";

    private final PathNetLabImportService reports;

    public PathNetLabUploadController(PathNetLabImportService reports) {
        this.reports = reports;
    }

    @GetMapping("/lab/labUpload")
    public String show(Model model) {
        model.addAttribute("page", new LabUploadViewModel(""));
        return PAGE;
    }

    @PostMapping("/lab/labUpload")
    public String receive(@RequestParam(required = false) MultipartFile importFile, LoggedInInfo user,
            PageMessages messages, Model model) {
        String outcome = PathNetLabImportService.EXCEPTION;
        if (importFile != null) {
            try {
                outcome = reports.receive(user.getLoggedInProviderNo(), importFile);
            } catch (FileValidationException _) {
                messages.addErrorText(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            }
        }
        model.addAttribute("page", new LabUploadViewModel(outcome));
        return PAGE;
    }

    /** An empty or oversized file: the page says why it was not read. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, Model model) {
        messages.addErrors(refused);
        model.addAttribute("page", new LabUploadViewModel(""));
        return PAGE;
    }
}
