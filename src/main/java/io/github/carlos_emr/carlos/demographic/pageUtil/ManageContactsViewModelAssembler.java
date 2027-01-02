/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Assembles {@link ManageContactsViewModel} for {@code demographic/ManageContacts.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ManageContactsViewModelAssembler {

    private final DemographicDao demographicDao;

    /**
     * Creates a stateless assembler backed by {@link DemographicDao}.
     *
     * @param demographicDao DemographicDao used to render the patient banner label
     */
    public ManageContactsViewModelAssembler(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    /**
     * Builds the manage-contacts page model from authorized personal and professional contact lists.
     *
     * @param contextPath      String web application context path
     * @param demographicNo    int authorized patient demographic number
     * @param personalContacts List&lt;DemographicContact&gt; personal contact entries
     * @param proContacts      List&lt;DemographicContact&gt; professional contact entries
     * @param locale           Locale request locale for age and status text formatting
     * @return ManageContactsViewModel ready for rendering
     */
    public ManageContactsViewModel assemble(
            String contextPath,
            int demographicNo,
            List<DemographicContact> personalContacts,
            List<DemographicContact> proContacts,
            Locale locale) {
        String ctx = StringUtils.defaultString(contextPath);
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        String patientNameAge = AddAlternateContactViewModelAssembler.formatNameAge(
                demographicDao.getClientByDemographicNo(demographicNo), effectiveLocale);
        List<ManageContactsViewModel.ContactRow> personalRows = personalContacts.stream()
                .map(dc -> new ManageContactsViewModel.ContactRow(
                        dc.getId() == null ? "0" : String.valueOf(dc.getId()),
                        StringUtils.defaultString(dc.getRole()),
                        dc.getType(),
                        consentValue(dc),
                        dc.isActive(),
                        StringUtils.defaultString(dc.getContactId()),
                        StringUtils.defaultString(dc.getContactName()),
                        StringUtils.defaultString(dc.getNote()),
                        "true".equals(dc.getSdm()),
                        "true".equals(dc.getEc())))
                .toList();
        List<ManageContactsViewModel.ProContactRow> professionalRows = proContacts.stream()
                .map(dc -> new ManageContactsViewModel.ProContactRow(
                        dc.getId() == null ? "0" : String.valueOf(dc.getId()),
                        StringUtils.defaultString(dc.getRole()),
                        dc.getType(),
                        consentValue(dc),
                        dc.isActive(),
                        StringUtils.defaultString(dc.getContactId()),
                        StringUtils.defaultString(dc.getContactName())))
                .toList();

        ManageContactsViewModel.Settings settings = new ManageContactsViewModel.Settings(
                ctx + "/demographic/ViewContact",
                ctx + "/demographic/ViewProContact",
                ctx + "/demographic/DemographicSearchChoosePatient",
                ctx + "/provider/ViewReceptionistFindProvider",
                ctx + "/demographic/ViewContactSearch",
                ctx + "/demographic/ViewProContactSearch",
                ctx + "/demographic/ViewProfessionalSpecialistSearch",
                DemographicContact.TYPE_DEMOGRAPHIC,
                DemographicContact.TYPE_CONTACT,
                DemographicContact.TYPE_PROVIDER,
                DemographicContact.TYPE_PROFESSIONALSPECIALIST,
                LocaleUtils.getMessage(effectiveLocale, "encounter.sessionExpiredError.msg"),
                LocaleUtils.getMessage(effectiveLocale, "global.error"),
                personalRows,
                professionalRows);
        return new ManageContactsViewModel(String.valueOf(demographicNo), patientNameAge, settings);
    }

    private static String consentValue(DemographicContact contact) {
        if (contact.getConsentToContact() == null) {
            return "";
        }
        return contact.isConsentToContact() ? "1" : "0";
    }
}
