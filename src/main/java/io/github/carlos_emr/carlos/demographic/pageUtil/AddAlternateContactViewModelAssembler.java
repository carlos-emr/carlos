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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Assembles {@link AddAlternateContactViewModel} for {@code demographic/AddAlternateContact.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class AddAlternateContactViewModelAssembler {

    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private final CtlRelationshipsDao ctlRelationshipsDao;
    private final RelationshipsDao relationshipsDao;

    /**
     * Creates a stateless assembler for patient relationship management.
     *
     * @param securityInfoManager SecurityInfoManager used to authorize each linked patient row
     * @param demographicDao      DemographicDao used to load creator and linked patient summaries
     * @param ctlRelationshipsDao CtlRelationshipsDao used to list active relationship types
     * @param relationshipsDao    RelationshipsDao used to load existing patient relationships
     */
    public AddAlternateContactViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao,
            CtlRelationshipsDao ctlRelationshipsDao,
            RelationshipsDao relationshipsDao) {
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.ctlRelationshipsDao = ctlRelationshipsDao;
        this.relationshipsDao = relationshipsDao;
    }

    /**
     * Assembles the view model for the add-alternate-contact popup.
     *
     * @param user        LoggedInInfo authenticated caller
     * @param creatorDemo Integer creator patient demographic number, or {@code null} for unbound search
     * @param searchMode  String requested search mode, or {@code null} to use configured default
     * @param linkingDemo String selected candidate patient demographic number, if any
     * @param linkingName String selected candidate patient display name, if any
     * @param locale      Locale request locale for age formatting
     * @return AddAlternateContactViewModel ready for rendering
     */
    public AddAlternateContactViewModel assemble(
            LoggedInInfo user,
            Integer creatorDemo,
            String searchMode,
            String linkingDemo,
            String linkingName,
            Locale locale) {
        String effectiveSearchMode = StringUtils.isBlank(searchMode)
                ? CarlosProperties.getInstance().getProperty("default_search_mode", "search_name")
                : searchMode;
        if (creatorDemo == null) {
            return new AddAlternateContactViewModel(
                    null, "", effectiveSearchMode, linkingDemo, linkingName, List.of(), List.of());
        }
        String creatorId = creatorDemo.toString();
        String creatorNameAge = formatNameAge(demographicDao.getClientByDemographicNo(creatorDemo), locale);
        List<AddAlternateContactViewModel.RelationshipOption> options = new ArrayList<>();
        if (StringUtils.isNotBlank(linkingDemo)) {
            List<CtlRelationships> active = ctlRelationshipsDao.findAllActive();
            for (CtlRelationships option : active) {
                options.add(new AddAlternateContactViewModel.RelationshipOption(
                        StringUtils.defaultString(option.getValue()),
                        StringUtils.defaultString(option.getLabel())));
            }
        }
        List<AddAlternateContactViewModel.RelationshipRow> rows = new ArrayList<>();
        List<Relationships> existing = relationshipsDao.findByDemographicNumber(creatorDemo);
        for (Relationships relation : existing) {
            String relatedDemo = PatientRecordAccess.canonicalizePositiveDemographicNo(
                    String.valueOf(relation.getRelationDemographicNo()));
            if (relatedDemo == null) {
                continue;
            }
            Demographic linked;
            try {
                PatientRecordAccess.require(securityInfoManager, user, relatedDemo, "_demographic", "r");
                linked = demographicDao.getClientByDemographicNo(Integer.valueOf(relatedDemo));
            } catch (SecurityException _) {
                continue;
            }
            if (linked == null) {
                continue;
            }
            rows.add(new AddAlternateContactViewModel.RelationshipRow(
                    relation.getId() == null ? "" : relation.getId().toString(),
                    StringUtils.defaultString(linked.getLastName()) + ", " + StringUtils.defaultString(linked.getFirstName()),
                    StringUtils.defaultString(relation.getRelation()),
                    "1".equals(relation.getSubDecisionMaker()) ? "yes" : "",
                    StringUtils.defaultString(relation.getNotes())));
        }
        return new AddAlternateContactViewModel(
                creatorId, creatorNameAge, effectiveSearchMode, linkingDemo, linkingName, options, rows);
    }

    static String formatNameAge(Demographic demographic, Locale locale) {
        if (demographic == null) {
            return "";
        }
        Date dob = UtilDateUtilities.calcDate(
                demographic.getYearOfBirth(), demographic.getMonthOfBirth(), demographic.getDateOfBirth());
        String age = UtilDateUtilities.calcAge(dob, locale != null ? locale : Locale.ENGLISH);
        return StringUtils.defaultString(demographic.getLastName())
                + ", " + StringUtils.defaultString(demographic.getFirstName())
                + " " + StringUtils.defaultString(demographic.getSex())
                + " " + StringUtils.defaultString(age);
    }
}
