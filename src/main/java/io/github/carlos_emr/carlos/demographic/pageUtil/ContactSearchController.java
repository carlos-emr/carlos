/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;

/**
 * The windows in which a page searches the contact directory and takes over the entry that the user picks.
 *
 * <p>A window that opens without a keyword only offers the search. An empty keyword lists the whole directory.</p>
 */
@Controller
@RequiresPrivilege("_demographic")
public class ContactSearchController {

    private final ContactDirectoryService directory;

    public ContactSearchController(ContactDirectoryService directory) {
        this.directory = directory;
    }

    @GetOrPostMapping("/demographic/ViewContactSearch")
    public String searchPersons(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String elementName,
            @RequestParam(required = false) String elementId,
            Model model) {
        List<Contact> contacts = keyword == null ? null : directory.searchContacts(keyword);
        model.addAttribute("page", ContactSearchViewModel.of(form, elementName, elementId, keyword, contacts));
        return "demographic/contactSearch";
    }

    /** @param list "all" adds the professional specialists, for the health care team */
    @GetOrPostMapping("/demographic/ViewProContactSearch")
    public String searchProfessionals(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String list,
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String elementName,
            @RequestParam(required = false) String elementId,
            @RequestParam(required = false) String contactRole,
            @RequestParam(required = false) String contactType,
            Model model) {
        List<? extends Contact> contacts = null;
        if (keyword != null) {
            contacts = "all".equals(list)
                    ? directory.searchAllContacts("search_name", "lastName,firstName", keyword)
                    : directory.searchProContacts(keyword);
        }
        model.addAttribute("page", ProContactSearchViewModel.of(
                form, elementName, elementId, keyword, contactRole, contactType, list, contacts));
        return "demographic/procontactSearch";
    }

    @GetOrPostMapping("/demographic/ViewProfessionalSpecialistSearch")
    public String searchSpecialists(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String form,
            @RequestParam(required = false) String elementName,
            @RequestParam(required = false) String elementId,
            Model model) {
        List<ProfessionalSpecialist> specialists =
                keyword == null ? null : directory.searchProfessionalSpecialists(keyword);
        model.addAttribute("page",
                ProfessionalSpecialistSearchViewModel.of(form, elementName, elementId, keyword, specialists));
        return "demographic/professionalSpecialistSearch";
    }
}
