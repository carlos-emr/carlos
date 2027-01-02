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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.lab.service.MrpDeliveryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.web.LabSearchViewModel;
import io.github.carlos_emr.carlos.mds.web.SelectProviderAltViewModelAssembler;
import io.github.carlos_emr.carlos.mds.web.SplitViewerViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Opens the windows beside the Inbox (the search for reports, the choice of a provider from within a report, the
 * splitting of a stored document) and sends what lies in it to the most responsible provider of a patient.
 *
 * @since 2026-04-13
 */
@Controller
public class InboxReportController {

    private static final String LAB = "_lab";

    private final SecurityInfoManager rights;
    private final SplitViewerViewModelAssembler splitViewer;
    private final MrpDeliveryService delivery;
    private final SelectProviderAltViewModelAssembler providerPicker;

    public InboxReportController(SecurityInfoManager rights, SplitViewerViewModelAssembler splitViewer,
                                 MrpDeliveryService delivery, SelectProviderAltViewModelAssembler providerPicker) {
        this.rights = rights;
        this.splitViewer = splitViewer;
        this.delivery = delivery;
        this.providerPicker = providerPicker;
    }

    @GetMapping("/oscarMDS/ViewSearch")
    @RequiresPrivilege(LAB)
    public String showSearch(@RequestParam(required = false) String providerNo, Model model) {
        model.addAttribute("page", new LabSearchViewModel(providerNo));
        return "oscarMDS/Search";
    }

    /** The providers to whom the report on display can be sent. */
    @GetMapping("/oscarMDS/ViewSelectProviderAltView")
    @RequiresPrivilege(LAB)
    public String chooseProviderInReport(@RequestParam(name = "doc_no", required = false) String docNo,
                                         @RequestParam(required = false) String providerNo, Model model) {
        model.addAttribute("page", providerPicker.assemble(docNo, providerNo));
        return "oscarMDS/SelectProviderAltView";
    }

    /** The pages of a stored document, which the user puts into new documents, or turns. */
    @GetMapping("/oscarMDS/ViewSplit")
    @RequiresPrivilege(LAB)
    public String showSplit(@RequestParam(required = false) String document,
                            @RequestParam(name = "queueID", required = false) String queueId,
                            @RequestParam(required = false) String demoName,
                            LoggedInInfo user, HttpServletResponse response, Model model) {
        response.setHeader("Cache-Control", "no-store");
        Integer documentNo = LabPatientAccess.positiveIdentity(document);
        if (documentNo == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(rights, user, documentNo);
        model.addAttribute("splitViewModel", splitViewer.assemble(documentNo, queueId, demoName));
        return "oscarMDS/Split";
    }

    /** "Send to MRP". The pages take any status but 200 for "could not send". */
    @PostMapping("/oscarMDS/SendMRP")
    @RequiresPrivilege(value = LAB, level = SecurityInfoManager.WRITE)
    public void sendToMostResponsibleProvider(@RequestParam int demoId, @RequestParam String docLabId,
                                              @RequestParam String docLabType, LoggedInInfo user,
                                              HttpServletResponse response) throws IOException {
        switch (delivery.send(user, demoId, docLabId, docLabType)) {
            case SENT -> response.setStatus(HttpServletResponse.SC_OK);
            case UNKNOWN -> response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            case NO_PROVIDER, OTHER_PATIENT -> response.sendError(HttpServletResponse.SC_CONFLICT);
            default -> response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}
