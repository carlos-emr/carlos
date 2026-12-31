/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.DocumentDescriptionTemplate;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.DocumentDescriptionTemplateService;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The page of the document description templates and what its script and the shortcut buttons of the incoming documents
 * ask for.
 *
 * <p>Whose entry it is decides who may use it, see {@link DocumentDescriptionTemplateAccess}. A change asks for the owner
 * that is stored and not for the one that was sent, so no entry moves to another list.</p>
 */
@Controller
public class DocumentDescriptionTemplateController {

    private static final String READERS =
            "needs _pref write or _admin, _admin.document or _edoc read, and the entry of another provider is refused";
    private static final String WRITERS =
            "needs _admin or _admin.document write for the list of the clinic, _pref write for the own list";

    private final DocumentDescriptionTemplateService templates;
    private final SecurityInfoManager rights;

    public DocumentDescriptionTemplateController(DocumentDescriptionTemplateService templates, SecurityInfoManager rights) {
        this.templates = templates;
        this.rights = rights;
    }

    /** Shows the own list, or the one of the clinic with {@code setDefault=true}. */
    @GetMapping("/admin/DisplayDocumentDescriptionTemplate")
    @RequiresSignIn("needs _admin or _admin.document read for the list of the clinic, _pref write for the own list")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        boolean ofClinic = DocumentDescriptionTemplateAccess.isClinicListRequest(request);
        DocumentDescriptionTemplateAccess.requireOpenPage(rights, user, ofClinic);
        model.addAttribute("ofClinic", ofClinic);
        model.addAttribute("mayChange", !ofClinic || DocumentDescriptionTemplateAccess.canEditClinicList(rights, user));
        model.addAttribute("owner", ofClinic ? "null" : user.getLoggedInProviderNo());
        model.addAttribute("usesClinicList", !templates.usesOwnList(user.getLoggedInProviderNo()));
        model.addAttribute("documentTypes", templates.documentTypes());
        return "admin/displayDocumentDescriptionTemplate";
    }

    /** @param list {@code User} for the entries of the signed-in provider, otherwise the ones of the clinic */
    @PostMapping("/DocumentDescriptionTemplateByDocType")
    @RequiresSignIn(READERS)
    public void list(@RequestParam(name = "doctype", required = false) String docType,
            @RequestParam(name = "useDocumentDescriptionTemplateType", required = false) String list,
            @RequestParam(name = "providerNo", required = false) String providerNo, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String owner = null;
        if (UserProperty.USER.equals(list)) {
            owner = Objects.requireNonNullElse(DocumentDescriptionForm.owner(providerNo), user.getLoggedInProviderNo());
        }
        DocumentDescriptionTemplateAccess.requireRead(rights, user, owner);
        write(response, templates.list(docType, owner).stream().map(Entry::of).toList());
    }

    @PostMapping("/DocumentDescriptionTemplateById")
    @RequiresSignIn(READERS)
    public void entry(@RequestParam("id") Integer id, LoggedInInfo user, HttpServletResponse response) throws IOException {
        DocumentDescriptionTemplate entry = stored(id, user);
        DocumentDescriptionTemplateAccess.requireRead(rights, user, entry.getProviderNo());
        write(response, Entry.of(entry));
    }

    @PostMapping("/DocumentDescriptionTemplateAdd")
    @RequiresSignIn(WRITERS)
    public void add(@ModelAttribute DocumentDescriptionForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        DocumentDescriptionTemplateAccess.requireWrite(rights, user, form.owner());
        refuseIncomplete(form);
        templates.add(form.owner(), form.doctype(), form.shortcut(), form.description());
        audit(LogConst.ADD, form.owner(), text(form), user, request);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @PostMapping("/DocumentDescriptionTemplateUpdate")
    @RequiresSignIn(WRITERS)
    public void update(@RequestParam("id") Integer id, @ModelAttribute DocumentDescriptionForm form, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) {
        String owner = stored(id, user).getProviderNo();
        DocumentDescriptionTemplateAccess.requireWrite(rights, user, owner);
        if (!Objects.equals(form.owner(), owner)) {
            throw new SecurityException("a document description template keeps its owner");
        }
        refuseIncomplete(form);
        if (!templates.update(id, form.doctype(), form.shortcut(), form.description())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        audit(LogConst.UPDATE, owner, id + " " + text(form), user, request);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @PostMapping("/DocumentDescriptionTemplateDelete")
    @RequiresSignIn(WRITERS)
    public void delete(@RequestParam("id") Integer id, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        DocumentDescriptionTemplateAccess.requireWrite(rights, user, stored(id, user).getProviderNo());
        if (!templates.delete(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_DOCUMENTDESCRIPTIONTEMPLATE,
                String.valueOf(id), request.getRemoteAddr());
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** Stores which list the signed-in provider uses with incoming documents. */
    @PostMapping("/DocumentDescriptionTemplateSavePreference")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void savePreference(@RequestParam(name = "defaultShortcut", required = false) String chosen, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) {
        String list = UserProperty.USER.equals(chosen) ? UserProperty.USER : UserProperty.CLINIC;
        templates.chooseList(user.getLoggedInProviderNo(), list);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UPDATE, LogConst.CON_DOCUMENTDESCRIPTIONTEMPLATEPREFERENCE,
                list, request.getRemoteAddr());
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private DocumentDescriptionTemplate stored(Integer id, LoggedInInfo user) {
        DocumentDescriptionTemplateAccess.requireAnyTemplateRight(rights, user);
        DocumentDescriptionTemplate entry = templates.find(id);
        if (entry == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return entry;
    }

    private static void refuseIncomplete(DocumentDescriptionForm form) {
        if (!form.canBeStored()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private static String text(DocumentDescriptionForm form) {
        return "[" + LogSafe.sanitize(form.doctype()) + "] " + LogSafe.sanitize(form.shortcut()) + " | "
                + LogSafe.sanitize(form.description());
    }

    private static void audit(String action, String owner, String text, LoggedInInfo user, HttpServletRequest request) {
        LogAction.addLog(user.getLoggedInProviderNo(), action, LogConst.CON_DOCUMENTDESCRIPTIONTEMPLATE,
                LogSafe.sanitize(owner), request.getRemoteAddr(), null, text);
    }

    private static void write(HttpServletResponse response, Object found) throws IOException {
        JsonResponseWriter.write(response, Map.of("documentDescriptionTemplate", found));
    }

    /** What the scripts of the two pages read. */
    private record Entry(Integer id, String docType, String descriptionShortcut, String description) {

        static Entry of(DocumentDescriptionTemplate stored) {
            return new Entry(stored.getId(), stored.getDocType(), stored.getDescriptionShortcut(), stored.getDescription());
        }
    }
}
