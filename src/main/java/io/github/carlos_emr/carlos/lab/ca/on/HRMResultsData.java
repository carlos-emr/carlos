/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
 

package io.github.carlos_emr.carlos.lab.ca.on;

import java.util.*;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

 
public class HRMResultsData {

     
    public HRMResultsData() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    
    
    public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate,
                                                                     boolean isPaged, Integer page, Integer pageSize, Date signedOffSince) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public static LabResultData populateHrmResultWithDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public static String getMessageDate(String messageUniqueId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public static boolean isNewer(HRMReport currentEntry, HRMReport previousEntry) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
