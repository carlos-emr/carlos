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

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.AddEditHtmlViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.EditDocumentViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.Html5AddDocumentsViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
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
    private final EditDocumentViewModelAssembler editDocumentAssembler;
    private final AddEditHtmlViewModelAssembler addEditHtmlAssembler;
    private final Html5AddDocumentsViewModelAssembler html5AddDocumentsAssembler;

    /**
     * Constructs the controller with its access manager and view model assemblers.
     *
     * @param rights                     SecurityInfoManager enforcing stored-document write rights
     * @param editDocumentAssembler      EditDocumentViewModelAssembler building {@code editDocument.jsp} models
     * @param addEditHtmlAssembler       AddEditHtmlViewModelAssembler building {@code addedithtmldocument.jsp} models
     * @param html5AddDocumentsAssembler Html5AddDocumentsViewModelAssembler building {@code html5AddDocuments.jsp} models
     */
    public DocumentEditorController(SecurityInfoManager rights,
            EditDocumentViewModelAssembler editDocumentAssembler,
            AddEditHtmlViewModelAssembler addEditHtmlAssembler,
            Html5AddDocumentsViewModelAssembler html5AddDocumentsAssembler) {
        this.rights = rights;
        this.editDocumentAssembler = editDocumentAssembler;
        this.addEditHtmlAssembler = addEditHtmlAssembler;
        this.html5AddDocumentsAssembler = html5AddDocumentsAssembler;
    }

    /** Opens the Edit Document popup for an existing stored document. */
    @GetMapping("/documentManager/ViewEditDocument")
    @SuppressWarnings("unchecked")
    public String edit(@RequestParam(name = "editDocumentNo", required = false) String documentNo,
            LoggedInInfo user, HttpServletRequest request, Model model) {
        String resolvedDocNo = documentNo != null && !documentNo.isEmpty()
                ? documentNo : attrString(request, "editDocumentNo");
        editor(resolvedDocNo, user);
        String module = paramOrAttr(request, "function");
        String moduleId = paramOrAttr(request, "functionid");
        AddEditDocument2Form completedForm = request.getAttribute("completedForm") instanceof AddEditDocument2Form form
                ? form : null;
        Map<String, String> docErrors = request.getAttribute("docerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        Map<String, String> linkErrors = request.getAttribute("linkhtmlerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        model.addAttribute("page", editDocumentAssembler.assemble(
                user, resolvedDocNo, module, moduleId, completedForm, docErrors, linkErrors,
                request.getParameter("contentRevision"), request.getParameter("metadataRevision")));
        return "documentManager/editDocument";
    }

    /** A document that consists of HTML, or a link: a new one without {@code editDocumentNo}. */
    @GetMapping("/documentManager/ViewAddEditHtml")
    @SuppressWarnings("unchecked")
    public String editHtml(@RequestParam(name = "editDocumentNo", required = false) String documentNo,
            LoggedInInfo user, HttpServletRequest request, Model model) {
        String resolvedDocNo = documentNo;
        if (resolvedDocNo == null || resolvedDocNo.isEmpty()) {
            resolvedDocNo = attrString(request, "editDocumentNo");
        }
        if (resolvedDocNo == null || resolvedDocNo.isEmpty()) {
            resolvedDocNo = request.getParameter("documentNo");
        }
        editor(resolvedDocNo, user);
        String module = paramOrAttr(request, "function");
        String moduleId = paramOrAttr(request, "functionid");
        AddEditDocument2Form completedForm = request.getAttribute("completedForm") instanceof AddEditDocument2Form form
                ? form : null;
        Map<String, String> docErrors = request.getAttribute("docerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        Map<String, String> linkErrors = request.getAttribute("linkhtmlerrors") instanceof Map<?, ?> map
                ? (Map<String, String>) map : null;
        model.addAttribute("page", addEditHtmlAssembler.assemble(
                user, resolvedDocNo, module, moduleId, completedForm, docErrors, linkErrors,
                request.getParameter("contentRevision"), request.getParameter("metadataRevision")));
        return "documentManager/addedithtmldocument";
    }

    /** Opens the legacy multi-file uploader window. */
    @GetMapping("/documentManager/ViewHtml5AddDocuments")
    public String addSeveral(HttpServletRequest request, Model model) {
        HttpSession session = request.getSession(false);
        String preferredQueue = session != null && session.getAttribute("preferredQueue") instanceof String q
                ? q : null;
        model.addAttribute("page", html5AddDocumentsAssembler.assemble(preferredQueue));
        return "documentManager/html5AddDocuments";
    }

    private void editor(String documentNo, LoggedInInfo user) {
        if (documentNo != null && !documentNo.isEmpty()) {
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(rights, user, documentNo);
        }
    }

    private static String paramOrAttr(HttpServletRequest request, String name) {
        String param = request.getParameter(name);
        return param != null ? param : attrString(request, name);
    }

    private static String attrString(HttpServletRequest request, String name) {
        return request.getAttribute(name) instanceof String value ? value : "";
    }
}
