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

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Merge Patient Records: the search for the records to merge or to take apart again.
 *
 * <p>The menu opens the page with GET. The forms of the page post the search, so that the name or the health number of
 * a patient stands in no address.</p>
 *
 * @since 2026-04-05
 */
@Controller
public class DemographicMergeRecordController {

    private final DemographicDao patients;

    public DemographicMergeRecordController(DemographicDao patients) {
        this.patients = patients;
    }

    /**
     * @param first      the number of records before the first one of the page
     * @param pageSize   how many records the page lists
     * @param mergedOnly lists only the records that are merged into another one
     */
    @GetOrPostMapping(value = "/admin/DemographicMergeRecord", params = "!dboperation")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String show(@RequestParam(name = "search_mode", required = false) String mode,
                       @RequestParam(required = false) String keyword,
                       @RequestParam(name = "orderby", required = false) String orderBy,
                       @RequestParam(name = "limit1", defaultValue = "0") int first,
                       @RequestParam(name = "limit2", defaultValue = "10") int pageSize,
                       @RequestParam(defaultValue = "false") boolean mergedOnly, LoggedInInfo user, Model model) {
        DemographicMergeSearch search = search(mode, keyword, orderBy, first, pageSize, mergedOnly);
        model.addAttribute("mergeSearch", search);
        model.addAttribute("mergeSearchResults", keyword == null ? List.of()
                : patients.searchForMerge(search, user.getLoggedInProviderNo(), true));
        return "admin/demographicmergerecord";
    }

    private static DemographicMergeSearch search(String mode, String keyword, String orderBy, int first, int pageSize,
                                                 boolean mergedOnly) {
        try {
            return new DemographicMergeSearch(mode, keyword, orderBy, first, pageSize, mergedOnly);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid patient search options");
        }
    }
}
