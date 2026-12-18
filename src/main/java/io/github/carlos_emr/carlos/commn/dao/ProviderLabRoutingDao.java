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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;

/**
 * Data access contract for {@link ProviderLabRoutingModel} routing records and coordination locks.
 *
 * @since 2026-12-18
 */
public interface ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel> {

    int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;

    String UNCLAIMED_PROVIDER = "0";

    enum LAB_TYPE {
        DOC, HL7
    }

    enum STATUS {
        X, N, A, D, F
    }

    int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);

    void lockRoutingReport(int labNo);

    List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);

    List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);

    List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo);

    List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo, String labType);

    List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType);

    List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);

    void updateStatus(Integer labNo, String labType);

    ProviderLabRoutingModel findByLabNo(int labNo);

    List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);

    ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);

    List<Object[]> getProviderLabRoutings(Integer labNo, String labType);

    List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);

    List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);

    List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status);

    List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);

    List<Object[]> findProviderAndLabRoutingById(Integer id);

    List<Object[]> findMdsResultResultDataByManyThings(
            String status,
            String providerNo,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber);

    List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);

    List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);

    List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);
}
