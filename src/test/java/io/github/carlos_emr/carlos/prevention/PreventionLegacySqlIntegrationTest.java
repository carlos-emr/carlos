/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prevention;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.report.ClinicalReports.SQLDenominator;
import io.github.carlos_emr.carlos.report.ClinicalReports.SQLNumerator;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.CommittedReportFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;

/** Legacy SQL reads of native partial dates use the same storage anchors as the merge base. */
@Tag("integration")
@Tag("prevention")
@Isolated("PreventionData retains a static DAO reference")
class PreventionLegacySqlIntegrationTest extends CarlosTestBase {
    private static final int PATIENT = 974231;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("preventionDao") private PreventionDao preventions;
    @Autowired private PartialDateDao dates;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;
    private Object originalPreventions;
    private final Prevention prevention = new Prevention();
    private PartialDate date;

    @BeforeEach
    void populateNativeYearOnlyHistory() {
        prevention.setDemographicId(PATIENT);
        prevention.setPreventionType("Flu");
        prevention.setPreventionDate(Date.valueOf("2019-01-01"));
        prevention.setProviderNo("999998");
        prevention.setCreatorProviderNo("999998");
        preventions.persist(prevention);
        date = new PartialDate(4, prevention.getId(), 7, "YYYY");
        dates.persist(date);
        entityManager.flush();
        originalPreventions = ReflectionTestUtils.getField(PreventionData.class, "preventionDao");
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", preventions);
    }

    @AfterEach
    void restoreStaticDao() {
        ReflectionTestUtils.setField(PreventionData.class, "preventionDao", originalPreventions);
    }

    @Test
    void shouldReturnAutofillValues_whenNativeHistoryHasYearOnlyMetadata() {
        var query = new ParameterizedSql(
                "select prevention_date as date_value from preventions where demographic_no=?", List.of(PATIENT));
        assertThat(EFormUtil.getValuesOrNull(List.of("date_value"), query, PATIENT)).singleElement()
                .asString().startsWith("2019-01-01");
    }

    @Test
    void shouldEvaluateClinicalNumeratorAndDenominator_withNativeYearOnlyHistory() {
        CommittedReportFixtures.verify(entityManager, this::verifyClinicalReport, date, prevention);
    }

    private void verifyClinicalReport() {
        var numerator = new SQLNumerator();
        numerator.setSQL("select id from preventions where demographic_no=${demographic_no} and prevention_date >= '2018-01-01'");
        assertThat(numerator.evaluate(null, Integer.toString(PATIENT))).isTrue();
        var denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from preventions where demographic_no=974231");
        assertThat(denominator.getDenominatorList()).containsExactly(Integer.toString(PATIENT));
    }

}
