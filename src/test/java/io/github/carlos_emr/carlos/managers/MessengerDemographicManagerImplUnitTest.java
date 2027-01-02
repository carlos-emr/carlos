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
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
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

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void shouldUnlinkAllMessagesOrNone_whenOneCannotBeUnlinked(boolean failing) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        MsgDemoMapDao links = mock(MsgDemoMapDao.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus transaction = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(transaction);
        var login = new LoggedInInfo();
        when(security.hasPrivilege(login, "_msg", SecurityInfoManager.WRITE, null)).thenReturn(true);
        var manager = new MessengerDemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "msgDemoMapDao", links);
        var factory = new ProxyFactory(manager);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        var proxy = (MessengerDemographicManager) factory.getProxy();
        if (failing) {
            doThrow(new IllegalStateException("FAKE")).when(links).remove(43, 7);

            assertThatThrownBy(() -> proxy.detachDemographicFromMessages(login, List.of(42, 43), 7))
                    .isInstanceOf(IllegalStateException.class);

            verify(transactions).rollback(transaction);
            verify(transactions, never()).commit(any());
        } else {
            proxy.detachDemographicFromMessages(login, List.of(42, 43), 7);

            verify(transactions).commit(transaction);
        }
        verify(transactions).getTransaction(any());
        verify(links).remove(42, 7);
        verify(links).remove(43, 7);
    }

    @Test
    void shouldUnlinkNothing_withoutTheRightToWrite() {
        MsgDemoMapDao links = mock(MsgDemoMapDao.class);
        var manager = new MessengerDemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", mock(SecurityInfoManager.class));
        ReflectionTestUtils.setField(manager, "msgDemoMapDao", links);

        assertThatThrownBy(() -> manager.detachDemographicFromMessages(new LoggedInInfo(), List.of(42), 7))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_msg)");

        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void shouldAttachAllPatientsOrNone_whenOneCannotBeAttached(boolean failing) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        MsgDemoMapDao links = mock(MsgDemoMapDao.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus transaction = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(transaction);
        var login = new LoggedInInfo();
        when(security.hasPrivilege(login, "_msg", SecurityInfoManager.WRITE, 7)).thenReturn(true);
        when(security.hasPrivilege(login, "_msg", SecurityInfoManager.WRITE, 8)).thenReturn(true);
        var manager = new MessengerDemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "msgDemoMapDao", links);
        var factory = new ProxyFactory(manager);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        var proxy = (MessengerDemographicManager) factory.getProxy();
        if (failing) {
            doThrow(new IllegalStateException("FAKE")).when(links)
                    .persist(argThat((MsgDemoMap link) -> link.getDemographic_no() == 8));

            assertThatThrownBy(() -> proxy.attachDemographicToMessage(login, 42, new Integer[]{7, 8}))
                    .isInstanceOf(IllegalStateException.class);

            verify(transactions).rollback(transaction);
            verify(transactions, never()).commit(any());
        } else {
            proxy.attachDemographicToMessage(login, 42, new Integer[]{7, 8});

            verify(transactions).commit(transaction);
        }
        verify(transactions).getTransaction(any());
    }

    private static Demographic patient(String lastName, String firstName, String age) {
        var patient = mock(Demographic.class);
        when(patient.getLastName()).thenReturn(lastName);
        when(patient.getFirstName()).thenReturn(firstName);
        when(patient.getAge()).thenReturn(age);
        return patient;
    }
}
