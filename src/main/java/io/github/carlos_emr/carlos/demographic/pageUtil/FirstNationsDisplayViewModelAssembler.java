/**
 * Copyright 2015. Trimara Corporation. All Rights Reserved.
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
 *
 * Derived from WEB-INF/jsp/demographic/displayFirstNationsModule.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;

/**
 * Assembles {@link FirstNationsDisplayViewModel} instances for {@code displayFirstNationsModule.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class FirstNationsDisplayViewModelAssembler {

    private static final Map<String, String> ETHNICITY_LABELS = Map.ofEntries(
            Map.entry("-1", "Not Set"),
            Map.entry("1", "On-reserve"),
            Map.entry("2", "Off-reserve"),
            Map.entry("3", "Non-status On-reserve"),
            Map.entry("4", "Non-status Off-reserve"),
            Map.entry("5", "Metis"),
            Map.entry("6", "Inuit"),
            Map.entry("11", "Homeless"),
            Map.entry("12", "Out of Country Residents"),
            Map.entry("13", "Other"));

    private final DemographicExtDao demographicExtDao;

    /**
     * Creates a stateless assembler backed by {@link DemographicExtDao}.
     *
     * @param demographicExtDao DemographicExtDao used to load stored extension values
     */
    public FirstNationsDisplayViewModelAssembler(DemographicExtDao demographicExtDao) {
        this.demographicExtDao = demographicExtDao;
    }

    /**
     * Builds the read-only display model for a patient number and resolved community name.
     *
     * @param demographicNo int positive patient demographic identifier
     * @param community     String community display label, or {@code null}
     * @return FirstNationsDisplayViewModel ready for rendering
     */
    public FirstNationsDisplayViewModel forPatient(int demographicNo, String community) {
        Map<String, String> demoExt = demographicNo > 0 ? demographicExtDao.getAllValuesForDemo(demographicNo) : Map.of();
        return assemble(demoExt, community);
    }

    /**
     * Builds the read-only display model from already-loaded extension values.
     *
     * @param demoExt   Map of extension key/value pairs, possibly {@code null}
     * @param community String community display label, possibly {@code null}
     * @return FirstNationsDisplayViewModel ready for rendering
     */
    public FirstNationsDisplayViewModel assemble(Map<String, String> demoExt, String community) {
        Map<String, String> values = demoExt == null ? Map.of() : demoExt;
        boolean showBandOnly = !"false".equals(
                CarlosProperties.getInstance().getProperty("showBandNumberOnly", "true"));
        String ethnicity = values.get("ethnicity");
        return new FirstNationsDisplayViewModel(
                StringUtils.defaultString(values.get("statusNum")),
                showBandOnly,
                StringUtils.defaultString(community),
                StringUtils.defaultString(values.get("fNationFamilyNumber")),
                StringUtils.defaultString(values.get("fNationFamilyPosition")),
                ethnicity == null ? "" : ETHNICITY_LABELS.getOrDefault(ethnicity, ""));
    }
}
