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
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.lab.ca.on.CML.Upload;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.lab.service.CmlLabImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/** The address to which the program of CML Healthcare sends its reports. Address, parameters and the XML answer are its protocol. */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class CmlLabUploadController {

    private final CmlLabImportService reports;

    public CmlLabUploadController(CmlLabImportService reports) {
        this.reports = reports;
    }

    @PostMapping("/lab/CMLlabUpload")
    public String receive(@RequestParam(required = false) MultipartFile importFile, @RequestParam(required = false) String key,
            LoggedInInfo user, Model model) {
        return answer(reports.receive(user.getLoggedInProviderNo(), key, importFile), model);
    }

    /** A request without a file gets the answer that a refused one gets. */
    @GetMapping("/lab/CMLlabUpload")
    public String refuse(Model model) {
        return answer(CmlLabImportService.ACCESS_DENIED, model);
    }

    /** An empty or oversized file. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return "common/uploadRejected";
    }

    private static String answer(String outcome, Model model) {
        model.addAttribute("outcome", outcome);
        return "lab/CA/ON/uploadComplete";
    }
}
