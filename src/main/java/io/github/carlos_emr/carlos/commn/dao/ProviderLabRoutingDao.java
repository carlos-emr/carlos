/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.List;

public interface ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel> {
    int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;
    String UNCLAIMED_PROVIDER = "0";

    enum LAB_TYPE {
        DOC,
        HL7
    }

    enum STATUS {
        A,
        D,
        F,
        N,
        X
    }

    List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);

    ProviderLabRoutingModel findByLabNo(int labNo);

    ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);

    List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);

    List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);

    List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);

    List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);

    List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);

    List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);

    List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);

    List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber);

    List<Object[]> findProviderAndLabRoutingById(Integer id);

    List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);

    List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);

    List<Object[]> getProviderLabRoutings(Integer labNo, String labType);

    void lockRoutingReport(int labNo);

    int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);
}
