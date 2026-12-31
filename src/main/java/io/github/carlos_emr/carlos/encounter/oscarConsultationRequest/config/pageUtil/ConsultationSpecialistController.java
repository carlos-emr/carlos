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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The directory of the specialists that consultation requests go to: adding, changing and deleting them. */
@Controller
@RequiresPrivilege(value = {"_admin", "_admin.consult"}, level = SecurityInfoManager.WRITE)
public class ConsultationSpecialistController {

    private static final String FORM = "encounter/oscarConsultationRequest/config/AddSpecialist";
    private static final String LIST = "encounter/oscarConsultationRequest/config/EditSpecialists";
    private static final String LABEL = "encounter.oscarConsultationRequest.config.AddSpecialist.";

    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ConsultationDirectoryPersister directory;

    public ConsultationSpecialistController(ProfessionalSpecialistDao professionalSpecialistDao,
            ConsultationDirectoryPersister directory) {
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.directory = directory;
    }

    @GetMapping(path = "/encounter/EditSpecialists", params = "!delete")
    public String open(Model model, @RequestParam int specId) {
        model.addAttribute("specId", specId);
        model.addAttribute("specialist", ConsultationSpecialistForm.of(find(specId)));
        return FORM;
    }

    @PostMapping(path = "/encounter/AddSpecialist", params = "!whichType")
    public String add(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
                      PageMessages messages, @ModelAttribute ConsultationSpecialistForm form) {
        return ConsultationDirectorySubmission.once(request, response,
                FormSubmissionGuard.Scope.CONSULTATION_SPECIALIST_ADD, claim -> {
                    ProfessionalSpecialist specialist = new ProfessionalSpecialist();
                    String refusal = save(request, response, user, model, messages, form, specialist, claim);
                    if (refusal != null) {
                        return refusal;
                    }
                    ConsultationDirectorySubmission.saved(request, claim, specialist.getId());
                    model.addAttribute("specialist", form.forTheNextOne());
                    return FORM;
                }, id -> {
                    ProfessionalSpecialist added = professionalSpecialistDao.find(id);
                    if (added == null) {
                        return null;
                    }
                    nameIn(model, added);
                    model.addAttribute("specialist", form.forTheNextOne());
                    return FORM;
                });
    }

    @PostMapping("/encounter/UpdateSpecialist")
    public String update(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
                         PageMessages messages, @ModelAttribute ConsultationSpecialistForm form,
                         @RequestParam int specId) {
        ProfessionalSpecialist specialist = find(specId);
        // Refused values must not reach the database, as changes of a managed object would.
        professionalSpecialistDao.detach(specialist);
        model.addAttribute("specId", specId);
        String refusal = save(request, response, user, model, messages, form, specialist, null);
        return refusal == null ? LIST : refusal;
    }

    /** @param specialists the ticked ones, null if there is none */
    @PostMapping("/encounter/DeleteSpecialists")
    public String delete(LoggedInInfo user, @RequestParam(required = false) List<Integer> specialists) {
        directory.deleteSpecialists(user, ListUtils.emptyIfNull(specialists));
        return LIST;
    }

