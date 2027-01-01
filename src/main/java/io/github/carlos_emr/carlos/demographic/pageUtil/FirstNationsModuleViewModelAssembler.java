/**
 * Copyright 2015. Trimara Corporation. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/manageFirstNationsModule.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link FirstNationsModuleViewModel} instances for the First Nations demographic module.
 *
 * <p>Derived from {@code WEB-INF/jsp/demographic/manageFirstNationsModule.jsp} so extension reads,
 * ethnicity normalization, community lookup loading and {@code showBandNumberOnly} evaluation live
 * in Java rather than JSP scriptlets.</p>
 *
 * @since 2026-12-31
 */
@Service
public class FirstNationsModuleViewModelAssembler {

    private static final String COMMUNITY_LIST_NAME = "firstNationCommunity";
    private static final String SHOW_BAND_NUMBER_ONLY = "showBandNumberOnly";

    private final DemographicExtDao demographicExtDao;
    private final LookupListManager lookupListManager;

    /**
     * Creates a stateless assembler for the First Nations module.
     *
     * @param demographicExtDao DemographicExtDao used to load stored extension values
     * @param lookupListManager LookupListManager used to load the {@code firstNationCommunity} lookup list
     */
    public FirstNationsModuleViewModelAssembler(DemographicExtDao demographicExtDao,
            LookupListManager lookupListManager) {
        this.demographicExtDao = demographicExtDao;
        this.lookupListManager = lookupListManager;
    }

    /**
     * Builds the view model for an existing patient demographic record.
     *
     * @param user LoggedInInfo for the current session user
     * @param demographicNo int positive demographic number; non-positive values return an empty extension map
     * @return FirstNationsModuleViewModel populated for the patient
     */
    public FirstNationsModuleViewModel forPatient(LoggedInInfo user, int demographicNo) {
        Map<String, String> values = demographicNo > 0 ? demographicExtDao.getAllValuesForDemo(demographicNo) : null;
        boolean bandOnly = isBandNumberOnly();
        LookupList communities = bandOnly ? null : lookupListManager.findLookupListByName(user, COMMUNITY_LIST_NAME);
        return build(values, communities, bandOnly);
    }

    /**
     * Builds the view model for a new (unsaved) patient registration form.
     *
     * @param user LoggedInInfo for the current session user
     * @return FirstNationsModuleViewModel with empty extension values and community options when enabled
     */
    public FirstNationsModuleViewModel forNewPatient(LoggedInInfo user) {
        boolean bandOnly = isBandNumberOnly();
        LookupList communities = bandOnly ? null : lookupListManager.findLookupListByName(user, COMMUNITY_LIST_NAME);
        return build(null, communities, bandOnly);
    }

    /**
     * Builds the view model from extension values and a lookup list that the caller has already loaded.
     *
     * @param demoExt Map of demographic extension values, or {@code null} when none exist
     * @param firstNationCommunities LookupList of communities, or {@code null}
     * @return FirstNationsModuleViewModel reflecting {@code showBandNumberOnly} and normalized ethnicity code
     */
    public FirstNationsModuleViewModel assemble(Map<String, String> demoExt, LookupList firstNationCommunities) {
        return build(demoExt, firstNationCommunities, isBandNumberOnly());
    }

    /**
     * Normalizes a free-form {@code demographicExt.ethnicity} value to a {@link Long} so EL numeric
     * comparisons never throw {@code ELException} on non-numeric legacy data.
     *
     * @param rawEthnicity String stored ethnicity value, possibly {@code null} or non-numeric
     * @return Long parsed code, or {@code null} when missing or unparseable
     */
    static Long parseEthnicityCode(String rawEthnicity) {
        if (rawEthnicity == null) {
            return null;
        }
        try {
            return Long.valueOf(rawEthnicity.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isBandNumberOnly() {
        return !"false".equals(CarlosProperties.getInstance().getProperty(SHOW_BAND_NUMBER_ONLY, "true"));
    }

    private static FirstNationsModuleViewModel build(Map<String, String> demoExt,
            LookupList firstNationCommunities, boolean bandOnly) {
        Long ethnicityCode = demoExt == null ? null : parseEthnicityCode(demoExt.get("ethnicity"));
        return new FirstNationsModuleViewModel(demoExt, ethnicityCode, firstNationCommunities, bandOnly);
    }
}
