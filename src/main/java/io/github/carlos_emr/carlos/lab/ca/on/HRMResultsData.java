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
package io.github.carlos_emr.carlos.lab.ca.on;

import java.util.Collection;
import java.util.Date;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Thin Tier B facade delegating HRM inbox result assembly to {@link HrmInboxResultsService}.
 *
 * @since 2026-12-18
 */
public class HRMResultsData {

    private final HrmInboxResultsService inboxResultsService;

    public HRMResultsData() {
        this.inboxResultsService = new HrmInboxResultsService();
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        return populateHRMdocumentsResultsData(
                loggedInInfo, providerNo, null, null, null, null, status,
                newestDate, oldestDate, isPaged, page, pageSize, null);
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize) {
        return populateHRMdocumentsResultsData(
                loggedInInfo, providerNo, firstName, lastName, hin, demographicNumber, status,
                newestDate, oldestDate, isPaged, page, pageSize, null);
    }

    public Collection<LabResultData> populateHRMdocumentsResultsData(
            LoggedInInfo loggedInInfo,
            String providerNo,
            String firstName,
            String lastName,
            String hin,
            String demographicNumber,
            String status,
            Date newestDate,
            Date oldestDate,
            boolean isPaged,
            Integer page,
            Integer pageSize,
            Date signedOffSince) {
        return inboxResultsService.populateInboxResults(
                loggedInInfo, providerNo, firstName, lastName, hin, demographicNumber, status,
                newestDate, oldestDate, isPaged, page, pageSize, signedOffSince);
    }

    public static LabResultData populateHrmResultWithDemographicFromReport(
            LoggedInInfo loggedInInfo, LabResultData resultData) {
        return HrmInboxResultsService.populateDemographicFromReport(loggedInInfo, resultData);
    }
}
