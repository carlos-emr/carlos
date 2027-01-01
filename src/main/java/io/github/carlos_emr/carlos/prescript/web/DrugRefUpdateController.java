/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.prescript.web;

import java.io.IOException;
import java.util.Collections;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.DrugRefUpdateService;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The update of the drug database from the administration, and the version that the prescribing pages show.
 *
 * @since 2026-12-29
 */
@Controller
public class DrugRefUpdateController {

    private final SecurityInfoManager securityInfoManager;
    private final DrugRefUpdateService drugRef;

    public DrugRefUpdateController(SecurityInfoManager securityInfoManager, DrugRefUpdateService drugRef) {
        this.securityInfoManager = securityInfoManager;
        this.drugRef = drugRef;
    }

    @GetMapping("/admin/ViewUpdateDrugref")
    @RequiresPrivilege({"_admin", "_admin.misc"})
    public String show(LoggedInInfo user, Model model) {
        // The page offers its button only to a user whom startUpdate() accepts.
        boolean canTriggerUpdate = securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || securityInfoManager.hasPrivilege(user, "_admin.misc", SecurityInfoManager.WRITE, null);
        model.addAttribute("page", new DrugRefUpdateViewModel(canTriggerUpdate));
        return "admin/updateDrugref";
    }

    /** An update takes half an hour or more, and the drug search of the whole clinic is limited until it ends. */
    @PostMapping("/rx/startDrugrefUpdate")
    @RequiresPrivilege(value = {"_admin", "_admin.misc"}, level = SecurityInfoManager.WRITE)
    public void startUpdate(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, Collections.singletonMap("result", drugRef.startUpdate()));
    }

    /** Not for prescribers: the message of a failed update can name the database and its user. */
    @GetMapping("/rx/drugrefUpdateStatus")
    @RequiresPrivilege({"_admin", "_admin.misc"})
    public void getUpdateStatus(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, drugRef.updateStatus());
    }

    @GetMapping({"/rx/drugrefVersion", "/carlosrx/drugrefVersion"})
    @RequiresPrivilege({"_rx", "_admin", "_admin.misc"})
    public void getVersion(@RequestParam(defaultValue = "false") boolean fresh, HttpServletResponse response)
            throws IOException {
        DrugRefUpdateService.Version version = drugRef.version(fresh);
        if (version.cached()) {
            // The page asks once more after this answer has expired.
            response.setHeader("X-DrugRef-Verify-Cache", "HIT");
        }
        JsonResponseWriter.write(response, version.values());
    }
}
