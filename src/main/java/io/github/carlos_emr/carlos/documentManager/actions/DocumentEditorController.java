/*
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

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The windows in which a document is added or changed. They show the stored document, so the right to change that document
 * is asked before the page reads it.
 *
 * @since 2026-04-13
 */
@Controller
@RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
public class DocumentEditorController {

    private final SecurityInfoManager rights;

    public DocumentEditorController(SecurityInfoManager rights) {
        this.rights = rights;
    }

    @GetMapping("/documentManager/ViewEditDocument")
    public String edit(@RequestParam(name = "editDocumentNo", required = false) String documentNo, LoggedInInfo user) {
        return editor("documentManager/editDocument", documentNo, user);
    }

    /** A document that consists of HTML, or a link: a new one without {@code editDocumentNo}. */
    @GetMapping("/documentManager/ViewAddEditHtml")
    public String editHtml(@RequestParam(name = "editDocumentNo", required = false) String documentNo,
            LoggedInInfo user) {
        return editor("documentManager/addedithtmldocument", documentNo, user);
    }

    @GetMapping("/documentManager/ViewHtml5AddDocuments")
    public String addSeveral() {
        return "documentManager/html5AddDocuments";
    }

    private String editor(String page, String documentNo, LoggedInInfo user) {
        if (documentNo != null && !documentNo.isEmpty()) {
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(rights, user, documentNo);
        }
        return page;
    }
}
