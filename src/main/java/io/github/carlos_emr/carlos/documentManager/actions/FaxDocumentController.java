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
package io.github.carlos_emr.carlos.documentManager.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Starts the fax of a stored document. The answer is a page that posts the number of the document to
 * {@code /fax/PrepareFax}, never its path: the fax is made from a copy that the server chose.
 *
 * @since 2026-06
 */
@Controller
public class FaxDocumentController {

    private static final String NOT_AVAILABLE_PAGE = "documentManager/faxNotAvailable";
    private static final String REASON = "message";

    private final SecurityInfoManager rights;
    private final FaxManager faxes;
    private final DocumentFaxValidator documents;

    public FaxDocumentController(SecurityInfoManager rights, FaxManager faxes, DocumentFaxValidator documents) {
        this.rights = rights;
        this.faxes = faxes;
        this.documents = documents;
    }

    /** Needs the right to fax as well. */
    @GetMapping("/documentManager/FaxDocument")
    @RequiresPrivilege("_edoc")
    public String prepare(@RequestParam int docId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        if (!rights.hasPrivilege(user, "_fax", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }
        response.setHeader("Cache-Control", "no-store");
        if (faxes.getFaxGatewayAccounts(user).isEmpty()) {
            model.addAttribute(REASON,
                    "No active fax accounts are configured. Contact your system administrator.");
            return NOT_AVAILABLE_PAGE;
        }
        DocumentFaxValidator.Result document = documents.check(user, docId);
        if (document.problem() != null) {
            model.addAttribute(REASON, document.problem());
            return NOT_AVAILABLE_PAGE;
        }
        model.addAttribute("preparedFaxTarget", request.getContextPath() + LocalAddress.of("/fax/PrepareFax")
                .with("transactionType", FaxManager.TransactionType.DOCUMENT.name()).with("transactionId", docId)
                .with("demographicNo", document.demographicNo()));
        return "eform/EFormFaxPreparation";
    }
}
