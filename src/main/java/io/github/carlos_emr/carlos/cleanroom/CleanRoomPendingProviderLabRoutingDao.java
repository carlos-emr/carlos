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
package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingProviderLabRoutingDao extends AbstractDaoImpl<ProviderLabRoutingModel>
        implements ProviderLabRoutingDao {
    public CleanRoomPendingProviderLabRoutingDao() {
        super(ProviderLabRoutingModel.class);
    }

    private static UnsupportedOperationException pending() {
        return new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override public int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status) { throw pending(); }
    @Override public void lockRoutingReport(int labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType) { throw pending(); }
    @Override public void updateStatus(Integer labNo, String labType) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNo(int labNo) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo) { throw pending(); }
    @Override public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType) { throw pending(); }
    @Override public List<Object[]> getProviderLabRoutings(Integer labNo, String labType) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status) { throw pending(); }
    @Override public List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status) { throw pending(); }
    @Override public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingById(Integer id) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo) { throw pending(); }
    @Override public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo) { throw pending(); }
    @Override public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType) { throw pending(); }
}
