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
 * Modifications by CARLOS Contributors, 2026: rewritten from ShowServiceCodeAssocs2Action.java,
 * EditServiceCodeAssoc2Action.java, SaveAssoc2Action.java, DeleteServiceCodeAssoc2Action.java,
 * AssociateCodes2Action.java and SupServiceCodeAssoc2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.ServiceCodeAssociation;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.QueryPage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ServerTablePage;

/**
 * What the bill form proposes together with a service code: "Manage Service/Diagnostic Code Associations" and "Manage
 * Procedure and Tray Fee Associations".
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class ServiceCodeAssociationController {

    private static final String LIST = "billing/CA/BC/manageSVCDXAssoc";
    private static final String EDITOR = "billing/CA/BC/dxcode_svccode_assoc";
    private static final String TRAY_FEES = "billing/CA/BC/billingSVCTrayAssoc";
    private static final String TO_LIST = "redirect:/billing/CA/BC/showServiceCodeAssocs";
    private static final String TO_TRAY_FEES = "redirect:/billing/CA/BC/supServiceCodeAssocAction";
    private static final String UNKNOWN_CODE = "oscar.billing.CA.BC.billingBC.error.invalidsvccode";

    private final ServiceCodeAssociationService associations;
    private final SecurityInfoManager rights;

    public ServiceCodeAssociationController(ServiceCodeAssociationService associations, SecurityInfoManager rights) {
        this.associations = associations;
        this.rights = rights;
    }

    /** The service codes that have diagnoses. */
    @GetMapping("/billing/CA/BC/showServiceCodeAssocs")
    @RequiresPrivilege("_billing")
    public String list(Model model) {
        model.addAttribute("assocs", associations.all());
        return LIST;
    }

    /**
     * The editor. A service code that has diagnoses is opened with them, and saving replaces them. For any other code,
     * and without one, the editor is empty and the code can be typed.
     */
    @GetMapping("/billing/CA/BC/editServiceCodeAssocAction")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String edit(@RequestParam(defaultValue = "") String svcCode, Model model) {
        // Old versions of CARLOS could store diagnoses without a service code: a new association must not open those.
        Optional<ServiceCodeAssociation> stored = svcCode.isBlank() ? Optional.empty() : associations.find(svcCode.trim());
        return stored.map(found -> editor(found, true, model))
                .orElseGet(() -> editor(new ServiceCodeAssociation("", List.of()), false, model));
    }

    /**
     * Saves what the editor holds.
     *
     * <p>Programs of a clinic may name the values themselves, as {@code svcAssoc.serviceCode} and one
     * {@code svcAssoc.dxCodes} for each diagnosis. Such a request without a diagnosis changes nothing.</p>
     */
    @PostMapping("/billing/CA/BC/associateCodesAction")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute DiagnosesForm form,
            @RequestParam(name = "svcAssoc.serviceCode", required = false) String serviceCode,
            @RequestParam(name = "svcAssoc.dxCodes", required = false) List<String> dxCodes, PageMessages messages, Model model) {
        if (dxCodes != null) {
            return save(new ServiceCodeAssociation(serviceCode, dxCodes), form.replaces(), messages, model) ? TO_LIST : EDITOR;
        }
        if (serviceCode != null) {
            return TO_LIST;
        }
        return save(form.association(), form.replaces(), messages, model) ? TO_LIST : EDITOR;
    }

    /** The same save under an address that no page of CARLOS opens; it answers with the list itself. */
    @PostMapping("/billing/CA/BC/saveAssocAction")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndList(@ModelAttribute DiagnosesForm form, PageMessages messages, Model model) {
        return save(form.association(), form.replaces(), messages, model) ? list(model) : EDITOR;
    }

    /** Takes the diagnoses from a service code. */
    @PostMapping("/billing/CA/BC/deleteServiceCodeAssoc")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String remove(@RequestParam String svcCode) {
        associations.remove(svcCode);
        return TO_LIST;
    }

    /** The procedures with their tray fees, and a form for one of them. */
    @GetMapping(value = "/billing/CA/BC/supServiceCodeAssocAction", params = {"actionMode!=edit", "actionMode!=delete"})
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String trayFees(HttpServletRequest request, Model model) {
        int page;
        try {
            page = ServerTablePage.requested(request);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        QueryPage<Map<String, String>> found = associations.trayFees(page);
        model.addAttribute("list", found.getRows());
        ServerTablePage.publish(request, found, "/billing/CA/BC/supServiceCodeAssocAction", "get", Map.of());
        return TRAY_FEES;
    }

    @PostMapping("/billing/CA/BC/supServiceCodeAssocSave")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveTrayFee(@RequestParam(defaultValue = "") String primaryCode,
            @RequestParam(defaultValue = "") String secondaryCode, LoggedInInfo user, PageMessages messages,
            HttpServletRequest request, Model model) {
        requireAdministration(user);
        boolean procedureKnown = isKnown(primaryCode, messages);
        if (!isKnown(secondaryCode, messages) || !procedureKnown) {
            model.addAttribute("primaryCode", primaryCode);
            model.addAttribute("secondaryCode", secondaryCode);
            return trayFees(request, model);
        }
        associations.saveTrayFee(primaryCode, secondaryCode);
        return TO_TRAY_FEES;
    }

    @PostMapping("/billing/CA/BC/supServiceCodeAssocDelete")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String removeTrayFee(@RequestParam int id, LoggedInInfo user) {
        requireAdministration(user);
        associations.removeTrayFee(id);
        return TO_TRAY_FEES;
    }

    /** The tray fees count for the whole clinic; the page shows them only to an administrator of billing. */
    private void requireAdministration(LoggedInInfo user) {
        BcBillingAdminPageAccess.requireAny(rights, user, SecurityInfoManager.WRITE, "_admin.billing", "_admin");
    }

    private boolean isKnown(String serviceCode, PageMessages messages) {
        if (serviceCode.isEmpty()) {
            messages.addError("oscar.billing.CA.BC.billingBC.error.nullservicecode");
            return false;
        }
        if (!associations.serviceCodeExists(serviceCode)) {
            messages.addError(UNKNOWN_CODE, serviceCode);
            return false;
        }
        return true;
    }

    /** @return whether the diagnoses were saved; if not, the model has what the editor needs to show them again */
    private boolean save(ServiceCodeAssociation entered, boolean replaces, PageMessages messages, Model model) {
        String serviceCode = StringUtils.trimToEmpty(entered.serviceCode());
        ServiceCodeAssociation association = new ServiceCodeAssociation(serviceCode, entered.dxCodes());
        boolean valid = true;
        if (!replaces && !serviceCode.isEmpty() && associations.find(serviceCode).isPresent()) {
            messages.addError("oscar.billing.CA.BC.billingBC.error.assocexists", serviceCode);
            valid = false;
        }
        if (serviceCode.isEmpty() || !associations.serviceCodeExists(serviceCode)) {
            messages.addError(UNKNOWN_CODE, serviceCode);
            valid = false;
        }
        for (String dxCode : association.dxCodes()) {
            if (!associations.diagnosisExists(dxCode)) {
                messages.addError("oscar.billing.CA.BC.billingBC.error.invaliddxcode", dxCode);
                valid = false;
            }
        }
        if (!valid) {
            editor(association, replaces, model);
        } else if (replaces) {
            associations.replace(association);
        } else {
            associations.add(association);
        }
        return valid;
    }

    private static String editor(ServiceCodeAssociation association, boolean replaces, Model model) {
        model.addAttribute("mode", replaces ? DiagnosesForm.EDIT : "");
        model.addAttribute("serviceCodeAssociation", association);
        return EDITOR;
    }
}
