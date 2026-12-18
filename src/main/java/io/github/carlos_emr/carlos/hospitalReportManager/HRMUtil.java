/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Clean-room Tier B static facade for patient HRM chart listings, subclass mapping listings,
 * single-report lookup, and PDF rendering.
 *
 * <p>Performs zero {@link SpringUtils#getBean} calls during class initialization so static
 * mocking in unit tests requires no Spring context.</p>
 *
 * @since 2026-12-18
 */
public class HRMUtil {

    public static final String DATE = "time_received";
    public static final String TYPE = " report_type";

    public HRMUtil() {
    }

    public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(
            LoggedInInfo loggedInInfo,
            String sortBy,
            boolean sortAsc,
            String demographicNo,
            boolean filterDuplicates) {
        return listingService().listHrmDocuments(loggedInInfo, sortBy, sortAsc, demographicNo, filterDuplicates);
    }

    public static ArrayList<HashMap<String, ? extends Object>> listMappings() {
        return listingService().listMappings();
    }

    public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId) {
        return listingService().getHrmDocumentById(loggedInInfo, hrmId);
    }

    public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException {
        return listingService().renderHrm(loggedInInfo, hrmId);
    }

    private static HrmPatientReportListingService listingService() {
        return new HrmPatientReportListingService(
                () -> SpringUtils.getBean(HRMDocumentDao.class),
                () -> SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                () -> SpringUtils.getBean(HRMCategoryDao.class),
                () -> SpringUtils.getBean(HrmDocumentSubClassDao.class),
                () -> SpringUtils.getBean(HrmSubClassMappingDao.class),
                () -> SpringUtils.getBean(NioFileManager.class),
                () -> SpringUtils.getBean(SecurityInfoManager.class));
    }
}
