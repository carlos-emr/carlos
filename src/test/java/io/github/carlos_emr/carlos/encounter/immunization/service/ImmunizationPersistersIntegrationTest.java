/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.service;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister.Outcome;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetGrid.Row;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** FAKE sets of the clinic and their copies in the schedules of FAKE patients, in the database. */
@Tag("integration")
@Tag("prevention")
@Transactional
class ImmunizationPersistersIntegrationTest extends CarlosTestBase {

    private static final String AUTHOR = "999998";
    private static final ImmunizationSetGrid GRID = new ImmunizationSetGrid(List.of("2 mo"),
            List.of(new Row("FAKE vaccine", List.of(1))));

    @Autowired
    private ImmunizationSetPersister setPersister;
    @Autowired
    private ImmunizationSchedulePersister schedulePersister;
    @Autowired
    private ConfigImmunizationDao sets;
    @Autowired
    private ImmunizationsDao schedules;
    @Autowired
    private DemographicDao patients;
    @Autowired
    private PlatformTransactionManager transactions;

    private ConfigImmunization create(String name) {
        setPersister.create(name, AUTHOR, GRID);
        return sets.findByArchived(0, true).stream().filter(set -> name.equals(set.getName())).findFirst().orElseThrow();
    }

    private int patient(String lastName) {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName(lastName);
        patient.setSex("F");
        patient.setProviderNo(AUTHOR);
        patient.setHcType("ON");
        patient.setPatientStatus("AC");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patients.save(patient);
        hibernateTemplate.flush();
        return patient.getDemographicNo();
    }

    private Immunizations current(int patient) {
        return schedules.findCurrentByDemographicNo(patient).getFirst();
    }

    @Test
    void shouldStoreTheSet_withItsAuthorAndDate() {
        ConfigImmunization set = create("FAKE IT set");

        assertThat(set.getProviderNo()).isEqualTo(AUTHOR);
        assertThat(set.getCreateDate()).isNotNull();
        assertThat(set.getXmlDoc()).contains("<immunizationSet", "name=\"FAKE IT set\"", "<cell index=\"1\"/>");
    }

    @Test
    void shouldTakeSetsOutOfUseAndBack_byTheirNumbers() {
        int id = create("FAKE IT set").getId();

        setPersister.setDeleted(List.of(id, Integer.MAX_VALUE), true);
        assertThat(sets.findByArchived(2, true)).extracting(ConfigImmunization::getId).contains(id);
        assertThat(sets.findByArchived(0, true)).extracting(ConfigImmunization::getId).doesNotContain(id);

        setPersister.setDeleted(List.of(id), false);
        assertThat(sets.findByArchived(0, true)).extracting(ConfigImmunization::getId).contains(id);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDeleteNone_whenOneOfTheSetsCannotBeRead() {
        TransactionTemplate committed = new TransactionTemplate(transactions);
        int id = committed.execute(status -> create("FAKE IT kept set").getId());
        try {
            assertThatThrownBy(() -> setPersister.setDeleted(Arrays.asList(id, null), true))
                    .isInstanceOf(RuntimeException.class);
            assertThat(committed.<Integer>execute(status -> sets.find(id).getArchived())).isZero();
        } finally {
            committed.executeWithoutResult(status -> sets.remove(id));
        }
    }

    @Test
    void shouldKeepEveryVersion_ofTheSchedule() {
        int patient = patient("ScheduleVersions");
        int other = patient("ScheduleOther");
        int set = create("FAKE IT set").getId();
        assertThat(schedulePersister.addSets(patient, AUTHOR, List.of(set))).isEqualTo(Outcome.STORED);
        Immunizations first = current(patient);

        assertThat(schedulePersister.save(patient, AUTHOR, first.getId(), Map.of("tdSet0_Row0_Col1_lot", "FAKE-LOT")::get))
                .isEqualTo(Outcome.STORED);
        Immunizations second = current(patient);
        assertThat(schedulePersister.markSet(patient, AUTHOR, second.getId(), 0, true)).isEqualTo(Outcome.STORED);

        assertThat(first.getImmunizations()).contains("name=\"FAKE IT set\"").doesNotContain("FAKE-LOT", "deleted");
        assertThat(second.getImmunizations()).contains("FAKE-LOT").doesNotContain("deleted");
        assertThat(current(patient).getImmunizations()).contains("FAKE-LOT", "status=\"deleted\"");
        assertThat(current(patient).getProviderNo()).isEqualTo(AUTHOR);
        assertThat(schedules.findCurrentByDemographicNo(patient)).hasSize(1);
        assertThat(schedules.findCurrentByDemographicNo(other)).isEmpty();
    }

    @Test
    void shouldKeepTheNewerVersion_whenTheUserHasSeenAnOlderOne() {
        int patient = patient("ScheduleStale");
        int set = create("FAKE IT set").getId();
        schedulePersister.addSets(patient, AUTHOR, List.of(set));
        int seen = current(patient).getId();
        schedulePersister.addSets(patient, AUTHOR, List.of(set));
        Immunizations newer = current(patient);

        assertThat(schedulePersister.save(patient, AUTHOR, seen, name -> "FAKE stale")).isEqualTo(Outcome.CHANGED_MEANWHILE);
        assertThat(schedulePersister.markSet(patient, AUTHOR, seen, 0, true)).isEqualTo(Outcome.CHANGED_MEANWHILE);

        assertThat(current(patient).getId()).isEqualTo(newer.getId());
        assertThat(current(patient).getImmunizations()).doesNotContain("FAKE stale", "deleted");
    }
}
