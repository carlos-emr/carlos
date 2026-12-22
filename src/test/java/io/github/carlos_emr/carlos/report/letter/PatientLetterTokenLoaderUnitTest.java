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
package io.github.carlos_emr.carlos.report.letter;

import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.eform.APExecute;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PatientLetterTokenLoader}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTokenLoader")
@Tag("unit")
@Tag("report")
class PatientLetterTokenLoaderUnitTest {

    private MockedStatic<EFormLoader> eFormLoaderMock;
    private MockedConstruction<APExecute> apExecuteMock;

    @AfterEach
    void tearDown() {
        if (apExecuteMock != null) {
            apExecuteMock.close();
        }
        if (eFormLoaderMock != null) {
            eFormLoaderMock.close();
        }
    }

    @Test
    void shouldLeaveOutJsonOutputTokens_forKnownTokens() {
        EFormLoader loader = mock(EFormLoader.class);
        when(loader.getNames()).thenReturn(List.of("patient_nameF", "risk_factors_json", "today", "today"));

        DatabaseAP nameAp = new DatabaseAP("patient_nameF", "SELECT ...", "${first_name}");
        DatabaseAP jsonAp = new DatabaseAP("risk_factors_json", "SELECT ...", "${risk}");
        jsonAp.setApJsonOutput(true);
        DatabaseAP todayAp = new DatabaseAP("today", "", "");

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(loader);
        eFormLoaderMock.when(() -> EFormLoader.getAP("patient_nameF")).thenReturn(nameAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("risk_factors_json")).thenReturn(jsonAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("today")).thenReturn(todayAp);

        assertThat(new PatientLetterTokenLoader().knownTokens())
                .containsExactly("patient_nameF", "today");
    }

    @Test
    void shouldExcludeNonDemographicSqlTokens_fromKnownTokens() {
        EFormLoader loader = mock(EFormLoader.class);
        when(loader.getNames()).thenReturn(List.of(
                "patient_nameF",
                "provider_name",
                "appt_time",
                "broken_param",
                "today"));

        DatabaseAP demoAp = new DatabaseAP("patient_nameF", "SELECT first_name FROM demographic WHERE demographic_no=${demographic}", "${first_name}");
        DatabaseAP providerAp = new DatabaseAP("provider_name", "SELECT last_name FROM provider WHERE provider_no=${provider}", "${last_name}");
        DatabaseAP apptAp = new DatabaseAP("appt_time", "SELECT start_time FROM appointment WHERE appointment_no=${appt_no}", "${start_time}");
        DatabaseAP brokenAp = new DatabaseAP("broken_param", "SELECT first_name FROM demographic WHERE demographic_no=${demographic", "${first_name}");
        DatabaseAP todayAp = new DatabaseAP("today", "", "");

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(loader);
        eFormLoaderMock.when(() -> EFormLoader.getAP("patient_nameF")).thenReturn(demoAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("provider_name")).thenReturn(providerAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("appt_time")).thenReturn(apptAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("broken_param")).thenReturn(brokenAp);
        eFormLoaderMock.when(() -> EFormLoader.getAP("today")).thenReturn(todayAp);

        assertThat(new PatientLetterTokenLoader().knownTokens())
                .containsExactly("patient_nameF", "today");
    }

    @Test
    void shouldAskOncePerDistinctToken_forOnePatient() {
        apExecuteMock = mockConstruction(APExecute.class, (mock, context) -> {
            when(mock.execute("patient_nameF", "42")).thenReturn("FAKE-Jane");
            when(mock.execute("next_appt_date", "42")).thenReturn(null);
        });

        Map<String, String> values = new PatientLetterTokenLoader().load(
                List.of("patient_nameF", "next_appt_date", "patient_nameF"), "42");

        assertThat(values)
                .containsEntry("patient_nameF", "FAKE-Jane")
                .containsEntry("next_appt_date", "");
        assertThat(apExecuteMock.constructed()).hasSize(1);
        APExecute executor = apExecuteMock.constructed().get(0);
        verify(executor, times(1)).execute("patient_nameF", "42");
        verify(executor, times(1)).execute("next_appt_date", "42");
        verifyNoMoreInteractions(executor);
    }

    @Test
    void shouldRejectNonNumericDemographicNo_beforeLoadingTokens() {
        apExecuteMock = mockConstruction(APExecute.class);
        PatientLetterTokenLoader loader = new PatientLetterTokenLoader();

        assertThatThrownBy(() -> loader.load(List.of("today"), "../42"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(apExecuteMock.constructed()).isEmpty();
    }
}
