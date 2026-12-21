/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

@Tag("unit")
class MessengerDemographicManagerImplUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0|''",
            "1|Test, Alex 40 years",
            "2|Test, Alex 40 years; O’Neil, Zoë 5 years",
            "3|Test, Alex 40 years; O’Neil, Zoë 5 years; Test-Lee, Kim 30 years"
    })
    void shouldSeparateOnlyAdjacentPatients_whenFormattingNamesAndAges(int count, String expected) {
        var patients = List.of(patient("Test", "Alex", "40"), patient("O’Neil", "Zoë", "5"),
                patient("Test-Lee", "Kim", "30"));
        var login = new LoggedInInfo();
        var manager = spy(new MessengerDemographicManagerImpl());
        doReturn(patients.subList(0, count)).when(manager).getAttachedDemographics(login, 42);

        assertThat(manager.getAttachedDemographicNamesAndAges(login, 42)).isEqualTo(expected);
    }

    private static Demographic patient(String lastName, String firstName, String age) {
        var patient = mock(Demographic.class);
        when(patient.getLastName()).thenReturn(lastName);
        when(patient.getFirstName()).thenReturn(firstName);
        when(patient.getAge()).thenReturn(age);
        return patient;
    }
}
