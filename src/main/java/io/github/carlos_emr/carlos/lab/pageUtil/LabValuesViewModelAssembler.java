/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link LabValuesViewModel} for {@code lab/CA/ON/labValues.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class LabValuesViewModelAssembler {

    private final DemographicManager demographicManager;

    /**
     * Creates the assembler.
     *
     * @param demographicManager DemographicManager patient lookup service
     */
    public LabValuesViewModelAssembler(DemographicManager demographicManager) {
        this.demographicManager = demographicManager;
    }

    /**
     * Assembles historical values for one lab test.
     *
     * @param user LoggedInInfo signed-in provider
     * @param labType String lab source type
     * @param demographicNo String requested demographic identifier
     * @param testName String test name
     * @param rawIdentifier String optional test identifier code
     * @param contextPath String servlet context path
     * @return LabValuesViewModel immutable page model
     */
    public LabValuesViewModel assemble(
            LoggedInInfo user,
            String labType,
            String demographicNo,
            String testName,
            String rawIdentifier,
            String contextPath) {
        String identifier = rawIdentifier == null ? "NULL" : rawIdentifier;
        Integer patient = null;
        if (!(demographicNo == null || demographicNo.isEmpty() || "null".equals(demographicNo)
                || "undefined".equals(demographicNo) || "0".equals(demographicNo))) {
            patient = LabPatientAccess.positiveIdentity(demographicNo);
        }
        Demographic demographic = patient == null ? null : demographicManager.getDemographic(user, demographicNo);
        if (demographic == null) {
            return new LabValuesViewModel(false, "", "", "", "", false, true, "", List.of());
        }

        CommonLabTestValues.TestHistory history = CommonLabTestValues.findTestHistory(labType, patient, testName, identifier);
        List<Map<String, Serializable>> rawRows = history.values();
        List<LabValuesViewModel.Row> rows = new ArrayList<>(rawRows.size());
        for (Map<String, Serializable> entry : rawRows) {
            Object abnObj = entry.get("abn");
            String abnText = abnObj == null ? "" : abnObj.toString();
            String abnLower = abnText.toLowerCase(Locale.ROOT);
            String lineClass = "NormalRes";
            if ("A".equals(abnObj)) {
                lineClass = "AbnormalRes";
            }
            if (abnLower.contains("l")) {
                lineClass = "LoRes";
            }
            if (abnLower.contains("h")) {
                lineClass = "AbnormalRes";
            }
            rows.add(new LabValuesViewModel.Row(
                    lineClass,
                    String.valueOf(entry.get("testName")),
                    String.valueOf(entry.get("result")),
                    String.valueOf(entry.get("abn")),
                    String.valueOf(entry.get("range")),
                    String.valueOf(entry.get("units")),
                    Objects.toString(entry.get("collDate"), "")));
        }

        String ctx = contextPath == null ? "" : contextPath;
        String plotUrl = LocalAddress.of(ctx + "/lab/CA/ON/ViewLabValuesGraph")
                .with("demographic_no", demographicNo)
                .with("labType", labType)
                .with("identifier", identifier)
                .with("testName", testName)
                .toString();

        return new LabValuesViewModel(
                true,
                Objects.toString(demographic.getFormattedName(), ""),
                Objects.toString(demographic.getSex(), ""),
                Objects.toString(DemographicData.getDob(demographic, "-"), ""),
                Objects.toString(demographic.getAge(), ""),
                history.hasUnmatchedResults(),
                rows.isEmpty(),
                plotUrl,
                rows);
    }
}
