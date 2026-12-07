/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashSet;
import java.util.List;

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
    private io.github.carlos_emr.carlos.PMmodule.service.ProgramManager mockProgramManager;

    @Mock
    private io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO mockProgramProviderDao;

    @Mock
    private io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO mockProgramAccessDao;

    @Mock
    private io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager mockCaseManagementManager;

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
        injectDependency(ticklerManager, "ticklerUpdateDao", mockTicklerUpdateDao);
        injectDependency(ticklerManager, "ticklerCommentDao", mockTicklerCommentDao);
        injectDependency(ticklerManager, "ticklerDocsDao", mockTicklerDocsDao);
        injectDependency(ticklerManager, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(ticklerManager, "programManager", mockProgramManager);
        injectDependency(ticklerManager, "programProviderDAO", mockProgramProviderDao);
        injectDependency(ticklerManager, "programAccessDAO", mockProgramAccessDao);
        injectDependency(ticklerManager, "caseManagementManager", mockCaseManagementManager);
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
                    .isInstanceOf(SecurityException.class).hasMessageContaining("_tickler");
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
                    .isInstanceOf(SecurityException.class);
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

    @Nested
    @DisplayName("Audit Hygiene and PHI Protection (#6429)")
    @Tag("security")
    class AuditHygiene {

        @Test
        @DisplayName("should omit comment message PHI and sanitize provider identifier when auditing addComment")
        void shouldOmitMessagePhiAndSanitizeProvider_whenAddingComment() {
            Tickler tickler = createTestTicklerWithId(55);
            when(mockTicklerDao.find(55)).thenReturn(tickler);
            doAnswer(inv -> {
                io.github.carlos_emr.carlos.commn.model.TicklerComment saved = inv.getArgument(0);
                saved.setId(901);
                return null;
            }).when(mockTicklerCommentDao).persist(any());

            String sensitivePhi = "Synthetic patient HIV/mental-health diagnosis follow-up";
            ticklerManager.addComment(mockLoggedInInfo, 55, "999998\r\nFAKE=1", sensitivePhi);

            var dataCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
            logActionMock.verify(() -> LogAction.addLogSynchronous(
                    eq(mockLoggedInInfo), eq("TicklerManager.addComment"), dataCaptor.capture()));
            String audited = dataCaptor.getValue();
            assertThat(audited).doesNotContain(sensitivePhi);
            assertThat(audited).doesNotContain("message=");
            assertThat(audited).doesNotContain("\r").doesNotContain("\n");
            assertThat(audited).contains("ticklerId=55").contains("id=901");
        }

        @Test
        @DisplayName("should refuse addComment when target patient record is locked")
        void shouldDenyAddComment_whenPatientRecordIsLocked() {
            Tickler tickler = createTestTicklerWithId(56);
            when(mockTicklerDao.find(56)).thenReturn(tickler);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, TEST_DEMO_NO)).thenReturn(false);

            assertThatThrownBy(() -> ticklerManager.addComment(mockLoggedInInfo, 56, TEST_PROVIDER, "comment"))
                    .isInstanceOf(SecurityException.class);
            verifyNoInteractions(mockTicklerCommentDao);
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should sanitize demographicNo with LogSafe when auditing getTicklerDTOs")
        void shouldSanitizeDemographicNo_whenAuditingGetTicklerDTOs() {
            io.github.carlos_emr.carlos.commn.model.CustomFilter filter = new io.github.carlos_emr.carlos.commn.model.CustomFilter();
            filter.setDemographicNo("1001\r\nINJECTED");
            when(mockTicklerDao.getTicklerDTOs(any(), eq(0), eq(10))).thenReturn(List.of());

            ticklerManager.getTicklerDTOs(mockLoggedInInfo, filter, 0, 10);

            var dataCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
            logActionMock.verify(() -> LogAction.addLogSynchronous(
                    eq(mockLoggedInInfo), eq("TicklerManager.getTicklerDTOs"), dataCaptor.capture()));
            assertThat(dataCaptor.getValue()).doesNotContain("\r").doesNotContain("\n");
            assertThat(dataCaptor.getValue()).startsWith("demographicNo=1001");
        }
    }

    @Nested
    @DisplayName("CAISI Facility and Program-Role Isolation (#6701)")
    @Tag("security")
    class CaisiFacilityAndProgramScope {

        private io.github.carlos_emr.carlos.model.security.Secrole role(long id, String name) {
            var r = new io.github.carlos_emr.carlos.model.security.Secrole();
            r.setId(id);
            r.setRoleName(name);
            return r;
        }

        private io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider membership(
                String providerNo, long programId, io.github.carlos_emr.carlos.model.security.Secrole role) {
            var pp = new io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider();
            pp.setProviderNo(providerNo);
            pp.setProgramId(programId);
            pp.setRole(role);
            return pp;
        }

        private io.github.carlos_emr.carlos.commn.model.Facility facility(int id) {
            var f = new io.github.carlos_emr.carlos.commn.model.Facility();
            f.setId(id);
            return f;
        }

        @Test
        @DisplayName("should enforce _tickler read privilege on getNumTicklers")
        void shouldEnforceReadPrivilege_onGetNumTicklers() {
            when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_tickler", "r", null)).thenReturn(false);

            assertThatThrownBy(() -> ticklerManager.getNumTicklers(mockLoggedInInfo, new io.github.carlos_emr.carlos.commn.model.CustomFilter()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_tickler)");
            verifyNoInteractions(mockTicklerDao);
        }

        @Test
        @DisplayName("should scope queries to current-facility programs and authorized shared roles")
        void shouldAttachAuthorizedFacilityAndSharedRoleScope_whenQueryingTicklersAndCounts() {
            var nurseRole = role(1L, "Nurse");
            var doctorRole = role(2L, "Doctor");
            var socialWorkerRole = role(3L, "Social Worker");

            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("NURSE1");
            when(mockLoggedInInfo.getCurrentFacility()).thenReturn(facility(1));
            // Caller belongs to Program 10 (Facility 1) and Program 30 (Facility 2).
            when(mockProgramProviderDao.getProgramDomain("NURSE1")).thenReturn(List.of(
                    membership("NURSE1", 10L, nurseRole),
                    membership("NURSE1", 30L, nurseRole)));
            when(mockProgramManager.hasAccessBasedOnCurrentFacility(mockLoggedInInfo, 10)).thenReturn(true);
            when(mockProgramManager.hasAccessBasedOnCurrentFacility(mockLoggedInInfo, 30)).thenReturn(false);

            // Program 10 members: NURSE1 (Nurse), DOC1 (Doctor), SW1 (Social Worker).
            when(mockProgramProviderDao.getProgramProviders(10L)).thenReturn(List.of(
                    membership("NURSE1", 10L, nurseRole),
                    membership("DOC1", 10L, doctorRole),
                    membership("SW1", 10L, socialWorkerRole)));

            // Program 10 grants Nurse shared access to Doctor ticklers, NOT Social Worker ticklers.
            var readDoctorAccess = new io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess();
            readDoctorAccess.setAllRoles(false);
            when(mockProgramAccessDao.getAccessListByProgramId(10L)).thenReturn(List.of(readDoctorAccess));
            when(mockCaseManagementManager.convertProgramAccessListToMap(List.of(readDoctorAccess)))
                    .thenReturn(java.util.Map.of("read ticklers assigned to a doctor", readDoctorAccess));
            when(mockCaseManagementManager.isRoleIncludedInAccess(readDoctorAccess, nurseRole)).thenReturn(true);

            var filter = new io.github.carlos_emr.carlos.commn.model.CustomFilter();
            var filterCaptor = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.CustomFilter.class);
            when(mockTicklerDao.getTicklerDTOs(filterCaptor.capture(), eq(0), eq(25))).thenReturn(List.of());

            ticklerManager.getTicklerDTOs(mockLoggedInInfo, filter, 0, 25);

            var scope = filterCaptor.getValue().getProgramAccessScope();
            assertThat(scope).isNotNull();
            assertThat(scope.emptyResult()).isFalse();
            assertThat(scope.includeUnscopedPrograms()).isTrue();
            assertThat(scope.callerProviderNo()).isEqualTo("NURSE1");
            // Program 30 (other facility) must be excluded; Program 10 permits NURSE1 + shared DOC1, not SW1.
            assertThat(scope.allowedAssigneesByProgram()).containsOnlyKeys(10);
            assertThat(scope.allowedAssigneesByProgram().get(10)).containsExactlyInAnyOrder("NURSE1", "DOC1");
            // Caller's original filter must not be mutated.
            assertThat(filter.getProgramAccessScope()).isNull();

            // Same scope applies to getNumTicklers and paginated getTicklers.
            var countCaptor = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.CustomFilter.class);
            when(mockTicklerDao.getNumTicklers(countCaptor.capture())).thenReturn(2);
            assertThat(ticklerManager.getNumTicklers(mockLoggedInInfo, filter)).isEqualTo(2);
            assertThat(countCaptor.getValue().getProgramAccessScope()).isEqualTo(scope);

            var listCaptor = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.CustomFilter.class);
            when(mockTicklerDao.getTicklers(listCaptor.capture(), eq(0), eq(500), eq(false), eq(false), eq(false), eq(false)))
                    .thenReturn(List.of());
            ticklerManager.getTicklers(mockLoggedInInfo, filter, 0, 500, false, false, false, false);
            assertThat(listCaptor.getValue().getProgramAccessScope()).isEqualTo(scope);
        }

        @Test
        @DisplayName("should mark scope empty when caller explicitly filters for an unauthorized or cross-facility program")
        void shouldSetEmptyScope_whenExplicitProgramIdIsUnauthorized() {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("NURSE1");
            when(mockLoggedInInfo.getCurrentFacility()).thenReturn(facility(1));
            when(mockProgramProviderDao.getProgramDomain("NURSE1")).thenReturn(List.of());

            var filter = new io.github.carlos_emr.carlos.commn.model.CustomFilter();
            filter.setProgramId("30");
            var captor = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.CustomFilter.class);
            when(mockTicklerDao.getTicklerDTOs(captor.capture(), eq(0), eq(10))).thenReturn(List.of());

            ticklerManager.getTicklerDTOs(mockLoggedInInfo, filter, 0, 10);

            assertThat(captor.getValue().getProgramAccessScope().emptyResult()).isTrue();
            assertThat(captor.getValue().getProgramAccessScope().includeUnscopedPrograms()).isFalse();
        }

        @Test
        @DisplayName("should validate isProgramAccessible against current facility and program membership")
        void shouldValidateProgramAccessibility_againstFacilityAndMembership() {
            when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("NURSE1");
            when(mockLoggedInInfo.getCurrentFacility()).thenReturn(facility(1));
            when(mockProgramManager.hasAccessBasedOnCurrentFacility(mockLoggedInInfo, 10)).thenReturn(true);
            when(mockProgramManager.hasAccessBasedOnCurrentFacility(mockLoggedInInfo, 30)).thenReturn(false);
            when(mockProgramProviderDao.getProgramProviderByProviderProgramId("NURSE1", 10L))
                    .thenReturn(List.of(membership("NURSE1", 10L, role(1L, "Nurse"))));
            when(mockProgramProviderDao.getProgramProviderByProviderProgramId("NURSE1", 20L))
                    .thenReturn(List.of());
            when(mockProgramManager.hasAccessBasedOnCurrentFacility(mockLoggedInInfo, 20)).thenReturn(true);

            assertThat(ticklerManager.isProgramAccessible(mockLoggedInInfo, 10)).isTrue();
            assertThat(ticklerManager.isProgramAccessible(mockLoggedInInfo, 20)).isFalse();
            assertThat(ticklerManager.isProgramAccessible(mockLoggedInInfo, 30)).isFalse();
            assertThat(ticklerManager.isProgramAccessible(mockLoggedInInfo, 0)).isFalse();
            assertThat(ticklerManager.isProgramAccessible(mockLoggedInInfo, null)).isFalse();
        }

        @Test
        @DisplayName("should safely filter mixed-case roles and missing assignee program memberships in filterTicklersByAccess")
        void shouldHandleMixedCaseRolesAndMissingAssigneeMembership_inFilterTicklersByAccess() {
            var caseManagerRole = role(5L, "Case Manager");
            Tickler sameRole = createTestTicklerWithId(1);
            sameRole.setProgramId(10);
            sameRole.setCreator("OTHER1");
            sameRole.setTaskAssignedTo("CM2");

            Tickler unassignedAssignee = createTestTicklerWithId(2);
            unassignedAssignee.setProgramId(10);
            unassignedAssignee.setCreator("OTHER1");
            unassignedAssignee.setTaskAssignedTo("OUTSIDER");

            Tickler legacyZero = createTestTicklerWithId(3);
            legacyZero.setProgramId(0);

            when(mockProgramProviderDao.getProgramProviderByProviderProgramId("CM1", 10L))
                    .thenReturn(List.of(membership("CM1", 10L, caseManagerRole)));
            when(mockProgramProviderDao.getProgramProviderByProviderProgramId("CM2", 10L))
                    .thenReturn(List.of(membership("CM2", 10L, caseManagerRole)));
            when(mockProgramProviderDao.getProgramProviderByProviderProgramId("OUTSIDER", 10L))
                    .thenReturn(List.of());
            when(mockProgramAccessDao.getAccessListByProgramId(10L)).thenReturn(List.of());
            when(mockCaseManagementManager.convertProgramAccessListToMap(List.of())).thenReturn(java.util.Map.of());

            List<Tickler> filtered = ticklerManager.filterTicklersByAccess(
                    List.of(sameRole, unassignedAssignee, legacyZero), "CM1", "10");

            assertThat(filtered).extracting(Tickler::getId).containsExactly(1, 3);
        }
    }
}
