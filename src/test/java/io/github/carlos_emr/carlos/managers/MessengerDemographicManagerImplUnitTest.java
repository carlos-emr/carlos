/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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

    /**
     * Reading a message's attached patient checks {@code _demographic} read for that patient, and
     * the refusal names {@code _demographic}: it tells an administrator which permission is missing.
     */
    @Test
    void shouldNameDemographicInTheRefusal_whenAnAttachedPatientCannotBeRead() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        MsgDemoMapDao links = mock(MsgDemoMapDao.class);
        DemographicManager demographics = mock(DemographicManager.class);
        var login = new LoggedInInfo();
        var manager = new MessengerDemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "msgDemoMapDao", links);
        ReflectionTestUtils.setField(manager, "demographicManager", demographics);
        MsgDemoMap link = new MsgDemoMap();
        link.setMessageID(42);
        link.setDemographic_no(7);
        when(security.hasPrivilege(login, "_msg", SecurityInfoManager.READ, null)).thenReturn(true);
        when(links.findByMessageId(42)).thenReturn(List.of(link));

        assertThatThrownBy(() -> manager.getAttachedDemographics(login, 42))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verify(security).hasPrivilege(login, "_demographic", SecurityInfoManager.READ, 7);
        verifyNoInteractions(demographics);
    }

    /** Pressing Link to Patient twice must not leave two links that a reader cannot tell apart. */
    @ParameterizedTest
    @CsvSource({"7, false", "8, true"})
    void shouldLinkAPatientOnce_whenTheMessageIsAlreadyLinked(int patient, boolean added) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        MsgDemoMapDao links = mock(MsgDemoMapDao.class);
        var login = new LoggedInInfo();
        var manager = new MessengerDemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "msgDemoMapDao", links);
        when(security.hasPrivilege(login, "_msg", SecurityInfoManager.WRITE, patient)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", SecurityInfoManager.READ, String.valueOf(patient)))
                .thenReturn(true);
        assertThatThrownBy(() -> manager.attachDemographicToMessage(login, 42, patient))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(links);
        when(security.isAllowedAccessToPatientRecord(login, patient)).thenReturn(true);
        MsgDemoMap existing = new MsgDemoMap();
        existing.setId(300L);
        existing.setMessageID(42);
        existing.setDemographic_no(7);
        when(links.findByMessageId(42)).thenReturn(List.of(existing));

        Long id = manager.attachDemographicToMessage(login, 42, patient);

        if (added) {
            verify(links).persist(argThat((MsgDemoMap link) -> link.getMessageID() == 42 && link.getDemographic_no() == 8));
        } else {
            verify(links, never()).persist(any());
            assertThat(id).isEqualTo(300L);
        }
    }

    private static Demographic patient(String lastName, String firstName, String age) {
        var patient = mock(Demographic.class);
        when(patient.getLastName()).thenReturn(lastName);
        when(patient.getFirstName()).thenReturn(firstName);
        when(patient.getAge()).thenReturn(age);
        return patient;
    }
}
