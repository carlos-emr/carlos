/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.merge.MergedDemographicTemplate;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationRequestListItemDTO;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository("consultationRequestDao")
public class ConsultationRequestMergedDemographicDaoImpl extends ConsultationRequestDaoImpl implements ConsultationRequestMergedDemographicDao {

    private DemographicDao demographicDao;

    /**
     * Injects the demographic DAO used to resolve merged patient records.
     *
     * @param demographicDao DemographicDao used for merge lookups
     */
    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    /** {@inheritDoc} */
    @Override
    public List<ConsultationListRow> getConsultationListRows(Integer demographicNo) {
        List<ConsultationListRow> result = super.getConsultationListRows(demographicNo);
        MergedDemographicTemplate<ConsultationListRow> template = new MergedDemographicTemplate<>(demographicDao) {
            @Override
            protected List<ConsultationListRow> findById(Integer mergedId) {
                return ConsultationRequestMergedDemographicDaoImpl.super.getConsultationListRows(mergedId);
            }
        };
        return template.findMerged(demographicNo, result);
    }

    /**
     * @deprecated since 2026.08; use {@link #getConsultationListRows(Integer)}, which returns
     *     {@code List<ConsultationListRow>} instead of {@code List<ConsultationRequest>}
     */
    @Override
    @Deprecated(since = "2026.08", forRemoval = false)
    public List<ConsultationRequest> getConsults(Integer demoNo) {
        List<ConsultationRequest> result = super.getConsults(demoNo);
        MergedDemographicTemplate<ConsultationRequest> template = new MergedDemographicTemplate<ConsultationRequest>(demographicDao) {
            @Override
            protected List<ConsultationRequest> findById(Integer demographic_no) {
                return ConsultationRequestMergedDemographicDaoImpl.super.getConsults(demographic_no);
            }
        };
        return template.findMerged(demoNo, result);
    }

    @Override
    public List<ConsultationRequest> getConsultationsByStatus(Integer demographicNo, final String status) {
        List<ConsultationRequest> result = super.getConsultationsByStatus(demographicNo, status);
        MergedDemographicTemplate<ConsultationRequest> template = new MergedDemographicTemplate<ConsultationRequest>(demographicDao) {
            @Override
            protected List<ConsultationRequest> findById(Integer demographic_no) {
                return ConsultationRequestMergedDemographicDaoImpl.super.getConsultationsByStatus(demographic_no, status);
            }
        };
        return template.findMerged(demographicNo, result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Merges consultation request DTOs from the target demographic with those
     * from any demographics merged into it.</p>
     */
    @Override
    public List<ConsultationRequestListItemDTO> findConsultationDTOsByDemographicId(Integer demographicId) {
        List<ConsultationRequestListItemDTO> result = super.findConsultationDTOsByDemographicId(demographicId);
        MergedDemographicTemplate<ConsultationRequestListItemDTO> template = new MergedDemographicTemplate<ConsultationRequestListItemDTO>(demographicDao) {
            @Override
            protected List<ConsultationRequestListItemDTO> findById(Integer demographic_no) {
                return ConsultationRequestMergedDemographicDaoImpl.super.findConsultationDTOsByDemographicId(demographic_no);
            }
        };
        return template.findMerged(demographicId, result);
    }

}
