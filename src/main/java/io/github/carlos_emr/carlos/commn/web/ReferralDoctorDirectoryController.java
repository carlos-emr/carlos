/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingreferralEdit2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Label;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Result;
import io.github.carlos_emr.carlos.commn.web.ReferralLabelChecklist.Selection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ServerTablePage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The directory of the doctors to whom the clinic refers, and the list of those whose labels the user wants to print.
 * {@link ReferralLabelController} prints them.
 */
@Controller
public class ReferralDoctorDirectoryController {

    private static final String LIST = "/admin/ManageBillingReferral";
    private static final String SEARCH = "/admin/ManageBillingReferralSearch";

    private final ProfessionalSpecialistDao doctors;
    private final SecurityInfoManager securityInfoManager;

    public ReferralDoctorDirectoryController(ProfessionalSpecialistDao doctors, SecurityInfoManager securityInfoManager) {
        this.doctors = doctors;
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping(value = LIST, params = "!method")
    @RequiresPrivilege("_billing")
    public String list(@RequestParam(defaultValue = "0") int tablePage, HttpServletRequest request,
                       LoggedInInfo user, Model model) {
        requireDirectoryAccess(user);
        return page(doctors.findDirectoryPage(null, null, null, null, null, true, checked(tablePage)), LIST, Map.of(), request, model);
    }

    /** A number is the referral number of a doctor, and hidden doctors are found by it as well. */
    @GetMapping(SEARCH)
    @RequiresPrivilege("_billing")
    public String search(@RequestParam(defaultValue = "") String nameQuery,
                         @RequestParam(defaultValue = "") String specialtyQuery,
                         @RequestParam(defaultValue = "") String addressQuery,
                         @RequestParam(required = false) String showHidden,
                         @RequestParam(defaultValue = "0") int tablePage, HttpServletRequest request,
                         LoggedInInfo user, Model model) {
        requireDirectoryAccess(user);
        boolean hiddenToo = "on".equals(showHidden);
        model.addAttribute("name", nameQuery);
        model.addAttribute("specialty", specialtyQuery);
        model.addAttribute("address", addressQuery);
        model.addAttribute("showHidden", hiddenToo);
        Map<String, String[]> searched = new LinkedHashMap<>();
        searched.put("nameQuery", new String[]{nameQuery});
        searched.put("specialtyQuery", new String[]{specialtyQuery});
        searched.put("addressQuery", new String[]{addressQuery});
        if (hiddenToo) {
            searched.put("showHidden", new String[]{showHidden});
        }
        if (isNumber(nameQuery)) {
            String number = nameQuery.startsWith("+") ? nameQuery.substring(1) : nameQuery;
            return page(doctors.findDirectoryPage(number, null, null, null, null, true, checked(tablePage)), SEARCH, searched, request, model);
        }
        String[] names = nameQuery.split(",", 2);
        return page(doctors.findDirectoryPage(null, names[0].trim(), names.length == 2 ? names[1].trim() : "",
                specialtyQuery, addressQuery, hiddenToo, checked(tablePage)), SEARCH, searched, request, model);
    }

    private static boolean isNumber(String text) {
        try {
            Integer.parseInt(text);
            return true;
        } catch (NumberFormatException _) {
            return false;
        }
    }

    /**
     * Changes the list for the script of the page, which shows the answer. Each change names the revision of the list that
     * it was made in, so that a request that comes late does not undo a newer one.
     */
    @PostMapping("/admin/ManageBillingReferralUpdateLabelList")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void updateLabelList(@RequestParam long revision, @RequestParam(defaultValue = "false") boolean clear,
                                @RequestParam(required = false) Integer id, @RequestParam(defaultValue = "false") boolean checked,
                                LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireDirectoryAccess(user);
        ReferralLabelChecklist checklist = ReferralLabelChecklist.of(request.getSession());
        Result result;
        if (clear) {
            result = checklist.clear(revision);
        } else if (id == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        } else if (!checked) {
            result = checklist.remove(revision, id);
        } else {
            ProfessionalSpecialist doctor = doctors.find(id.intValue());
            if (doctor == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            result = checklist.add(revision, new Label(doctor.getId(), doctor.getFormattedName()));
        }
        response.setHeader(ReferralLabelChecklist.REVISION_HEADER, String.valueOf(result.selection().revision()));
        JsonResponseWriter.write(response, switch (result.answer()) {
            case CHANGED -> HttpServletResponse.SC_OK;
            case OUTDATED -> HttpServletResponse.SC_CONFLICT;
            case FULL -> HttpServletResponse.SC_BAD_REQUEST;
        }, result.selection().labels());
    }

    private static int checked(int tablePage) {
        if (tablePage < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return tablePage;
    }

    private static String page(QueryPage<ProfessionalSpecialist> found, String address, Map<String, String[]> searched,
                               HttpServletRequest request, Model model) {
        Selection selection = ReferralLabelChecklist.of(request.getSession()).selection();
        model.addAttribute("referrals", found.getRows());
        model.addAttribute("labels", selection.labels());
        model.addAttribute("labelsRevision", selection.revision());
        model.addAttribute("selectedReferralIds", selection.doctors());
        model.addAttribute("labelsPerBatch", ReferralLabelChecklist.MAX_LABELS_PER_BATCH);
        ServerTablePage.publish(request, found, address, "get", searched);
        return "admin/billingreferralAdmin";
    }

    private void requireDirectoryAccess(LoggedInInfo user) {
        if (!securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                && !securityInfoManager.hasPrivilege(user, "_admin.misc", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin,_admin.misc)");
        }
    }
}
