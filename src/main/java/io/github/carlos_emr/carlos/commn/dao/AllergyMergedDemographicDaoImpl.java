/**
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

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.merge.MergedDemographicTemplate;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.medication.AllergyAlerts;
import io.github.carlos_emr.carlos.allergy.dto.AllergyListItemDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

@Repository("AllergyDao")
public class AllergyMergedDemographicDaoImpl extends AllergyDaoImpl implements AllergyMergedDemographicDao {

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

    @Override
    public List<Allergy> findAllergies(final Integer demographic_no) {
        List<Allergy> result = super.findAllergies(demographic_no);
        MergedDemographicTemplate<Allergy> template = new MergedDemographicTemplate<Allergy>(demographicDao) {
            @Override
            public List<Allergy> findById(Integer demographic_no) {
                return AllergyMergedDemographicDaoImpl.super.findAllergies(demographic_no);
            }
        };
        List<Allergy> combined = template.findMerged(demographic_no, result);
        combined.sort(AllergyAlerts.DISPLAY_ORDER);
        return combined;
    }

    @Override
    public List<Allergy> findActiveAllergies(final Integer demographic_no) {
        List<Allergy> result = super.findActiveAllergies(demographic_no);
        MergedDemographicTemplate<Allergy> template = new MergedDemographicTemplate<Allergy>(demographicDao) {
            @Override
            public List<Allergy> findById(Integer demographic_no) {
                return AllergyMergedDemographicDaoImpl.super.findActiveAllergies(demographic_no);
            }
        };
        List<Allergy> combined = template.findMerged(demographic_no, result);
        combined.sort(AllergyAlerts.DISPLAY_ORDER);
        return combined;

    }

    @Override
    public List<Allergy> findActiveAllergiesOrderByDescription(final Integer demographic_no) {
        List<Allergy> result = super.findActiveAllergiesOrderByDescription(demographic_no);
        MergedDemographicTemplate<Allergy> template = new MergedDemographicTemplate<Allergy>(demographicDao) {
            @Override
            public List<Allergy> findById(Integer demographic_no) {
                return AllergyMergedDemographicDaoImpl.super.findActiveAllergiesOrderByDescription(demographic_no);
            }
        };
        return template.findMerged(demographic_no, result);
    }

    @Override
    public List<Allergy> findByDemographicIdUpdatedAfterDate(final Integer demographicId,
                                                             final Date updatedAfterThisDate) {
        List<Allergy> result = super.findByDemographicIdUpdatedAfterDate(demographicId, updatedAfterThisDate);
        MergedDemographicTemplate<Allergy> template = new MergedDemographicTemplate<Allergy>(demographicDao) {
            @Override
            public List<Allergy> findById(Integer demographic_no) {
                return AllergyMergedDemographicDaoImpl.super.findByDemographicIdUpdatedAfterDate(demographic_no,
                        updatedAfterThisDate);
            }
        };
        return template.findMerged(demographicId, result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Merges allergy DTOs from the target demographic with those from any
     * demographics merged into it.</p>
     */
    @Override
    public List<AllergyListItemDTO> findAllergyDTOsByDemographicNo(Integer demographicNo) {
        List<AllergyListItemDTO> result = super.findAllergyDTOsByDemographicNo(demographicNo);
        MergedDemographicTemplate<AllergyListItemDTO> template = new MergedDemographicTemplate<AllergyListItemDTO>(demographicDao) {
            @Override
            protected List<AllergyListItemDTO> findById(Integer demographic_no) {
                return AllergyMergedDemographicDaoImpl.super.findAllergyDTOsByDemographicNo(demographic_no);
            }
        };
        return template.findMerged(demographicNo, result);
    }
}
