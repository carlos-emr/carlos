/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from
 * WEB-INF/jsp/demographic/manageHealthCareTeam.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Assembles {@link ManageHealthCareTeamViewModel} instances for the health care team editor panel
 * and its detached window.
 *
 * @since 2027-01-01
 */
@Service
public class ManageHealthCareTeamViewModelAssembler {

    private static final String INTERNAL_PHONE = "internal";
    private static final String UNKNOWN_SPECIALTY = "UNKNOWN";

    private final ContactDirectoryService contactDirectoryService;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final ContactSpecialtyDao contactSpecialtyDao;

    /**
     * Creates an assembler backed by the contact directory, demographic, provider, and specialty repositories.
     *
     * @param contactDirectoryService ContactDirectoryService used to resolve professional team members
     * @param demographicDao          DemographicDao used to load the patient record
     * @param providerDao             ProviderDao used to load active internal providers
     * @param contactSpecialtyDao     ContactSpecialtyDao used to load available specialties
     */
    public ManageHealthCareTeamViewModelAssembler(
            ContactDirectoryService contactDirectoryService,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            ContactSpecialtyDao contactSpecialtyDao) {
        this.contactDirectoryService = contactDirectoryService;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.contactSpecialtyDao = contactSpecialtyDao;
    }

    /**
     * Builds the view model for the given patient identifier.
     *
     * @param demographicNo String patient demographic number; blank or non-canonical values produce an empty model
     * @return ManageHealthCareTeamViewModel ready for rendering
     */
    public ManageHealthCareTeamViewModel assemble(String demographicNo) {
        String canonical = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (canonical == null) {
            return new ManageHealthCareTeamViewModel(
                    StringUtils.defaultString(demographicNo),
                    "",
                    "",
                    "",
                    List.of(),
                    List.of(),
                    List.of(),
                    DemographicContact.TYPE_PROVIDER,
                    DemographicContact.TYPE_CONTACT);
        }

        Demographic demographic = demographicDao.getClientByDemographicNo(Integer.parseInt(canonical));
        List<DemographicContact> rawContacts = demographic == null
                ? List.of()
                : contactDirectoryService.getDemographicContacts(demographic, DemographicContact.CATEGORY_PROFESSIONAL);
        List<Provider> rawProviders = providerDao.getActiveProviders();
        List<ContactSpecialty> rawSpecialties = contactSpecialtyDao.findAll();

        List<ManageHealthCareTeamViewModel.Member> members = toMembers(rawContacts);
        List<ManageHealthCareTeamViewModel.ProviderOption> providers = toProviders(rawProviders);
        List<ManageHealthCareTeamViewModel.SpecialtyOption> specialties = toSpecialties(rawSpecialties);

        return new ManageHealthCareTeamViewModel(
                canonical,
                demographic == null ? "" : StringUtils.defaultString(demographic.getLastName()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getFirstName()),
                demographic == null ? "" : StringUtils.defaultString(demographic.getAge()),
                members,
                providers,
                specialties,
                DemographicContact.TYPE_PROVIDER,
                DemographicContact.TYPE_CONTACT);
    }

    private static List<ManageHealthCareTeamViewModel.Member> toMembers(List<DemographicContact> rawContacts) {
        if (rawContacts == null) {
            return List.of();
        }
        return rawContacts.stream()
                .filter(contact -> contact != null)
                .map(contact -> {
                    Contact details = contact.getDetails();
                    String workPhone = details == null ? "" : StringUtils.defaultString(details.workPhoneForDisplay());
                    String fax = details == null ? "" : StringUtils.defaultString(details.getFax());
                    int id = contact.getId() == null ? 0 : contact.getId();
                    int type = contact.getType();
                    return new ManageHealthCareTeamViewModel.Member(
                            id,
                            type,
                            StringUtils.defaultString(contact.getContactId()),
                            StringUtils.defaultString(contact.getRole()),
                            StringUtils.defaultString(contact.getContactName()),
                            workPhone,
                            fax,
                            INTERNAL_PHONE.equals(workPhone),
                            type > 0);
                })
                .toList();
    }

    private static List<ManageHealthCareTeamViewModel.ProviderOption> toProviders(List<Provider> rawProviders) {
        if (rawProviders == null) {
            return List.of();
        }
        return rawProviders.stream()
                .filter(provider -> provider != null)
                .map(provider -> new ManageHealthCareTeamViewModel.ProviderOption(
                        StringUtils.defaultString(provider.getProviderNo()),
                        StringUtils.defaultString(provider.getFormattedName()),
                        StringUtils.defaultString(provider.getSpecialty())))
                .toList();
    }

    private static List<ManageHealthCareTeamViewModel.SpecialtyOption> toSpecialties(
            List<ContactSpecialty> rawSpecialties) {
        if (rawSpecialties == null) {
            return List.of();
        }
        return rawSpecialties.stream()
                .filter(specialty -> specialty != null)
                .map(specialty -> {
                    String name = StringUtils.defaultString(specialty.getSpecialty());
                    int id = specialty.getId() == null ? 0 : specialty.getId();
                    return new ManageHealthCareTeamViewModel.SpecialtyOption(
                            id,
                            name,
                            UNKNOWN_SPECIALTY.equals(name));
                })
                .toList();
    }
}
