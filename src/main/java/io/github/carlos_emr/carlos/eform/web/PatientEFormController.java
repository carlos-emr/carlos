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


package io.github.carlos_emr.carlos.eform.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Deletes and restores a stored eForm. Both go back to the list with the button ({@code callpage}), with the patient,
 * the group and the order it had.
 *
 * @since 2001-01-01
 */
@Controller
@RequiresPrivilege(value = "_eform", level = SecurityInfoManager.WRITE)
public class PatientEFormController {

    private static final String WITHOUT_PATIENT = "independent";

    private final EFormInstanceService storedForms;

    public PatientEFormController(EFormInstanceService storedForms) {
        this.storedForms = storedForms;
    }

    @PostMapping("/eform/removeEForm")
    public String remove(@RequestParam int fdid, @RequestParam(required = false) String callpage, LoggedInInfo user,
            HttpServletRequest request) {
        requireNumber(fdid);
        try {
            storedForms.delete(user, fdid);
        } catch (EFormInstanceException _) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (WITHOUT_PATIENT.equals(callpage)) {
            return "redirect:" + LocalAddress.of("/eform/efmmanageindependent")
                    .withOptional("orderby", request.getParameter("orderby"));
        }
        if ("single".equals(callpage)) {
            return "redirect:" + LocalAddress.of("/eform/efmpatientformlistsingle")
                    .withOptional("demographic_no", request.getParameter("demographic_no"))
                    .with("fdid", fdid)
                    .withOptional("parentAjaxId", request.getParameter("parentAjaxId"))
                    .withOptional("appointment", request.getParameter("appointment"))
                    .withOptional("orderby", request.getParameter("orderby"));
        }
        return "redirect:" + LocalAddress.of("/eform/efmpatientformlist")
                .withOptional("demographic_no", request.getParameter("demographic_no"))
                .withOptional("group_view", request.getParameter("group_view"))
                .withOptional("parentAjaxId", request.getParameter("parentAjaxId"))
                .withOptional("appointment", request.getParameter("appointment"))
                .withOptional("orderby", request.getParameter("orderby"));
    }

    @PostMapping("/eform/unRemoveEForm")
    public String restore(@RequestParam int fdid, @RequestParam(required = false) String callpage, LoggedInInfo user,
            HttpServletRequest request) {
        requireNumber(fdid);
        try {
            storedForms.restore(user, fdid);
        } catch (EFormInstanceException _) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (WITHOUT_PATIENT.equals(callpage)) {
            return "redirect:" + LocalAddress.of("/eform/efmmanageindependentdeleted")
                    .withOptional("orderby", request.getParameter("orderby"));
        }
        return "redirect:" + LocalAddress.of("/eform/efmpatientformlistdeleted")
                .withOptional("demographic_no", request.getParameter("demographic_no"))
                .withOptional("parentAjaxId", request.getParameter("parentAjaxId"))
                .withOptional("appointment", request.getParameter("appointment"))
                .withOptional("orderby", request.getParameter("orderby"));
    }

    private static void requireNumber(int fdid) {
        if (fdid <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }
}
