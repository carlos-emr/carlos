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
 * Modifications by CARLOS Contributors, 2026: rewritten from AddReferralDoc2Action.java.
 */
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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewBillingAddReferralDoc2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ReferralDoctorService;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * "Manage Referral Doctors" of British Columbia, in the Administration panel or in a window of its own.
 *
 * <p>The pages need a billing right and a right to change the administration.</p>
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class ReferralDoctorController {

    private static final String LIST = "billing/CA/BC/billingManageReferralDoc";
    private static final String FORM = "billing/CA/BC/billingAddReferralDoc";
    private static final String ANYBODY = "%";

    private final ReferralDoctorService doctors;
    private final SecurityInfoManager rights;

    public ReferralDoctorController(ReferralDoctorService doctors, SecurityInfoManager rights) {
        this.doctors = doctors;
        this.rights = rights;
    }

    @GetMapping("/billing/CA/BC/ViewBillingManageReferralDoc")
    @RequiresPrivilege("_billing")
    public String list(@RequestParam(defaultValue = ANYBODY) String lastname, LoggedInInfo user, Model model) {
        requireAdministration(user);
        return list(lastname, model);
    }

    /** The form, empty or with the doctor who is named. */
    @GetMapping("/billing/CA/BC/ViewBillingAddReferralDoc")
    @RequiresPrivilege("_billing")
    public String form(@RequestParam(required = false) Integer id, LoggedInInfo user, Model model) {
        requireAdministration(user);
        if (id != null) {
            model.addAttribute("doctor", ReferralDoctorForm.of(stored(id)));
        }
        return FORM;
    }

    /** Adds a doctor, or changes the one with the posted number. */
    @PostMapping("/billing/CA/BC/AddReferralDoc")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute ReferralDoctorForm form, HttpServletRequest request, Model model) {
        boolean saved;
        if (form.id() == null) {
            saved = doctors.add(form.referral_no(), form::putInto, request);
        } else {
            stored(form.id());
            saved = doctors.change(form.id(), form.referral_no(), form::putInto, request);
        }
        if (saved) {
            return list(ANYBODY, model);
        }
        model.addAttribute("Error", "Billing # already in use");
        model.addAttribute("doctor", form);
        return FORM;
    }

    private String list(String lastName, Model model) {
        model.addAttribute("doctors", doctors.named(lastName));
        return LIST;
    }

    private Billingreferral stored(int id) {
        return doctors.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void requireAdministration(LoggedInInfo user) {
        BcBillingAdminPageAccess.requireAny(rights, user, SecurityInfoManager.WRITE, "_admin.billing", "_admin");
    }
}
