/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.www;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.IssueEditorService;
import io.github.carlos_emr.carlos.admin.service.IssueEditorService.IssueNotEditableException;
import io.github.carlos_emr.carlos.admin.service.IssueEditorService.IssueRefusedException;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; eChart &gt; Issue Editor: the issues that a chart note can be about. Issues of a coding system
 * are only shown.
 */
@Controller
public class IssueAdminController {

    private final IssueEditorService issues;
    private final SecurityInfoManager rights;

    public IssueAdminController(IssueEditorService issues, SecurityInfoManager rights) {
        this.issues = issues;
        this.rights = rights;
    }

    /** @param saved whether the request before this one stored an issue */
    @GetMapping(path = "/issueAdmin", params = "!method")
    @RequiresPrivilege({"_admin", "_admin.issueEditor"})
    public String list(@RequestParam(defaultValue = "false") boolean saved, LoggedInInfo user,
            PageMessages messages, Model model) {
        if (saved) {
            messages.addNote("issueAdmin.saved");
        }
        return listPage(user, model);
    }

    /** The form, empty for a new issue. */
    @GetMapping("/issueAdminEdit")
    @RequiresPrivilege(value = {"_admin", "_admin.issueEditor"}, level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam(required = false) Long id, LoggedInInfo user, PageMessages messages, Model model,
            HttpServletRequest request) {
        if (id == null) {
            return formPage(new IssueAdminForm(null, null, null, null), model, request);
        }
        requirePositive(id);
        try {
            return formPage(IssueAdminForm.of(issues.editable(id)), model, request);
        } catch (IssueNotEditableException refused) {
            messages.addError(refused.textKey());
            return listPage(user, model);
        }
    }

    /**
     * Stores an issue. A new one is stored once for each form that was opened: the same form sent again, by a second
     * click or a reload, ends where the first one did.
     */
    @PostMapping("/issueAdminSave")
    @RequiresPrivilege(value = {"_admin", "_admin.issueEditor"}, level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute("issueAdmin") IssueAdminForm form,
            @RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String token, LoggedInInfo user,
            PageMessages messages, Model model, HttpServletRequest request, HttpServletResponse response) {
        if (form.id() != null) {
            requirePositive(form.id());
        }
        String sent = DigestUtils.sha256Hex(form.toString());
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.ISSUE_ADD, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ABSENT, PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    issues.save(user, form.id(), form.code(), form.description(), form.role());
                    if (claim != null) {
                        claim.saved(sent);
                    }
                } catch (IssueNotEditableException refused) {
                    messages.addError(refused.textKey());
                    return listPage(user, model);
                } catch (IssueRefusedException refused) {
                    messages.addError(refused.textKey());
                    return formPage(form, model, request);
                }
                return "redirect:/issueAdmin?saved=true";
            }
            case ALREADY_SAVED -> {
                if (sent.equals(attempt.result())) {
                    return "redirect:/issueAdmin?saved=true";
                }
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
            }
            default -> FormSubmissionGuard.refuse(request, response, attempt.verdict());
        }
        return "common/formSubmissionRefused";
    }

    private static void requirePositive(long id) {
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private String listPage(LoggedInInfo user, Model model) {
        boolean canWrite = rights.hasPrivilege(user, "_admin", SecurityInfoManager.WRITE, null)
                || rights.hasPrivilege(user, "_admin.issueEditor", SecurityInfoManager.WRITE, null);
        model.addAttribute("canWriteIssueEditor", canWrite);
        model.addAttribute("issueAdmins", issues.all());
        return "admin/issues/issueAdminList";
    }

    private String formPage(IssueAdminForm form, Model model, HttpServletRequest request) {
        model.addAttribute("issueAdmin", form);
        if (form.id() == null) {
            model.addAttribute("submissionToken",
                    FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.ISSUE_ADD, null));
        }
        model.addAttribute("roles", issues.roleNames());
        return "admin/issues/issueAdminForm";
    }
}
