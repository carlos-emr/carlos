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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportClinicSettings;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/** POST records immutable disclosure intent before the worker can capture clinical data. */
@Controller
public final class SubmitCdsExportController {
    private final ExportPatientSets sets;
    private final SecurityInfoManager securityInfoManager;
    private final CdsExportWebService web;
    private final CdsExportWebCommandParser parser;
    private final CdsExportService exports;

    public SubmitCdsExportController(
            CdsExportWebService web,
            CdsExportWebCommandParser parser,
            CdsExportService exports,
            SecurityInfoManager securityInfoManager,
            ExportPatientSets sets) {
        this.sets = sets;
        this.web = web;
        this.parser = parser;
        this.exports = exports;
        this.securityInfoManager = securityInfoManager;
    }

    @PostMapping("/form/cdsExportSubmit")
    @RequiresSignIn("answers a missing _demographic or _cds_export right with JSON")
    public void execute(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute SubmitCdsExportForm form) throws Exception {
        try {
            var actor = web.authorize(request, securityInfoManager);
            web.parameters(
                    request,
                    Set.of(
                            "submissionKey",
                            "providerNo",
                            "facilityId",
                            "profile",
                            "selection",
                            "physicianNos",
                            "patientNos",
                            "patientSet",
                            "categories",
                            "recipientId",
                            "acknowledged",
                            "auditPlanId"),
                    false);
            if (CdsExportClinicSettings.UNPROTECTED.equals(form.recipientId())
                    && !"yes".equals(form.acknowledged())) {
                throw new IllegalArgumentException("CDS_EXPORT_SELECTION_INVALID");
            }
            String selection = form.selection();
            String patientNos = form.patientNos();
            if ("PATIENT_SET".equals(selection)) {
                if (patientNos != null || form.physicianNos() != null) {
                    throw new IllegalArgumentException("CDS_EXPORT_SELECTION_INVALID");
                }
                patientNos = sets.members(form.patientSet()).stream()
                        .map(String::valueOf).collect(Collectors.joining(","));
                selection = "SELECTED_PATIENTS";
            } else if (form.patientSet() != null) {
                throw new IllegalArgumentException("CDS_EXPORT_SELECTION_INVALID");
            }
            var command =
                    parser.parse(
                            form.submissionKey(),
                            form.providerNo(),
                            form.facilityId(),
                            form.profile(),
                            selection,
                            form.physicianNos(),
                            patientNos,
                            form.categories(),
                            form.recipientId(),
                            form.auditPlanId());
            var accepted = exports.submit(actor, command);
            web.json(
                    response,
                    202,
                    Map.of(
                            "ok",
                            true,
                            "submissionKey",
                            command.submissionKey(),
                            "job",
                            web.job(accepted)));
        } catch (Exception failure) {
            web.failure(response, failure);
        }
    }
}
