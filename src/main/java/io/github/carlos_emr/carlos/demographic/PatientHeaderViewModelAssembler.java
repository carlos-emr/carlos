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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/share/templates/patient.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;

/**
 * Builds {@link PatientHeaderViewModel} instances for {@code WEB-INF/jsp/share/templates/patient.jspf}.
 *
 * @since 2026-12-31
 */
@Service
public class PatientHeaderViewModelAssembler {

    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;

    /**
     * Creates the patient header view model assembler.
     *
     * @param demographicDao     DemographicDao used to load the patient record
     * @param demographicCustDao DemographicCustDao used to load the patient alert
     */
    public PatientHeaderViewModelAssembler(DemographicDao demographicDao, DemographicCustDao demographicCustDao) {
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
    }

    /**
     * Resolves the patient identifier from {@code demographic_no}, {@code demo}, or {@code demographic}
     * and assembles the patient header view model.
     *
     * @param request HttpServletRequest current servlet request
     * @return PatientHeaderViewModel assembled view model, or {@code null} when no matching patient is found
     */
    public PatientHeaderViewModel assemble(HttpServletRequest request) {
        String demographicNo = request.getParameter("demographic_no");
        if (demographicNo == null) {
            demographicNo = request.getParameter("demo");
        }
        if (demographicNo == null) {
            demographicNo = request.getParameter("demographic");
        }
        return assemble(demographicNo);
    }

    /**
     * Assembles the patient header view model for the given demographic number.
     *
     * @param demographicNo String patient demographic number
     * @return PatientHeaderViewModel assembled view model, or {@code null} when blank or not found
     */
    public PatientHeaderViewModel assemble(String demographicNo) {
        if (demographicNo == null || demographicNo.isBlank()) {
            return null;
        }
        Demographic demographic = demographicDao.getDemographic(demographicNo);
        if (demographic == null) {
            return null;
        }
        Integer demoId = demographic.getDemographicNo();
        DemographicCust cust = demoId == null ? null : demographicCustDao.find(demoId);
        String alert = cust != null && cust.getAlert() != null ? cust.getAlert() : "";
        String editUrl = LocalAddress.of("/demographic/DemographicEdit")
                .with("demographic_no", demoId == null ? demographicNo : String.valueOf(demoId))
                .toString();
        return new PatientHeaderViewModel(
                editUrl,
                StringUtils.defaultString(demographic.getLastName()),
                StringUtils.defaultString(demographic.getFirstName()),
                StringUtils.defaultString(demographic.getTitle()),
                alert,
                StringUtils.defaultString(demographic.getFormattedDob()),
                demographic.getAgeInYears(),
                StringUtils.defaultString(demographic.getSexDesc()),
                StringUtils.defaultString(demographic.getHin()));
    }
}
