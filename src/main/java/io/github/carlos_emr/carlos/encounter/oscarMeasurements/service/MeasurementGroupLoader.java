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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** What the pages of the groups of measurements show: the groups, the types inside and outside of one, the style sheets, the decision support. */
@Service
@Transactional(readOnly = true)
public class MeasurementGroupLoader {

    private static final String DECISION_SUPPORT = "mgroup.ds.html.";

    private final MeasurementGroupStyleDao groups;
    private final MeasurementGroupDao members;
    private final MeasurementTypeDao types;
    private final MeasurementCSSLocationDao styleSheets;
    private final PropertyDao settings;

    public MeasurementGroupLoader(MeasurementGroupStyleDao groups, MeasurementGroupDao members, MeasurementTypeDao types,
            MeasurementCSSLocationDao styleSheets, PropertyDao settings) {
        this.groups = groups;
        this.members = members;
        this.types = types;
        this.styleSheets = styleSheets;
        this.settings = settings;
    }

    public List<String> names() {
        return groups.findAll().stream().map(MeasurementGroupStyle::getGroupName).toList();
    }

    /** The names of all types in alphabetical order, each once. */
    public List<String> typeNames() {
        return types.findUniqueTypeDisplayNames().stream().map(String::valueOf).toList();
    }

    public List<String> typeNamesOf(String groupName) {
        return members.findUniqueTypeDisplayNamesByGroupName(groupName).stream().map(String::valueOf).toList();
    }

    /** The types that can still be put into the group. */
    public List<String> typeNamesOutside(String groupName) {
        Set<String> inside = members.findUniqueTypeDisplayNamesByGroupName(groupName).stream()
                .map(String::valueOf).collect(Collectors.toSet());
        return types.findUniqueTypeDisplayNames().stream().map(String::valueOf).filter(name -> !inside.contains(name))
                .toList();
    }

    /** The uploaded style sheets, the oldest first. */
    public List<EctStyleSheetBean> styleSheets() {
        return styleSheets.findAll().stream().sorted(Comparator.comparing(MeasurementCSSLocation::getId))
                .map(sheet -> new EctStyleSheetBean(sheet.getLocation(), sheet.getId())).toList();
    }

    /** @return the file name of the style sheet of the group, null if it has none */
    public String styleSheetOf(String groupName) {
        String name = null;
        for (MeasurementGroupStyle group : groups.findByGroupName(groupName)) {
            MeasurementCSSLocation sheet = styleSheets.find(group.getCssId());
            if (sheet != null) {
                name = sheet.getLocation();
            }
        }
        return name;
    }

    /** The files of the clinic that can serve as decision support of a group. */
    public List<String> decisionSupports() {
        return MeasurementManager.getFlowsheetDsHTML();
    }

    /**
     * @param groupId as {@link MeasurementManager#findGroupId} gives it
     * @return the file that is the decision support of the group, null if it has none
     */
    public String decisionSupportOf(String groupId) {
        Property setting = settings.checkByName(decisionSupportKey(groupId));
        return setting == null ? null : setting.getValue();
    }

    /** The name of the setting that holds the decision support of a group. */
    public static String decisionSupportKey(String groupId) {
        return DECISION_SUPPORT + groupId;
    }
}
