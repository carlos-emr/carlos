/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.decision;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao;
import io.github.carlos_emr.carlos.commn.dao.DesapriskDao;
import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;
import io.github.carlos_emr.carlos.commn.model.Desaprisk;

/**
 * Stores what a provider ticked in the pregnancy planner or in the annual review planner. A save adds a plan: the
 * earlier ones stay, and the planner shows the newest.
 *
 * @since 2026-12-31
 */
@Service
public class PlannerPlanPersister {

    private final DesapriskDao antenatalPlans;
    private final DesAnnualReviewPlanDao annualReviewPlans;

    public PlannerPlanPersister(DesapriskDao antenatalPlans, DesAnnualReviewPlanDao annualReviewPlans) {
        this.antenatalPlans = antenatalPlans;
        this.annualReviewPlans = annualReviewPlans;
    }

    @Transactional
    public void addAntenatalPlan(Plan plan) {
        Date now = new Date();
        Desaprisk row = new Desaprisk();
        row.setDesapriskDate(now);
        row.setDesapriskTime(now);
        row.setProviderNo(plan.providerNo());
        row.setDemographicNo(plan.patient());
        row.setFormNo(plan.formId());
        row.setRiskContent(plan.risks());
        row.setChecklistContent(plan.checklist());
        antenatalPlans.persist(row);
    }

    @Transactional
    public void addAnnualReviewPlan(Plan plan) {
        Date now = new Date();
        DesAnnualReviewPlan row = new DesAnnualReviewPlan();
        row.setDesDate(now);
        row.setDesTime(now);
        row.setProviderNo(plan.providerNo());
        row.setDemographicNo(plan.patient());
        row.setFormNo(plan.formId());
        row.setRiskContent(plan.risks());
        row.setChecklistContent(plan.checklist());
        annualReviewPlans.persist(row);
    }

    /**
     * One saved plan.
     *
     * @param formId    the number of the record that the planner was opened from; 0 for one that is not saved yet
     * @param risks     the ticked risks as the XML that the planner reads
     * @param checklist the ticked entries of the checklist in the same form
     */
    public record Plan(int patient, int formId, String providerNo, String risks, String checklist) {
    }
}
