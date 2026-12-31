/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;

/**
 * Two users change the members of a set at the same time: each change stays. H2 has no snapshot like the one of
 * MariaDB, so the members are loaded first and then changed behind the persistence context.
 */
@Tag("integration")
@Tag("update")
@DisplayName("Changes to the members of a patient set")
@Transactional
class PatientSetServiceIntegrationTest extends CarlosTestBase {

    private static final String SET = "FAKE recall";

    @Autowired
    private DemographicSetsDao sets;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private PatientSetService service;

    @BeforeEach
    void storeTheMembers() {
        service = new PatientSetService(sets, mock(DemographicManager.class));
        member(SET, 41);
        member(SET, 42);
        member("FAKE other set", 41);
        entityManager.flush();
    }

    @Test
    void shouldKeepAPatientOutOfTheSet_whenSomebodyElseMarksTheMembers() {
        aColleague("archive");

        service.markNotEligible(SET, List.of(41));

        assertThat(stored()).containsExactlyInAnyOrder(tuple(SET, 41, "1", "1"), tuple(SET, 42, "0", null),
                tuple("FAKE other set", 41, "0", null));
    }

    @Test
    void shouldKeepTheMark_whenSomebodyElseTakesTheMembersOut() {
        aColleague("eligibility");

        service.remove(SET, List.of(41, 42));

        assertThat(stored()).containsExactlyInAnyOrder(tuple(SET, 41, "1", "1"), tuple(SET, 42, "1", null),
                tuple("FAKE other set", 41, "0", null));
    }

    private void aColleague(String column) {
        entityManager.createQuery("update DemographicSets x set x." + column
                + " = '1' where x.name = :name and x.demographicNo = 41").setParameter("name", SET).executeUpdate();
    }

    private List<org.assertj.core.groups.Tuple> stored() {
        entityManager.flush();
        entityManager.clear();
        return entityManager.createQuery("select x from DemographicSets x where x.name like 'FAKE %'", DemographicSets.class)
                .getResultList().stream()
                .map(row -> tuple(row.getName(), row.getDemographicNo(), row.getArchive(), row.getEligibility())).toList();
    }

    private void member(String name, int demographicNo) {
        DemographicSets member = new DemographicSets();
        member.setName(name);
        member.setDemographicNo(demographicNo);
        member.setArchive("0");
        sets.persist(member);
    }
}
