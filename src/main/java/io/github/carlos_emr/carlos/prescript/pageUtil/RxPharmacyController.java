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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The pharmacies of the clinic, and which of them a patient uses. */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxPharmacyController {

    private final SecurityInfoManager securityInfoManager;
    private final RxPharmacyService pharmacies;

    public RxPharmacyController(SecurityInfoManager securityInfoManager, RxPharmacyService pharmacies) {
        this.securityInfoManager = securityInfoManager;
        this.pharmacies = pharmacies;
    }

    @GetMapping(path = "/rx/managePharmacy", params = "!method")
    public String showPharmacies(LoggedInInfo user, HttpServletRequest request, Model model) {
        var list = pharmacies.getPharmacies();
        model.addAttribute("pharmacies", list);
        model.addAttribute("page", RxPharmacyViewModelAssembler.selectView(securityInfoManager, user, request, list, "/rx"));
        return "rx/SelectPharmacy2";
    }

    @GetMapping(path = "/carlosrx/managePharmacy", params = "!method")
    public String showPharmaciesInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        var list = pharmacies.getPharmacies();
        model.addAttribute("pharmacies", list);
        model.addAttribute("page", RxPharmacyViewModelAssembler.selectView(securityInfoManager, user, request, list, "/carlosrx"));
        return "carlosrx/SelectPharmacy2";
    }

    @GetMapping("/rx/ViewManagePharmacy2")
    public String showEditor(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "w");
        model.addAttribute("page", RxPharmacyViewModelAssembler.modalView(request, "/rx", false));
        return "rx/ManagePharmacy2";
    }

    @GetMapping("/carlosrx/ViewManagePharmacy2")
    public String showEditorInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "w");
        model.addAttribute("page", RxPharmacyViewModelAssembler.modalView(request, "/carlosrx", false));
        return "carlosrx/ManagePharmacy2";
    }

    @GetMapping("/rx/ViewViewPharmacy")
    @RequiresPrivilege("_rx")
    public String showDetails(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
        model.addAttribute("page", RxPharmacyViewModelAssembler.modalView(request, "/rx", true));
        return "rx/ViewPharmacy";
    }

    @GetMapping("/carlosrx/ViewViewPharmacy")
    @RequiresPrivilege("_rx")
    public String showDetailsInCarlosRx(LoggedInInfo user, HttpServletRequest request, Model model) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
        model.addAttribute("page", RxPharmacyViewModelAssembler.modalView(request, "/carlosrx", true));
        return "carlosrx/ViewPharmacy";
    }

    @GetOrPostMapping({"/rx/pharmacyDetails", "/carlosrx/pharmacyDetails"})
    @RequiresPrivilege("_rx")
    public void getPharmacyDetails(@RequestParam int pharmacyId, HttpServletResponse response) throws IOException {
        PharmacyInfo pharmacy = pharmacies.getPharmacy(pharmacyId);
        if (pharmacy == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        JsonResponseWriter.write(response, pharmacy);
    }

    @PostMapping({"/rx/addPharmacy", "/carlosrx/addPharmacy"})
    public void addPharmacy(@ModelAttribute RxPharmacyForm form, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        store(new PharmacyInfo(), form, request, response);
    }

    @PostMapping({"/rx/savePharmacy", "/carlosrx/savePharmacy"})
    public void savePharmacy(@RequestParam int pharmacyId, @ModelAttribute RxPharmacyForm form,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        PharmacyInfo pharmacy = pharmacies.getPharmacy(pharmacyId);
        if (pharmacy == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        store(pharmacy, form, request, response);
    }

    /** Answers the stored pharmacy, or status 400 and a message for each telephone number that is refused. */
    private void store(PharmacyInfo pharmacy, RxPharmacyForm form, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        var phones = new PhoneColumnForm(request, "pharmacyInfo", "ManagePharmacy.txtfld.label.notes");
        phones.add("phone1", "pharmacyPhone1", "ManagePharmacy.txtfld.label.phone1", pharmacy.getPhone1(),
                pharmacy::setPhone1, () -> pharmacy.phone1AsNumber().stored());
        phones.add("phone2", "pharmacyPhone2", "ManagePharmacy.txtfld.label.phone2", pharmacy.getPhone2(),
                pharmacy::setPhone2, () -> pharmacy.phone2AsNumber().stored());
        phones.add("fax", "pharmacyFax", "ManagePharmacy.txtfld.label.fax", pharmacy.getFax(),
                pharmacy::setFax, () -> pharmacy.faxAsNumber().stored());
        var checked = phones.check();
        if (checked.refused()) {
            phones.refuse(checked, response);
            JsonResponseWriter.write(response,
                    Map.of("success", false, "errors", request.getAttribute("phoneMessagesByInput")));
            return;
        }
        pharmacies.savePharmacy(pharmacy, form, phones, checked);
        JsonResponseWriter.write(response, pharmacy);
    }

    /** The page tells how many patients lose their pharmacy before one is deleted. */
    @GetOrPostMapping({"/rx/countPharmacyPatients", "/carlosrx/countPharmacyPatients"})
    @RequiresPrivilege("_rx")
    public void countPharmacyPatients(@RequestParam int pharmacyId, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, Map.of("totalDemographics", pharmacies.countPatients(pharmacyId)));
    }

    @PostMapping({"/rx/deletePharmacy", "/carlosrx/deletePharmacy"})
    public void deletePharmacy(@RequestParam int pharmacyId, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        pharmacies.deletePharmacy(pharmacyId);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.DELETE, LogConst.CON_PHARMACY,
                String.valueOf(pharmacyId));
        JsonResponseWriter.write(response, Map.of("success", true));
    }

    @GetOrPostMapping({"/rx/patientPharmacies", "/carlosrx/patientPharmacies"})
    @RequiresPrivilege("_rx")
    public void listPatientPharmacies(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        JsonResponseWriter.write(response, pharmacies.getPatientPharmacies(requestedPatient(user, request, "r")));
    }

    @PostMapping({"/rx/setPreferredPharmacy", "/carlosrx/setPreferredPharmacy"})
    public void setPreferredPharmacy(@RequestParam("pharmId") int pharmacyId, @RequestParam int preferredOrder,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        int patient = requestedPatient(user, request, "w");
        PharmacyInfo pharmacy = pharmacies.setPreferredPharmacy(pharmacyId, patient, preferredOrder);
        if (pharmacy == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        JsonResponseWriter.write(response, pharmacy);
    }

    @PostMapping({"/rx/unlinkPharmacy", "/carlosrx/unlinkPharmacy"})
    public void unlinkPharmacy(@RequestParam int pharmacyId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        pharmacies.unlinkPharmacy(pharmacyId, requestedPatient(user, request, "w"));
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.UNLINK, LogConst.CON_PHARMACY,
                String.valueOf(pharmacyId));
        JsonResponseWriter.write(response, Map.of("id", pharmacyId));
    }

    /**
     * The patient whose pharmacies the user may see or change. Asks for no open prescription of that patient:
     * the list of pharmacies stays open while the session gives up the oldest ones.
     */
    private int requestedPatient(LoggedInInfo user, HttpServletRequest request, String privilege) {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", privilege);
        return RxSessionBeanResolver.requestedDemographicNo(request);
    }
}
