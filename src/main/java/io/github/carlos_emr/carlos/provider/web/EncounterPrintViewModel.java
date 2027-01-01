/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/providerencounterprint.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

/**
 * View model for the legacy encounter print page ({@code provider/providerencounterprint.jsp}).
 *
 * @param encounterDate       String formatted encounter date
 * @param encounterTime       String formatted encounter time
 * @param encounterReason     String normalized encounter reason derived from the subject line
 * @param name                String patient name from {@code xml_name}
 * @param phone               String patient home phone from {@code xml_hp}
 * @param address             String patient address from {@code xml_address}
 * @param dob                 String patient date of birth from {@code xml_dob}
 * @param age                 String patient age from {@code xml_age}
 * @param sex                 String patient sex from {@code xml_sex}
 * @param rosterStatus        String roster status from {@code xml_roster}
 * @param hin                 String health insurance number from {@code xml_hin}
 * @param hinVersion          String health insurance version code from {@code xml_ver}
 * @param familyDoctor        String family doctor from {@code xml_fd}
 * @param problemList         String problem list from {@code xml_Problem_List}
 * @param medication          String medication summary from {@code xml_Medication}
 * @param allergyAlert        String allergy/alert summary from {@code xml_Alert}
 * @param familySocialHistory String family/social history from {@code xml_Family_Social_History}
 * @param content             String encounter note content from {@code xml_content}
 * @param username            String recording provider username from {@code xml_username}
 * @since 2026-12-31
 */
public record EncounterPrintViewModel(
        String encounterDate,
        String encounterTime,
        String encounterReason,
        String name,
        String phone,
        String address,
        String dob,
        String age,
        String sex,
        String rosterStatus,
        String hin,
        String hinVersion,
        String familyDoctor,
        String problemList,
        String medication,
        String allergyAlert,
        String familySocialHistory,
        String content,
        String username) {
}
