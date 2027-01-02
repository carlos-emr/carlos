/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */

package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Manage Lookup Lists: the entries of the pull-down menus that a clinic may change, such as the
 * appointment instructions of a consultation request.
 */
@Controller
@RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
public class LookupListController {

    private static final String PAGE = "admin/lookUpLists/index";

    private final LookupListManager lookupLists;

    public LookupListController(LookupListManager lookupLists) {
        this.lookupLists = lookupLists;
    }

    @GetMapping("/lookupListManagerAll")
    public String showAll(LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("lookupLists", lookupLists.findAllActiveLookupLists(user));
        return page(request, model);
    }

    @GetMapping("/lookupListManagerSingle")
    public String showOne(@RequestParam String listName, LoggedInInfo user, HttpServletRequest request, Model model) {
        model.addAttribute("lookupListSingle", lookupLists.findLookupListByName(user, listName));
        return page(request, model);
    }

    /**
     * The script of the page takes the changed list out of this answer, so it is the page with all lists. An entry that is
     * sent twice is stored once.
     */
    @PostMapping("/lookupListManagerAddItem")
    public String addItem(@RequestParam int lookupListId, @RequestParam(defaultValue = "") String lookupListItemLabel,
            @RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String token, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        if (lookupListItemLabel.isEmpty()) {
            return showAll(user, request, model);
        }
        String sent = DigestUtils.sha256Hex(lookupListId + "|" + lookupListItemLabel);
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.LOOKUP_ITEM_ADD, null,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ABSENT, PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    lookupLists.addLookupListItem(user, lookupListId, lookupListItemLabel);
                    if (claim != null) {
                        claim.saved(sent);
                    }
                }
                return showAll(user, request, model);
            }
            case ALREADY_SAVED -> {
                if (sent.equals(attempt.result())) {
                    return showAll(user, request, model);
                }
                FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED);
            }
            default -> FormSubmissionGuard.refuse(request, response, attempt.verdict());
        }
        return "common/formSubmissionRefused";
    }

    /** @see #addItem for the answer */
    @PostMapping("/lookupListManagerRemoveItem")
    public String removeItem(@RequestParam int lookupListItemId, LoggedInInfo user, HttpServletRequest request, Model model) {
        lookupLists.removeLookupListItem(user, lookupListItemId);
        return showAll(user, request, model);
    }

    private static String page(HttpServletRequest request, Model model) {
        model.addAttribute("submissionToken",
                FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.LOOKUP_ITEM_ADD, null));
        return PAGE;
    }

    @GetMapping("/admin/ViewLookupListsIndex")
    public String showEmptyPage() {
        return PAGE;
    }

    @GetMapping("/admin/ViewLookupListsManageLookupLists")
    public String showEmptyLists() {
        return "admin/lookUpLists/manageLookUpLists";
    }

    @GetMapping("/admin/ViewLookupListsLookupList")
    public String showEmptyList() {
        return "admin/lookUpLists/lookupList";
    }
}
