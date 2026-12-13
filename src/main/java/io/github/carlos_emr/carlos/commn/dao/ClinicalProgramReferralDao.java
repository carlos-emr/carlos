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
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * DAO interface for {@link ClinicalProgramReferral}.
 *
 * @since 2026-12-13
 */
public interface ClinicalProgramReferralDao extends AbstractDao<ClinicalProgramReferral> {

    /**
     * Scalar projection for pre-lock referral authorization checks without hydrating either
     * {@link ClinicalProgramReferral} or {@link io.github.carlos_emr.carlos.commn.model.ClinicalProgram}
     * into the Hibernate L1 cache.
     */
    record ReferralAuthProjection(Integer programId, Integer demographicNo, Integer siteId, boolean confidential) {
    }

    ReferralAuthProjection findAuthProjection(Integer referralId);

    int linkTicklerIfUnset(Integer referralId, Integer ticklerId);

    ClinicalProgramReferral findForUpdate(Integer id);

    ClinicalProgramReferral findActiveByProgramAndDemographic(Integer programId, Integer demographicNo);

    ClinicalProgramReferral findActiveByProgramAndDemographics(Integer programId, Collection<Integer> demographicNos);

    long countEnrolledByProgram(Integer programId);

    Map<Integer, Long> countEnrolledByProgramIds(Collection<Integer> programIds);

    List<ClinicalProgramReferral> findPendingWaitlistByProgramIds(Collection<Integer> programIds);

    List<ClinicalProgramReferral> findByDemographicNos(Collection<Integer> demographicNos);

    List<ClinicalProgramReferral> findForWaitlist(
            Collection<Integer> programIds,
            Collection<String> statuses,
            String assignedProviderNo);

    List<ClinicalProgramReferral> findForReport(
            Collection<Integer> programIds,
            Date startDate,
            Date endDate);
}
