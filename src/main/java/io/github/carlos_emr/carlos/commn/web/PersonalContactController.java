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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * The people in the contact directory of the clinic, whom patients name as their contacts: adding, changing and
 * viewing one.
 *
 * @since 2026-12-29
 */
@Controller
public class PersonalContactController {
    private static final String CONTACT = "contact";

    private static final String EDITOR = "demographic/addEditContact";

    private final ContactDao contactDao;
    private final ContactDirectoryPersister persister;

    public PersonalContactController(ContactDao contactDao, ContactDirectoryPersister persister) {
        this.contactDao = contactDao;
        this.persister = persister;
    }

    @GetMapping("/demographic/ContactAdd")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String addContact(Model model) {
        Contact person = new Contact();
        person.setProvince(CarlosProperties.getInstance().getProperty("billregion"));
        model.addAttribute(CONTACT, person);
        return EDITOR;
    }

    @GetMapping("/demographic/ContactEdit")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String editContact(@RequestParam int id, Model model) {
        model.addAttribute(CONTACT, found(contactDao.find(id)));
        return EDITOR;
    }

    @GetMapping("/demographic/ContactView")
    @RequiresPrivilege("_demographic")
    public String viewContact(@RequestParam int id, Model model) {
        model.addAttribute(CONTACT, found(contactDao.find(id)));
        return "demographic/viewContact";
    }

    /** The editor is opened again after a save, so that a reload does not add the same person twice. */
    @PostMapping("/demographic/ContactSave")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public String saveContact(@ModelAttribute ContactForm form, HttpServletRequest request,
                              HttpServletResponse response, Model model, PageMessages messages) {
        Contact entered = form.toPerson();
        if (StringUtils.isAnyBlank(entered.getLastName(), entered.getFirstName())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            messages.addError(StringUtils.isBlank(entered.getLastName()) ? "demographic.contactForm.msgLastNameRequired"
                    : "demographic.contactForm.msgFirstNameRequired");
            model.addAttribute(CONTACT, entered);
            return EDITOR;
        }
        try {
            Contact saved = persister.savePerson(entered, request);
            return "redirect:" + LocalAddress.of("/demographic/ContactEdit").with("id", saved.getId());
        } catch (OptimisticLockingFailureException _) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            messages.addError("contact.directory.unavailable");
            model.addAttribute(CONTACT, entered);
            return EDITOR;
        }
    }

    private static Contact found(Contact person) {
        if (person == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return person;
    }
}
