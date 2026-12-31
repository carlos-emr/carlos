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
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementStyleSheetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.collections4.ListUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

/** The style sheets that a clinic uploads for the pages of its measurement groups: Administration, Customize Measurements. */
@Controller
public class MeasurementStyleSheetController {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String LIST = "/encounter/oscarMeasurements/SetupDisplayMeasurementStyleSheet";
    private static final String UPLOAD_FORM = "encounter/oscarMeasurements/AddMeasurementStyleSheet";
    private static final String NOT_ADDED = "errors.fileNotAdded";

    private final MeasurementGroupLoader groups;
    private final MeasurementStyleSheetPersister persister;

    public MeasurementStyleSheetController(MeasurementGroupLoader groups, MeasurementStyleSheetPersister persister) {
        this.groups = groups;
        this.persister = persister;
    }

    @GetMapping(LIST)
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String list(Model model) {
        model.addAttribute("page", new MeasurementStyleSheetsViewModel(groups.styleSheets()));
        return "encounter/oscarMeasurements/DisplayMeasurementStyleSheet";
    }

    @GetMapping("/encounter/oscarMeasurements/SetupAddMeasurementStyleSheet")
    @RequiresPrivilege({"_admin", "_admin.measurements"})
    public String showUploadForm() {
        return UPLOAD_FORM;
    }

    /** Stores a style sheet or says why not. The form is shown again either way, for the next file. */
    @PostMapping("/encounter/oscarMeasurements/AddMeasurementStyleSheet")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String add(@RequestParam(required = false) MultipartFile file, PageMessages messages) {
        if (file == null) {
            messages.addError(NOT_ADDED);
            return UPLOAD_FORM;
        }
        try {
            String name = PathValidationUtils.validateStrictFileName(file.getOriginalFilename());
            if (persister.add(name, file)) {
                messages.addNote("encounter.oscarMeasurement.msgAddedStyleSheet", name);
            } else {
                messages.addError(NOT_ADDED);
            }
        } catch (FileValidationException _) {
            messages.addErrorText(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        } catch (IOException | SecurityException failure) {
            LOG.error("A measurement style sheet could not be stored: {}", LogSafe.exceptionTrace(failure));
            messages.addError(NOT_ADDED);
        }
        return UPLOAD_FORM;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages, HttpServletResponse response) {
        messages.addErrors(refused);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return UPLOAD_FORM;
    }

    /** @param styleSheet its number; the page sends none if the clinic has no style sheet yet, and then nothing changes */
    @PostMapping("/encounter/oscarMeasurements/EditMeasurementStyle")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String assign(@RequestParam(required = false) String groupName,
            @RequestParam(required = false) Integer styleSheet) {
        if (!MeasurementGroupCreationService.isNameOfAGroup(groupName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (styleSheet != null) {
            persister.assign(groupName, styleSheet);
        }
        return "redirect:/encounter/oscarMeasurements/SetupGroupList";
    }

    /** Deletes the ticked style sheets, or none of them if a group still uses one: then the list names it. */
    @PostMapping("/encounter/oscarMeasurements/DeleteMeasurementStyleSheet")
    @RequiresPrivilege(value = {"_admin", "_admin.measurements"}, level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) List<Integer> deleteCheckbox, Model model,
            PageMessages messages) {
        String used = persister.delete(ListUtils.emptyIfNull(deleteCheckbox));
        if (used != null) {
            messages.addError("error.encounter.Measurements.cannotDeleteStyleSheet", used);
            return list(model);
        }
        return "redirect:" + LIST;
    }
}
