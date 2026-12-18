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
 

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;

public interface ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel> {
     
    int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);

     
    void lockRoutingReport(int labNo);

     
    int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;

     
    List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);

    public static final String UNCLAIMED_PROVIDER = "0";

    public enum LAB_TYPE {
        DOC, HL7
    }

    public enum STATUS {
        X, N, A, D, F
    }

    public List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType,
                                                                            String providerNo);

    public List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo);

    public List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo,
                                                                                 String labType);

    public List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType);

    public List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);

    public void updateStatus(Integer labNo, String labType);

    public ProviderLabRoutingModel findByLabNo(int labNo);

    public List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);

    public ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);

    public List<Object[]> getProviderLabRoutings(Integer labNo, String labType);

    public List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);

    public List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);

    public List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status);

    public List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);

    public List<Object[]> findProviderAndLabRoutingById(Integer id);

    public List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName,
                                                              String patientFirstName, String patientHealthNumber);

    public List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);

    public List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);

    public List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);
}
