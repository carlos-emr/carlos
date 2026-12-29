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
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListNameUtil;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;

import jakarta.servlet.http.HttpServletRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Focused regression coverage for the POST-only waiting-list mutation 2Actions
 * introduced during the JSP migration.
 *
 * @since 2026-04-14
 */
@DisplayName("Waiting-list mutation 2Actions")
@Tag("unit")
@Tag("waitinglist")
@Tag("security")
class WLMutationControllersTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<WLWaitingListUtil> waitingListUtilMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private WaitingListAvailabilityService mockWaitingListAvailability;

    private final ProviderPreference providerPreference = new ProviderPreference();

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setContextPath("/carlos");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
            .thenReturn(true);
        registerMock(WaitingListAvailabilityService.class, mockWaitingListAvailability);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);

        waitingListUtilMock = mockStatic(WLWaitingListUtil.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (waitingListUtilMock != null) waitingListUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    /**
     * Stubs the per-patient write snapshot the row update consults (through
     * {@code ReportCohortAccessResolver}) after the general {@code _demographic} write check.
     */
    private void grantRowWrite(int demographicNo, boolean allowed) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(demographicNo)).thenReturn(allowed);
        when(snapshot.hasPrivilege("_demographic", SecurityInfoManager.WRITE, String.valueOf(demographicNo)))
            .thenReturn(allowed);
        when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(snapshot);
    }

    @Nested
    @DisplayName("WLAdd2WaitingListController")
    class AddAction {

        /**
         * Only these tests get a session provider preference: the SetupDisplayWaitingList
         * tests below rely on its absence to stop the page render after the mutation.
         */
        @BeforeEach
        void setUpProviderPreference() {
            providerPreference.setMyGroupNo("clinicA");
            mockRequest.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, providerPreference);
        }

        @Test
        @DisplayName("should reject GET with 405 before any privilege check")
        void shouldRejectGetWith405_beforeAnyPrivilegeCheck() throws Exception {
            mockRequest.setMethod("GET");

            DeclaredMethods.refuse(newController(WLAdd2WaitingListController.class), "execute", mockRequest, mockResponse);

            assertThat(mockResponse.getStatus()).isEqualTo(405);
            verifyNoInteractions(mockSecurityInfoManager);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should throw SecurityException when demographic write privilege is denied")
        void shouldThrowSecurityException_whenPrivilegeDenied() {
            mockRequest.setMethod("POST");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);

            WLAdd2WaitingListController action = newController(WLAdd2WaitingListController.class);

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

            waitingListUtilMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "0", "-1", "abc", "1 OR 1=1"})
        @DisplayName("should return 400 when listId is invalid")
        void shouldReturn400_whenListIdIsInvalid(String invalidListId) throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", invalidListId);
            mockRequest.setParameter("demographicNo", "123");

            String result = newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "0", "-1", "abc", "123<script>"})
        @DisplayName("should return 400 when demographicNo is invalid")
        void shouldReturn400_whenDemographicNoIsInvalid(String invalidDemographicNo) throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "7");
            mockRequest.setParameter("demographicNo", invalidDemographicNo);

            String result = newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should add to waiting list and redirect to demographic edit when valid POST")
        void shouldAddToWaitingListAndRedirect_whenValidPost() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "7");
            mockRequest.setParameter("demographicNo", "123");
            mockRequest.setParameter("waitingListNote", "Needs evening slot");
            mockRequest.setParameter("onListSince", "2026-04-14");
            grantRowWrite(123, true);
            when(mockWaitingListAvailability.mutateIfSelectable(eq(providerPreference), eq(7), any())).thenAnswer(call -> {
                call.<Runnable>getArgument(2).run();
                return true;
            });

            DeclaredRights.check(newController(WLAdd2WaitingListController.class), "execute", mockSecurityInfoManager, mockRequest);
            String result = newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getRedirectedUrl())
                .isEqualTo("/carlos/demographic/DemographicEdit?demographic_no=123");
            waitingListUtilMock.verify(
                () -> WLWaitingListUtil.add2WaitingList("7", "Needs evening slot", "123", "2026-04-14"));
            verify(mockSecurityInfoManager)
                .hasPrivilege(mockLoggedInInfo, "_demographic", "w", null);
            verify(mockWaitingListAvailability).mutateIfSelectable(eq(providerPreference), eq(7), any());
        }

        @Test
        @DisplayName("should answer 409 without adding when the list is no longer selectable for the provider")
        void shouldReturnConflictWithoutAdding_whenListIsNoLongerSelectable() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "7");
            mockRequest.setParameter("demographicNo", "123");
            mockRequest.setParameter("waitingListNote", "Needs evening slot");
            mockRequest.setParameter("onListSince", "2026-04-14");
            grantRowWrite(123, true);
            when(mockWaitingListAvailability.mutateIfSelectable(eq(providerPreference), eq(7), any())).thenReturn(false);

            String result = newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            assertThat(mockResponse.getRedirectedUrl()).isNull();
            waitingListUtilMock.verify(() -> WLWaitingListUtil.noteLengthErrors("Needs evening slot"));
            waitingListUtilMock.verify(() -> WLWaitingListUtil.isInvalidOnListSince("2026-04-14"));
            waitingListUtilMock.verifyNoMoreInteractions();
        }

        @Test
        @DisplayName("should not consult list availability for a malformed request it already refuses")
        void shouldNotConsultAvailability_whenRequestIsMalformed() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "abc");
            mockRequest.setParameter("demographicNo", "123");

            newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(mockResponse.getStatus()).isEqualTo(400);
            verify(mockWaitingListAvailability, never()).mutateIfSelectable(any(), anyInt(), any());
        }
    }

    @Nested
    @DisplayName("WLRemoveFromWaitingListController")
    class RemoveAction {

        @Test
        @DisplayName("should reject GET with 405 before any privilege check")
        void shouldRejectGetWith405_beforeAnyPrivilegeCheck() throws Exception {
            mockRequest.setMethod("GET");

            DeclaredMethods.refuse(newController(WLRemoveFromWaitingListController.class), "execute", mockRequest, mockResponse);

            assertThat(mockResponse.getStatus()).isEqualTo(405);
            verifyNoInteractions(mockSecurityInfoManager);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should throw SecurityException when demographic write privilege is denied")
        void shouldThrowSecurityException_whenPrivilegeDenied() {
            mockRequest.setMethod("POST");
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);

            WLRemoveFromWaitingListController action = newController(WLRemoveFromWaitingListController.class);

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

            waitingListUtilMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "0", "-1", "abc", "1 OR 1=1"})
        @DisplayName("should return 400 when listId is invalid")
        void shouldReturn400_whenListIdIsInvalid(String invalidListId) throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", invalidListId);
            mockRequest.setParameter("demographicNo", "123");

            String result = newController(WLRemoveFromWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "0", "-1", "abc", "123<script>"})
        @DisplayName("should return 400 when demographicNo is invalid")
        void shouldReturn400_whenDemographicNoIsInvalid(String invalidDemographicNo) throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "7");
            mockRequest.setParameter("demographicNo", invalidDemographicNo);

            String result = newController(WLRemoveFromWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        void shouldRefuseLockedPatientBeforeCheckingAvailabilityOrChangingEitherList() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "9");
            mockRequest.setParameter("demographicNo", "42");
            grantRowWrite(42, false);
            assertThat(newController(WLRemoveFromWaitingListController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(403);
            mockResponse = new MockHttpServletResponse();
            assertThat(newController(WLAdd2WaitingListController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(403);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        void shouldRefuseRemoval_whenListNoLongerExists() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "9");
            mockRequest.setParameter("demographicNo", "42");
            grantRowWrite(42, true);
            assertThat(newController(WLRemoveFromWaitingListController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should remove from waiting list when valid POST")
        void shouldRemoveFromWaitingList_whenValidPost() throws Exception {
            mockRequest.setMethod("POST");
            mockRequest.setParameter("listId", "9");
            mockRequest.setParameter("demographicNo", "321");
            grantRowWrite(321, true);
            // No schedule-group preference: leaving another group's list needs none.
            when(mockWaitingListAvailability.removeIfListExists(eq(9), any())).thenAnswer(call -> {
                call.<Runnable>getArgument(1).run();
                return true;
            });

            DeclaredRights.check(newController(WLRemoveFromWaitingListController.class), "execute", mockSecurityInfoManager, mockRequest);
            String result = newController(WLRemoveFromWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            waitingListUtilMock.verify(() -> WLWaitingListUtil.removeFromWaitingList("9", "321"));
            verify(mockSecurityInfoManager)
                .hasPrivilege(mockLoggedInInfo, "_demographic", "w", null);
        }
    }

    @Nested
    @DisplayName("WLSetupDisplayWaitingListController row selectors")
    class SetupDisplayWaitingListSelectors {

        @Test
        @DisplayName("should preserve failure outcome without logging waiting-list exception details")
        void shouldKeepUpdateDiagnosticsPrivate_whenPersistenceFails() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "");
            mockRequest.setParameter("wlNoteSelected", "");
            mockRequest.setParameter("onListSinceSelected", "");
            waitingListUtilMock.when(() -> WLWaitingListUtil.rePositionWaitingList("7"))
                .thenThrow(new IllegalStateException("PRIVATE_WAITING_NOTE", new IllegalArgumentException("PRIVATE_WAITING_CAUSE")));
            try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(WLSetupDisplayWaitingListController.class)) {
                assertThat(newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse)).isEqualTo("failure");
                waitingListUtilMock.verify(() -> WLWaitingListUtil.rePositionWaitingList("7"));
                assertThat(logs.messages()).anyMatch(message -> message.contains("IllegalStateException"));
                assertThat(logs.messages().toString()).doesNotContain("PRIVATE_WAITING");
                assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            }
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
        @DisplayName("should reject every non-POST waiting-list update before persistence")
        void shouldRejectNonPostUpdate_beforePersistence(String verb) throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod(verb);
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");

            assertThat(newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(405);
            assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should refuse a waiting-list update from a user who may only read demographics")
        void shouldThrowSecurityException_whenUpdateLacksWritePrivilege() {
            // Report > Waiting List links this page for anyone with _demographic read (#4229),
            // so the row update it posts must still demand write before persisting anything.
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");

            assertThatThrownBy(() -> newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_demographic w");
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should accept only the page's own indexed row field names as selectors")
        void shouldAcceptIndexedRowFields_asSelectors() {
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("waitingListBean[0].note")).isTrue();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("waitingListBean[12].demographicNo")).isTrue();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("waitingListBean[3].onListSince")).isTrue();
            // Names the packaged WAF exempts by pattern for other pages, and near misses.
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("comments-1")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("test_1.labnotes")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("contact_1.note")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("waitingListBean[0].notes")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector("xwaitingListBean[0].note")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelector(null)).isFalse();
        }

        @Test
        @DisplayName("should answer 400 and persist nothing when a selector points outside the row")
        void shouldReject400_whenSelectorPointsOutsideRow() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "comments-1");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("comments-1", "smuggled");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should update the record with the selector-named values when the selectors share one row")
        void shouldUpdateRecord_whenSelectorsShareOneRow() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed & ready");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");
            SecurityInfoManager.PrivilegeSnapshot patientAccess = grantPatientWriteAccess();
            waitingListUtilMock.when(() -> WLWaitingListUtil.updateCurrentWaitingListRecord(any(), any(), any(), any()))
                    .thenReturn(true);

            // The mutation runs first; the page render that follows reads the provider preference
            // from a session this unit test does not populate and fails with an NPE there. Only
            // that failure is tolerated: anything else is a regression and must surface. This is
            // also the path the page's own indexed field names take, so it is the regression guard
            // that a normal waiting-list save is NOT rejected by the selector check.
            executeThroughMutation();

            waitingListUtilMock.verify(() ->
                WLWaitingListUtil.updateCurrentWaitingListRecord("7", "reviewed & ready", "42", "2026-06-01"));
            verify(patientAccess).hasPrivilege("_demographic", "w", "42");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("should answer 403 and persist nothing when the selected row's patient may not be written")
        void shouldReject403_whenSelectedRowPatientIsLocked() throws Exception {
            // A general _demographic write grant does not cover a patient whose own record is
            // locked for this user; the row update must be refused before anything is stored.
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");
            grantRowWrite(42, false);

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(403);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should clear the note when the selected row's note box is emptied")
        void shouldClearNote_whenSelectedRowNoteIsEmpty() throws Exception {
            // An emptied note used to be read as "no row selected" and fell through to a
            // reposition, so the old note stayed on the record. The selectors say a row was
            // edited; an empty note is that edit.
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");
            // The row's patient must pass the patient-level write check before the update (#6882).
            grantPatientWriteAccess();

            executeThroughMutation();

            waitingListUtilMock.verify(() -> WLWaitingListUtil.updateCurrentWaitingListRecord("7", "", "42", "2026-06-01"));
            waitingListUtilMock.verify(() -> WLWaitingListUtil.rePositionWaitingList(any()), never());
        }

        @Test
        @DisplayName("should answer 403 and persist nothing when the selected patient is outside the caller's write scope")
        void shouldReject403_whenSelectedPatientIsNotWritable() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed & ready");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");
            allowWaitingListPatient(false);

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(403);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer 400 and persist nothing when the selectors span more than one row")
        void shouldReject400_whenSelectorsSpanMultipleRows() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            // Each selector is well-formed, but demographicNo names row 0 while note names row 1.
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[1].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[1].note", "smuggled from another row");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should reposition the list when update is clicked with no row selected")
        void shouldRePosition_whenNoSelectorsSubmitted() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            // The page leaves the three selector fields blank when no row's note/date was edited;
            // clicking update then means "reposition", not "update a row".
            mockRequest.setParameter("demographicNumSelected", "");
            mockRequest.setParameter("wlNoteSelected", "");
            mockRequest.setParameter("onListSinceSelected", "");

            executeThroughMutation();

            waitingListUtilMock.verify(() -> WLWaitingListUtil.rePositionWaitingList("7"));
            assertThat(mockResponse.getStatus()).isNotEqualTo(400);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "0", "-1", "abc", "7 OR 1=1"})
        @DisplayName("should answer 400 and persist nothing when update is posted without a usable list id")
        void shouldReject400_whenWaitingListIdIsInvalid(String invalidListId) throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", invalidListId);
            // A well-formed row edit, so only the list id is wrong. Before the guard the parser
            // left the id as "" and the mutation ran against it.
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"onListSince", "demographicNo"})
        @DisplayName("should answer 400 and persist nothing when a selected row lacks its date or patient number")
        void shouldReject400_whenSelectedRowValueIsBlank(String blankField) throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].demographicNo", "demographicNo".equals(blankField) ? "" : "42");
            mockRequest.setParameter("waitingListBean[0].note", "reviewed");
            mockRequest.setParameter("waitingListBean[0].onListSince", "onListSince".equals(blankField) ? " " : "2026-06-01");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            // Selectors mean a row edit was attempted; it must not quietly become a reposition.
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer 400 and persist nothing when update is posted with no list id at all")
        void shouldReject400_whenWaitingListIdIsMissing() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("demographicNumSelected", "");
            mockRequest.setParameter("wlNoteSelected", "");
            mockRequest.setParameter("onListSinceSelected", "");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verify(() -> WLWaitingListUtil.rePositionWaitingList(any()), never());
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should answer 400 and persist nothing when a selector names another field of the row")
        void shouldReject400_whenSelectorNamesAnotherField() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("update", "Y");
            mockRequest.setParameter("waitingListId", "7");
            // Same row, well-formed, but the demographic selector points at the row's NOTE.
            mockRequest.setParameter("demographicNumSelected", "waitingListBean[0].note");
            mockRequest.setParameter("wlNoteSelected", "waitingListBean[0].note");
            mockRequest.setParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            mockRequest.setParameter("waitingListBean[0].note", "not a patient number");
            mockRequest.setParameter("waitingListBean[0].onListSince", "2026-06-01");

            String result = newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
            waitingListUtilMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should accept a selector only for its own field")
        void shouldAcceptSelector_onlyForItsOwnField() {
            assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor("waitingListBean[0].note", "note")).isTrue();
            assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor("waitingListBean[0].note", "demographicNo")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor("waitingListBean[0].demographicNo", "demographicNo")).isTrue();
            assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor("comments-1", "note")).isFalse();
            assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor(null, "note")).isFalse();
        }

        @Test
        @DisplayName("should read the row index only from a well-formed selector")
        void shouldReadRowIndex_onlyFromWellFormedSelector() {
            assertThat(WLSetupDisplayWaitingListController.rowIndexOf("waitingListBean[0].note")).isEqualTo("0");
            assertThat(WLSetupDisplayWaitingListController.rowIndexOf("waitingListBean[12].demographicNo")).isEqualTo("12");
            assertThat(WLSetupDisplayWaitingListController.rowIndexOf("comments-1")).isNull();
            assertThat(WLSetupDisplayWaitingListController.rowIndexOf(null)).isNull();
        }

        @Test
        @DisplayName("the waiting-list page should post each row's fields under the selector shape the action requires")
        void shouldEmitIndexedRowFields_onDisplayWaitingListPage() throws IOException {
            // setParameters() reads the row index out of the edited field's name and the update
            // posts waitingListBean[i].demographicNo/note/onListSince selectors that the action
            // resolves back to parameters. With the Struts 1 indexed="true" attribute left as
            // inert HTML the fields were named plain "note", the selectors came out as
            // waitingListBean[undefined].*, and every update fell through to a reposition.
            String jsp = Files.readString(resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
                    "waitinglist", "DisplayWaitingList.jsp")), StandardCharsets.UTF_8);

            assertThat(jsp)
                    .contains("name=\"waitingListBean[${ctr.index}].demographicNo\" value=\"${carlos:forHtmlAttribute(waitingListBean.demographicNo)}\"")
                    .contains("name=\"waitingListBean[${ctr.index}].note\"")
                    .contains("name=\"waitingListBean[${ctr.index}].onListSince\" value=\"${carlos:forHtmlAttribute("
                            + "noteRefusedHere ? waitingListSubmittedDate : waitingListBean.onListSince)}\"")
                    .doesNotContain("name=\"note\"")
                    .doesNotContain("name=\"onListSince\"")
                    .doesNotContain("indexed=\"true\"")
                    // setParameters() declared "wlcount" and assigned "wlCount", so the row index
                    // was an implicit global; the guard is against that spelling coming back.
                    .contains("var wlCount = 0;")
                    .doesNotContain("var wlcount = 0;");
            for (String field : new String[]{"demographicNo", "note", "onListSince"}) {
                assertThat(WLSetupDisplayWaitingListController.isRowSelectorFor("waitingListBean[3]." + field, field))
                        .as("the page's %s selector satisfies the action's contract", field).isTrue();
            }
        }
    }

    @Nested
    @DisplayName("WLEditWaitingListNameController")
    class EditWaitingListNameAction {

        @Test
        @DisplayName("should leave the names of the lists out of the session, because the page reads them itself")
        void shouldLeaveTheNamesOutOfTheSession_whenThePageIsOpened() throws Exception {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);

            assertThat(newController(WLEditWaitingListNameController.class)
                .execute(mockRequest, mockResponse, new WLEditWaitingListNameForm())).isEqualTo("continue");

            assertThat(mockRequest.getSession().getAttribute("waitingListNames")).isNull();
        }

        private MockedStatic<WLWaitingListNameUtil> waitingListNameUtilMock;

        @BeforeEach
        void setUpNameUtil() {
            // WLWaitingListNameUtil resolves its DAOs in a static initializer; registering them
            // keeps that initializer harmless should anything load the class.
            registerMock(WaitingListNameDao.class, mock(WaitingListNameDao.class));
            registerMock(WaitingListDao.class, mock(WaitingListDao.class));
            waitingListNameUtilMock = mockStatic(WLWaitingListNameUtil.class);
        }

        @AfterEach
        void closeNameUtil() {
            if (waitingListNameUtilMock != null) waitingListNameUtilMock.close();
        }

        @ParameterizedTest
        @ValueSource(strings = {"create", "change", "remove"})
        @DisplayName("should refuse to create, rename or delete a list for a user who may only read demographics")
        void shouldThrowSecurityException_whenNameChangeLacksWritePrivilege(String actionChosen) {
            // Report > Waiting List > Create List reaches this editor with _demographic read
            // (#4229); every name change must still demand write before touching a list.
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);
            mockRequest.setMethod("POST");
            mockRequest.setParameter("actionChosen", actionChosen);
            WLEditWaitingListNameController action = newController(WLEditWaitingListNameController.class);
            WLEditWaitingListNameForm form = new WLEditWaitingListNameForm();
            form.setWlNewName("Physiotherapy");
            form.setSelectedWL("3");
            form.setSelectedWL2("3");

            assertThatThrownBy(() -> action.execute(mockRequest, mockResponse, form))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_demographic w");
            waitingListNameUtilMock.verifyNoInteractions();
        }
    }

    /**
     * Grants the signed-in provider write access to every patient record. A row update must also
     * pass the per-patient check in {@code ReportCohortAccessResolver}, which reads a privilege
     * snapshot and needs the provider number; without both, the update is refused with 403.
     * The locked-out refusal itself is covered by {@code WLWaitingListNoteLengthActionUnitTest}.
     */
    private SecurityInfoManager.PrivilegeSnapshot grantPatientWriteAccess() {
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(anyInt())).thenReturn(true);
        when(snapshot.hasPrivilege(eq("_demographic"), eq("w"), any())).thenReturn(true);
        when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(snapshot);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        return snapshot;
    }

    /**
     * Makes the cohort check grant or refuse write access to the selected waiting-list patient:
     * a row is updated only for a patient the caller may write and is not locked out of.
     */
    private void allowWaitingListPatient(boolean writable) {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(anyInt())).thenReturn(true);
        when(snapshot.hasPrivilege(eq("_demographic"), eq("w"), eq("42"))).thenReturn(writable);
        when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(snapshot);
    }

    /**
     * Runs the action through its mutation and stops at the page render, which reads a provider
     * preference this unit test does not put in the session and fails there with a
     * NullPointerException. Only THAT exception is tolerated, and only when it is raised directly
     * by {@code execute()}: an NPE from any other frame (a DAO, a util, a helper) is a regression
     * in the mutation path and fails the test.
     */
    private void executeThroughMutation() throws Exception {
        try {
            newController(WLSetupDisplayWaitingListController.class).execute(mockRequest, mockResponse);
        } catch (NullPointerException renderNeedsSession) {
            StackTraceElement origin = renderNeedsSession.getStackTrace()[0];
            assertThat(origin.getClassName())
                    .as("the only tolerated NPE is the page render's, raised in execute() itself")
                    .isEqualTo(WLSetupDisplayWaitingListController.class.getName());
            assertThat(origin.getMethodName()).isEqualTo("execute");
        }
    }

    private static final int MAX_PARENT_SEARCH_DEPTH = 8;

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath();
        for (int depth = 0; current != null && depth <= MAX_PARENT_SEARCH_DEPTH; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not resolve " + relativePath + " within "
                + MAX_PARENT_SEARCH_DEPTH + " parent directories of " + Path.of("").toAbsolutePath());
    }
}
