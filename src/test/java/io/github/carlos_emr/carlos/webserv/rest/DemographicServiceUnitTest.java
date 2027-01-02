/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes;
import org.springframework.mock.web.MockHttpServletRequest;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.NoteManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.CdsLegacyProjectionDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link DemographicService}.
 *
 * The existing security cases assert the access-control contract enforced at the REST
 * layer, namely that each endpoint:
 * - returns 401 UNAUTHORIZED when the session is absent, and
 * - returns 403 FORBIDDEN when the required privilege is denied, asking
 *   {@link SecurityInfoManager} for the exact privilege string and access
 *   scope expected for that endpoint.
 *
 * They deliberately do NOT assert the role hierarchy (e.g. whether {@code w}
 * implies {@code r}). That hierarchy is owned and enforced by
 * {@code SecurityInfoManagerImpl}; here the manager is mocked, so the only
 * thing worth verifying is the literal privilege string and scope this layer
 * requests for each route.
 *
 * Privilege requested at the REST layer (object-level = no demographicNo,
 * record-level = patient-specific demographicNo):
 * - GET    /demographics         - r, object-level
 * - GET    /demographics/{id}    - r, record-level
 * - POST   /demographics         - w, object-level
 * - PUT    /demographics         - u, record-level
 * - DELETE /demographics/{id}    - w, record-level
 *
 * Imported-category cases also exercise the real disclosure service at this alternate
 * REST entry point: a requested native-only subset must refuse before clinical reads
 * or transfer conversion, without blocking unrelated requested categories.
 *
 * @since 2026-06-29
 * @see DemographicService
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DemographicService unit tests")
@Tag("unit")
@Tag("fast")
@Tag("security")
@Tag("demographic")
class DemographicServiceUnitTest extends CarlosUnitTestBase {


