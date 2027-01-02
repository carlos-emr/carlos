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
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.ManagedFlowsheetLoader;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * "Manage Flowsheets": switches flowsheets on and off and stores uploaded definitions.
 *
 * <p>Whoever may read opens the list, as the left menu of the administration offers it (issue #4623: the shipped role
 * "doctor" holds only {@code _admin.flowsheet} read). The page offers the buttons and the upload only to those who may
 * write. A second {@code oscarSec} tag over the three objects in the page would disagree with that: it keeps one right
 * for each role over all objects that it names.</p>
 *
 * @since 2026-04-05
 */
@Controller
public class ManageFlowsheetsController {

    private static final String LIST = "/admin/ManageFlowsheets";
    private static final String[] OBJECTS = {"_admin", "_admin.misc", "_admin.flowsheet"};
    /** What the page says about the request before this one. */
    private static final Map<String, String> PROBLEMS = Map.of(
            "change", "admin.manageFlowsheets.msgChangeFailed",
            "fileName", "admin.manageFlowsheets.msgFileName",
            "definition", "admin.manageFlowsheets.msgInvalid",
            "unverified", "admin.manageFlowsheets.msgUnverified",
            "pending", "admin.manageFlowsheets.msgPending",
            "upload", "admin.manageFlowsheets.msgUploadFailed");

    private final ManagedFlowsheetLoader flowsheets;
    private final SecurityInfoManager rights;

    public ManageFlowsheetsController(ManagedFlowsheetLoader flowsheets, SecurityInfoManager rights) {
        this.flowsheets = flowsheets;
        this.rights = rights;
    }

    @GetMapping(value = LIST, params = "!method")
    @RequiresPrivilege({"_admin", "_admin.misc", "_admin.flowsheet"})
    public String show(@RequestParam(defaultValue = "") String problem, LoggedInInfo user, PageMessages messages, Model model) {
        String text = PROBLEMS.get(problem);
        if (text != null) {
            messages.addError(text);
        }
        return page(user, model);
    }

    @PostMapping("/admin/ManageFlowsheetsEnable")
    @RequiresPrivilege(value = {"_admin", "_admin.misc", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String enable(@RequestParam String name) {
        return change(name, true);
    }

    @PostMapping("/admin/ManageFlowsheetsDisable")
    @RequiresPrivilege(value = {"_admin", "_admin.misc", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String disable(@RequestParam String name) {
        return change(name, false);
    }

    /** Stores a definition. Without a file the list comes back as it was. */
    @PostMapping("/admin/ManageFlowsheetsUpload")
    @RequiresPrivilege(value = {"_admin", "_admin.misc", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public String upload(@RequestParam(name = "flowsheet_file", required = false) MultipartFile file) {
        return list(file == null ? null : store(file));
    }

    /** A file that is empty, too large or cut off. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, LoggedInInfo user, PageMessages messages, Model model) {
        messages.addErrors(refused);
        return page(user, model);
    }

    private String page(LoggedInInfo user, Model model) {
        model.addAttribute("flowsheets", flowsheets.load());
        model.addAttribute("mayChange", mayWrite(user));
        return "admin/manageFlowsheets";
    }

    private boolean mayWrite(LoggedInInfo user) {
        for (String object : OBJECTS) {
            if (rights.hasPrivilege(user, object, SecurityInfoManager.WRITE, null)) {
                return true;
            }
        }
        return false;
    }

    private static String change(String name, boolean enabled) {
        if (name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
        try {
            if (enabled) {
                config.enableFlowsheet(name);
            } else {
                config.disableFlowsheet(name);
            }
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("A flowsheet was not switched on or off: {}", LogSafe.exceptionTrace(failure));
            // The change itself may be stored: what failed can be the reading of all definitions after it.
            return list("change");
        }
        return list(null);
    }

    /** @return the problem that the list has to name, or {@code null} if the definition is stored and in use */
    private static String store(MultipartFile file) {
        try {
            PathValidationUtils.validateStrictFileName(file.getOriginalFilename());
        } catch (FileValidationException refused) {
            return "fileName";
        }
        try {
            // A definition in another character set is refused; replacing its letters would store other names.
            String definition = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.getBytes())).toString();
            return switch (MeasurementTemplateFlowSheetConfig.getInstance().saveUpload(definition)) {
                case INVALID -> "definition";
                case STORAGE_MISMATCH -> "unverified";
                case REFRESH_PENDING -> "pending";
                case SAVED -> null;
            };
        } catch (IOException | RuntimeException failure) {
            MiscUtils.getLogger().error("An uploaded flowsheet was not stored: {}", LogSafe.exceptionTrace(failure));
            return "upload";
        }
    }

    private static String list(String problem) {
        return "redirect:" + LocalAddress.of(LIST).withOptional("problem", problem);
    }
}
