/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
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

import java.time.LocalDate;
import java.util.Date;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.kie.api.KieBase;

import io.github.carlos_emr.carlos.drools.DroolsCompilationException;
import io.github.carlos_emr.carlos.drools.DroolsHelper;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("drools")
@Tag("prevention")
class DtapIpvPreventionRulesDroolsUnitTest {
    private static final String TYPE = "DTaP-IPV";
    private static KieBase rules;

    @BeforeAll
    static void loadRules() throws DroolsCompilationException {
        rules = DroolsHelper.loadFromUrl(DtapIpvPreventionRulesDroolsUnitTest.class
                .getResource("/oscar/prevention/prevention.drl"));
    }

    @ParameterizedTest
    // No teen (14-16 year) case: the teen dose is the Tdap, not a DTaP-IPV (#5048, see TdPreventionRulesDroolsUnitTest).
    @CsvSource({"6,1,Second", "9,2,Third", "22,3,Fourth", "60,4,Fifth"})
    void shouldDeferUntilFollowUpAndShowOneCorrectDose_whenNextDateIsSetOrAbsent(
            int ageMonths, int completed, String ordinal) {
        var today = LocalDate.now();
        var deferred = check(today, ageMonths, completed, java.sql.Date.valueOf(today.plusMonths(1)));
        assertThat(deferred.getWarningMsgs().get(TYPE)).isNull();
        String expected = "Needs " + ordinal + " DTaP-IPV /HIB";
        var scheduled = check(today, ageMonths, completed, null);
        var overdue = check(today, ageMonths, completed, java.sql.Date.valueOf(today.minusDays(1)));
        for (var history : java.util.List.of(scheduled, overdue)) {
            assertThat(history.getWarningMsgs().get(TYPE)).isEqualTo(expected);
            assertThat(history.getWarnings()).filteredOn(message -> message.contains(TYPE)).containsExactly(expected);
        }
    }

    @Test
    void shouldApplyAgeWindow_whenNoExplicitFollowUpOverridesIt() {
        assertThat(check(LocalDate.now(), 96, 2, null).getWarningMsgs().get(TYPE)).isNull();
    }

    private static Prevention check(LocalDate today, int ageMonths, int completed, Date next) {
        LocalDate birth = today.minusMonths(ageMonths).minusDays(1);
        var history = new Prevention("F", java.sql.Date.valueOf(birth));
        int[] doseMonths = {2, 4, 6, 18};
        for (int index = 0; index < completed; index++) {
            Date given = java.sql.Date.valueOf(birth.plusMonths(doseMonths[index]));
            history.addPreventionItem(new PreventionItem(TYPE, given, "0", index == completed - 1 ? next : null));
        }
        var session = rules.newKieSession();
        try {
            session.insert(history);
            session.fireAllRules();
            return history;
        } finally {
            session.dispose();
        }
    }
}
