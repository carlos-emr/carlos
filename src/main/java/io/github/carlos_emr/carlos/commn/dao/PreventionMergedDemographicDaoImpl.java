/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import java.util.HashSet;
import java.util.Set;
import java.util.List;

import io.github.carlos_emr.carlos.commn.merge.MergedDemographicTemplate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;
import org.springframework.stereotype.Repository;

@Repository("preventionDaoImpl")
public class PreventionMergedDemographicDaoImpl extends PreventionDaoImpl implements PreventionMergedDemographicDao {

    /**
     * Decision support reads the same merged history as the chart. Order the combined rows
     * together because the last item of each type supplies its next date and reminder flags.
     */
    @Override
    public List<Prevention> findActiveByDemoId(Integer demoId) {
        if (demoId == null) return List.of();
        return entityManager.createQuery("""
                select p from Prevention p left join fetch p.preventionExts
                where p.deleted <> '1' and p.demographicId in :charts
                order by p.preventionType, p.preventionDate, p.id
                """, Prevention.class)
                .setParameter("charts", activeCharts(demoId))
                .getResultList();
    }

    // Read one level at a time. The usual merged demographic template only reads
    // immediate children. Historical duplicate links and cycles must terminate.
    private Set<Integer> activeCharts(Integer head) {
        Set<Integer> charts = new HashSet<>();
        charts.add(head);
        List<Integer> parents = List.of(head);
        while (!parents.isEmpty()) {
            parents = entityManager.createQuery("""
                    select distinct m.demographicNo from DemographicMerged m
                    where m.deleted = 0 and m.mergedTo in :parents and m.demographicNo > 0
                    """, Integer.class)
                    .setParameter("parents", parents)
                    .getResultList().stream().filter(charts::add).toList();
        }
        return charts;
    }

    @Override
    public boolean hasUncertainPreventionDates(Integer demographicId) {
        return demographicId != null && activeCharts(demographicId).stream()
                .anyMatch(super::hasUncertainPreventionDates);
    }

    @Override
    public List<Prevention> findByDemographicId(Integer demographicId) {
        List<Prevention> result = super.findByDemographicId(demographicId);
        MergedDemographicTemplate<Prevention> template = new MergedDemographicTemplate<Prevention>() {
            @Override
            protected List<Prevention> findById(Integer demographic_no) {
                return PreventionMergedDemographicDaoImpl.super.findByDemographicId(demographic_no);
            }
        };
        return template.findMerged(demographicId, result);
    }

    @Override
    public List<Prevention> findByDemographicIdAfterDatetime(Integer demographicId, final Date dateTime) {
        List<Prevention> result = super.findByDemographicIdAfterDatetime(demographicId, dateTime);
        MergedDemographicTemplate<Prevention> template = new MergedDemographicTemplate<Prevention>() {
            @Override
            protected List<Prevention> findById(Integer demographic_no) {
                return PreventionMergedDemographicDaoImpl.super.findByDemographicIdAfterDatetime(demographic_no, dateTime);
            }
        };
        return template.findMerged(demographicId, result);
    }

    @Override
    public List<Prevention> findNotDeletedByDemographicId(Integer demographicId) {
        List<Prevention> result = super.findNotDeletedByDemographicId(demographicId);
        MergedDemographicTemplate<Prevention> template = new MergedDemographicTemplate<Prevention>() {
            @Override
            protected List<Prevention> findById(Integer demographic_no) {
                return PreventionMergedDemographicDaoImpl.super.findNotDeletedByDemographicId(demographic_no);
            }
        };
        return template.findMerged(demographicId, result);
    }

    @Override
    public List<Prevention> findByTypeAndDemoNo(final String preventionType, Integer demoNo) {
        List<Prevention> result = super.findByTypeAndDemoNo(preventionType, demoNo);
        MergedDemographicTemplate<Prevention> template = new MergedDemographicTemplate<Prevention>() {
            @Override
            protected List<Prevention> findById(Integer demographic_no) {
                return PreventionMergedDemographicDaoImpl.super.findByTypeAndDemoNo(preventionType, demographic_no);
            }
        };
        return template.findMerged(demoNo, result);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Merges prevention DTOs from the target demographic with those from any
     * demographics merged into it.</p>
     */
    @Override
    public List<PreventionListItemDTO> findPreventionDTOsByDemographicId(Integer demographicId) {
        List<PreventionListItemDTO> result = super.findPreventionDTOsByDemographicId(demographicId);
        MergedDemographicTemplate<PreventionListItemDTO> template = new MergedDemographicTemplate<PreventionListItemDTO>() {
            @Override
            protected List<PreventionListItemDTO> findById(Integer demographic_no) {
                return PreventionMergedDemographicDaoImpl.super.findPreventionDTOsByDemographicId(demographic_no);
            }
        };
        return template.findMerged(demographicId, result);
    }
}
