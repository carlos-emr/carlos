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

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;

import java.util.List;

/**
 * Immutable page models for the measurement group management pages.
 *
 * @since 2027-01-01
 */
public final class CarlosMeasurementGroupViewModel {

    private CarlosMeasurementGroupViewModel() {
    }

    /**
     * Model for {@code SelectMeasurementGroup.jsp}.
     *
     * @param groups List of configured measurement group names
     */
    public record GroupList(List<String> groups) {
        public GroupList {
            groups = List.copyOf(groups);
        }
    }

    /**
     * Model for {@code DefineNewMeasurementGroup.jsp}.
     *
     * @param allStyleSheets List of available clinic style sheets
     */
    public record DefineGroup(List<EctStyleSheetBean> allStyleSheets) {
        public DefineGroup {
            allStyleSheets = List.copyOf(allStyleSheets);
        }
    }

    /**
     * Model for {@code AddMeasurementGroup.jsp}.
     *
     * @param groupName           String proposed group name
     * @param styleSheet          int chosen style sheet identifier
     * @param allTypeDisplayNames List of measurement type display names available to add
     */
    public record AddGroup(String groupName, int styleSheet, List<String> allTypeDisplayNames) {
        public AddGroup {
            allTypeDisplayNames = List.copyOf(allTypeDisplayNames);
        }
    }

    /**
     * Model for {@code EditMeasurementGroup.jsp}.
     *
     * @param groupName                String group being edited
     * @param existingTypeDisplayNames List of display names already in the group
     * @param allTypeDisplayNames      List of display names outside the group
     */
    public record EditGroup(String groupName, List<String> existingTypeDisplayNames,
                            List<String> allTypeDisplayNames) {
        public EditGroup {
            existingTypeDisplayNames = List.copyOf(existingTypeDisplayNames);
            allTypeDisplayNames = List.copyOf(allTypeDisplayNames);
        }
    }

    /**
     * Model for {@code EditMeasurementGroupStyle.jsp}.
     *
     * @param groupName      String group whose style sheet is being edited
     * @param css            String current style sheet name, or {@code null}
     * @param allStyleSheets List of available clinic style sheets
     */
    public record StyleGroup(String groupName, String css, List<EctStyleSheetBean> allStyleSheets) {
        public StyleGroup {
            allStyleSheets = List.copyOf(allStyleSheets);
        }
    }

    /**
     * Selectable decision support file entry.
     *
     * @param fileName    String file name submitted to the server
     * @param displayName String file name without its extension
     */
    public record DecisionSupportOption(String fileName, String displayName) {
    }

    /**
     * Model for {@code MeasurementGroupDSadd.jsp}.
     *
     * @param groupName        String target measurement group name
     * @param decisionSupports List of selectable clinic decision support templates
     */
    public record DsAdd(String groupName, List<DecisionSupportOption> decisionSupports) {
        public DsAdd {
            decisionSupports = List.copyOf(decisionSupports);
        }
    }

    /**
     * Model for {@code MeasurementGroupDSremove.jsp}.
     *
     * @param groupName   String target measurement group name
     * @param displayName String associated decision support name without its extension
     */
    public record DsRemove(String groupName, String displayName) {
    }

    /**
     * Model for {@code MeasurementGroupDScomplete.jsp}.
     *
     * @param dsState String completed action ({@code "added"} or {@code "removed"}), or {@code null}
     */
    public record DsComplete(String dsState) {
    }
}
