/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentTypeDao;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link PatientConsentManagerImpl} patient consent logic.
 *
 * <p>Tests consent add/revoke workflows, consent type lookups,
 * consent-by-demographic queries, and security enforcement.</p>
 *
 * @since 2026-03-31
 * @see PatientConsentManagerImpl
 * @see PatientConsentManager
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PatientConsentManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("consent")
class PatientConsentManagerUnitTest extends CarlosUnitTestBase {

    @Mock private ConsentDao mockConsentDao;
    @Mock private ConsentTypeDao mockConsentTypeDao;
    @Mock private SecurityInfoManager mockSecurityInfoManager;

    private PatientConsentManagerImpl manager;
    private LoggedInInfo loggedInInfo;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"add", "edit", "optout", "byType", "all", "delete"})
    void shouldPreserveLegacyDenialResponse_forConsentOperations(String operation) {
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),
                eq("_demographic"), anyString(), anyInt())).thenReturn(false);
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class),
                eq("_demographic"), anyString(), nullable(String.class))).thenReturn(false);
        Throwable denied = catchThrowable(() -> {
            switch (operation) {
                case "add" -> manager.addConsent(loggedInInfo, 100, 1, true, false);
                case "edit" -> manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false);
                case "optout" -> manager.optoutConsent(loggedInInfo, 10);
                case "byType" -> manager.getConsentByDemographicAndConsentType(loggedInInfo, 100, new ConsentType());
                case "all" -> manager.getAllConsentsByDemographic(loggedInInfo, 100);
                case "delete" -> manager.deleteConsent(loggedInInfo, 100, 1);
                default -> throw new AssertionError("Unknown test operation");
            }
        });
        assertThat(denied).isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(SecurityException.class).isNotInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unauthorised Access. Object[_demographic]");
        verifyNoInteractions(mockConsentDao, mockConsentTypeDao);
        var mapper = new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper();
        try (var actual = mapper.toResponse((Exception) denied);
             var legacy = mapper.toResponse(new RuntimeException("Unauthorised Access. Object[_demographic]"))) {
            assertThat(actual.getStatus()).isEqualTo(legacy.getStatus()).isEqualTo(500);
            assertThat(actual.getMediaType()).isEqualTo(legacy.getMediaType());
            assertThat(actual.getEntity()).usingRecursiveComparison().ignoringFields("timestamp")
                    .isEqualTo(legacy.getEntity());
            assertThat(actual.getEntity()).extracting("timestamp").asString()
                    .matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z");
            assertThat(legacy.getEntity()).extracting("timestamp").asString()
                    .matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z");
        }
    }

    @BeforeEach
    void setUp() {
        registerMock(ConsentDao.class, mockConsentDao);
        registerMock(ConsentTypeDao.class, mockConsentTypeDao);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

        manager = new PatientConsentManagerImpl();
        injectDependency(manager, "consentDao", mockConsentDao);
        injectDependency(manager, "consentTypeDao", mockConsentTypeDao);
        injectDependency(manager, "securityInfoManager", mockSecurityInfoManager);

        loggedInInfo = mock(LoggedInInfo.class);

        // Grant demographic privileges by default. SecurityInfoManager overloads int and String targets.
        // Shared permission default; individual tests exercise different privilege overloads.
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), anyString(), anyInt()))
                .thenReturn(true);
        // Shared permission default; individual tests exercise different privilege overloads.
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), anyString(), nullable(String.class)))
                .thenReturn(true);
    }

    private ConsentType createActiveConsentType(int id, String type) {
        ConsentType ct = new ConsentType();
        ct.setId(id);
        ct.setType(type);
        ct.setActive(true);
        return ct;
    }

    @Test
    void shouldRefuseAnEditedConsentQuery_whenTheConsentTypeIsAbsent() {
        Date editedAfter = new Date(0);
        assertThatThrownBy(() -> manager.getConsentsByTypeAndEditDate(loggedInInfo, null, editedAfter))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("consent type");
        verifyNoInteractions(mockConsentDao, mockConsentTypeDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldPreserveTheEditedConsentQuery_whenTheSpecifiedTypeIsInactive() {
        ConsentType type = createActiveConsentType(7, "FAKE historical consent");
        type.setActive(false);
        Date editedAfter = new Date(0);
        List<Consent> consents = List.of(new Consent());
        when(mockConsentDao.findLastEditedByConsentTypeId(7, editedAfter)).thenReturn(consents);

        assertThat(manager.getConsentsByTypeAndEditDate(loggedInInfo, type, editedAfter)).isSameAs(consents);

        verify(mockConsentDao).findLastEditedByConsentTypeId(7, editedAfter);
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(loggedInInfo,
                "PatientConsentManager.getConsentsByTypeAndEditDate", " Demographic: " + type));
    }

    @Test
    void shouldIdentifyThePatientInTheAudit_whenConsentListIsRead() {
        when(mockConsentDao.findByDemographic(101)).thenReturn(List.of());
        assertThat(manager.getAllConsentsByDemographic(loggedInInfo, 101)).isEmpty();
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                loggedInInfo, "PatientConsentManager.getAllConsentsByDemographic", null, null,
                "101", " Demographic: 101"));
    }

    @Test
    void shouldWithholdConsentResults_whenAuditPersistenceFails() {
        when(mockConsentDao.findByDemographic(101)).thenReturn(List.of());
        RuntimeException failure = new IllegalStateException("audit unavailable");
        logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLogStrict(
                loggedInInfo, "PatientConsentManager.getAllConsentsByDemographic", null, null,
                "101", " Demographic: 101")).thenThrow(failure);
        assertThatThrownBy(() -> manager.getAllConsentsByDemographic(loggedInInfo, 101)).isSameAs(failure);
    }

    @Test
    void shouldCheckGeneralDemographicRead_forNoPatientSentinel() {
        // eForm template previews ask for consent on demographic -1. SecurityInfoManager refuses a
        // non-positive patient number, so the read must fall back to the general object.
        ConsentType type = createActiveConsentType(3, "FAKE email consent");

        assertThat(manager.getConsentByDemographicAndConsentType(loggedInInfo, -1, type)).isNull();
        assertThat(manager.getAllConsentsByDemographic(loggedInInfo, 0)).isEmpty();

        verify(mockSecurityInfoManager, times(2)).hasPrivilege(loggedInInfo, "_demographic",
                SecurityInfoManager.READ, (String) null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"),
                anyString(), anyInt());
    }

    @Test
    void shouldRefuseSentinelRead_whenGeneralDemographicReadDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), anyString(),
                nullable(String.class))).thenReturn(false);

        assertThatThrownBy(() -> manager.getAllConsentsByDemographic(loggedInInfo, -1))
                .isInstanceOf(RuntimeException.class).hasMessage("Unauthorised Access. Object[_demographic]");
        verifyNoInteractions(mockConsentDao);
    }

    @Test
    void shouldKeepPatientScopedRead_forRealDemographic() {
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, 101))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.getAllConsentsByDemographic(loggedInInfo, 101))
                .isInstanceOf(RuntimeException.class).hasMessage("Unauthorised Access. Object[_demographic]");
        verifyNoInteractions(mockConsentDao);
    }

    @Test
    void shouldKeepSentinelWriteStrict_forAddEditConsentRecord() {
        // Recording a consent for no patient must still go through the patient-scoped write check,
        // which SecurityInfoManager refuses for a non-positive number.
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.WRITE, -1))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.addEditConsentRecord(loggedInInfo, -1, 3, true, false))
                .isInstanceOf(RuntimeException.class).hasMessage("Unauthorised Access. Object[_demographic]");
        verifyNoInteractions(mockConsentDao);
    }

    private void setConsentId(Consent consent, Integer id) {
        try {
            java.lang.reflect.Field idField = Consent.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(consent, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to set Consent ID for test fixture", e);
        }
    }

    // -----------------------------------------------------------------------
    // addEditConsentRecord
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("addEditConsentRecord")
    class AddEditConsentRecord {

        @Test
        void shouldLeaveTheArchivedProviderDecisionUntouched() {
            ConsentType retired = createActiveConsentType(1, "PROVIDER_CONSENT_FILTER");
            when(mockConsentTypeDao.find(1)).thenReturn(retired);
            assertThat(manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false)).isFalse();
            verifyNoInteractions(mockConsentDao);
        }

        @Test
        @DisplayName("should create new consent when none exists for demographic")
        void shouldCreateNewConsent_whenNoneExists() {
            ConsentType ct = createActiveConsentType(1, "EMAIL");
            when(mockConsentTypeDao.find(1)).thenReturn(ct);
            when(mockConsentDao.findByDemographicAndConsentTypeId(100, ct.getId())).thenReturn(null);

            boolean result = manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false);

            assertThat(result).isTrue();
            verify(mockConsentDao).persist(any(Consent.class));
        }

        @Test
        @DisplayName("should merge existing consent when already exists")
        void shouldMergeExistingConsent_whenAlreadyExists() {
            ConsentType ct = createActiveConsentType(1, "EMAIL");
            Consent existing = new Consent();
            setConsentId(existing, 10);
            existing.setConsentType(ct);
            existing.setDemographicNo(100);
            existing.setOptout(false);
            when(mockConsentTypeDao.find(1)).thenReturn(ct);
            when(mockConsentDao.findByDemographicAndConsentTypeId(100, ct.getId())).thenReturn(existing);

            boolean result = manager.addEditConsentRecord(loggedInInfo, 100, 1, true, true);

            assertThat(result).isTrue();
            verify(mockConsentDao).merge(existing);
        }

        @Test
        @DisplayName("should upgrade implied opt-in to explicit opt-in and skip re-stamping when unchanged")
        void shouldUpgradeImpliedConsentToExplicit_whenExplicitChangesWithoutOptOutChange() {
            ConsentType ct = createActiveConsentType(1, "EMAIL");
            Consent existing = new Consent();
            setConsentId(existing, 10);
            existing.setConsentType(ct);
            existing.setDemographicNo(100);
            existing.setOptout(false);
            existing.setExplicit(false);
            when(mockConsentTypeDao.find(1)).thenReturn(ct);
            when(mockConsentDao.findByDemographicAndConsentTypeId(100, ct.getId())).thenReturn(existing);

            manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false);
            assertThat(existing.isExplicit()).as("implied opt-in upgraded to explicit opt-in").isTrue();
            assertThat(existing.getEditDate()).isNotNull();
            assertThat(existing.getConsentDate()).isNotNull();

            java.util.Date upgradedEditDate = new java.util.Date(1_700_000_000_000L);
            existing.setEditDate(upgradedEditDate);
            manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false);
            assertThat(existing.getEditDate()).as("identical repeat save leaves edit date unchanged").isEqualTo(upgradedEditDate);
        }

        @Test
        @DisplayName("should return false when consent type not found")
        void shouldReturnFalse_whenConsentTypeNotFound() {
            when(mockConsentTypeDao.find(999)).thenReturn(null);

            boolean result = manager.addEditConsentRecord(loggedInInfo, 100, 999, true, false);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should return false when consent type is inactive")
        void shouldReturnFalse_whenConsentTypeInactive() {
            ConsentType ct = createActiveConsentType(1, "INACTIVE");
            ct.setActive(false);
            when(mockConsentTypeDao.find(1)).thenReturn(ct);

            boolean result = manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false);

            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should throw when write privilege denied")
        void shouldThrow_whenWritePrivilegeDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq(SecurityInfoManager.WRITE), anyInt()))
                    .thenReturn(false);

            assertThatThrownBy(() -> manager.addEditConsentRecord(loggedInInfo, 100, 1, true, false))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Unauthorised Access");
        }
    }

    // -----------------------------------------------------------------------
    // setConsent
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("setConsent")
    class SetConsent {

        @Test
        @DisplayName("should call addConsent when consenting")
        void shouldCallAddConsent_whenConsenting() {
            ConsentType ct = createActiveConsentType(1, "TEST");
            when(mockConsentTypeDao.find(1)).thenReturn(ct);
            when(mockConsentDao.findByDemographicAndConsentTypeId(100, ct.getId())).thenReturn(null);

            manager.setConsent(loggedInInfo, 100, 1, true);

            verify(mockConsentDao).persist(any(Consent.class));
        }
    }

    // -----------------------------------------------------------------------
    // optoutConsent
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("optoutConsent")
    class OptoutConsent {

        @Test
        @DisplayName("should set optout flag and merge when consent exists")
        void shouldSetOptoutFlagAndMerge_whenConsentExists() {
            Consent consent = new Consent();
            setConsentId(consent, 10);
            consent.setOptout(false);
            when(mockConsentDao.find(10)).thenReturn(consent);

            manager.optoutConsent(loggedInInfo, 10);

            assertThat(consent.isOptout()).isTrue();
            assertThat(consent.getOptoutDate()).isNotNull();
            verify(mockConsentDao).merge(consent);
        }

        @Test
        @DisplayName("should do nothing when consent not found by ID")
        void shouldDoNothing_whenConsentNotFound() {
            when(mockConsentDao.find(999)).thenReturn(null);

            manager.optoutConsent(loggedInInfo, 999);

            verify(mockConsentDao, never()).merge(any());
        }

        @Test
        @DisplayName("should handle null Consent object gracefully")
        void shouldHandleNullConsent_gracefully() {
            manager.optoutConsent(loggedInInfo, (Consent) null);

            verify(mockConsentDao, never()).merge(any());
        }

        @Test
        @DisplayName("should throw when write privilege denied for optout by ID")
        void shouldThrow_whenWriteDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_demographic"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> manager.optoutConsent(loggedInInfo, 10))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getConsentTypes
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getConsentTypes")
    class GetConsentTypes {

        @Test
        @DisplayName("should return all consent types when count > 0")
        void shouldReturnAllTypes_whenCountPositive() {
            when(mockConsentTypeDao.getCountAll()).thenReturn(2);
            List<ConsentType> expected = List.of(createActiveConsentType(1, "A"), createActiveConsentType(2, "B"));
            when(mockConsentTypeDao.findAll(0, 2)).thenReturn(expected);

            List<ConsentType> result = manager.getConsentTypes();

            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return null when no consent types exist")
        void shouldReturnNull_whenNoTypesExist() {
            when(mockConsentTypeDao.getCountAll()).thenReturn(0);

            List<ConsentType> result = manager.getConsentTypes();

            assertThat(result).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // getActiveConsentTypes
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getActiveConsentTypes")
    class GetActiveConsentTypes {

        @Test
        @DisplayName("should delegate to DAO findAllActive")
        void shouldDelegateToDao_forTheLookup() {
            List<ConsentType> expected = List.of(createActiveConsentType(1, "ACTIVE"));
            when(mockConsentTypeDao.findAllActive()).thenReturn(expected);

            List<ConsentType> result = manager.getActiveConsentTypes();

            assertThat(result).hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // getConsentType by string
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getConsentType")
    class GetConsentTypeByString {

        @Test
        @DisplayName("should return consent type by type string")
        void shouldReturnType_byTypeString() {
            ConsentType expected = createActiveConsentType(1, "PROVIDER_CONSENT_FILTER");
            when(mockConsentTypeDao.findConsentType("PROVIDER_CONSENT_FILTER")).thenReturn(expected);

            ConsentType result = manager.getConsentType("PROVIDER_CONSENT_FILTER");

            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("should return null when type not found")
        void shouldReturnNull_whenTypeNotFound() {
            when(mockConsentTypeDao.findConsentType("NONEXISTENT")).thenReturn(null);

            ConsentType result = manager.getConsentType("NONEXISTENT");

            assertThat(result).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // addConsentType
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("addConsentType")
    class AddConsentType {

        @Test
        void shouldAuditThePersistedConsentTypeId_afterIdentityAssignment() {
            ConsentType consentType = new ConsentType();
            consentType.setType("FAKE_AUDIT_TYPE");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"),
                    eq(SecurityInfoManager.WRITE), nullable(String.class))).thenReturn(true);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("900001");
            doAnswer(call -> { consentType.setId(817); return null; }).when(mockConsentTypeDao).persist(consentType);

            manager.addConsentType(loggedInInfo, consentType);

            var data = org.mockito.ArgumentCaptor.forClass(String.class);
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(eq("900001"),
                    eq("PatientConsentManager.addConsentType"), eq("FAKE_AUDIT_TYPE"), data.capture()));
            assertThat(data.getValue()).isEqualTo("consentTypeId=817");
        }

        @Test
        void shouldWriteNoCreationAudit_whenConsentTypePersistenceFails() {
            ConsentType consentType = new ConsentType();
            consentType.setType("FAKE_AUDIT_TYPE");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"),
                    eq(SecurityInfoManager.WRITE), nullable(String.class))).thenReturn(true);
            doThrow(new IllegalStateException("FAKE persistence failure")).when(mockConsentTypeDao).persist(consentType);

            assertThatThrownBy(() -> manager.addConsentType(loggedInInfo, consentType))
                    .isInstanceOf(IllegalStateException.class);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should persist consent type and return it")
        void shouldPersistAndReturn_theSavedEntity() {
            ConsentType ct = createActiveConsentType(0, "NEW_TYPE");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(true);

            ConsentType result = manager.addConsentType(loggedInInfo, ct);

            assertThat(result).isSameAs(ct);
            verify(mockConsentTypeDao).persist(ct);
        }

        @Test
        @DisplayName("should throw and persist nothing without admin write privilege")
        void shouldThrow_whenAdminWriteDenied() {
            ConsentType ct = createActiveConsentType(0, "NEW_TYPE");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> manager.addConsentType(loggedInInfo, ct))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verifyNoInteractions(mockConsentTypeDao);
        }
    }
}
