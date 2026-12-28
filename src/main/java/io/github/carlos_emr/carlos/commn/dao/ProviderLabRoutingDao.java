/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.util.List;

/**
 * Data access contract for provider-to-lab/document inbox routing in {@code providerLabRouting}.
 *
 * @since 2026-12-19
 */
public interface ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel> {

    /** Coordination lock key used to serialize clinic-wide provider linking rule mutations. */
    int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;

    /** Sentinel provider number representing unclaimed inbox items. */
    String UNCLAIMED_PROVIDER = "0";

    /** Active routing lab types referenced by external callers. */
    enum LAB_TYPE {
        /** Internal document routing type. */
        DOC,
        /** HL7 laboratory report routing type. */
        HL7
    }

    /** Active routing status enum constants referenced by external callers. */
    enum STATUS {
        /** Newly routed, unacknowledged status. */
        N
    }

    /**
     * Returns all routing rows matching the given lab/document ID and lab type across all statuses.
     *
     * @param labNo Integer lab or document identifier
     * @param labType String lab type code
     * @return List&lt;ProviderLabRoutingModel&gt; matching routing rows
     */
    List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);

    /**
     * Returns a single routing row matching {@code labNo}, or {@code null} when absent.
     *
     * @param labNo int lab or document identifier
     * @return ProviderLabRoutingModel matching row, or {@code null}
     */
    ProviderLabRoutingModel findByLabNo(int labNo);

    /**
     * Returns a single routing row matching {@code labNo} and {@code labType}, or {@code null} when absent.
     *
     * @param labNo int lab or document identifier
     * @param labType String lab type code
     * @return ProviderLabRoutingModel matching row, or {@code null}
     */
    ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);

    /**
     * Returns all routing rows matching {@code labNo}, {@code labType}, and {@code providerNo}.
     *
     * @param labNo int lab or document identifier
     * @param labType String lab type code
     * @param providerNo String provider number
     * @return List&lt;ProviderLabRoutingModel&gt; matching routing rows
     */
    List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);

    /**
     * Returns all routing rows matching {@code labNo}, including potential duplicates.
     *
     * @param labNo int lab or document identifier
     * @return List&lt;ProviderLabRoutingModel&gt; matching routing rows
     */
    List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);

    /**
     * Returns all routing rows matching {@code providerNo} and {@code status}.
     *
     * @param providerNo String provider number
     * @param status String routing status code
     * @return List&lt;ProviderLabRoutingModel&gt; matching routing rows
     */
    List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);

    /**
     * Counts routing rows matching {@code providerNo} and {@code status} without hydrating entities.
     *
     * @param providerNo String provider number
     * @param status String routing status code
     * @return long number of matching routing rows
     * @since 2026-12-25
     */
    long countByProviderNoAndStatus(String providerNo, String status);

    /**
     * Checks whether at least one routing row matches {@code providerNo} and {@code status}
     * without hydrating entities or scanning beyond the first match.
     *
     * @param providerNo String provider number
     * @param status String routing status code
     * @return boolean {@code true} if any matching routing row exists
     * @since 2026-12-25
     */
    boolean existsByProviderNoAndStatus(String providerNo, String status);

    /**
     * Returns all routing rows matching {@code labNo}, {@code labType}, and {@code status}.
     *
     * @param labNo Integer lab or document identifier
     * @param labType String lab type code
     * @param status String routing status code
     * @return List&lt;ProviderLabRoutingModel&gt; matching routing rows
     */
    List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);

    /**
     * Returns the maximum routing row ID per provider for documents created by {@code docCreator},
     * excluding null, {@code "0"}, and {@code "-1"} provider assignments.
     *
     * @param docCreator String provider number of the document creator
     * @return List&lt;Integer&gt; maximum routing IDs grouped by provider
     */
    List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);

    /**
     * Returns 11-column legacy MDS result projections for a strictly validated positive patient demographic ID.
     *
     * @param demographicNo String patient demographic number
     * @return List&lt;Object[]&gt; 11-column MDS result rows, or empty list on invalid demographic ID
     */
    List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);

    /**
     * Returns the 12-column legacy MDS result projection of one lab, whichever chart it is in, if any.
     *
     * @param labNo Integer MDS lab identifier
     * @return List&lt;Object[]&gt; one row, or an empty list when no provider routing names the lab
     */
    List<Object[]> findMdsResultResultDataByLabNo(Integer labNo);

    /**
     * Returns 12-column legacy MDS result projections for a patient demographic ID and lab ID.
     *
     * @param demographicNo Integer patient demographic number
     * @param labNo Integer MDS lab identifier
     * @return List&lt;Object[]&gt; 12-column MDS result rows
     */
    List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);

    /**
     * Returns 12-column legacy MDS result projections filtered by routing status, provider, and optional patient fields.
     *
     * @param status String routing status substring filter
     * @param providerNo String provider number filter (blank matches any provider)
     * @param patientLastName String optional patient last name filter
     * @param patientFirstName String optional patient first name filter
     * @param patientHealthNumber String optional patient health number filter
     * @return List&lt;Object[]&gt; 12-column MDS result rows
     */
    List<Object[]> findMdsResultResultDataByManyThings(
            String status,
            String providerNo,
            String patientLastName,
            String patientFirstName,
            String patientHealthNumber);

    /**
     * Returns {@code [Provider, ProviderLabRoutingModel]} pairs matching routing primary key {@code id}.
     *
     * @param id Integer routing primary key
     * @return List&lt;Object[]&gt; joined provider and routing pairs
     */
    List<Object[]> findProviderAndLabRoutingById(Integer id);

    /**
     * Returns {@code [Provider, ProviderLabRoutingModel]} pairs matching {@code labNo == id} and {@code labType}.
     *
     * @param id Integer lab or document identifier
     * @param labType String lab type code
     * @return List&lt;Object[]&gt; joined provider and routing pairs
     */
    List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);

    /**
     * Queries and refreshes matching routing rows under {@code PESSIMISTIC_WRITE} within an active transaction.
     *
     * @param labNo int lab or document identifier
     * @param labType String lab type code
     * @param providerNo String provider number
     * @return List&lt;ProviderLabRoutingModel&gt; locked and refreshed routing rows
     */
    List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);

    /**
     * Returns {@code [Provider, ProviderLabRoutingModel]} pairs matching {@code labNo} and {@code labType}.
     *
     * @param labNo Integer lab or document identifier
     * @param labType String lab type code
     * @return List&lt;Object[]&gt; joined provider and routing pairs
     */
    List<Object[]> getProviderLabRoutings(Integer labNo, String labType);

    /**
     * Returns all document routing rows ({@code labType = 'DOC'}) matching {@code labNo},
     * ordered deterministically by routing primary key ascending.
     *
     * @param labNo Integer document identifier ({@code null} returns an empty list)
     * @return List&lt;ProviderLabRoutingModel&gt; matching document routing rows
     */
    List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo);

    /**
     * Acquires a transaction-scoped database row lock on {@code providerLabRoutingLock} for {@code labNo}.
     *
     * @param labNo int lab or coordination lock key
     */
    void lockRoutingReport(int labNo);

    /**
     * Atomically transitions routing rows currently in status {@code 'N'} to {@code status}.
     *
     * @param labNo int lab or document identifier
     * @param labType String lab type code
     * @param providerNo String provider number
     * @param status char target status character
     * @return int number of rows transitioned out of {@code 'N'} ({@code 0} when {@code status == 'N'})
     */
    int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);

    /**
     * Batch-counts routing rows matching {@code labType} and {@code status} grouped by {@code labNo}.
     *
     * @param labNos  java.util.Collection of lab or document identifiers
     * @param labType String lab type code
     * @param status  String routing status code (e.g. {@code "A"})
     * @return java.util.Map mapping each present {@code labNo} to its matching row count
     */
    java.util.Map<Integer, Integer> countByLabNosAndTypeAndStatus(
            java.util.Collection<Integer> labNos, String labType, String status);
}
