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

import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.sql.Date;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
class PreventionPrecisionRulesUnitTest {
    @Test
    void shouldCountOnlyRecordedDoses_whenHistoryIsBuiltFromStatusStrings() {
        Date date = Date.valueOf("2025-01-01");
        for (String status : new String[] {null, "", " ", "-1", "4"}) {
            var item = new PreventionItem("Td", date, "0", null, status);
            assertThat(item.isPerformed()).isFalse();
            assertThat(item.getRefusedStatus()).isEqualTo(-1);
        }
        for (int status = 0; status <= 3; status++) {
            var item = new PreventionItem("Td", date, "0", null, String.valueOf(status));
            assertThat(item.getRefusedStatus()).isEqualTo(status);
            assertThat(item.isPerformed()).isEqualTo(status == 0 || status == 3);
        }
    }

    @Test
    void shouldExcludeUnknownOutcomes_whenCountingNativePreventionHistory() {
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        for (Character status : new Character[] {null, ' ', '4', '?'}) {
            var record = new io.github.carlos_emr.carlos.commn.model.Prevention();
            record.setPreventionType("Td");
            record.setPreventionDate(Date.valueOf("2025-01-01"));
            org.springframework.test.util.ReflectionTestUtils.setField(record, "refused", status);
            history.addPreventionItem(new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null)));
        }
        assertThat(history.getNumberOfPreventionType("Td")).isZero();
        assertThat(history.getLastPreventionDate("Td")).isNull();
    }

    @Test
    void shouldOnlyCountAnsweredAssessments_whenSmokingStatusIsMissing() {
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        var record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        record.setPreventionType("Smoking");
        record.setIneligible(true); // Previous smoker
        record.setPreventionDate(Date.valueOf("2024-01-01"));
        history.addPreventionItem(new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null)));
        record.setPreventionDate(Date.valueOf("2025-01-01"));
        org.springframework.test.util.ReflectionTestUtils.setField(record, "refused", null);
        history.addPreventionItem(new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), null)));

        assertThat(history.getNumberOfPreventionType("Smoking")).isEqualTo(1);
        assertThat(history.getLastPreventionDate("Smoking")).isEqualTo(Date.valueOf("2024-01-01"));
    }

    @Test
    void shouldEvaluateDrools_forNativeYearOnlyPrevention() throws Exception {
        var record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        record.setPreventionType("Td");
        record.setPreventionDate(Date.valueOf("2019-01-01"));
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        history.addPreventionItem(new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), "YYYY")));
        var base = org.mockito.Mockito.mock(org.kie.api.KieBase.class);
        var session = org.mockito.Mockito.mock(org.kie.api.runtime.KieSession.class);
        org.mockito.Mockito.when(base.newKieSession()).thenReturn(session);
        var rules = new PreventionDSImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(rules, "kieBase", base);
        rules.getMessages(history);
        org.mockito.Mockito.verify(session).fireAllRules();
        org.mockito.Mockito.verify(session).dispose();
        assertThat(history.getLastPreventionDate("Td")).isEqualTo(Date.valueOf("2019-01-01"));
        assertThat(history.isDateReviewRequired()).isFalse();
    }

    @Test
    void shouldRequireReview_whenHistoricalIntervalsOverlap() throws Exception {
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        history.addPreventionItem(item("2019-01-01", "YYYY"));
        history.addPreventionItem(item("2019-05-01", "YYYY-MM"));
        assertThat(history.getPreventionData("Td")).hasSize(2);
        assertThat(history.isDateReviewRequired()).isTrue();
        assertThat(history.getLastPreventionDate("Td")).isNull();
        assertThat(history.getHowManyDaysSinceLast("Td")).isEqualTo(-1);
        assertThat(history.getHowManyMonthsSinceLast("Td")).isEqualTo(-1);
        assertThat(history.getAgeInMonthsLastPreventionTypeGiven("Td")).isEqualTo(-1);
        assertThatThrownBy(() -> history.isLastPreventionWithinRange("Td", "2019-01-01", "2019-06-01"))
                .isInstanceOf(PreventionDatePrecisionException.class);
        assertThatThrownBy(() -> history.isPassedNextDate("Td"))
                .isInstanceOf(PreventionDatePrecisionException.class);
        assertThatThrownBy(() -> history.isPreventionNever("Td"))
                .isInstanceOf(PreventionDatePrecisionException.class);
        new PreventionDSImpl().getMessages(history);
        assertThat(history.getWarningMsgs()).containsKey("Td");
        assertThat(history.getWarnings()).singleElement().asString().contains("review history");
    }

    @Test
    void shouldRetainHistory_whenTimingIsUnknown() throws Exception {
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        history.addPreventionItem(item(null, null));
        new PreventionDSImpl().getMessages(history);
        assertThat(history.getPreventionData("Td")).hasSize(1);
        assertThat(history.getLastPreventionDate("Td")).isNull();
        assertThat(history.getWarningMsgs()).containsKey("Td");
    }

    @Test
    void shouldPreserveExactRules_whenJanuaryFirstHasNoPartialMetadata() {
        var history = new Prevention("F", Date.valueOf("2000-01-01"));
        history.addPreventionItem(item("2019-01-01", null));
        assertThat(history.isDateReviewRequired()).isFalse();
        assertThat(history.getLastPreventionDate("Td")).isEqualTo(Date.valueOf("2019-01-01"));
    }

    private static PreventionItem item(String day, String format) {
        var record = new io.github.carlos_emr.carlos.commn.model.Prevention();
        var provenance = new io.github.carlos_emr.carlos.commn.model.PreventionExt();
        provenance.setKeyval("cdsDatePrecision");
        record.addPreventionExt(provenance);
        record.setPreventionType("Td");
        record.setPreventionDate(day == null ? null : Date.valueOf(day));
        return new PreventionItem(record, PreventionDateDTO.from(record.getPreventionDate(), format));
    }
}
