/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.tickler.manager;

import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerCommentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerUpdateDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.managers.TicklerManagerImpl;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.tickler.TicklerUnitTestBase;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TicklerManager business logic.
 *
 * <p>This test class demonstrates unit testing of service/manager layer components.
 * It focuses on business logic validation, workflow orchestration, and security
 * checks without requiring database access or Spring context.</p>
 *
 * <p><b>Key Patterns Demonstrated:</b></p>
 * <ul>
 *   <li>Validation logic testing</li>
 *   <li>Security privilege verification</li>
 *   <li>Business rule enforcement</li>
 *   <li>Manager-DAO interaction patterns</li>
 * </ul>
 *
 * @since 2025-01-17
 * @see TicklerManagerImpl
 * @see TicklerUnitTestBase
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Tickler Manager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
public class TicklerManagerUnitTest extends TicklerUnitTestBase {

    @Mock
    private TicklerDao mockTicklerDao;

    @Mock
    private TicklerUpdateDao mockTicklerUpdateDao;

    @Mock
    private TicklerCommentDao mockTicklerCommentDao;

    @Mock
    private TicklerDocsDao mockTicklerDocsDao;

    @Mock
    private PatientLabRoutingDao patientRoutes;

    private TicklerManagerImpl ticklerManager;

    @BeforeEach
    void setUp() {
        // Register mocks for SpringUtils
        registerMock(TicklerDao.class, mockTicklerDao);
        registerMock(TicklerUpdateDao.class, mockTicklerUpdateDao);
        registerMock(TicklerCommentDao.class, mockTicklerCommentDao);

        // Security manager returns true for all privilege checks in unit tests
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any()))
            .thenReturn(true);

        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(TEST_DEMO_NO))).thenReturn(true);
        lenient().when(mockTicklerDao.lockPatientForUpdate(anyInt())).thenReturn(java.util.List.of(TEST_DEMO_NO));

        // Create manager instance
        ticklerManager = new TicklerManagerImpl();

        // Inject dependencies using reflection
        injectDependency(ticklerManager, "ticklerDao", mockTicklerDao);
        injectDependency(ticklerManager, "patientLabRoutingDao", patientRoutes);
        injectDependency(ticklerManager, "ticklerUpdateDao", mockTicklerUpdateDao);
        injectDependency(ticklerManager, "ticklerCommentDao", mockTicklerCommentDao);
        injectDependency(ticklerManager, "ticklerDocsDao", mockTicklerDocsDao);
        injectDependency(ticklerManager, "securityInfoManager", mockSecurityInfoManager);
    }

    @ParameterizedTest
    @CsvSource({
            "viewer, nurse, true",
            "other, physician, true",
            "other, nurse, false"
    })
    void shouldRespectCreatorAndRoleAccess_whenNoExplicitGrantExists(
            String creator, String viewerRole, boolean expectedAccess) {
        ProgramProviderDAO providers = mock(ProgramProviderDAO.class);
        ProgramAccessDAO access = mock(ProgramAccessDAO.class);
        CaseManagementManager cases = mock(CaseManagementManager.class);
        injectDependency(ticklerManager, "programProviderDAO", providers);
        injectDependency(ticklerManager, "programAccessDAO", access);
        injectDependency(ticklerManager, "caseManagementManager", cases);

        ProgramProvider viewer = new ProgramProvider();
        viewer.setRole(new Secrole(viewerRole, viewerRole));
        ProgramProvider assignee = new ProgramProvider();
        assignee.setRole(new Secrole("physician", "physician"));
        when(providers.getProgramProviderByProviderProgramId("viewer", 7L)).thenReturn(List.of(viewer));
        when(providers.getProgramProviderByProviderProgramId("assignee", 7L)).thenReturn(List.of(assignee));
        when(cases.convertProgramAccessListToMap(anyList())).thenReturn(Map.of());

        Tickler tickler = new Tickler();
        tickler.setCreator(creator);
        tickler.setProgramId(7);
        tickler.setTaskAssignedTo("assignee");

        List<Tickler> visible = ticklerManager.filterTicklersByAccess(List.of(tickler), "viewer", "7");
        assertThat(visible).isEqualTo(expectedAccess ? List.of(tickler) : List.of());
    }

    @Nested
    @DisplayName("Scalar note authorization lookup")
    class ScalarNoteAuthorizationLookup {
        @Test
        void shouldAuditScalarPatientLookup_withoutLoadingTicklerDetails() {
            when(mockTicklerDao.findDemographicNos(17)).thenReturn(List.of(TEST_DEMO_NO));
            assertThat(ticklerManager.getTicklerDemographicNo(mockLoggedInInfo, 17)).isEqualTo(TEST_DEMO_NO);
            logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo,
                    "TicklerManager.getTickler", "id=17"));
            logActionMock.verifyNoMoreInteractions();
            verify(mockTicklerDao).findDemographicNos(17);
            verifyNoMoreInteractions(mockTicklerDao);
        }

        @Test
        void shouldAuditMissingScalarPatient_withoutLoadingAnyEntity() {
            assertThat(ticklerManager.getTicklerDemographicNo(mockLoggedInInfo, 17)).isNull();
            logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo,
                    "TicklerManager.getTickler", ""));
            logActionMock.verifyNoMoreInteractions();
            verify(mockTicklerDao).findDemographicNos(17);
            verifyNoMoreInteractions(mockTicklerDao);
        }

        @Test
        void shouldKeepExistingTicklerAuditIdentity_whenTheStoredPatientIsUnassigned() {
            when(mockTicklerDao.findDemographicNos(17)).thenReturn(java.util.Collections.singletonList(null));
            assertThat(ticklerManager.getTicklerDemographicNo(mockLoggedInInfo, 17)).isNull();
            logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo,
                    "TicklerManager.getTickler", "id=17"));
            logActionMock.verifyNoMoreInteractions();
            verify(mockTicklerDao).findDemographicNos(17);
            verifyNoMoreInteractions(mockTicklerDao);
        }

        @Test
        void shouldRejectMissingReadPrivilege_beforeScalarLookupOrAudit() {
            when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", "r", null)).thenReturn(false);
            assertThatThrownBy(() -> ticklerManager.getTicklerDemographicNo(mockLoggedInInfo, 17))
                    .isInstanceOf(RuntimeException.class).hasMessageContaining("_tickler");
            logActionMock.verifyNoInteractions();
            verifyNoInteractions(mockTicklerDao);
        }
    }

    @Nested
    @DisplayName("Validation Logic")
    @Tag("read")
    class ValidationLogic {

        @Test
        @DisplayName("should validate tickler with all required fields")
        void shouldValidateTickler_whenAllRequiredFieldsPresent() {
            // Given - Valid tickler
            Tickler validTickler = createTestTickler();

            // When
            boolean isValid = ticklerManager.validateTicklerIsValid(validTickler);

            // Then
            assertThat(isValid).isTrue();
        }

        @Test
        @DisplayName("should reject tickler missing demographic number")
        void shouldRejectTickler_whenDemographicNumberMissing() {
            // Given - Invalid tickler
            Tickler invalidTickler = createTestTickler();
            invalidTickler.setDemographicNo(null);

            // When
            boolean isValid = ticklerManager.validateTicklerIsValid(invalidTickler);

            // Then
            assertThat(isValid).isFalse();
        }

        @Test
        @DisplayName("should reject tickler with zero demographic number")
        void shouldRejectTickler_whenDemographicNumberIsZero() {
            // Given - Invalid tickler
            Tickler invalidTickler = createTestTickler();
            invalidTickler.setDemographicNo(0);

            // When
            boolean isValid = ticklerManager.validateTicklerIsValid(invalidTickler);

            // Then
            assertThat(isValid).isFalse();
        }

        @Test
        @DisplayName("should reject tickler missing creator")
        void shouldRejectTickler_whenCreatorMissing() {
            // Given
            Tickler invalidTickler = createTestTickler();
            invalidTickler.setCreator("");

            // When
            boolean isValid = ticklerManager.validateTicklerIsValid(invalidTickler);

            // Then
            assertThat(isValid).isFalse();
        }

        @Test
        @DisplayName("should reject null tickler")
        void shouldRejectTickler_whenNull() {
            // When
            boolean isValid = ticklerManager.validateTicklerIsValid(null);

            // Then
            assertThat(isValid).isFalse();
        }
    }

    @Nested
    @DisplayName("Business Operations")
    @Tag("create")
    @Tag("update")
    class BusinessOperations {

        @Test
        @DisplayName("should persist valid tickler when adding")
        void shouldPersistValidTickler_whenAdding() {
            // Given
            Tickler validTickler = createTestTickler();

            // When
            boolean success = ticklerManager.addTickler(mockLoggedInInfo, validTickler);

            // Then
            assertThat(success).isTrue();
            verify(mockTicklerDao).persist(validTickler);
        }

        @Test
        @DisplayName("should not persist invalid tickler")
        void shouldNotPersistTickler_whenInvalid() {
            // Given
            Tickler invalidTickler = createInvalidTickler();

            // When
            boolean success = ticklerManager.addTickler(mockLoggedInInfo, invalidTickler);

            // Then
            assertThat(success).isFalse();
            verify(mockTicklerDao, never()).persist(any());
        }

        @Test
        @DisplayName("should persist new updates when updating tickler")
        void shouldPersistNewUpdates_whenUpdatingTickler() {
            // Given
            Tickler tickler = createTestTicklerWithId(123);
            TicklerUpdate newUpdate = new TicklerUpdate();
            newUpdate.setId(null); // New update with no ID
            newUpdate.setTicklerNo(123);

            tickler.setUpdates(new HashSet<>());
            tickler.getUpdates().add(newUpdate);

            // When
            boolean success = ticklerManager.updateTickler(mockLoggedInInfo, tickler);

            // Then
            assertThat(success).isTrue();
            verify(mockTicklerUpdateDao).persist(newUpdate);
            verify(mockTicklerDao).merge(tickler);
        }

        @Test
        @DisplayName("should not update invalid tickler")
        void shouldNotUpdateTickler_whenInvalid() {
            // Given
            Tickler invalidTickler = createTestTicklerWithId(456);
            invalidTickler.setTaskAssignedTo(null); // Make it invalid

            // When
            boolean success = ticklerManager.updateTickler(mockLoggedInInfo, invalidTickler);

            // Then
            assertThat(success).isFalse();
            verify(mockTicklerDao, never()).merge(any());
            verify(mockTicklerUpdateDao, never()).persist(any());
        }
    }

    @Nested
    @DisplayName("Linked Tickler Lookups")
    @Tag("read")
    class LinkedTicklerLookups {
        @Test
        void shouldLoadAcrossAssignees_whenVersionsBelongToTheSelectedPatient() {
            Set<Integer> patient = Set.of(TEST_DEMO_NO);
            when(patientRoutes.findDemographicNosByLabTypeAndLabNos("HL7", List.of(1, 2, 3, 4, 5)))
                    .thenReturn(Map.of(1, patient, 2, patient, 3, Set.of(98765), 4, Set.of(TEST_DEMO_NO, 98765)));
            when(mockTicklerDocsDao.findTicklerIdsByLabs(List.of(1, 2), "HL7")).thenReturn(List.of(10, 20));
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
            Tickler mine = createTestTicklerWithId(10);
            mine.setTaskAssignedTo(TEST_PROVIDER);
            Tickler other = createTestTicklerWithId(20);
            other.setStatus(Tickler.STATUS.C);
            when(mockTicklerDao.findByTicklerNosDemo(List.of(10, 20), TEST_DEMO_NO)).thenReturn(List.of(other, mine));

            assertThat(ticklerManager.getTicklersForLabDisplay(mockLoggedInInfo, 2, "1,2,2,3,4,5", TEST_DEMO_NO))
                    .extracting(Tickler::getId).containsExactly(10, 20);
        }

        @Test
        void shouldCountOnlyVisibleTicklers_whenPagingAcrossRestrictedPrograms() {
            var domain = mock(ProgramManager.class);
            injectDependency(ticklerManager, "programManager", domain);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
            var filter = new CustomFilter();
            Tickler hidden = createTestTicklerWithId(1);
            hidden.setProgramId(7);
            Tickler first = createTestTicklerWithId(2);
            first.setProgramId(null);
            Tickler second = createTestTicklerWithId(3);
            second.setProgramId(0);
            when(mockTicklerDao.getTicklers(filter, 0, 200)).thenReturn(java.util.Collections.nCopies(200, hidden));
            when(mockTicklerDao.getTicklers(filter, 200, 200)).thenReturn(List.of(first, second));
            try (var properties = mockStatic(CarlosProperties.class)) {
                CarlosProperties configuration = mock(CarlosProperties.class);
                properties.when(CarlosProperties::getInstance).thenReturn(configuration);
                when(configuration.isFacilityFilteringEnabled()).thenReturn(true);
                assertThat(ticklerManager.getTicklers(mockLoggedInInfo, filter, 1, 1)).containsExactly(second);
            }
        }

        @Test
        void shouldRespectTheViewersProgramAccess_whenFacilityFilteringIsEnabled() {
            var domain = mock(ProgramManager.class);
            var program = mock(Program.class);
            when(program.getId()).thenReturn(7);
            when(domain.getProgramDomain(TEST_PROVIDER)).thenReturn(List.of(program));
            injectDependency(ticklerManager, "programManager", domain);
            ProgramProviderDAO programs = mock(ProgramProviderDAO.class);
            injectDependency(ticklerManager, "programProviderDAO", programs);
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
            when(patientRoutes.findDemographicNosByLabTypeAndLabNos("HL7", List.of(2)))
                    .thenReturn(Map.of(2, Set.of(TEST_DEMO_NO)));
            when(mockTicklerDocsDao.findTicklerIdsByLabs(List.of(2), "HL7")).thenReturn(List.of(10));
            Tickler restricted = createTestTicklerWithId(10);
            restricted.setProgramId(7);
            when(mockTicklerDao.findByTicklerNosDemo(List.of(10), TEST_DEMO_NO)).thenReturn(List.of(restricted));

            try (var properties = mockStatic(CarlosProperties.class)) {
                CarlosProperties configuration = mock(CarlosProperties.class);
                properties.when(CarlosProperties::getInstance).thenReturn(configuration);
                when(configuration.isFacilityFilteringEnabled()).thenReturn(true);
                assertThat(ticklerManager.getTicklersForLabDisplay(mockLoggedInInfo, 2, "2", TEST_DEMO_NO)).isEmpty();
                verify(programs).getProgramProviderByProviderProgramId(TEST_PROVIDER, 7L);
            }
        }

        @Test
        void shouldUseOnlyTheSelectedReport_whenHistoryDoesNotContainIt() {
            when(patientRoutes.findDemographicNosByLabTypeAndLabNos("HL7", List.of(2)))
                    .thenReturn(Map.of(2, Set.of(TEST_DEMO_NO)));

            assertThat(ticklerManager.getTicklersForLabDisplay(mockLoggedInInfo, 2, "11,12", TEST_DEMO_NO)).isEmpty();
            verify(mockTicklerDocsDao).findTicklerIdsByLabs(List.of(2), "HL7");
            verifyNoInteractions(mockTicklerDao);
        }

        @Test
        void shouldHideLinks_whenSelectedLabHasChangedPatients() {
            when(patientRoutes.findDemographicNosByLabTypeAndLabNos("HL7", List.of(1, 2)))
                    .thenReturn(Map.of(1, Set.of(TEST_DEMO_NO), 2, Set.of(98765)));

            assertThat(ticklerManager.getTicklersForLabDisplay(mockLoggedInInfo, 2, "1,2", TEST_DEMO_NO)).isEmpty();
            verifyNoInteractions(mockTicklerDocsDao, mockTicklerDao);
        }

        @ParameterizedTest
        @CsvSource({"false,true,true", "true,false,true", "true,true,false"})
        void shouldSkipLinks_whenTicklerReadOrChartAccessIsDenied(boolean global, boolean patient, boolean chart) {
            lenient().when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", "r", null)).thenReturn(global);
            lenient().when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", "r", TEST_DEMO_NO.toString()))
                    .thenReturn(patient);
            lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, TEST_DEMO_NO))
                    .thenReturn(chart);

            assertThat(ticklerManager.getTicklersForLabDisplay(mockLoggedInInfo, 2, "1,2", TEST_DEMO_NO)).isEmpty();
            verifyNoInteractions(patientRoutes, mockTicklerDocsDao, mockTicklerDao);
        }


        @Test
        @DisplayName("should batch load provider ticklers when lab has multiple links")
        void shouldBatchLoadProviderTicklers_whenLabHasMultipleLinks() {
            // Given
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
            List<TicklerDocs> links = List.of(createLink(10), createLink(20));
            Tickler ticklerOne = createTestTicklerWithId(10);
            Tickler ticklerTwo = createTestTicklerWithId(20);

            when(mockTicklerDocsDao.findByLab(321, "HL7")).thenReturn(links);
            when(mockTicklerDao.findByTicklerNosAssignedTo(List.of(10, 20), TEST_PROVIDER, TEST_DEMO_NO))
                    .thenReturn(List.of(ticklerOne, ticklerTwo));

            // When
            List<Tickler> result = ticklerManager.getTicklerByLabId(mockLoggedInInfo, 321, TEST_DEMO_NO);

            // Then
            assertThat(result).extracting(Tickler::getId).containsExactlyInAnyOrder(10, 20);
            verify(mockTicklerDao).findByTicklerNosAssignedTo(List.of(10, 20), TEST_PROVIDER, TEST_DEMO_NO);
            verify(mockTicklerDao, never()).findByTicklerNoAssignedTo(anyInt(), anyString(), anyInt());
        }

        @Test
        @DisplayName("should batch load lab ticklers for any provider")
        void shouldBatchLoadLabTicklers_whenAnyProviderIsRequested() {
            // Given
            List<TicklerDocs> links = List.of(createLink(30), createLink(40));
            Tickler ticklerOne = createTestTicklerWithId(30);
            Tickler ticklerTwo = createTestTicklerWithId(40);

            when(mockTicklerDocsDao.findByLab(654, "HL7")).thenReturn(links);
            when(mockTicklerDao.findByTicklerNosDemo(List.of(30, 40), TEST_DEMO_NO))
                    .thenReturn(List.of(ticklerOne, ticklerTwo));

            // When
            List<Tickler> result = ticklerManager.getTicklerByLabIdAnyProvider(mockLoggedInInfo, 654, TEST_DEMO_NO);

            // Then
            assertThat(result).extracting(Tickler::getId).containsExactlyInAnyOrder(30, 40);
            verify(mockTicklerDao).findByTicklerNosDemo(List.of(30, 40), TEST_DEMO_NO);
            verify(mockTicklerDao, never()).findByTicklerNoDemo(anyInt(), anyInt());
        }

        @Test
        @DisplayName("should leave out a lab's ticklers when tickler read is denied for their patient")
        void shouldOmitLabTicklers_whenTicklerReadDeniedForPatient() {
            // The entry check proves the global right only; the patient-specific denial wins.
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn(TEST_PROVIDER);
            Tickler tickler = createTestTicklerWithId(10);
            tickler.setDemographicNo(TEST_DEMO_NO);
            when(mockTicklerDocsDao.findByLab(321, "HL7")).thenReturn(List.of(createLink(10)));
            when(mockTicklerDao.findByTicklerNosAssignedTo(List.of(10), TEST_PROVIDER, TEST_DEMO_NO)).thenReturn(List.of(tickler));
            when(mockTicklerDao.findByTicklerNosDemo(List.of(10), TEST_DEMO_NO)).thenReturn(List.of(tickler));
            when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", "r", String.valueOf(TEST_DEMO_NO))).thenReturn(false);

            assertThat(ticklerManager.getTicklerByLabId(mockLoggedInInfo, 321, TEST_DEMO_NO)).isEmpty();
            assertThat(ticklerManager.getTicklerByLabIdAnyProvider(mockLoggedInInfo, 321, TEST_DEMO_NO)).isEmpty();
        }

        /**
         * Creates a minimal ticklerdocs lab attachment for linked-lab lookup tests.
         *
         * @param ticklerNo Integer the linked tickler identifier
         * @return TicklerDocs the simulated attachment row
         */
        private TicklerDocs createLink(Integer ticklerNo) {
            TicklerDocs link = new TicklerDocs();
            link.setTicklerId(ticklerNo);
            link.setDocType(TicklerDocs.DOCTYPE_LAB);
            link.setLabType("HL7");
            return link;
        }
    }

    @Nested
    @DisplayName("Clinical record retention on deletion")
    @Tag("delete")
    class DeleteTickler {

        @ParameterizedTest
        @EnumSource(value = Tickler.STATUS.class, names = {"A", "C"})
        @DisplayName("should retain the task and comments and append history when marking deleted")
        void shouldRetainClinicalRecord_whenMarkingDeleted(Tickler.STATUS initialStatus) {
            Integer ticklerId = 77;
            Tickler tickler = createTestTicklerWithId(ticklerId);
            tickler.setStatus(initialStatus);
            var comment = new io.github.carlos_emr.carlos.commn.model.TicklerComment();
            comment.setId(101);
            tickler.getComments().add(comment);
            TicklerUpdate history = new TicklerUpdate();
            history.setId(102);
            tickler.getUpdates().add(history);
            when(mockTicklerDao.find(ticklerId)).thenReturn(tickler);

            ticklerManager.deleteTickler(mockLoggedInInfo, ticklerId, TEST_PROVIDER);

            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
            assertThat(tickler.getMessage()).isEqualTo(TEST_MESSAGE);
            assertThat(tickler.getComments()).singleElement().isSameAs(comment);
            assertThat(tickler.getUpdates()).singleElement().isSameAs(history);
            var update = org.mockito.ArgumentCaptor.forClass(TicklerUpdate.class);
            verify(mockTicklerUpdateDao).persist(update.capture());
            assertThat(update.getValue().getTicklerNo()).isEqualTo(77);
            assertThat(update.getValue().getStatus()).isEqualTo(Tickler.STATUS.D);
            assertThat(update.getValue().getProviderNo()).isEqualTo(TEST_PROVIDER);
            verify(mockTicklerDao).lockPatientForUpdate(ticklerId);
            verify(mockTicklerDao).find(ticklerId);
            verify(mockTicklerDao).merge(tickler);
            verifyNoMoreInteractions(mockTicklerDao, mockTicklerUpdateDao);
            verifyNoInteractions(mockTicklerCommentDao, mockTicklerDocsDao);
        }

        @Test
        @DisplayName("should retain an already deleted task without rewriting history")
        void shouldRetainDeletedTask_whenDeletedAgain() {
            Integer ticklerId = 78;
            Tickler tickler = createTestTicklerWithId(ticklerId);
            tickler.setStatus(Tickler.STATUS.D);
            when(mockTicklerDao.find(ticklerId)).thenReturn(tickler);

            ticklerManager.deleteTickler(mockLoggedInInfo, ticklerId, TEST_PROVIDER);

            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
            verify(mockTicklerDao).lockPatientForUpdate(ticklerId);
            verify(mockTicklerDao).find(ticklerId);
            verifyNoMoreInteractions(mockTicklerDao);
            verifyNoInteractions(mockTicklerUpdateDao, mockTicklerCommentDao, mockTicklerDocsDao);
        }
    }
    /**
     * Ticklers stored before patient scoping could have no patient (demographic_no 0 or NULL).
     * They cannot be created any more, but they must still be completable and deletable.
     */
    @Nested
    @DisplayName("Legacy ticklers stored without a patient")
    @Tag("update")
    class LegacyPatientlessTicklers {

        @ParameterizedTest
        @org.junit.jupiter.params.provider.NullSource
        @org.junit.jupiter.params.provider.ValueSource(ints = {0})
        @DisplayName("should complete a stored tickler that has no patient")
        void shouldCompleteStoredTickler_whenItHasNoPatient(Integer storedPatient) {
            Integer ticklerId = 90;
            Tickler tickler = createTestTicklerWithId(ticklerId);
            tickler.setDemographicNo(storedPatient);
            when(mockTicklerDao.lockPatientForUpdate(ticklerId)).thenReturn(java.util.Collections.singletonList(storedPatient));
            when(mockTicklerDao.find(ticklerId)).thenReturn(tickler);

            ticklerManager.completeTickler(mockLoggedInInfo, ticklerId, TEST_PROVIDER);

            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
            verify(mockTicklerDao).merge(tickler);
            verify(mockTicklerUpdateDao).persist(any(TicklerUpdate.class));
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.NullSource
        @org.junit.jupiter.params.provider.ValueSource(ints = {0})
        @DisplayName("should delete a stored tickler that has no patient")
        void shouldDeleteStoredTickler_whenItHasNoPatient(Integer storedPatient) {
            Integer ticklerId = 91;
            Tickler tickler = createTestTicklerWithId(ticklerId);
            tickler.setDemographicNo(storedPatient);
            when(mockTicklerDao.lockPatientForUpdate(ticklerId)).thenReturn(java.util.Collections.singletonList(storedPatient));
            when(mockTicklerDao.find(ticklerId)).thenReturn(tickler);

            ticklerManager.deleteTickler(mockLoggedInInfo, ticklerId, TEST_PROVIDER);

            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
            verify(mockTicklerDao).merge(tickler);
        }

        @Test
        @DisplayName("should still require the global update right for a tickler that has no patient")
        void shouldRequireGlobalUpdateRight_whenStoredTicklerHasNoPatient() {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_tickler"), eq("u"), any())).thenReturn(false);

            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> ticklerManager.completeTickler(mockLoggedInInfo, 90, TEST_PROVIDER))
                    .isInstanceOf(RuntimeException.class);
            verifyNoInteractions(mockTicklerDao, mockTicklerUpdateDao);
        }

        @Test
        @DisplayName("should still refuse to create a tickler without a patient")
        void shouldRefuseNewTickler_whenItHasNoPatient() {
            Tickler tickler = createTestTickler();
            tickler.setDemographicNo(0);

            assertThat(ticklerManager.addTickler(mockLoggedInInfo, tickler)).isFalse();
            verify(mockTicklerDao, never()).persist(any());
        }
    }
    /** The task lists' bulk Complete and Delete: a status another user set is not written over. */
    @Nested
    @DisplayName("Conditional status change from a task list")
    @Tag("update")
    class ConditionalStatusChange {

        private Tickler stored(int id, Tickler.STATUS status) {
            Tickler tickler = createTestTicklerWithId(id);
            tickler.setStatus(status);
            when(mockTicklerDao.findForUpdate(id)).thenReturn(tickler);
            return tickler;
        }

        @Test
        @DisplayName("should hand the edit the locked tickler without running the join-fetching detail query")
        void shouldReturnTheLockedTickler_withoutTheDetailQuery() {
            Tickler tickler = stored(81, Tickler.STATUS.A);

            Tickler forEdit = ticklerManager.getTicklerForUpdate(mockLoggedInInfo, 81);

            // The detail query join-fetches the program. After the locked load it fails for a tickler
            // added outside a program (program_id 0 names no row), which is every tickler the Add
            // Tickler form stores on an install without programs: Edit Tickler answered HTTP 500.
            assertThat(forEdit).isSameAs(tickler);
            verify(mockTicklerDao).findForUpdate(81);
            verify(mockTicklerDao, never()).find(any(Integer.class));
            verify(mockTicklerDao, never()).find(anyInt());
        }

        @Test
        @DisplayName("should not complete a task that was deleted after the list was rendered")
        void shouldLeaveDeletedTask_whenStaleListCompletesIt() {
            Tickler tickler = stored(80, Tickler.STATUS.D);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 80, TEST_PROVIDER,
                    Tickler.STATUS.A, Tickler.STATUS.C);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.STALE);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
            verify(mockTicklerDao).findForUpdate(80);
            verify(mockTicklerDao, never()).merge(any());
            verifyNoInteractions(mockTicklerUpdateDao);
        }

        @Test
        @DisplayName("should not delete a task that was completed after the list was rendered")
        void shouldLeaveCompletedTask_whenStaleListDeletesIt() {
            Tickler tickler = stored(81, Tickler.STATUS.C);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 81, TEST_PROVIDER,
                    Tickler.STATUS.A, Tickler.STATUS.D);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.STALE);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
            verifyNoInteractions(mockTicklerUpdateDao);
        }

        @Test
        @DisplayName("should apply the change and write history when the task is as the list showed it")
        void shouldApplyChange_whenTaskIsAsRendered() {
            Tickler tickler = stored(82, Tickler.STATUS.A);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 82, TEST_PROVIDER,
                    Tickler.STATUS.A, Tickler.STATUS.C);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.APPLIED);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
            var update = org.mockito.ArgumentCaptor.forClass(TicklerUpdate.class);
            verify(mockTicklerUpdateDao).persist(update.capture());
            assertThat(update.getValue().getStatus()).isEqualTo(Tickler.STATUS.C);
            assertThat(update.getValue().getProviderNo()).isEqualTo(TEST_PROVIDER);
            verify(mockTicklerDao).merge(tickler);
        }

        @Test
        @DisplayName("should report nothing to do when someone else already made the same change")
        void shouldReportUnchanged_whenTaskAlreadyHasTheRequestedStatus() {
            stored(83, Tickler.STATUS.C);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 83, TEST_PROVIDER,
                    Tickler.STATUS.A, Tickler.STATUS.C);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.UNCHANGED);
            verify(mockTicklerDao, never()).merge(any());
            verifyNoInteractions(mockTicklerUpdateDao);
        }

        @Test
        @DisplayName("should never complete a deleted task when the list posted no rendered status")
        void shouldLeaveDeletedTask_whenCompletedWithoutRenderedStatus() {
            Tickler tickler = stored(84, Tickler.STATUS.D);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 84, TEST_PROVIDER,
                    null, Tickler.STATUS.C);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.STALE);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
        }

        @Test
        @DisplayName("should apply an unversioned change the lists offer")
        void shouldApplyChange_whenNoRenderedStatusAndTransitionIsOffered() {
            Tickler tickler = stored(85, Tickler.STATUS.C);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 85, TEST_PROVIDER,
                    null, Tickler.STATUS.D);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.APPLIED);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.D);
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.NullSource
        @org.junit.jupiter.params.provider.ValueSource(ints = {0})
        @DisplayName("should complete a legacy task that has no patient")
        void shouldApplyChange_whenStoredTicklerHasNoPatient(Integer storedPatient) {
            Tickler tickler = stored(86, Tickler.STATUS.A);
            tickler.setDemographicNo(storedPatient);

            var change = ticklerManager.updateStatusIfCurrent(mockLoggedInInfo, 86, TEST_PROVIDER,
                    Tickler.STATUS.A, Tickler.STATUS.C);

            assertThat(change).isEqualTo(io.github.carlos_emr.carlos.managers.TicklerManager.StatusChange.APPLIED);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
        }

        @Test
        @DisplayName("should refuse a patient the caller may not update before comparing or writing")
        void shouldDenyPatient_beforeChangingStatus() {
            Tickler tickler = stored(87, Tickler.STATUS.A);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(TEST_DEMO_NO))).thenReturn(false);

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> ticklerManager.updateStatusIfCurrent(
                    mockLoggedInInfo, 87, TEST_PROVIDER, Tickler.STATUS.A, Tickler.STATUS.C))
                    .isInstanceOf(io.github.carlos_emr.carlos.commn.exception.AccessDeniedException.class);
            assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.A);
            verifyNoInteractions(mockTicklerUpdateDao);
        }
    }
}
