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
package io.github.carlos_emr.carlos.ticklers.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.ticklers.web.TicklerQuery;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for sargable integer joins and filter predicates in {@link TicklersDaoImpl}.
 *
 * @since 2026-12-25
 */
@DisplayName("TicklersDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("tickler")
@Transactional
class TicklersDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private TicklersDao ticklersDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Date startDate;
    private Date serviceDate;
    private Date endDate;
    private Integer programId;
    private Demographic patient;
    private Tickler tickler;

    @BeforeEach
    void setUpFixtures() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 1, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        startDate = cal.getTime();
        cal.set(2026, Calendar.MARCH, 10, 12, 0, 0);
        serviceDate = cal.getTime();
        cal.set(2026, Calendar.MARCH, 31, 23, 59, 59);
        endDate = cal.getTime();

        io.github.carlos_emr.carlos.commn.model.Provider creator = new io.github.carlos_emr.carlos.commn.model.Provider();
        creator.setProviderNo("771001");
        creator.setFirstName("FAKE-Creator");
        creator.setLastName("FAKE-Clinician");
        creator.setProviderType("doctor");
        creator.setSpecialty("");
        creator.setSex("F");
        creator.setStatus("1");
        entityManager.persist(creator);

        io.github.carlos_emr.carlos.commn.model.Provider assignee = new io.github.carlos_emr.carlos.commn.model.Provider();
        assignee.setProviderNo("771002");
        assignee.setFirstName("FAKE-Assignee");
        assignee.setLastName("FAKE-Clinician");
        assignee.setProviderType("doctor");
        assignee.setSpecialty("");
        assignee.setSex("M");
        assignee.setStatus("1");
        entityManager.persist(assignee);

        io.github.carlos_emr.carlos.PMmodule.model.Program program = new io.github.carlos_emr.carlos.PMmodule.model.Program();
        program.setName("FAKE-Tickler-Program");
        program.setType(io.github.carlos_emr.carlos.PMmodule.model.Program.SERVICE_TYPE);
        program.setProgramStatus(io.github.carlos_emr.carlos.PMmodule.model.Program.PROGRAM_STATUS_ACTIVE);
        program.setMaxAllowed(10);
        program.setAgeMin(1);
        program.setAgeMax(200);
        program.setExclusiveView("no");
        entityManager.persist(program);

        patient = new Demographic();
        patient.setFirstName("FAKE-Alex");
        patient.setLastName("FAKE-Tickler");
        patient.setSex("F");
        patient.setProviderNo("771001");
        patient.setPatientStatus("AC");
        entityManager.persist(patient);
        entityManager.flush();
        programId = program.getId();

        tickler = new Tickler();
        tickler.setDemographicNo(patient.getDemographicNo());
        tickler.setProgramId(programId);
        tickler.setMessage("FAKE-Followup");
        tickler.setCreator("771001");
        tickler.setTaskAssignedTo("771002");
        tickler.setStatus(Tickler.STATUS.A);
        tickler.setPriority(Tickler.PRIORITY.Normal);
        tickler.setServiceDate(serviceDate);
        entityManager.persist(tickler);
        entityManager.flush();
    }

    private TicklerQuery baseQuery() {
        TicklerQuery query = new TicklerQuery();
        query.setStartDate(startDate);
        query.setEndDate(endDate);
        query.setStatus("A");
        query.setStart(0);
        query.setLimit(50);
        query.setSort("asc");
        return query;
    }

    @Test
    void shouldFilterByMrpWithoutCast_whenMrpsProvided() {
        TicklerQuery matching = baseQuery();
        matching.setMrps(new String[]{"771001"});
        assertThat(ticklersDao.getTicklersCount(matching)).isGreaterThanOrEqualTo(1);
        List<Tickler> results = ticklersDao.getTicklers(matching);
        assertThat(results).extracting(Tickler::getId).contains(tickler.getId());

        TicklerQuery unmatched = baseQuery();
        unmatched.setMrps(new String[]{"779999"});
        assertThat(ticklersDao.getTicklers(unmatched)).extracting(Tickler::getId).doesNotContain(tickler.getId());
    }

    @Test
    void shouldMatchCanonicalIntegerFilters_whenWithOptionEnabled() {
        TicklerQuery query = baseQuery();
        query.setWithOption("true");
        query.setProgramId(String.valueOf(programId));
        query.setDemographicNo(String.valueOf(patient.getDemographicNo()));
        query.setClient(String.valueOf(patient.getDemographicNo()));

        assertThat(ticklersDao.getTicklersCount(query)).isEqualTo(1);
        assertThat(ticklersDao.getTicklers(query))
                .extracting(Tickler::getId)
                .containsExactly(tickler.getId());
    }

    @Test
    void shouldReturnNoRows_whenIntegerFilterHasLeadingZeroPlusSignOrNonNumericText() {
        for (String invalid : List.of("0" + patient.getDemographicNo(), "+" + patient.getDemographicNo(), "not-a-number")) {
            TicklerQuery demoQuery = baseQuery();
            demoQuery.setWithOption("true");
            demoQuery.setDemographicNo(invalid);
            assertThat(ticklersDao.getTicklersCount(demoQuery)).isZero();
            assertThat(ticklersDao.getTicklers(demoQuery)).isEmpty();
        }

        TicklerQuery programQuery = baseQuery();
        programQuery.setWithOption("true");
        programQuery.setProgramId("0" + programId);
        assertThat(ticklersDao.getTicklersCount(programQuery)).isZero();

        TicklerQuery clientQuery = baseQuery();
        clientQuery.setWithOption("true");
        clientQuery.setClient("bad-client");
        assertThat(ticklersDao.getTicklers(clientQuery)).isEmpty();
    }
}
