// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.springframework.transaction.PlatformTransactionManager;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.ConcurrentModificationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests for {@link SpecialistContactEditPersister}.
 *
 * <p>Extends {@link CarlosUnitTestBase} because {@code mockStatic(DemographicContactCreator.class)}
 * initializes that class, and its static initializer resolves two collaborators through
 * {@code SpringUtils.getBean}. Without the mocked registry the outcome depends on test order: run
 * before any Spring-context test in the same Surefire fork, the initializer throws, the class stays
 * unusable for the rest of that JVM, and {@code SpecialistContactEditPersisterIntegrationTest} fails
 * with it. These tests stub every static call they make, so plain mocks suffice.
 *
 * @since 2026-11-18
 */
@Tag("unit")
class SpecialistContactEditPersisterUnitTest extends CarlosUnitTestBase {

    @BeforeEach
    void registerContactCreatorCollaborators() {
        createAndRegisterMock(ProfessionalSpecialistDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
    }

    @Test
    void shouldRejectStaleForm_withoutReplacingTheNewerAddress() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        var persister = new SpecialistContactEditPersister(security, mock(ProfessionalSpecialistDao.class),
                mock(PhoneOriginalDao.class), mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", "w", (String) null)).thenReturn(true);
        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(12);
        ProfessionalSpecialist current = new ProfessionalSpecialist();
        current.setStreetAddress("Original");
        String oldVersion = SpecialistContactEditVersion.of(current);
        current.setStreetAddress("Newer saved address");
        when(em.find(ProfessionalSpecialist.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(current);
        assertThatThrownBy(() -> persister.update(info, submitted, oldVersion))
                .isInstanceOf(ConcurrentModificationException.class);
        assertThat(current.getStreetAddress()).isEqualTo("Newer saved address");
        verify(em, never()).flush();
    }

    @Test
    void shouldThrowSecurityException_whenCallerLacksDemographicWritePrivilege() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        var persister = new SpecialistContactEditPersister(security, mock(ProfessionalSpecialistDao.class),
                mock(PhoneOriginalDao.class), mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)).thenReturn(false);

        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(12);

        assertThatThrownBy(() -> persister.update(info, submitted, "any-version"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(em);
    }

    @Test
    void shouldThrowConcurrentModificationException_whenSpecialistNotFound() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        var persister = new SpecialistContactEditPersister(security, mock(ProfessionalSpecialistDao.class),
                mock(PhoneOriginalDao.class), mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)).thenReturn(true);
        when(em.find(ProfessionalSpecialist.class, 99, LockModeType.PESSIMISTIC_WRITE)).thenReturn(null);

        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(99);

        assertThatThrownBy(() -> persister.update(info, submitted, "v1"))
                .isInstanceOf(ConcurrentModificationException.class);
        verify(em, never()).flush();
    }

    @Test
    void shouldThrowConcurrentModificationException_whenExpectedVersionIsNull() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        var persister = new SpecialistContactEditPersister(security, mock(ProfessionalSpecialistDao.class),
                mock(PhoneOriginalDao.class), mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)).thenReturn(true);
        ProfessionalSpecialist current = new ProfessionalSpecialist();
        current.setStreetAddress("Original");
        when(em.find(ProfessionalSpecialist.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(current);

        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(12);

        assertThatThrownBy(() -> persister.update(info, submitted, null))
                .isInstanceOf(ConcurrentModificationException.class);
        verify(em, never()).flush();
    }

    @Test
    void shouldRejectInvalidEditedAddress_beforeConvertingOrFlushing() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        var persister = new SpecialistContactEditPersister(security, mock(ProfessionalSpecialistDao.class),
                mock(PhoneOriginalDao.class), mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)).thenReturn(true);
        ProfessionalSpecialist current = new ProfessionalSpecialist();
        current.setStreetAddress("100 King St, Toronto, M5V 1A1, ON, CA, ");
        String version = SpecialistContactEditVersion.of(current);
        when(em.find(ProfessionalSpecialist.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(current);

        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(12);
        submitted.setAddress("100 King St, Unit 5");
        submitted.setCity("Toronto");

        try (MockedStatic<DemographicContactCreator> creator = mockStatic(DemographicContactCreator.class)) {
            assertThatThrownBy(() -> persister.update(info, submitted, version))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("commas");
            creator.verifyNoInteractions();
        }
        verify(em, never()).flush();
    }

    @Test
    void shouldUpdateSpecialistTimestampAndFlush_whenVersionAndAddressAreValid() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo info = mock(LoggedInInfo.class);
        EntityManager em = mock(EntityManager.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        var persister = new SpecialistContactEditPersister(security, specialists, mock(PhoneOriginalDao.class),
                mock(PlatformTransactionManager.class));
        ReflectionTestUtils.setField(persister, "entityManager", em);
        when(security.hasPrivilege(info, "_demographic", SecurityInfoManager.WRITE, (String) null)).thenReturn(true);

        ProfessionalSpecialist current = new ProfessionalSpecialist();
        current.setStreetAddress("100 King St, Toronto, M5V 1A1, ON, CA, ");
        String version = SpecialistContactEditVersion.of(current);
        when(em.find(ProfessionalSpecialist.class, 12, LockModeType.PESSIMISTIC_WRITE)).thenReturn(current);

        ProfessionalContact submitted = new ProfessionalContact();
        submitted.setId(12);
        submitted.setAddress("200 Queen St");
        submitted.setCity("Toronto");
        submitted.setPostal("M5V 2B2");
        submitted.setProvince("ON");
        submitted.setCountry("CA");

        try (MockedStatic<DemographicContactCreator> creator = mockStatic(DemographicContactCreator.class)) {
            creator.when(() -> DemographicContactCreator.convertProfessionalContactAsProfessionalSpecialist(info,
                    submitted, security, specialists))
                    .thenReturn(current);

            ProfessionalSpecialist updated = persister.update(info, submitted, version);

            assertThat(updated).isSameAs(current);
            assertThat(updated.getLastUpdated()).isNotNull();
            verify(em).flush();
        }
    }
}
