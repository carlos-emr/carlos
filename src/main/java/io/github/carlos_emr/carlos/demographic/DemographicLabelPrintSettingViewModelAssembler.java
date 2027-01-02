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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographiclabelprintsetting.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;

/**
 * Assembles {@link DemographicLabelPrintSettingViewModel} for the printable label sheet settings window.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicLabelPrintSettingViewModelAssembler {

    private final DemographicDao demographicDao;
    private final ProviderDataDao providerDataDao;

    /**
     * Creates an assembler for label print settings.
     *
     * @param demographicDao DemographicDao to load the authorized patient record
     * @param providerDataDao ProviderDataDao to resolve the patient's MRP name
     */
    public DemographicLabelPrintSettingViewModelAssembler(
            DemographicDao demographicDao,
            ProviderDataDao providerDataDao) {
        this.demographicDao = demographicDao;
        this.providerDataDao = providerDataDao;
    }

    /**
     * Assembles label previews and configured default counts/positions for one authorized patient.
     *
     * @param demographicNo String authorized demographic number
     * @return DemographicLabelPrintSettingViewModel ready for rendering
     */
    public DemographicLabelPrintSettingViewModel assemble(String demographicNo) {
        CarlosProperties props = CarlosProperties.getInstance();
        Demographic demo = demographicDao.getDemographic(demographicNo);
        String firstName = "";
        String lastName = "";
        String chartNo = "";
        String address = "";
        String city = "";
        String province = "";
        String postal = "";
        String phone = "";
        String phone2 = "";
        String dob = "";
        String sex = "";
        String hin = "";
        String ageText = "";
        String refDoc = "";
        String providerName = "";

        if (demo != null) {
            ProviderData provider = providerDataDao.findByProviderNo(demo.getProviderNo());
            if (provider != null) {
                providerName = provider.getLastName() + "," + provider.getFirstName();
            }
            firstName = StringUtils.defaultString(demo.getFirstName());
            lastName = StringUtils.defaultString(demo.getLastName());
            sex = StringUtils.defaultString(demo.getSex());
            int dobYear = birthPart(demo.getYearOfBirth());
            int dobMonth = birthPart(demo.getMonthOfBirth());
            int dobDate = birthPart(demo.getDateOfBirth());
            if (dobYear != 0 && dobMonth != 0 && dobDate != 0) {
                ageText = String.valueOf(MyDateFormat.getAge(dobYear, dobMonth, dobDate));
                dob = dobYear + "/" + demo.getMonthOfBirth().trim() + "/" + demo.getDateOfBirth().trim();
            }
            chartNo = StringUtils.defaultString(demo.getChartNo());
            address = StringUtils.defaultString(demo.getAddress());
            city = StringUtils.defaultString(demo.getCity());
            if (demo.getProvince() != null) {
                province = ISO36612.forAddress(demo.getProvince());
            }
            postal = StringUtils.defaultString(demo.getPostal());
            phone = StringUtils.defaultString(demo.getPhone());
            phone2 = StringUtils.defaultString(demo.getPhone2());
            if (demo.getHin() != null) {
                hin = "HN " + demo.getHcType() + " " + demo.getHin() + " " + demo.getVer();
            }
            if (demo.getFamilyDoctor() != null) {
                refDoc = StringUtils.defaultString(SxmlMisc.getXmlContent(demo.getFamilyDoctor(), "rd"));
            }
        }

        return new DemographicLabelPrintSettingViewModel(
                demo != null,
                firstName,
                lastName,
                chartNo,
                address,
                city,
                province,
                postal,
                phone,
                phone2,
                dob,
                sex,
                hin,
                ageText,
                refDoc,
                providerName,
                props.getProperty("label.1no", "1"),
                props.getProperty("label.2no", "1"),
                props.getProperty("label.3no", "1"),
                props.getProperty("label.4no", "1"),
                props.getProperty("label.5no", "1"),
                props.getProperty("label.left", "200"),
                props.getProperty("label.top", "24"),
                props.getProperty("label.height", "145"),
                props.getProperty("label.gap", "0"));
    }

    private static int birthPart(String value) {
        try {
            return value == null ? 0 : Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
