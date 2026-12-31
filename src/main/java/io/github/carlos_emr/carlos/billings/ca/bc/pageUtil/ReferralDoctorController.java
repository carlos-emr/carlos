/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
        Billingreferral stored = form.id() == null ? null : stored(form.id());
        boolean saved = stored == null ? doctors.add(form.referral_no(), form::putInto, request)
                : doctors.change(form.id(), form.referral_no(), form::putInto, request);
        if (saved) {
            return list(ANYBODY, model);
        }
        model.addAttribute("Error", "Billing # already in use");
        if (stored != null) {
            model.addAttribute("doctor", ReferralDoctorForm.of(stored));
        }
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
