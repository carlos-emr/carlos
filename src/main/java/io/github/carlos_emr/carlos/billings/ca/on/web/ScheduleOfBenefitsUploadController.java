/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleApplyResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Brings the fees of the Schedule of Benefits, a file of the Ministry, into the service codes: the page lists what would
 * change, and the user ticks what is to be changed. With "force update" all is changed at once.
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class ScheduleOfBenefitsUploadController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String FORM = "/billing/CA/ON/ViewBenefitScheduleUpload";
    private static final String UPLOAD = "/billing/CA/ON/benefitScheduleUpload";
    private static final String PAGE = "billing/CA/ON/ScheduleOfBenefitsUpload";
    /** What a sent fee code may look like before the page shows it. */
    private static final Pattern FEE_CODE = Pattern.compile("\\w{1,12}");

    private final FeeScheduleImportService fees;

    public ScheduleOfBenefitsUploadController(FeeScheduleImportService fees) {
        this.fees = fees;
    }

    @GetMapping(FORM)
    public String show() {
        return PAGE;
    }

    /** Bookmarks name the address that takes the file. */
    @GetMapping(UPLOAD)
    public String showForBookmark() {
        return "redirect:" + FORM;
    }

    /**
     * Lists what a file would change. "Force update" changes it without a review, so one line that cannot be read keeps the
     * whole file from being applied; the page names the line.
     */
    @PostMapping(UPLOAD)
    public String upload(@RequestParam(name = "importFile", required = false) MultipartFile file,
                         @ModelAttribute ScheduleOfBenefitsUploadForm form, Model model) {
        if (file != null) {
            // Nothing is stored under this name. One with a path is refused here as for every other upload.
            PathValidationUtils.validateStrictFileName(file.getOriginalFilename());
        }
        FeeScheduleImportResult preview = preview(file, form);
        boolean isReadable = preview != null && preview.validationErrors().isEmpty();
        model.addAttribute("outcome", isReadable ? "success" : "exception");
        if (preview != null) {
            model.addAttribute("previewLineErrors", lineErrorViews(preview.validationErrors()));
        }
        if (isReadable && preview.forceUpdate()) {
            addResult(fees.applyAll(preview.changes()), model);
        } else if (preview != null) {
            model.addAttribute("warnings", preview.warningMaps());
            model.addAttribute("checkAllEnabled", isCheckAllEnabled());
        }
        return PAGE;
    }

    /** Changes the ticked fees, or none of them if one cannot be read. */
    @PostMapping("/billing/CA/ON/benefitScheduleChange")
    public String apply(@RequestParam(name = "change", required = false) List<String> ticked, Model model) {
        if (ticked == null) {
            return PAGE;
        }
        List<FeeScheduleSelectedChange> changes = new ArrayList<>();
        List<Map<String, String>> unreadable = new ArrayList<>();
        LocalDate today = fees.importDate();
        for (String change : ticked) {
            try {
                changes.add(FeeScheduleSelectedChange.fromSubmittedValue(change, today));
            } catch (IllegalArgumentException | BillingValidationException _) {
                unreadable.add(unreadableChangeView(change, changes.size() + unreadable.size() + 1));
            }
        }
        if (unreadable.isEmpty()) {
            addResult(fees.applySelected(changes), model);
        } else {
            model.addAttribute("invalidChanges", unreadable);
        }
        return PAGE;
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return PAGE;
    }

    /** @return {@code null} if the file or one of the typed fees cannot be read */
    private FeeScheduleImportResult preview(MultipartFile file, ScheduleOfBenefitsUploadForm form) {
        if (file == null) {
            return null;
        }
        try (InputStream lines = file.getInputStream()) {
            return fees.preview(lines, form.toRequest());
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("The Schedule of Benefits could not be read: {}", LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    private static void addResult(FeeScheduleApplyResult result, Model model) {
        model.addAttribute("changes", result.viewMaps());
        model.addAttribute("skippedChanges", result.validationErrors());
    }

    /**
     * The lines that cannot be read. The number is a text, because the page would write 1186 as "1,186". An error without a
     * line, for example a file that breaks off, has no entry: the page says anyway that the upload failed.
     */
    static List<Map<String, String>> lineErrorViews(List<FeeScheduleValidationError> errors) {
        return errors.stream().filter(error -> error.lineNumber() > 0)
                .map(error -> Map.of("line", String.valueOf(error.lineNumber()), "reason", Objects.toString(error.message(), "")))
                .toList();
    }

    /**
     * Names a ticked change by its fee code or, if it has none, by its position among the ticked ones. The table with the
     * boxes is no longer on the page then, so the position alone would say little.
     */
    static Map<String, String> unreadableChangeView(String change, int position) {
        String code = change.split("\\|", 2)[0].trim();
        return Map.of("code", FEE_CODE.matcher(code).matches() ? code : "", "position", String.valueOf(position));
    }

    /** Matches the {@code <oscar:oscarPropertiesCheck property="SOB_CHECKALL" value="yes">} rule. */
    private static boolean isCheckAllEnabled() {
        return "yes".equals(CarlosProperties.getInstance().getProperty("SOB_CHECKALL"));
    }
}
