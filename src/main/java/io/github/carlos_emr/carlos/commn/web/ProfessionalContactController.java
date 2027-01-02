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
 * Modifications by CARLOS Contributors, 2026: rewritten from Contact2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.ConcurrentModificationException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryPersister;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.commn.service.PatientContactService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpecialistContactEditVersion;

/**
 * The professionals in the contact directory of the clinic: searching, adding and changing them. An entry is an external
 * contact or a specialist. The editor can be open for the entry itself, or for a member of a patient's health care team.
 *
 * @since 2026-12-29
 */
@Controller
public class ProfessionalContactController {

    private static final String EDITOR = "demographic/addEditProfessionalContact";

    private final ContactDirectoryService directory;
    private final ContactDirectoryPersister persister;
    private final PatientContactService teams;
    private final ProfessionalContactDao contactDao;
    private final ProfessionalSpecialistDao specialistDao;
    private final ContactSpecialtyDao specialtyDao;

    public ProfessionalContactController(ContactDirectoryService directory, ContactDirectoryPersister persister,
            PatientContactService teams, ProfessionalContactDao contactDao, ProfessionalSpecialistDao specialistDao,
            ContactSpecialtyDao specialtyDao) {
        this.directory = directory;
        this.persister = persister;
        this.teams = teams;
        this.contactDao = contactDao;
        this.specialistDao = specialistDao;
        this.specialtyDao = specialtyDao;
    }

    @GetMapping("/demographic/ContactSearchAll")
    @RequiresPrivilege("_demographic")
    public void searchContacts(@RequestParam(defaultValue = "") String term, HttpServletResponse response)
            throws IOException {
        JsonResponseWriter.write(response, directory.searchAllContacts("search_name", "c.lastName,c.firstName", term));
    }

    /** @param keyword the name that the user searched for in vain: last name, first name */
    @GetMapping("/demographic/ContactAddProfessional")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String addContact(@RequestParam(defaultValue = "") String keyword,
                             @RequestParam(defaultValue = "") String contactRole,
                             @RequestParam(defaultValue = "" + DemographicContact.TYPE_CONTACT) int contactType,
                             Model model) {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setLastName(StringUtils.substringBefore(keyword, ",").trim());
        contact.setFirstName(StringUtils.substringAfter(keyword, ",").trim());
        contact.setProvince(CarlosProperties.getInstance().getProperty("billregion"));
        return editor(contact, contactType, 0, contactRole, model);
    }

    @GetMapping("/demographic/ContactEditProfessional")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String editContact(@RequestParam int id, Model model) {
        return editor(found(contactDao.find(id)), DemographicContact.TYPE_CONTACT, 0, "", model);
    }

    /** @param id the member of the team, not the entry of the directory. A provider of the clinic has no entry. */
    @GetMapping("/demographic/ContactEditTeamMember")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String editTeamMember(@RequestParam int id, LoggedInInfo user, Model model) {
        DemographicContact member = teams.teamMember(user, id);
        Contact contact = switch (member.getType()) {
            case DemographicContact.TYPE_CONTACT -> contactDao.find(Integer.parseInt(member.getContactId()));
            case DemographicContact.TYPE_PROFESSIONALSPECIALIST ->
                    editable(specialistDao.find(Integer.parseInt(member.getContactId())), model);
            default -> null;
        };
        return editor(found(contact), member.getType(), id, specialtyChoice(member.getRole()), model);
    }

    @PostMapping("/demographic/ContactSaveProfessional")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String saveContact(@ModelAttribute ContactForm form, @ModelAttribute ProfessionalContactForm details,
                              LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model,
                              PageMessages messages) {
        ProfessionalContact entered = form.toProfessional(details);
        int memberId = details.demographicContactId();
        int type = details.contactType();
        try {
            DemographicContact member = memberId == 0 ? null : teams.teamMember(user, memberId, form.id());
            if (member != null) type = member.getType();
            Contact saved = switch (type) {
                case DemographicContact.TYPE_CONTACT -> persister.saveProfessional(entered, request);
                case DemographicContact.TYPE_PROFESSIONALSPECIALIST -> editable(persister.saveSpecialist(user, entered,
                        details.specialistEditVersion(), shownRole(member), request), model);
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            };
            model.addAttribute("saved", true);
            return editor(saved, type, memberId, details.specialty(), model);
        } catch (DuplicateKeyException _) {
            messages.addError("contact.specialist.duplicateReferral");
        } catch (OptimisticLockingFailureException _) {
            messages.addError("contact.directory.unavailable");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
        } catch (ConcurrentModificationException _) {
            messages.addError("contact.specialist.editRefused");
            response.setStatus(HttpServletResponse.SC_CONFLICT);
        } catch (IllegalArgumentException _) {
            messages.addError("contact.specialist.editRefused");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        }
        model.addAttribute("specialistEditVersion", details.specialistEditVersion());
        return editor(entered, type, memberId, details.specialty(), model);
    }

    /** @param role what the list of specialties selects; empty for the specialty of the contact */
    private String editor(Contact contact, int type, int memberId, String role, Model model) {
        model.addAttribute("contact", contact);
        model.addAttribute("contactType", type);
        model.addAttribute("demographicContactId", memberId);
        model.addAttribute("contactRole", role);
        model.addAttribute("specialties", specialtyDao.findAll());
        model.addAttribute("healthCareTeamEnabled",
                CarlosProperties.getInstance().isPropertyActive("DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM"));
        return EDITOR;
    }

    /** A specialist in the shape of the editor, with the version that the next save has to name. */
    private static Contact editable(ProfessionalSpecialist specialist, Model model) {
        if (specialist == null) return null;
        model.addAttribute("specialistEditVersion", SpecialistContactEditVersion.of(specialist));
        return DemographicContactCreator.buildContact(specialist);
    }

    /** What the editor of a team member shows as the specialty: the role in this patient's team. */
    private String shownRole(DemographicContact member) {
        return member == null ? null : StringUtils.defaultString(specialtyChoice(member.getRole()));
    }

    /** A role is stored as the id of a specialty or as text. A text that names a specialty selects it in the list. */
    // FindSecBugs IMPROPER_UNICODE: the names of the specialties are the clinic's own list, not an identity or a right.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "the names of the specialties are the clinic's own list, not an identity or a right")
    private String specialtyChoice(String role) {
        if (StringUtils.isNumeric(role)) return role;
        return specialtyDao.findAll().stream().filter(specialty -> specialty.getSpecialty().trim().equalsIgnoreCase(role))
                .findFirst().map(ContactSpecialty::getId).map(String::valueOf).orElse(role);
    }

    private static Contact found(Contact contact) {
        if (contact == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return contact;
    }
}
