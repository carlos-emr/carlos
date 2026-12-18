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

import java.util.Collection;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentToDemographicDao extends AbstractDaoImpl<HRMDocumentToDemographic> {

    public HRMDocumentToDemographicDao() { super(HRMDocumentToDemographic.class); }

    public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    @Deprecated
    public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public int deleteByHrmDocumentId(Integer hrmDocumentId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    
    
    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToConsultation(String consultationId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    
    
    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }
}
