/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.ClinicalReports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;
import java.util.Hashtable;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.CommittedReportFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Runs shipped {@code ClinicalReports.xml} queries, which quote their placeholders, against the test
 * database through the production query path. Before #6942 the quoted placeholder became the text
 * {@code '?'} and these reports counted no patient at all.
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("report")
@DisplayName("Shipped clinical report queries against the database")
class ClinicalReportShippedSqlIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "999997";

    @Autowired
    private DemographicDao demographicDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @DisplayName("should count the patient who has an A1C, and not one who has none")
    void shouldCountThePatient_whenTheShippedNumeratorQuotesThePlaceholder() {
        var withA1c = patient("FAKE-WITHA1C", PROVIDER);
        var without = patient("FAKE-WITHOUTA1C", PROVIDER);
        var a1c = measurement(withA1c.getId(), "A1C", "7.1");
        var bp = measurement(without.getId(), "BP", "120/80");

        CommittedReportFixtures.verify(entityManager, () -> {
            Numerator hasA1c = ClinicalReportManager.getInstance().getNumeratorById("omd1");
            assertThat(hasA1c).isInstanceOf(SQLNumerator.class);
            assertThat(hasA1c.evaluate(null, withA1c.getId().toString())).isTrue();
            assertThat(hasA1c.evaluate(null, without.getId().toString())).isFalse();
        }, a1c, bp, withA1c, without);
    }

    @Test
    @DisplayName("should list the provider's active patients, and not another provider's")
    void shouldListTheProvidersPatients_whenTheShippedDenominatorQuotesThePlaceholder() {
        var mine = patient("FAKE-MINE", PROVIDER);
        var theirs = patient("FAKE-THEIRS", OTHER_PROVIDER);

        CommittedReportFixtures.verify(entityManager, () -> {
            Denominator byPractice = ClinicalReportManager.getInstance().getDenominatorById("ActPatbyP");
            Hashtable<String, String> values = new Hashtable<>();
            values.put("provider_no", PROVIDER);
            byPractice.setReplaceableValues(values);

            assertThat(byPractice.getDenominatorList())
                    .contains(mine.getId().toString())
                    .doesNotContain(theirs.getId().toString());
        }, mine, theirs);
    }

    private Demographic patient(String lastName, String provider) {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setLastName(lastName);
        patient.setPrefName(""); // The published MariaDB schema requires a non-null preferred name.
        patient.setHcType("ON");
        patient.setPatientStatus("AC");
        patient.setProviderNo(provider);
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        patient.setSex("F");
        demographicDao.save(patient);
        return patient;
    }

    private Measurement measurement(int patient, String type, String value) {
        Measurement measurement = new Measurement();
        measurement.setDemographicId(patient);
        measurement.setType(type);
        measurement.setDataField(value);
        measurement.setDateObserved(new Date(1_772_000_000_000L));
        measurement.setProviderNo(PROVIDER);
        measurement.setMeasuringInstruction("");
        measurement.setComments("");
        entityManager.persist(measurement);
        return measurement;
    }
}
