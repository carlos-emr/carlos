/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * This software was written for the
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/displayHealthCareTeam.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Assembles {@link HealthCareTeamDisplayViewModel} instances for the read-only Health Care Team
 * display module and its detached window.
 *
 * @since 2027-01-01
 */
@Service
public class HealthCareTeamDisplayViewModelAssembler {

    private static final String INTERNAL_PHONE = "internal";

    private final ContactDirectoryService contactDirectoryService;
    private final DemographicDao demographicDao;

    /**
     * Creates a stateless assembler backed by the contact directory and demographic repositories.
     *
     * @param contactDirectoryService ContactDirectoryService used to resolve professional team members
     * @param demographicDao          DemographicDao used to load patient header fields
     */
    public HealthCareTeamDisplayViewModelAssembler(
            ContactDirectoryService contactDirectoryService,
            DemographicDao demographicDao) {
        this.contactDirectoryService = contactDirectoryService;
        this.demographicDao = demographicDao;
    }

    /**
     * Builds the display model for the given patient identifier.
     *
     * @param demographicNo String patient demographic number; blank or non-canonical values produce an empty model
     * @return HealthCareTeamDisplayViewModel ready for rendering
     */
    public HealthCareTeamDisplayViewModel assemble(String demographicNo) {
        String canonical = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (canonical == null) {
            return new HealthCareTeamDisplayViewModel("", "", "", List.of());
        }
        Demographic demographic = demographicDao.getClientByDemographicNo(Integer.parseInt(canonical));
        if (demographic == null) {
            return new HealthCareTeamDisplayViewModel("", "", "", List.of());
        }
        List<DemographicContact> rawContacts =
                contactDirectoryService.getDemographicContacts(demographic, DemographicContact.CATEGORY_PROFESSIONAL);
        List<HealthCareTeamDisplayViewModel.Member> members = rawContacts == null
                ? List.of()
                : rawContacts.stream()
                        .filter(contact -> contact != null)
                        .map(HealthCareTeamDisplayViewModelAssembler::toMember)
                        .toList();
        return new HealthCareTeamDisplayViewModel(
                StringUtils.defaultString(demographic.getLastName()),
                StringUtils.defaultString(demographic.getFirstName()),
                StringUtils.defaultString(demographic.getAge()),
                members);
    }

    private static HealthCareTeamDisplayViewModel.Member toMember(DemographicContact contact) {
        Contact details = contact.getDetails();
        String workPhone = details == null ? "" : StringUtils.defaultString(details.workPhoneForDisplay());
        String cpso = "";
        if (details instanceof ProfessionalContact professional) {
            cpso = StringUtils.defaultString(professional.getCpso());
        }
        return new HealthCareTeamDisplayViewModel.Member(
                contact.getId() == null ? "" : String.valueOf(contact.getId()),
                StringUtils.defaultString(contact.getRole()),
                StringUtils.defaultString(contact.getContactName()),
                INTERNAL_PHONE.equals(workPhone),
                details == null ? "" : StringUtils.defaultString(details.getAddress()),
                details == null ? "" : StringUtils.defaultString(details.getCity()),
                details == null ? "" : StringUtils.defaultString(details.getProvince()),
                workPhone,
                details == null ? "" : StringUtils.defaultString(details.getFax()),
                cpso);
    }
}
