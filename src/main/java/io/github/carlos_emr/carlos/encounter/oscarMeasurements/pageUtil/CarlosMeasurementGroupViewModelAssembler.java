/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.AddGroup;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.DecisionSupportOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.DefineGroup;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.DsAdd;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.DsComplete;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.DsRemove;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.EditGroup;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.GroupList;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementGroupViewModel.StyleGroup;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Assembles immutable view models for the measurement group management pages.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementGroupViewModelAssembler {

    private final MeasurementGroupLoader groups;

    /**
     * Creates the assembler with its measurement group loader.
     *
     * @param groups MeasurementGroupLoader loader for group names, types, style sheets, and decision support files
     */
    public CarlosMeasurementGroupViewModelAssembler(MeasurementGroupLoader groups) {
        this.groups = groups;
    }

    /**
     * Assembles the list of configured measurement groups.
     *
     * @return GroupList immutable list model
     */
    public GroupList assembleGroupList() {
        return new GroupList(groups.names());
    }

    /**
     * Assembles the new-group definition form model.
     *
     * @return DefineGroup immutable form model
     */
    public DefineGroup assembleDefineGroup() {
        return new DefineGroup(groups.styleSheets());
    }

    /**
     * Assembles the initial type-selection form model for a new group.
     *
     * @param groupName  String validated group name
     * @param styleSheet int parsed style sheet identifier
     * @return AddGroup immutable form model
     */
    public AddGroup assembleAddGroup(String groupName, int styleSheet) {
        return new AddGroup(groupName, styleSheet, groups.typeNames());
    }

    /**
     * Assembles the edit-group form model.
     *
     * @param groupName String existing group name
     * @return EditGroup immutable form model
     */
    public EditGroup assembleEditGroup(String groupName) {
        return new EditGroup(groupName, groups.typeNamesOf(groupName), groups.typeNamesOutside(groupName));
    }

    /**
     * Assembles the group style-sheet editor model.
     *
     * @param groupName String existing group name
     * @return StyleGroup immutable form model
     */
    public StyleGroup assembleStyleGroup(String groupName) {
        return new StyleGroup(groupName, groups.styleSheetOf(groupName), groups.styleSheets());
    }

    /**
     * Assembles the add-decision-support form model.
     *
     * @param groupName String existing group name
     * @return DsAdd immutable form model
     */
    public DsAdd assembleDsAdd(String groupName) {
        List<DecisionSupportOption> options = groups.decisionSupports().stream()
                .map(file -> new DecisionSupportOption(file, StringUtils.substringBeforeLast(file, ".")))
                .toList();
        return new DsAdd(groupName, options);
    }

    /**
     * Assembles the remove-decision-support confirmation model.
     *
     * @param groupName       String existing group name
     * @param decisionSupport String currently associated decision support file name
     * @return DsRemove immutable confirmation model
     */
    public DsRemove assembleDsRemove(String groupName, String decisionSupport) {
        return new DsRemove(groupName, StringUtils.substringBeforeLast(decisionSupport, "."));
    }

    /**
     * Assembles the decision-support completion model.
     *
     * @param dsState String completed action ({@code "added"} or {@code "removed"}), or {@code null}
     * @return DsComplete immutable completion model
     */
    public DsComplete assembleDsComplete(String dsState) {
        return new DsComplete(dsState);
    }
}
