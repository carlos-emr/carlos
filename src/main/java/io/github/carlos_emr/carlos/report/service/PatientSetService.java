/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.service;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The patient sets: lists of patients under a name, which a user keeps to run a report or an export for them.
 *
 * <p>A patient who is taken out of a set stays stored as a former member. A patient who may not take part in a study is
 * marked as not eligible and stays in the set.</p>
 */
@Service
public class PatientSetService {

    /** The value of {@link DemographicSets#getEligibility()} for a patient who is not eligible. */
    private static final String NOT_ELIGIBLE = "1";

    /** The length of the column for the name. */
    private static final int MAX_NAME_LENGTH = 20;

    private final DemographicSetsDao sets;
    private final DemographicManager patients;

    public PatientSetService(DemographicSetsDao sets, DemographicManager patients) {
        this.sets = sets;
        this.patients = patients;
    }

    /**
     * A patient in a set.
     *
     * @param patient {@code null} if the record of the patient no longer exists
     */
    public record Member(Integer demographicNo, boolean eligible, Demographic patient) { }

    /** Whether a set can have this name. */
    public static boolean isName(String setName) {
        return StringUtils.isNotBlank(setName) && setName.length() <= MAX_NAME_LENGTH;
    }

    /** The names of all sets. */
    public List<String> names() {
        return sets.findSetNames();
    }

    /** The names of the sets that a patient is in now. */
    public List<String> namesFor(Integer demographicNo) {
        return sets.findSetNamesByDemographicNo(demographicNo);
    }

    /**
     * The patients who are in the set now, with their records.
     *
     * @throws RuntimeException if the user may not read one of the records
     */
    public List<Member> members(LoggedInInfo user, String setName) {
        return sets.findBySetName(setName).stream()
                .map(member -> new Member(member.getDemographicNo(), !NOT_ELIGIBLE.equals(member.getEligibility()),
                        patients.getDemographic(user, String.valueOf(member.getDemographicNo()))))
                .toList();
    }

    /**
     * Puts the patients into the set, which exists from its first member on. A patient who is in it already stays as is.
     * <p>Two users can save the same patients at once. The DAO locks them part by part and has to see after each wait
     * whom the other user has stored: a transaction that repeats its first reading would store them twice.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void add(String setName, List<Integer> demographicNos) {
        sets.addActiveMembers(setName, demographicNos);
    }

    @Transactional
    public void markNotEligible(String setName, List<Integer> demographicNos) {
        sets.markNotEligible(setName, demographicNos);
    }

    @Transactional
    public void remove(String setName, List<Integer> demographicNos) {
        sets.archiveMembers(setName, demographicNos);
    }
}
