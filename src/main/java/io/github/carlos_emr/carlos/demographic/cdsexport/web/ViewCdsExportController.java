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
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** GET page composition never performs export source work. */
@Controller
public final class ViewCdsExportController {
    private final ExportPatientSets sets;
    private final SecurityInfoManager securityInfoManager;
    private final CdsExportWebService web;
    private final CdsExportViewModelAssembler assembler;

    public ViewCdsExportController(
            CdsExportWebService web,
            CdsExportViewModelAssembler assembler,
            SecurityInfoManager securityInfoManager,
            ExportPatientSets sets) {
        this.sets = sets;
        this.web = web;
        this.assembler = assembler;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping("/form/cdsExport")
    @RequiresPrivilege("_demographic")
    public String execute(HttpServletRequest request, HttpServletResponse response, Model model) throws Exception {
        var actor = web.authorize(request, securityInfoManager);
        web.parameters(request, Set.of("runId"), true);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        var clinic = assembler.clinic();
        if (clinic != null && clinic.managed()) {
            model.addAttribute("managed", true);
            model.addAttribute("mayConfigure", securityInfoManager.hasPrivilege(actor, "_admin", "w", (String) null));
            var policy = clinic.current();
            if (policy != null) {
                model.addAttribute("hasCertificate", !policy.certificate().isEmpty());
                model.addAttribute("allowUnprotected", policy.allowUnprotected());
                model.addAttribute("recipientName", policy.recipient());
            }
        }
        model.addAttribute("patientSets", sets.names());
        model.addAttribute("model", assembler.assemble(actor));
        return "demographic/demographicCdsExport";
    }
}
