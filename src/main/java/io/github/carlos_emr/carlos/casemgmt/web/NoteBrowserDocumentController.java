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
package io.github.carlos_emr.carlos.casemgmt.web;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Deletes, restores and refiles a document from the note browser of a chart. Each change asks for the right to
 * write the stored document and needs a document that is filed under the patient of the chart. The browser is sent
 * back to the note browser of the same chart window, with the view it had, and reads there when a change failed.
 */
@Controller
public class NoteBrowserDocumentController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String PATIENT = "demographic";

    private final SecurityInfoManager security;
    private final CtlDocumentDao links;
    private final StoredDocumentLifecycleService documentLifecycle;

    public NoteBrowserDocumentController(SecurityInfoManager security, CtlDocumentDao links,
            StoredDocumentLifecycleService documentLifecycle) {
        this.security = security;
        this.links = links;
        this.documentLifecycle = documentLifecycle;
    }

    @PostMapping("/casemgmt/NoteBrowserDocumentDelete")
    @RequiresPrivilege(value = "_eChart", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam int delDocumentNo, @ModelAttribute NoteBrowserForm view, LoggedInInfo user,
            HttpServletRequest request) {
        Chart chart = chart(request, delDocumentNo);
        requireDocumentOf(chart, user, delDocumentNo);
        return change(chart, view, () -> documentLifecycle.deleteDocument(delDocumentNo));
    }

    @PostMapping("/casemgmt/NoteBrowserDocumentUndelete")
    @RequiresPrivilege(value = "_eChart", level = SecurityInfoManager.WRITE)
    public String undelete(@RequestParam int undelDocumentNo, @ModelAttribute NoteBrowserForm view, LoggedInInfo user,
            HttpServletRequest request) {
        Chart chart = chart(request, undelDocumentNo);
        requireDocumentOf(chart, user, undelDocumentNo);
        return change(chart, view, () -> documentLifecycle.undeleteDocument(undelDocumentNo));
    }

    @PostMapping("/casemgmt/NoteBrowserDocumentRefile")
    @RequiresPrivilege(value = "_eChart", level = SecurityInfoManager.WRITE)
    public String refile(@RequestParam int refileDocumentNo, @RequestParam int queueId,
            @ModelAttribute NoteBrowserForm view, LoggedInInfo user, HttpServletRequest request) {
        Chart chart = chart(request, refileDocumentNo, queueId);
        requireDocumentOf(chart, user, refileDocumentNo);
        IncomingDocumentCapacityResponse.requireQueueAccess(security, user, Integer.toString(queueId));
        return change(chart, view,
                () -> EDocUtil.refileDocument(Integer.toString(refileDocumentNo), Integer.toString(queueId)));
    }

    /** The patient and the window of the chart, both as the request names them. */
    private record Chart(String patient, String context) {
    }

    private static Chart chart(HttpServletRequest request, int... numbers) {
        String context = ChartProgramContext.token(request);
        for (int number : numbers) {
            if (number <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
        }
        return new Chart(EncounterPatientContext.requireDemographicNo(request), context);
    }

    private void requireDocumentOf(Chart chart, LoggedInInfo user, int document) {
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(security, user, Integer.toString(document));
        Integer patient = Integer.valueOf(chart.patient());
        boolean filedUnderThePatient = links.findByDocumentNoAndModule(document, PATIENT).stream()
                .anyMatch(link -> link != null && link.getId() != null && PATIENT.equals(link.getId().getModule())
                        && patient.equals(link.getId().getModuleId()));
        if (!filedUnderThePatient) {
            throw new SecurityException("Document is not linked to this patient");
        }
    }

    private interface Change {
        void run() throws Exception;
    }

    private static String change(Chart chart, NoteBrowserForm view, Change change) {
        String error = "";
        try {
            change.run();
        } catch (Exception failure) {
            // Also a SecurityException: the rights were asked before, so it is a folder of documents that is missing.
            LOGGER.error("A document of the note browser could not be changed: {}", LogSafe.exceptionTrace(failure));
            error = "Document update failed.";
        }
        return "redirect:" + LocalAddress.of("/casemgmt/ViewNoteBrowser")
                .withOptional("demographic_no", chart.patient())
                .withOptional("chartContext", chart.context())
                .withOptional("view", view.view())
                .withOptional("viewstatus", view.viewstatus())
                .withOptional("sortorder", view.sortorder())
                .withOptional("errorMessage", error);
    }
}
