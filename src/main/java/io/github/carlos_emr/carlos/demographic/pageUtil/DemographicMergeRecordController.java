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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.service.PatientMergeService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Merges the records of one patient and separates them again. The page with the search belongs to the administration
 * ({@code /admin/DemographicMergeRecord}); it shows the outcome.
 *
 * @since 2007-09-11
 */
@Controller
@RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
public class DemographicMergeRecordController {

    private final PatientMergeService merges;

    public DemographicMergeRecordController(PatientMergeService merges) {
        this.merges = merges;
    }

    /** Merges the ticked {@code records} into the record {@code head}, which is one of them. */
    @PostMapping("/admin/MergePatientRecords")
    public String merge(@RequestParam(required = false) List<String> records, @RequestParam(required = false) String head,
            LoggedInInfo user) {
        return outcome(merges.merge(user, ticked(records), head) ? "success" : "failure");
    }

    @PostMapping("/admin/UnmergePatientRecords")
    public String unmerge(@RequestParam(required = false) List<String> records, LoggedInInfo user) {
        return outcome(merges.unmerge(user, ticked(records)) ? "successUnMerge" : "failureUnMerge");
    }

    private static List<String> ticked(List<String> records) {
        return records == null ? List.of() : records;
    }

    private static String outcome(String outcome) {
        return "redirect:/admin/DemographicMergeRecord?outcome=" + outcome;
    }
}
