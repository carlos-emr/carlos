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
 

package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {

     
    public record PatientSearch(String firstName, String lastName, String hin) {
        public static PatientSearch from(String firstName, String lastName, String hin) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }
    }

    public HRMDocumentToProviderDao() { super(HRMDocumentToProvider.class); }

    public List<HRMDocumentToProvider> findByProviderNo(String providerNo, Integer page, Integer pageSize) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate,
                                                             Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate,
                                                             Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize,
                                                             Date signedOffSince) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient,
            Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged,
            Integer page, Integer pageSize, Date signedOffSince) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToProvider> findByHrmDocumentIdNoSystemUser(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public int deleteAutomaticRouting(Integer routingId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public Integer getCountByProviderNo(String providerNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }
}
