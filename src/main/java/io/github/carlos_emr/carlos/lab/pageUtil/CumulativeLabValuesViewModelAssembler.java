/**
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
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CumulativeLabValuesViewModel} for {@code lab/CumulativeLabValues.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class CumulativeLabValuesViewModelAssembler {

    /**
     * Builds the cumulative lab test sidebar view model.
     *
     * @param user LoggedInInfo signed-in provider
     * @param demographicNo String validated positive demographic number
     * @param contextPath String servlet context path
     * @param locale Locale active request locale
     * @return CumulativeLabValuesViewModel immutable page model
     */
    public CumulativeLabValuesViewModel assemble(
            LoggedInInfo user, String demographicNo, String contextPath, Locale locale) {
        int demoId = ConversionUtils.fromIntString(demographicNo);
        String nameAge = demoId == 0 ? ""
                : Objects.toString(DemographicNameAgeString.getInstance().getNameAgeString(user, demoId), "");

        ArrayList<Hashtable<String, Serializable>> prevList =
                CommonLabTestValues.findUniqueLabsForPatient(demographicNo);
        List<CumulativeLabValuesViewModel.TestItem> tests = new ArrayList<>(prevList.size());
        for (Hashtable<String, Serializable> entry : prevList) {
            String prevName = Objects.toString(entry.get("testName"), "");
            String labType = Objects.toString(entry.get("labType"), "");
            String identCode = Objects.toString(entry.get("identCode"), "");
            // Preserve legacy "_amp_" normalization expected by CommonLabTestValues.findValuesForTest.
            String identCodeEsc = identCode.replace("&", "_amp_");
            String displayName = StringUtils.maxLenString(prevName, 13, 8, "...");
            tests.add(new CumulativeLabValuesViewModel.TestItem(labType, prevName, identCodeEsc, displayName));
        }

        String ctx = contextPath == null ? "" : contextPath;
        CumulativeLabValuesViewModel.Settings settings = new CumulativeLabValuesViewModel.Settings(
                ctx + "/lab/ViewDisplayLabValue",
                StringUtils.noNull(demographicNo),
                ctx + "/images/spinner.jpg",
                LocaleUtils.getMessage(locale, "encounter.LeftNavBar.msgLoading"),
                "Unable to load the lab values. Reload this window and try again.",
                LocaleUtils.getMessage(locale, "error.refusal.loginRequired"));
        return new CumulativeLabValuesViewModel(demographicNo, nameAge, tests, settings);
    }
}
