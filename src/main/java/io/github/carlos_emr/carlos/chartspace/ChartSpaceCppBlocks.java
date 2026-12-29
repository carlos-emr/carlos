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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The ChartSpace history boxes (#4349), one {@link CppNoteBlockLoader} bean per CPP issue. Each
 * checks its issue as the legacy box does ({@code CaseManagementViewController.canReadIssueCode}), which
 * adds the section's {@code _newCasemgmt.*} read for Medical History, Family History, Other Meds and
 * Risk Factors. The block ids are stored in layouts, so they must never change once released.
 *
 * @since 2026-12-03
 */
@Configuration
public class ChartSpaceCppBlocks {

    public static final String SOCIAL_HISTORY = "socialHistory";
    public static final String MEDICAL_HISTORY = "medicalHistory";
    public static final String CONCERNS = "concerns";
    public static final String REMINDERS = "reminders";
    public static final String FAMILY_HISTORY = "familyHistory";
    public static final String OTHER_MEDS = "otherMeds";
    public static final String RISK_FACTORS = "riskFactors";

    private static CppNoteBlockLoader box(String blockId, String issueCode, SecurityInfoManager security,
                                          CaseManagementManager notes) {
        return new CppNoteBlockLoader(blockId, issueCode, notes, ChartSpaceRoleChecks.legacy(security));
    }

    /** The role checks of the legacy eChart, which the chart's other boxes share. */
    @Bean
    public ChartSpaceRoleChecks chartSpaceRoleChecks(SecurityInfoManager security) {
        return ChartSpaceRoleChecks.legacy(security);
    }

    @Bean
    public ChartSpaceBlockLoader socialHistoryBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(SOCIAL_HISTORY, "SocHistory", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader medicalHistoryBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(MEDICAL_HISTORY, "MedHistory", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader concernsBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(CONCERNS, "Concerns", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader remindersBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(REMINDERS, "Reminders", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader familyHistoryBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(FAMILY_HISTORY, "FamHistory", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader otherMedsBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(OTHER_MEDS, "OMeds", security, notes);
    }

    @Bean
    public ChartSpaceBlockLoader riskFactorsBlock(SecurityInfoManager security, CaseManagementManager notes) {
        return box(RISK_FACTORS, "RiskFactors", security, notes);
    }
}