    @Mock
    private SecurityInfoManager securityInfoManager;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private DemographicService service;
    /** Swapped to null in UNAUTHORIZED tests. */
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        loggedInInfo = new LoggedInInfo();
        service = serviceWithProjections(mock(CdsLegacyProjectionService.class));
    }

    private DemographicService serviceWithProjections(CdsLegacyProjectionService projections) {
        var result = new DemographicService(projections) {
            @Override
            protected MockHttpServletRequest getHttpServletRequest() {
                return request;
            }

            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        injectDependency(result, "securityInfoManager", securityInfoManager);
        return result;
    }

    // The mock returns false for every hasPrivilege call by default, so the
    // required privilege is implicitly denied; no per-privilege stubbing is
    // needed for the FORBIDDEN paths. Tests instead assert which privilege
    // string and scope the REST layer asked for, via Mockito verify(...).

    private static int statusOf(Throwable ex) {
        return ((RestHttpException) ex).getStatus();
    }

    private void assertThrowsWithStatus(ThrowingRunnable call, HttpStatus expected) {
        assertThatThrownBy(call::run)
                .isInstanceOf(RestHttpException.class)
                .satisfies(ex -> assertThat(statusOf(ex)).isEqualTo(expected.value()));
    }

    /** Asserts the object-level privilege string requested (no demographicNo). */
    private void verifyObjectPrivilegeRequested(String privilege) {
        verify(securityInfoManager).hasPrivilege(any(), eq("_demographic"), eq(privilege), isNull());
    }

    /** Asserts the record-level privilege string and demographicNo requested. */
    private void verifyRecordPrivilegeRequested(String privilege, Integer demographicNo) {
        verify(securityInfoManager).hasPrivilege(any(), eq("_demographic"), eq(privilege), eq(demographicNo));
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @Nested
    @DisplayName("Read privilege (r)")
    class ReadPrivilege {

        @Test
        @DisplayName("should throw 401 when not authenticated for GET /demographics")
        void shouldThrowUnauthorized_whenNotAuthenticated_forGetAllDemographics() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.getAllDemographics(null, null), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should request object-level 'r' and throw 403 when denied for GET /demographics")
        void shouldThrowForbidden_whenReadPrivilegeDenied_forGetAllDemographics() {
            assertThrowsWithStatus(() -> service.getAllDemographics(null, null), HttpStatus.FORBIDDEN);
            verifyObjectPrivilegeRequested("r");
        }

        @Test
        @DisplayName("should throw 401 when not authenticated for GET /demographics/{id}")
        void shouldThrowUnauthorized_whenNotAuthenticated_forGetDemographicData() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.getDemographicData(42, Collections.emptyList()), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should request record-level 'r' for the demographicNo and throw 403 when denied for GET /demographics/{id}")
        void shouldThrowForbidden_whenReadPrivilegeDenied_forGetDemographicData() {
            assertThrowsWithStatus(() -> service.getDemographicData(42, Collections.emptyList()), HttpStatus.FORBIDDEN);
            verifyRecordPrivilegeRequested("r", 42);
        }
    }

    @Nested
    @DisplayName("Imported optional clinical projections")
    class ImportedCategoryProjection {
        private final Set<String> cppSourceCategories = Set.of("PersonalHistory", "FamilyHistory", "PastHealth",
                "RiskFactors", "AlertsAndSpecialNeeds");
        private CdsLegacyProjectionDao records;
        private DemographicManager demographics;
        private MeasurementManager measurements;
        private AllergyManager allergies;
        private NoteManager notes;
        private RxManager medications;

        @BeforeEach
        void configureProjectionBoundary() {
            records = mock(CdsLegacyProjectionDao.class);
            demographics = mock(DemographicManager.class);
            measurements = mock(MeasurementManager.class);
            allergies = mock(AllergyManager.class);
            notes = mock(NoteManager.class);
            medications = mock(RxManager.class);
            bindProjectionServices();
        }

        private void bindProjectionServices() {
            service = serviceWithProjections(new CdsLegacyProjectionService(records));
            injectDependency(service, "demographicManager", demographics);
            injectDependency(service, "measurementManager", measurements);
            injectDependency(service, "allergyManager", allergies);
            injectDependency(service, "noteManager", notes);
            injectDependency(service, "rxManager", medications);
            injectDependency(service, "contactDao", mock(ContactDao.class));
            injectDependency(service, "waitingListDao", mock(WaitingListDao.class));
            injectDependency(service, "waitingListNameDao", mock(WaitingListNameDao.class));
            injectDependency(service, "providerDao", mock(ProviderDao.class));
            injectDependency(service, "secUserRoleDao", mock(SecUserRoleDao.class));
            injectDependency(service, "specialistDao", mock(ProfessionalSpecialistDao.class));
        }

        @Test
        void shouldEnforceRecordRestrictions_evenWhenNoOptionalCategoriesAreIncluded() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(false);
            assertClinicalAuthorizationDenied(List.of());
            verify(demographics, never()).getDemographic(loggedInInfo, 42);
        }

        private void authorizeRecord() {
            org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            var patient = new Demographic(42, "Test", "Patient");
            patient.setYearOfBirth("1970"); patient.setMonthOfBirth("01"); patient.setDateOfBirth("01");
            when(demographics.getDemographic(loggedInInfo, 42)).thenReturn(patient);
        }

        @Test
        void shouldSerializeIndependentPatientAndRosterChoices_whenStatusesDiffer() throws Exception {
            authorizeRecord();
            when(demographics.getPatientStatusList()).thenReturn(List.of("active"));
            when(demographics.getRosterStatusList()).thenReturn(List.of("enrolled"));
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            for (var result : List.of(service.getDemographicData(42, List.of()),
                    service.getBasicDemographicData(42, List.of()))) {
                var json = mapper.readTree(mapper.writeValueAsBytes(result));
                assertThat(json.at("/patientStatusList").size()).isOne();
                assertThat(json.at("/rosterStatusList").size()).isOne();
                assertThat(json.at("/patientStatusList/0/value").asText()).isEqualTo("active");
                assertThat(json.at("/rosterStatusList/0/value").asText()).isEqualTo("enrolled");
            }
        }

        @Test
        void shouldGiveNumberNameAndTypeOnly_forTheProvidersListedWithAPatient() throws Exception {
            authorizeRecord();
            var providers = mock(ProviderDao.class);
            var roles = mock(SecUserRoleDao.class);
            injectDependency(service, "providerDao", providers);
            injectDependency(service, "secUserRoleDao", roles);
            var role = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
            role.setProviderNo("FAKE-41");
            for (String name : List.of("doctor", "nurse", "midwife")) {
                when(roles.getSecUserRolesByRoleName(name)).thenReturn(List.of(role));
            }
            var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
            provider.setProviderNo("FAKE-41");
            provider.setFirstName("FAKE-Ada");
            provider.setLastName("FAKE-Nguyen");
            provider.setProviderType("doctor");
            provider.setProviderActivity("");
            provider.setOhipNo("WITHHELD-ohip");
            provider.setBillingNo("WITHHELD-billing");
            provider.setAddress("WITHHELD-address");
            provider.setWorkPhone("WITHHELD-workPhone");
            provider.setEmail("WITHHELD-email");
            provider.setComments("WITHHELD-comments");
            when(providers.getProvider("FAKE-41")).thenReturn(provider);

            String answer = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsString(service.getDemographicData(42, List.of()));

            var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(answer);
            for (String list : List.of("doctors", "nurses", "midwives")) {
                assertThat(json.path(list)).as(list).singleElement().satisfies(shown -> {
                    assertThat(shown.path("providerNo").asText()).isEqualTo("FAKE-41");
                    assertThat(shown.path("name").asText()).isEqualTo("FAKE-Nguyen, FAKE-Ada");
                    assertThat(shown.path("providerType").asText()).isEqualTo("doctor");
                });
            }
            assertThat(answer).doesNotContain("WITHHELD");
        }

        @Test
        void shouldListEachRoleByItself_whenAPatientIsRead() throws Exception {
            authorizeRecord();
            var providers = mock(ProviderDao.class);
            var roles = mock(SecUserRoleDao.class);
            injectDependency(service, "providerDao", providers);
            injectDependency(service, "secUserRoleDao", roles);
            when(providers.getProvider(any())).thenAnswer(call ->
                    new io.github.carlos_emr.carlos.commn.model.Provider(call.<String>getArgument(0)));
            staff(roles, "doctor", "FAKE-1", "FAKE-2");
            staff(roles, "nurse", "FAKE-3");
            staff(roles, "midwife", "FAKE-2", "FAKE-4");
            assertThat(staffLists()).containsExactly(List.of("FAKE-1", "FAKE-2"), List.of("FAKE-3"), List.of("FAKE-2", "FAKE-4"));

            staff(roles, "midwife");
            assertThat(staffLists()).as("a clinic without midwives")
                    .containsExactly(List.of("FAKE-1", "FAKE-2"), List.of("FAKE-3"), List.of());
        }

        private void staff(SecUserRoleDao roles, String role, String... providerNumbers) {
            when(roles.getSecUserRolesByRoleName(role)).thenReturn(java.util.Arrays.stream(providerNumbers).map(number -> {
                var assignment = new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
                assignment.setProviderNo(number);
                return assignment;
            }).toList());
        }

        /** The provider numbers of the doctors, nurses and midwives in the answer about the patient. */
        private List<List<String>> staffLists() throws Exception {
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var json = mapper.readTree(mapper.writeValueAsBytes(service.getDemographicData(42, List.of())));
            return java.util.stream.Stream.of("doctors", "nurses", "midwives")
                    .map(list -> json.path(list).findValuesAsText("providerNo")).toList();
        }

        private void authorizeCategories(String... includes) {
            for (String include : includes) {
                String securityObject = switch (include) {
                    case "allergies" -> "_allergy";
                    case "measurements" -> "_measurement";
                    case "medications" -> "_rx";
                    case "notes" -> "_casemgmt.notes";
                    default -> throw new IllegalArgumentException("Not a clinical include");
                };
                when(securityInfoManager.hasPrivilege(loggedInInfo, securityObject, "r", "42")).thenReturn(true);
            }
            when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        }

        private void assertConflictBeforeClinicalRead(List<String> includes, Set<String> expectedCategories) {
            authorizeCategories(includes.toArray(String[]::new));
            when(records.hasSourceFields(42, expectedCategories)).thenReturn(true);
            assertThrowsWithStatus(() -> service.getDemographicData(42, includes), HttpStatus.CONFLICT);
            verify(records).hasSourceFields(42, expectedCategories);
            verifyNoInteractions(measurements, allergies, notes, medications);
            verify(demographics, never()).getDemographicExts(any(), any());
            verify(demographics, never()).getDemographicContacts(any(), any());
        }

        @Test
        void shouldNotConsultImportProvenance_whenSessionIsAbsent() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.getDemographicData(42, List.of("measurements")), HttpStatus.UNAUTHORIZED);
            verifyNoInteractions(records, demographics, measurements);
        }

        @Test
        void shouldNotConsultImportProvenance_whenPatientReadIsDenied() {
            assertThrowsWithStatus(() -> service.getDemographicData(42, List.of("measurements")), HttpStatus.FORBIDDEN);
            verifyRecordPrivilegeRequested("r", 42);
            verifyNoInteractions(records, demographics, measurements);
        }

        @Test
        void shouldRetainNotFound_whenPatientIsMissingBeforeImportProvenance() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            authorizeCategories("measurements");
            assertThrowsWithStatus(() -> service.getDemographicData(42, List.of("measurements")), HttpStatus.NOT_FOUND);
            verifyNoInteractions(records, measurements);
        }

        @Test
        void shouldDenyAllergyPermission_beforeConsultingImportProvenance() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            assertThatThrownBy(() -> service.getDemographicData(42, List.of("allergies")))
                    .isInstanceOf(SecurityException.class).hasMessageContaining("_allergy");
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_allergy", "r", "42");
            verifyNoInteractions(records, demographics, allergies, measurements, notes, medications);
        }

        @Test
        void shouldNotLeakImportedMeasurements_throughDemographicIncludeRoute() {
            authorizeRecord();
            assertConflictBeforeClinicalRead(List.of("measurements"), Set.of("CareElements"));
        }

        @Test
        void shouldNotLeakImportedAllergies_throughDemographicIncludeRoute() {
            authorizeRecord();
            assertConflictBeforeClinicalRead(List.of("allergies"), Set.of("AllergiesAndAdverseReactions"));
        }

        @Test
        void shouldNotPresentImportedMedications_asApparentlyCompleteNativeSummary() {
            authorizeRecord();
            assertConflictBeforeClinicalRead(List.of("medications"), Set.of("MedicationsAndTreatments"));
        }

        @Test
        void shouldRequireSameCompleteProjection_forEverySelectedCppSourceCategory() {
            authorizeRecord();
            authorizeCategories("notes");
            for (String importedCategory : cppSourceCategories) {
                when(records.hasSourceFields(42, cppSourceCategories))
                        .thenAnswer(call -> call.<Set<String>>getArgument(1).contains(importedCategory));
                assertThrowsWithStatus(() -> service.getDemographicData(42, List.of("notes")), HttpStatus.CONFLICT);
            }
            verify(records, times(cppSourceCategories.size())).hasSourceFields(42, cppSourceCategories);
            verifyNoInteractions(notes, measurements, allergies, medications);
            verify(demographics, never()).getDemographicExts(any(), any());
        }

        @Test
        void shouldNotBlockCppHistories_forUnrequestedImportedCategory() throws Exception {
            authorizeRecord();
            authorizeCategories("notes");
            Set<String> otherImportedCategories = Set.of("CareElements", "ClinicalNotes", "ProblemList");
            when(records.hasSourceFields(eq(42), any()))
                    .thenAnswer(call -> !Collections.disjoint(call.getArgument(1), otherImportedCategories));
            var result = service.getDemographicData(42, List.of("notes"));
            assertThat(result.getDemographicNo()).isEqualTo(42);
            verify(records).hasSourceFields(42, cppSourceCategories);
            verify(notes).getActiveCppNotes(eq(loggedInInfo), eq(42), any(String[].class));
            verifyNoInteractions(measurements, allergies, medications);
        }

        @Test
        void shouldKeepNativePartialAllergyAnchor_inDemographicIncludes() throws Exception {
            authorizeRecord();
            authorizeCategories("allergies");
            var source = new io.github.carlos_emr.carlos.commn.model.Allergy();
            source.setId(73);
            source.setDemographicNo(42);
            source.setStartDate(java.sql.Date.valueOf("2020-01-01"));
            source.setStartDateFormat("YYYY");
            var partialDates = mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class);
            registerMock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService.class,
                    new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService(partialDates));
            when(allergies.getActiveAllergies(loggedInInfo, 42)).thenReturn(List.of(source));
            var result = service.getDemographicData(42, List.of("allergies"));
            assertThat(result.getAllergies()).singleElement()
                    .satisfies(row -> assertThat(row.getStartDate()).isEqualTo(java.sql.Date.valueOf("2020-01-01")));
            verify(records).hasSourceFields(42, Set.of("AllergiesAndAdverseReactions"));
            verifyNoInteractions(partialDates);
        }

        @Test
        void shouldRetainValuesAndNumericDateWire_forOrdinaryNativeIncludes() throws Exception {
            request.setAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS, new OAuthScopes.DemographicAccess(false,
                    List.of("demographic.read", "allergy.read", "measurement.write", "note.read", "rx.read")));
            authorizeRecord();
            authorizeCategories("allergies", "measurements", "notes", "medications");
            var observed = new Date(946684800000L);
            var measurement = new Measurement();
            measurement.setDemographicId(42); measurement.setType("wt");
            measurement.setDataField("72.4"); measurement.setDateObserved(observed);
            var other = new Measurement();
            other.setDemographicId(42); other.setType("ht"); other.setDataField("162"); other.setDateObserved(observed);
            when(measurements.getLatestMeasurementsByDemographicIdObservedAfter(eq(loggedInInfo), eq(42), any()))
                    .thenReturn(List.of(other));
            when(measurements.getMeasurementByType(eq(loggedInInfo), eq(42), any()))
                    .thenAnswer(call -> List.of("wt").equals(call.getArgument(2)) ? List.of(measurement) : List.of());
            when(medications.getCurrentSingleLineMedications(loggedInInfo, 42)).thenReturn(List.of("Existing medication"));
            var result = service.getDemographicData(42, List.of("allergies", "measurements", "notes", "medications"));
            assertThat(result.getMeasurements()).hasSize(2);
            assertThat(result.getMeasurements().getFirst().getDateObserved()).isEqualTo(observed);
            assertThat(result.getMeasurements()).extracting(row -> row.getDataField()).containsExactly("162", "72.4");
            assertThat(result.getMedicationSummary()).containsExactly("Existing medication");
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var wire = mapper.readTree(mapper.writeValueAsBytes(result.getMeasurements().getFirst()));
            assertThat(wire.path("dateObserved").isIntegralNumber()).isTrue();
            assertThat(wire.path("dateObserved").longValue()).isEqualTo(observed.getTime());
            Set<String> requested = new java.util.HashSet<>(cppSourceCategories);
            requested.addAll(Set.of("AllergiesAndAdverseReactions", "CareElements", "MedicationsAndTreatments"));
            var order = inOrder(securityInfoManager, demographics, records);
            order.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_demographic", "r", 42);
            for (String object : List.of("_allergy", "_measurement", "_casemgmt.notes", "_rx"))
                order.verify(securityInfoManager).hasPrivilege(loggedInInfo, object, "r", "42");
            order.verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 42);
            order.verify(demographics).getDemographic(loggedInInfo, 42);
            order.verify(records).hasSourceFields(42, requested);
            verifyNoMoreInteractions(records);
        }

        private void configureUnqueriedProvenance(boolean imported) {
            // A real disclosure service would distinguish these patients if it were reached.
            records = mock(CdsLegacyProjectionDao.class, invocation ->
                    "hasSourceFields".equals(invocation.getMethod().getName())
                            ? imported : RETURNS_DEFAULTS.answer(invocation));
            bindProjectionServices();
        }

        private void assertClinicalAuthorizationDenied(List<String> includes) {
            assertThatThrownBy(() -> service.getDemographicData(42, includes))
                    .isInstanceOf(SecurityException.class)
                    .satisfies(failure -> {
                        ResponseEntity<?> response = new SecurityExceptionMapper().toResponse((SecurityException) failure);
                        assertThat(response.getStatusCode().value()).isEqualTo(403);
                        assertThat(response.getBody()).isInstanceOf(ErrorResponse.class);
                        assertThat(((ErrorResponse) response.getBody()).getCode()).isEqualTo("SECURITY_ERROR");
                    });
            verifyNoInteractions(records, demographics, measurements, allergies, notes, medications);
        }

        @Test
        void shouldDenyMeasurementPermissionIndistinguishably_forNativeAndImportedPatients() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            for (boolean imported : List.of(false, true)) {
                configureUnqueriedProvenance(imported);
                assertClinicalAuthorizationDenied(List.of("measurements"));
            }
            verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, "_measurement", "r", "42");
        }

        @Test
        void shouldDenyMedicationPermissionIndistinguishably_forNativeAndImportedPatients() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            for (boolean imported : List.of(false, true)) {
                configureUnqueriedProvenance(imported);
                assertClinicalAuthorizationDenied(List.of("medications"));
            }
            verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, "_rx", "r", "42");
        }

        @Test
        void shouldDenyCppPermissionIndistinguishably_forNativeAndImportedPatients() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            for (boolean imported : List.of(false, true)) {
                configureUnqueriedProvenance(imported);
                assertClinicalAuthorizationDenied(List.of("notes"));
            }
            verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", "42");
        }

        @Test
        void shouldApplyPatientRecordRestriction_beforeNativeAndImportedCategoryReads() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "42")).thenReturn(true);
            for (boolean imported : List.of(false, true)) {
                configureUnqueriedProvenance(imported);
                assertClinicalAuthorizationDenied(List.of("measurements"));
            }
            verify(securityInfoManager, times(2)).isAllowedAccessToPatientRecord(loggedInInfo, 42);
        }

        @Test
        void shouldAuthorizeEveryRequestedCategory_beforeAnyCombinedProvenanceRead() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_allergy", "r", "42")).thenReturn(true);
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "42")).thenReturn(true);
            for (boolean imported : List.of(false, true)) {
                configureUnqueriedProvenance(imported);
                assertClinicalAuthorizationDenied(List.of("allergies", "measurements", "medications"));
            }
            verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, "_rx", "r", "42");
            verify(securityInfoManager, never()).isAllowedAccessToPatientRecord(any(), any());
        }

        @Test
        void shouldRefuseMissingGrants_beforeReadingAnyPartOfTheRecord() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 42)).thenReturn(true);
            for (boolean restricted : List.of(true, false)) {
                request.setAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS,
                        new OAuthScopes.DemographicAccess(restricted, List.of("demographic.read")));
                for (String include : List.of("allergies", "measurements", "notes", "medications")) {
                    assertThrowsWithStatus(() -> service.getDemographicData(42, List.of(include)), HttpStatus.FORBIDDEN);
                }
            }
            request.setAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS,
                    new OAuthScopes.DemographicAccess(false, List.of("demographic.read", "note.read")));
            assertThrowsWithStatus(() -> service.getDemographicData(42, List.of("notes", "medications")), HttpStatus.FORBIDDEN);
            verifyNoInteractions(records, demographics, measurements, allergies, notes, medications);
        }

        @Test
        void shouldNotIntroduceBlanketImportBlock_forEmptyUnknownAndContactIncludes() throws Exception {
            request.setAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS, new OAuthScopes.DemographicAccess(true, List.of()));
            authorizeRecord();
            for (List<String> includes : List.of(List.<String>of(), List.of("unrecognized"), List.of("contacts"))) {
                assertThat(service.getDemographicData(42, includes).getDemographicNo()).isEqualTo(42);
            }
            verifyNoInteractions(records, measurements, allergies, notes, medications);
        }

        @Test
        void shouldReturnTheExistingContactPhone_whenTheCellRowIsAbsentOrEmpty() throws Exception {
            authorizeRecord();
            DemographicContact relationship = new DemographicContact();
            relationship.setType(DemographicContact.TYPE_DEMOGRAPHIC);
            relationship.setCategory(DemographicContact.CATEGORY_PERSONAL);
            relationship.setConsentToContact(true);
            relationship.setContactId("43");
            Demographic contact = new Demographic(43, "Test", "Contact");
            ReflectionTestUtils.setField(contact, "phone", null);
            ReflectionTestUtils.setField(contact, "phone2", null);
            DemographicContact malformed = new DemographicContact();
            malformed.setType(DemographicContact.TYPE_CONTACT);
            malformed.setCategory(DemographicContact.CATEGORY_PERSONAL);
            malformed.setConsentToContact(true);
            malformed.setContactId("99999999999999999");
            when(demographics.getDemographicContacts(loggedInInfo, 42)).thenReturn(List.of(malformed, relationship));
            when(demographics.getDemographic(loggedInInfo, 43)).thenReturn(contact);

            org.mockito.Mockito.lenient().when(demographics.getDemographicExt(loggedInInfo, 42, "demo_cell"))
                    .thenReturn(new DemographicExt("p", 42, "demo_cell", "416-555-0101"));
            when(demographics.getDemographicExt(loggedInInfo, 43, "phone_preference")).thenReturn(null);
            when(demographics.getDemographicExt(loggedInInfo, 43, "demo_cell")).thenReturn(null);
            assertContactPhones("");
            when(demographics.getDemographicExt(loggedInInfo, 43, "demo_cell"))
                    .thenReturn(new DemographicExt("p", 43, "demo_cell", ""));
            assertContactPhones("");
            when(demographics.getDemographicExt(loggedInInfo, 43, "demo_cell"))
                    .thenReturn(new DemographicExt("p", 43, "demo_cell", "416-555-0102"));
            assertContactPhones("416-555-0102");
        }


        @Test
        void shouldUseTheContactsSavedPreference_beforeLegacyHomeFallback() throws Exception {
            authorizeRecord();
            DemographicContact link = new DemographicContact();
            link.setType(DemographicContact.TYPE_DEMOGRAPHIC);
            link.setCategory(DemographicContact.CATEGORY_PERSONAL);
            link.setConsentToContact(true);
            link.setContactId("43");
            Demographic contact = new Demographic(43, "Test", "Contact");
            contact.setPhone("416-555-0100");
            contact.setPhone2("416-555-0101");
            when(demographics.getDemographicContacts(loggedInInfo, 42)).thenReturn(List.of(link));
            when(demographics.getDemographic(loggedInInfo, 43)).thenReturn(contact);
            var validated = io.github.carlos_emr.carlos.phone.PhoneFormValidator.check(List.of(
                    new io.github.carlos_emr.carlos.phone.PhoneFormValue(
                            io.github.carlos_emr.carlos.phone.PhoneFields.find("demographic", "phone2").orElseThrow(),
                            "phone2", true, null, "416-555-0101*", null, null, null, "work", false)),
                    io.github.carlos_emr.carlos.phone.PhoneRoute.FORM, null);
            assertThat(validated.preferred()).isEqualTo("work");
            when(demographics.getDemographicExt(loggedInInfo, 43, "phone_preference"))
                    .thenReturn(new DemographicExt("p", 43, "phone_preference", validated.preferred()));
            when(demographics.getDemographicExt(loggedInInfo, 43, "demo_cell"))
                    .thenReturn(new DemographicExt("p", 43, "demo_cell", "416-555-0102"));
            assertContactPhones("416-555-0101");
        }
        private void assertContactPhones(String expected) throws Exception {
            assertThat(service.getDemographicData(42, List.of("contacts")).getDemoContacts())
                    .singleElement().satisfies(contact -> assertThat(contact.getPhone()).isEqualTo(expected));
            assertThat(service.getBasicDemographicData(42, List.of("contacts")).getDemoContacts())
                    .singleElement().satisfies(contact -> assertThat(contact.getPhone()).isEqualTo(expected));
        }

        @Test
        void shouldRetainExistingScopeAndConsentPath_forBasicContactRepresentation() throws Exception {
            authorizeRecord();
            assertThat(service.getBasicDemographicData(42, List.of("contacts", "measurements", "medications"))
                    .getDemographicNo()).isEqualTo(42);
            verify(demographics).getDemographicContacts(loggedInInfo, 42);
            verifyNoInteractions(records, measurements, allergies, notes, medications);
        }
    }

    @Nested
    @DisplayName("Update privilege (u) -- PUT /demographics")
    class UpdatePrivilege {

        private DemographicTo1 validPayload() {
            DemographicTo1 data = new DemographicTo1();
            data.setDemographicNo(42);
            return data;
        }

        @Test
        @DisplayName("should throw 401 when not authenticated for PUT /demographics")
        void shouldThrowUnauthorized_whenNotAuthenticated_forUpdate() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.updateDemographicData(validPayload()), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should request record-level 'u' for the demographicNo and throw 403 when denied for PUT /demographics")
        void shouldThrowForbidden_whenUpdatePrivilegeDenied_forUpdate() {
            assertThrowsWithStatus(() -> service.updateDemographicData(validPayload()), HttpStatus.FORBIDDEN);
            verifyRecordPrivilegeRequested("u", 42);
        }

        @Test
        @DisplayName("should throw 401 before 400 when not authenticated and body is null for PUT /demographics")
        void shouldThrowUnauthorized_whenNotAuthenticated_andBodyIsNull_forUpdate() {
            // auth must fire before the null-body check, even in the missing-demographicNo branch
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.updateDemographicData(null), HttpStatus.UNAUTHORIZED);
        }
    }

    /**
     * Before it changes anything, the update locks the stored row through the DAO it was built with or,
     * for a resource built without one, the application's. A lock failure that is not a write conflict is
     * passed on unchanged, and a patient that is no longer there is a 404. Outside a REST call the write
     * profile is the default, which keeps identifiers the request leaves out.
     */
    @Nested
    @DisplayName("Identifier write policy under the row lock")
    class IdentifierWritePolicy {

        private final Demographic posted = new Demographic();
        private DemographicTo1 data;
        private DemographicDao records;

        @BeforeEach
        void setUpRecords() {
            data = new DemographicTo1();
            data.setDemographicNo(42);
            records = createAndRegisterMock(DemographicDao.class);
            var extras = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class);
            injectDependency(service, "updateRecords", records);
            injectDependency(service, "updateExtras", extras);
        }

        @Test
        void shouldKeepTheStoredIdentifiers_whenBuiltWithoutItsOwnDao() throws Exception {
            Demographic stored = new Demographic();
            stored.setSin("FAKE-SIN");
            stored.setHin("FAKE-HIN");
            when(records.findFreshForUpdate(42)).thenReturn(stored);

            assertThat(applyIdentifierWritePolicy()).isNull();

            assertThat(posted.getSin()).isEqualTo("FAKE-SIN");
            assertThat(posted.getHin()).isEqualTo("FAKE-HIN");
            verify(records).findFreshForUpdate(42);
        }

        @Test
        void shouldPreserveBothCellRows_onUnchangedRoundTrip() throws Exception {
            var patient = new Demographic();
            patient.setDemographicNo(42);
            var first = new DemographicExt("p", 42, "demo_cell", "+14165550100");
            first.setId(11);
            var latest = new DemographicExt("p", 42, "demo_cell", "+14165550101");
            latest.setId(12);
            patient.setExtras(new DemographicExt[]{first, latest});
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter();
            var sent = converter.getAsTransferObject(loggedInInfo, patient);
            assertThat(sent.getCellPhone()).isEqualTo(io.github.carlos_emr.carlos.phone.PhoneWire.shown(latest.getValue()));
            sent.setPhone("(604) 555-0123 extension 1234567890*");
            var row = converter.getAsDomainObject(loggedInInfo, sent);
            new RestPatientPhones(row, "p", List.of(first, latest)).apply(patient, sent);
            assertThat(row.getExtras()).filteredOn(e -> "demo_cell".equals(e.getKey()))
                    .extracting(DemographicExt::getValue).containsExactly(first.getValue(), latest.getValue());
            assertThat(row.phoneAsNumber().stored()).isEqualTo("+16045550123;ext=1234567890");
            assertThat(row.validateFieldLengths()).isEmpty();
        }

        @Test
        void shouldUpdateLatestCommentRow_whenLegacyChartHasMultiplePhoneComments() {
            var patient = new Demographic();
            patient.setDemographicNo(42);
            patient.setPhone("+14165550100");
            var oldest = new DemographicExt("p", 42, "phoneComment", "Old note");
            oldest.setId(11);
            var latest = new DemographicExt("p", 42, "phoneComment", "Current note");
            latest.setId(12);
            patient.setExtras(new DemographicExt[]{oldest, latest});
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter();

            var sentMovedNote = converter.getAsTransferObject(loggedInInfo, patient);
            assertThat(sentMovedNote.getPhoneComment()).isEqualTo("Current note");
            sentMovedNote.setPhone("416-555-0100 (mom)");
            var movedRow = converter.getAsDomainObject(loggedInInfo, sentMovedNote);
            new RestPatientPhones(movedRow, "p", List.of(oldest, latest)).apply(patient, sentMovedNote);
            assertThat(movedRow.getExtras()).filteredOn(e -> "phoneComment".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(11, "Old note"),
                            org.assertj.core.groups.Tuple.tuple(12, movedRow.getPhoneComment()));
            assertThat(movedRow.getPhoneComment()).contains("Current note", "mom");

            var sentDirectEdit = converter.getAsTransferObject(loggedInInfo, patient);
            sentDirectEdit.setPhoneComment("Edited comment");
            var editedRow = converter.getAsDomainObject(loggedInInfo, sentDirectEdit);
            new RestPatientPhones(editedRow, "p", List.of(oldest, latest)).apply(patient, sentDirectEdit);
            assertThat(editedRow.getExtras()).filteredOn(e -> "phoneComment".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(11, "Old note"),
                            org.assertj.core.groups.Tuple.tuple(12, "Edited comment"));
            assertThat(editedRow.getPhoneComment()).isEqualTo("Edited comment");
        }

        @Test
        void shouldUpdateLatestPreferenceRow_whenLegacyChartHasMultiplePhonePreferences() {
            var patient = new Demographic();
            patient.setDemographicNo(42);
            patient.setPhone("+14165550100");
            patient.setPhone2("+14165550101");
            var oldest = new DemographicExt("p", 42, "phone_preference", "home");
            oldest.setId(21);
            var latest = new DemographicExt("p", 42, "phone_preference", "work");
            latest.setId(22);
            patient.setExtras(new DemographicExt[]{oldest, latest});
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter();

            var sentMarked = converter.getAsTransferObject(loggedInInfo, patient);
            sentMarked.setPhone("416-555-0100*");
            var markedRow = converter.getAsDomainObject(loggedInInfo, sentMarked);
            new RestPatientPhones(markedRow, "p", List.of(oldest, latest)).apply(patient, sentMarked);
            assertThat(markedRow.getExtras()).filteredOn(e -> "phone_preference".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(21, "home"),
                            org.assertj.core.groups.Tuple.tuple(22, "home"));

            var sentCleared = converter.getAsTransferObject(loggedInInfo, patient);
            sentCleared.setAlternativePhone("");
            var clearedRow = converter.getAsDomainObject(loggedInInfo, sentCleared);
            new RestPatientPhones(clearedRow, "p", List.of(oldest, latest)).apply(patient, sentCleared);
            assertThat(clearedRow.getExtras()).filteredOn(e -> "phone_preference".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(21, "home"),
                            org.assertj.core.groups.Tuple.tuple(22, ""));
        }

        @Test
        void shouldKeepNewCellExtraAndTargetLatestStoredCell_whenOlderStoredCellAndNewCellSubmitted() {
            Demographic patient = new Demographic();
            patient.setDemographicNo(42);
            var oldest = new DemographicExt("p", 42, "demo_cell", "+14165550101");
            oldest.setId(1);
            var latest = new DemographicExt("p", 42, "demo_cell", "+14165550102");
            latest.setId(2);

            var sent = new DemographicTo1();
            sent.setDemographicNo(42);
            sent.setCellPhone("416-555-0102");
            var olderTo = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicExtTo1();
            olderTo.setId(1);
            olderTo.setDemographicNo(42);
            olderTo.setKey("demo_cell");
            olderTo.setValue("416-555-0101");
            var addedTo = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicExtTo1();
            addedTo.setDemographicNo(42);
            addedTo.setKey("demo_cell");
            addedTo.setValue("416-555-8888");
            sent.setExtras(List.of(olderTo, addedTo));

            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter();
            var postedRow = converter.getAsDomainObject(loggedInInfo, sent);
            new RestPatientPhones(postedRow, "p", List.of(oldest, latest)).apply(patient, sent);

            assertThat(postedRow.getExtras()).filteredOn(e -> "demo_cell".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::storedValue)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple(1, "+14165550101"),
                            org.assertj.core.groups.Tuple.tuple(null, "+14165558888"),
                            org.assertj.core.groups.Tuple.tuple(2, "+14165550102"));
        }

        @Test
        void shouldPreserveStoredCellAndPreference_whenRestPutOmitsCellPhone() {
            Demographic patient = new Demographic();
            patient.setDemographicNo(42);
            patient.setPhone("+16045550100");
            var storedCell = new DemographicExt("p", 42, "demo_cell", "+16045551234");
            storedCell.setId(31);
            var storedPref = new DemographicExt("p", 42, "phone_preference", "cell");
            storedPref.setId(32);

            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter();

            // Omitting cellPhone (null) must preserve the stored cell number and preference.
            var omitted = new DemographicTo1();
            omitted.setDemographicNo(42);
            omitted.setPhone("604-555-0100");
            omitted.setCellPhone(null);
            var omittedRow = converter.getAsDomainObject(loggedInInfo, omitted);
            new RestPatientPhones(omittedRow, "p", List.of(storedCell, storedPref)).apply(patient, omitted);
            assertThat(omittedRow.getCellPhone()).isEqualTo("604-555-1234");
            assertThat(omittedRow.getExtras()).filteredOn(e -> "demo_cell".equals(e.getKey())).isEmpty();
            assertThat(omittedRow.getExtras()).filteredOn(e -> "phone_preference".equals(e.getKey())).isEmpty();

            // Sending an explicit empty cellPhone ("") still clears both demo_cell and phone_preference.
            var cleared = new DemographicTo1();
            cleared.setDemographicNo(42);
            cleared.setPhone("604-555-0100");
            cleared.setCellPhone("");
            var clearedRow = converter.getAsDomainObject(loggedInInfo, cleared);
            new RestPatientPhones(clearedRow, "p", List.of(storedCell, storedPref)).apply(patient, cleared);
            assertThat(clearedRow.getCellPhone()).isEmpty();
            assertThat(clearedRow.getExtras()).filteredOn(e -> "demo_cell".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(31, ""));
            assertThat(clearedRow.getExtras()).filteredOn(e -> "phone_preference".equals(e.getKey()))
                    .extracting(DemographicExt::getId, DemographicExt::getValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple(32, ""));

            // Renaming the stored demo_cell row to another key while omitting cellPhone leaves cellPhone empty.
            var renamedReq = new DemographicTo1();
            renamedReq.setDemographicNo(42);
            renamedReq.setPhone("604-555-0100");
            renamedReq.setCellPhone(null);
            var renamedExt = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicExtTo1();
            renamedExt.setId(31);
            renamedExt.setDemographicNo(42);
            renamedExt.setKey("wPhoneExt");
            renamedExt.setValue("123");
            renamedReq.setExtras(List.of(renamedExt));
            var renamedRow = converter.getAsDomainObject(loggedInInfo, renamedReq);
            new RestPatientPhones(renamedRow, "p", List.of(storedCell)).apply(patient, renamedReq);
            assertThat(renamedRow.getCellPhone()).isEmpty();
        }

        @Test
        void shouldPreserveLegacyPhoneBytes_whenWholeRecordEditDoesNotChangeThem() throws Exception {
            Demographic stored = new Demographic();
            ReflectionTestUtils.setField(stored, "phone", "416-555-0100");
            ReflectionTestUtils.setField(stored, "phone2", "416.555.0101");
            data.setPhone(stored.getPhone());
            data.setAlternativePhone(stored.getPhone2());
            posted.setPhone(data.getPhone());
            posted.setPhone2(data.getAlternativePhone());
            when(records.findFreshForUpdate(42)).thenReturn(stored);

            assertThat(applyIdentifierWritePolicy()).isNull();
            assertThat(posted.phoneAsNumber().stored()).isEqualTo("416-555-0100");
            assertThat(posted.phone2AsNumber().stored()).isEqualTo("416.555.0101");
        }

        @Test
        void shouldPassOnALockFailure_whenItIsNotAWriteConflict() throws Exception {
            RuntimeException failure = new IllegalStateException(new java.sql.SQLException("FAKE-SQL", "HY000", 1064));
            when(records.findFreshForUpdate(42)).thenThrow(failure);

            assertThat(applyIdentifierWritePolicy()).isSameAs(failure);
        }

        @Test
        void shouldAnswerNotFound_whenThePatientIsGone() throws Exception {
            when(records.findFreshForUpdate(42)).thenReturn(null);

            Throwable thrown = applyIdentifierWritePolicy();

            assertThat(thrown).isInstanceOf(RestHttpException.class);
            assertThat(statusOf(thrown)).isEqualTo(HttpStatus.NOT_FOUND.value());
        }

        /** Runs the private policy step on the posted record; returns what it threw, or null. */
        private Throwable applyIdentifierWritePolicy() throws Exception {
            Method policy = DemographicService.class.getDeclaredMethod(
                    "applyIdentifierWritePolicy", LoggedInInfo.class, DemographicTo1.class, Demographic.class);
            policy.setAccessible(true);
            try {
                policy.invoke(service, loggedInInfo, data, posted);
                return null;
            } catch (InvocationTargetException e) {
                return e.getCause();
            }
        }
    }

    @Nested
    @DisplayName("Write privilege (w) -- POST /demographics and DELETE /demographics/{id}")
    class WritePrivilege {

        @Test
        @DisplayName("should throw 401 when not authenticated for POST /demographics")
        void shouldThrowUnauthorized_whenNotAuthenticated_forCreate() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.createDemographicData(new DemographicTo1()), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should request object-level 'w' and throw 403 when denied for POST /demographics")
        void shouldThrowForbidden_whenWritePrivilegeDenied_forCreate() {
            assertThrowsWithStatus(() -> service.createDemographicData(new DemographicTo1()), HttpStatus.FORBIDDEN);
            verifyObjectPrivilegeRequested("w");
        }

        @Test
        @DisplayName("should throw 401 when not authenticated for DELETE /demographics/{id}")
        void shouldThrowUnauthorized_whenNotAuthenticated_forDelete() {
            loggedInInfo = null;
            assertThrowsWithStatus(() -> service.deleteDemographicData(42), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("should request record-level 'd' for the demographicNo and throw 403 when denied for DELETE /demographics/{id}")
        void shouldThrowForbidden_whenDeletePrivilegeDenied_forDelete() {
            assertThrowsWithStatus(() -> service.deleteDemographicData(42), HttpStatus.FORBIDDEN);
            verifyRecordPrivilegeRequested("d", 42);
        }
    }
}
