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

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.admin.service.VaccineLotService;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.PreventionsLotNrs;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The lot numbers of vaccines: search, add, delete.
 *
 * @since 2026-12-29
 */
@Controller
public class VaccineLotController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String VALUES_MISSING = "Both prevention type and lot number are required.";
    private static final int DEFAULT_OFFSET = 0;
    private static final int DEFAULT_PAGE_SIZE = 10;
    private static final int MAX_PAGE_SIZE = 1000;

    private final VaccineLotService lots;

    public VaccineLotController(VaccineLotService lots) {
        this.lots = lots;
    }

    @GetMapping("/admin/ViewLotNrSearchRecordsHtm")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String showSearch() {
        return "admin/lotnrsearchrecordshtm";
    }

    /** A form posts the search; the links to further results and to the lots of one vaccine use GET. */
    @GetOrPostMapping("/admin/LotNrSearchResults")
    @RequiresPrivilege("_admin")
    public String search(@RequestParam(name = "keyword", required = false) String keyword,
                         @RequestParam(name = "search_mode", required = false) String searchMode,
                         @RequestParam(name = "limit1", required = false) String limit1Param,
                         @RequestParam(name = "limit2", required = false) String limit2Param,
                         Model model) {
        String safeKeyword = keyword == null ? "" : keyword;
        String safeSearchMode = searchMode == null ? "" : searchMode;
        int limit1 = parseBoundedInt(limit1Param, DEFAULT_OFFSET, 0, Integer.MAX_VALUE - MAX_PAGE_SIZE);
        int limit2 = parseBoundedInt(limit2Param, DEFAULT_PAGE_SIZE, 1, MAX_PAGE_SIZE);
        String preventionPrefix = safeKeyword.trim().toLowerCase(Locale.ROOT) + "%";
        List<PreventionsLotNrs> matches = lots.searchPaged(preventionPrefix, limit1, limit2);
        List<VaccineLotSearchModel.Row> rows = matches == null ? List.of() : matches.stream()
                .map(rec -> new VaccineLotSearchModel.Row(rec.getPreventionType(), rec.getLotNr()))
                .toList();
        model.addAttribute("lotSearch", new VaccineLotSearchModel(
                safeKeyword, safeSearchMode, rows, limit1, limit2, limit1 - limit2, limit1 + limit2));
        return "admin/lotnrsearchresults";
    }

    @GetMapping("/admin/ViewLotNrAddRecordHtm")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String showAddForm(@RequestParam(name = "prevention", required = false) String prevention, Model model) {
        model.addAttribute("injectionPreventions", loadInjectionPreventions());
        model.addAttribute("selectedPrevention", prevention == null ? "" : prevention);
        return "admin/lotnraddrecordhtm";
    }

    @PostMapping("/admin/LotNrAddRecord")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String add(@RequestParam(name = "prevention", required = false) String prevention,
                      @RequestParam(name = "lotnr", required = false) String lotNumber, LoggedInInfo user, Model model) {
        model.addAttribute("prevention", prevention);
        model.addAttribute("resultMsg", addLot(prevention, lotNumber, user));
        return "admin/lotnraddrecord";
    }

    /** Stores the lot, or brings a deleted one back, and says what became of it. */
    private String addLot(String prevention, String lotNumber, LoggedInInfo user) {
        if (prevention == null || prevention.isBlank() || lotNumber == null || lotNumber.isBlank()) {
            return VALUES_MISSING;
        }
        try {
            return switch (lots.addLot(prevention, lotNumber, user.getLoggedInProviderNo())) {
                case RESTORED -> "Lot number record restored successfully.";
                case DUPLICATE -> "Duplicate: this lot number already exists for the selected prevention type.";
                case ADDED -> "Lot number record added successfully.";
            };
        } catch (RuntimeException failure) {
            logger.error("Failed to add lot number record: {}", LogSafe.exceptionTrace(failure));
            return "Failed to add lot number record.";
        }
    }

    @GetMapping("/admin/ViewLotNrDeleteRecordHtm")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String showDeleteForm(@RequestParam(name = "prevention", required = false) String prevention,
                                 @RequestParam(name = "lotnr", required = false) String lotNumber,
                                 Model model) {
        model.addAttribute("prevention", prevention == null ? "" : prevention);
        model.addAttribute("lotnr", lotNumber == null ? "" : lotNumber);
        return "admin/lotnrdeleterecordhtm";
    }

    @PostMapping("/admin/LotNrDeleteRecord")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(name = "prevention", required = false) String prevention,
                         @RequestParam(name = "lotnr", required = false) String lotNumber, Model model) {
        model.addAttribute("resultMsg", deleteLot(prevention, lotNumber));
        return "admin/lotnrdeleterecord";
    }

    /** Marks the lot as deleted, so that it can be brought back, and says what became of it. */
    private String deleteLot(String prevention, String lotNumber) {
        if (prevention == null || prevention.isBlank() || lotNumber == null || lotNumber.isBlank()) {
            return VALUES_MISSING;
        }
        try {
            return switch (lots.deleteLot(prevention, lotNumber)) {
                case NOT_FOUND -> "Lot number record not found.";
                case DELETED -> "Lot number record deleted successfully.";
            };
        } catch (RuntimeException failure) {
            logger.error("Failed to delete lot number record: {}", LogSafe.exceptionTrace(failure));
            return "Failed to delete lot number record.";
        }
    }

    private static List<String> loadInjectionPreventions() {
        List<? extends Map<String, String>> preventions = PreventionDisplayConfig.getInstance().getPreventions();
        if (preventions == null) {
            return List.of();
        }
        return preventions.stream()
                .filter(entry -> entry != null && "injection".equals(entry.get("layout")) && entry.get("name") != null)
                .map(entry -> entry.get("name"))
                .toList();
    }

    private static int parseBoundedInt(String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value < min) {
                return fallback;
            }
            return Math.min(value, max);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
