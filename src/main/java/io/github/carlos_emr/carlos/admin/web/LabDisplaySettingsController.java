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
 *
 */
package io.github.carlos_emr.carlos.admin.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Whether lab results show the PDF that came with them in the page, and up to which size (#3977).
 *
 * @since 2026-09-30
 */
@Controller
public class LabDisplaySettingsController {

    private static final long MEGABYTE = 1024L * 1024;
    private static final long LARGEST_LIMIT = LabPdfPreviewSettings.MAX_ALLOWED_BYTES / MEGABYTE;

    private final LabPdfPreviewSettingsService previewSettings;

    public LabDisplaySettingsController(LabPdfPreviewSettingsService previewSettings) {
        this.previewSettings = previewSettings;
    }

    @GetMapping(value = "/admin/LabDisplaySettings", params = "!dboperation")
    @RequiresPrivilege("_admin")
    public String show(Model model) {
        LabPdfPreviewSettings settings = previewSettings.load();
        return page(settings.inlinePreviewEnabled(), Long.toString(settings.maxMegabytes()), model);
    }

    /** A refused save shows what the user typed again. */
    @PostMapping("/admin/LabDisplaySettingsSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "lab_pdf_inline_preview", required = false) boolean inlinePreview,
            @RequestParam("lab_pdf_max_size_mb") String maxMegabytes, Model model) {
        String limit = maxMegabytes.trim();
        if (!isAllowed(limit)) {
            model.addAttribute("invalidSize", true);
        } else if (previewSettings.save(new LabPdfPreviewSettings(inlinePreview, Long.parseLong(limit) * MEGABYTE))) {
            model.addAttribute("saved", true);
        } else {
            model.addAttribute("saveFailed", true);
        }
        return page(inlinePreview, limit, model);
    }

    private static String page(boolean inlinePreview, String maxMegabytes, Model model) {
        model.addAttribute("inlinePreview", inlinePreview);
        model.addAttribute("maxMegabytes", maxMegabytes);
        model.addAttribute("largestLimit", LARGEST_LIMIT);
        return "admin/labDisplaySettings";
    }

    private static boolean isAllowed(String megabytes) {
        if (!megabytes.matches("\\d{1,4}")) {
            return false;
        }
        long limit = Long.parseLong(megabytes);
        return limit >= 1 && limit <= LARGEST_LIMIT;
    }
}