    private ProfessionalSpecialist find(int id) {
        ProfessionalSpecialist specialist = professionalSpecialistDao.find(id);
        if (specialist == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return specialist;
    }

    /** Stores the values of the form. Returns null, or the page that says why it stored nothing. */
    private String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model,
                        PageMessages messages, ConsultationSpecialistForm form, ProfessionalSpecialist specialist,
                        FormSubmissionGuard.Claim claim) {
        PhoneColumnForm phones = phones(request, specialist);
        PhoneFormResult checked = phones.check();
        if (checked.refused()) {
            phones.refuse(checked, response);
            return "common/phoneFormError";
        }
        form.copyTo(specialist);
        if (!accepts(specialist, model, messages)) {
            model.addAttribute("specialist", form);
            return FORM;
        }
        try {
            phones.save(checked, () -> directory.save(user, specialist, claim), specialist::getId);
        } catch (IllegalArgumentException unknownService) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unknownService);
        }
        nameIn(model, specialist);
        return null;
    }

    private static void nameIn(Model model, ProfessionalSpecialist stored) {
        model.addAttribute("Added", StringUtils.trimToEmpty(
                StringUtils.trimToEmpty(stored.getFirstName()) + " " + stored.getLastName()));
    }

    /**
     * Checks what the database would take without a word: it cuts a value that is wider than its column, and a shortened
     * referral number can belong to another doctor.
     */
    private boolean accepts(ProfessionalSpecialist specialist, Model model, PageMessages messages) {
        if (specialist.getLastName() == null) {
            // The lists show a specialist by the last name, so one without it cannot be found again.
            messages.addError("encounter.oscarConsultationRequest.config.AddSpecialist.msgLastNameRequired");
        }
        requireFits(messages, "firstName", specialist.getFirstName(), 32);
        requireFits(messages, "lastName", specialist.getLastName(), 32);
        requireFits(messages, "professionalLetters", specialist.getProfessionalLetters(), 20);
        requireFits(messages, "address", specialist.getStreetAddress(), 255);
        requireFits(messages, "website", specialist.getWebSite(), 128);
        requireFits(messages, "email", specialist.getEmailAddress(), 128);
        requireFits(messages, "referralNo", specialist.getReferralNo(), 6);
        return !messages.hasErrors() && acceptsReferralNumber(specialist, model);
    }

    private boolean acceptsReferralNumber(ProfessionalSpecialist specialist, Model model) {
        String number = specialist.getReferralNo();
        if (StringUtils.isEmpty(number)) {
            return true;
        }
        if (!number.matches(CarlosProperties.getInstance().getProperty("referral_no.pattern", "^[a-zA-Z0-9]*$"))) {
            model.addAttribute("referralNoInvalid", true);
            return false;
        }
        ProfessionalSpecialist owner = professionalSpecialistDao.getByReferralNo(number);
        if (owner != null && !owner.getId().equals(specialist.getId())) {
            model.addAttribute("referralNoInUse", true);
            return false;
        }
        return true;
    }

    private static void requireFits(PageMessages messages, String label, String value, int width) {
        ConsultationDirectoryText.requireFits(messages, LABEL + label, value, width);
    }

    private static PhoneColumnForm phones(HttpServletRequest request, ProfessionalSpecialist row) {
        var form = new PhoneColumnForm(request, "professionalSpecialists",
                "encounter.oscarConsultationRequest.config.EditSpecialists.Annotation");
        form.add("phone", "phone", LABEL + "phone", row.getPhoneNumber(), row::setPhoneNumber,
                () -> row.getPhoneNumber() == null ? null : row.phoneNumberAsNumber().stored());
        form.add("fax", "fax", LABEL + "fax", row.getFaxNumber(), row::setFaxNumber,
                () -> row.getFaxNumber() == null ? null : row.faxNumberAsNumber().stored());
        form.add("privatePhoneNumber", "privatePhoneNumber", LABEL + "privatePhoneNumber", row.getPrivatePhoneNumber(),
                row::setPrivatePhoneNumber,
                () -> row.getPrivatePhoneNumber() == null ? null : row.privatePhoneNumberAsNumber().stored());
        form.add("cellPhoneNumber", "cellPhoneNumber", LABEL + "cellPhoneNumber", row.getCellPhoneNumber(),
                row::setCellPhoneNumber,
                () -> row.getCellPhoneNumber() == null ? null : row.cellPhoneNumberAsNumber().stored());
        form.add("pagerNumber", "pagerNumber", LABEL + "pagerNumber", row.getPagerNumber(), row::setPagerNumber,
                () -> row.getPagerNumber() == null ? null : row.pagerNumberAsNumber().stored());
        return form;
    }
}
