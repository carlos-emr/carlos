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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockitoAnnotations;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.bean.ProviderNameBeanHandler;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListBeanHandler;
import io.github.carlos_emr.carlos.waitinglist.bean.WLWaitingListNameBeanHandler;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * #6141: the two waiting-list writers the Master Record save does not reach refuse a note longer
 * than {@code waitingList.note} holds, visibly and before any row changes. The column used to cut
 * such a note with only a warning while the page reported success.
 *
 * @since 2026-11-11
 */
@DisplayName("Waiting-list note length on the waiting-list page and Add to Waiting List")
@Tag("unit")
@Tag("web")
@Tag("waitinglist")
class WLWaitingListNoteLengthActionUnitTest extends CarlosWebTestBase {

    private static final String TOO_LONG = "N".repeat(WaitingList.NOTE_MAX_LENGTH + 1);
    private static final String LONGEST = "𝐀".repeat(WaitingList.NOTE_MAX_LENGTH);
    private static final String REFUSAL = "Waiting list note exceeds maximum length of "
            + WaitingList.NOTE_MAX_LENGTH + " characters.";

    @Mock
    private WaitingListDao mockWaitingListDao;

    @Mock
    private WaitingListAvailabilityService mockAvailability;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(WaitingListDao.class, mockWaitingListDao);
        replaceSpringUtilsBean(WaitingListAvailabilityService.class, mockAvailability);
        replaceSpringUtilsBean(PlatformTransactionManager.class, org.mockito.Mockito.mock(PlatformTransactionManager.class));
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        setSessionAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", mockLoggedInInfo);
        setSessionAttribute("user", "999998");
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-GROUP");
        setSessionAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        allowPrivilege("_demographic", "r");
        allowPrivilege("_demographic", "w");
        SecurityInfoManager.PrivilegeSnapshot snapshot = org.mockito.Mockito.mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(snapshot.isAllowedAccessToPatientRecord(org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        when(snapshot.hasPrivilege(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(snapshot);
        getMockRequest().setMethod("POST");
    }

    @Nested
    @DisplayName("a direct POST to Add to Waiting List")
    class AddToWaitingList {

        private WLAdd2WaitingListController action;

        @BeforeEach
        void build() {
            when(mockAvailability.mutateIfSelectable(any(), eq(7), any())).thenAnswer(call -> {
                call.<Runnable>getArgument(2).run();
                return true;
            });
            action = newController(WLAdd2WaitingListController.class);
            injectField(action, "securityInfoManager", mockSecurityInfoManager);
            addRequestParameter("listId", "7");
            addRequestParameter("demographicNo", "42");
            addRequestParameter("onListSince", "2026-11-11");
        }

        @Test
        void shouldRefuseALongNoteWithBadRequest_andWriteNoRow() throws Exception {
            addRequestParameter("waitingListNote", TOO_LONG);

            assertThat(executeAction(action)).isEqualTo(PageSupport.NONE);

            assertThat(getMockResponse().getStatus()).isEqualTo(400);
            assertThat(getMockResponse().getErrorMessage()).isEqualTo(REFUSAL);
            verifyNoInteractions(mockWaitingListDao);
        }

        @Test
        void shouldRefuseWithBadRequest_whenTheDateIsNotACalendarDate() throws Exception {
            addRequestParameter("waitingListNote", "FAKE note");
            getMockRequest().setParameter("onListSince", "05/02/2026");

            assertThat(executeAction(action)).isEqualTo(PageSupport.NONE);

            assertThat(getMockResponse().getStatus()).isEqualTo(400);
            assertThat(getMockResponse().getErrorMessage()).contains("yyyy-mm-dd");
            verifyNoInteractions(mockWaitingListDao);
        }

        @Test
        void shouldAddTheNoteWhole_whenItFillsTheColumn() throws Exception {
            addRequestParameter("waitingListNote", LONGEST);

            executeAction(action);

            ArgumentCaptor<WaitingList> saved = ArgumentCaptor.forClass(WaitingList.class);
            verify(mockWaitingListDao).persist(saved.capture());
            assertThat(saved.getValue().getNote()).isEqualTo(LONGEST);
            assertThat(getMockResponse().getRedirectedUrl()).contains("/demographic/DemographicEdit");
        }
    }

    @Nested
    @DisplayName("the waiting-list page's own note box")
    class WaitingListPage {

        private void postRowEdit(String note) {
            addRequestParameter("update", "Y");
            addRequestParameter("waitingListId", "7");
            addRequestParameter("demographicNumSelected", "waitingListBean[0].demographicNo");
            addRequestParameter("wlNoteSelected", "waitingListBean[0].note");
            addRequestParameter("onListSinceSelected", "waitingListBean[0].onListSince");
            addRequestParameter("waitingListBean[0].demographicNo", "42");
            addRequestParameter("waitingListBean[0].note", note);
            addRequestParameter("waitingListBean[0].onListSince", "2026-11-11");
        }

        /** Runs the page action with the list, name and provider lookups that render the page stubbed. */
        private String runPage() throws Exception {
            try (MockedConstruction<WLWaitingListBeanHandler> list = mockConstruction(WLWaitingListBeanHandler.class);
                 MockedConstruction<WLWaitingListNameBeanHandler> names = mockConstruction(WLWaitingListNameBeanHandler.class);
                 MockedConstruction<ProviderNameBeanHandler> providers = mockConstruction(ProviderNameBeanHandler.class);
                 MockedConstruction<ProviderData> provider = mockConstruction(ProviderData.class)) {
                WLSetupDisplayWaitingListController action = newController(WLSetupDisplayWaitingListController.class);
                injectField(action, "securityInfoManager", mockSecurityInfoManager);
                return executeAction(action);
            }
        }

        @Test
        void shouldRefuseALongNoteOnThePage_andChangeNoRow() throws Exception {
            postRowEdit(TOO_LONG);

            String result = runPage();

            // The page is shown again, saying why; nothing on the list was read or written.
            assertThat(result).isEqualTo("continue");
            assertThat(getMockResponse().getStatus()).isEqualTo(400);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_ERRORS))
                    .isEqualTo(List.of(REFUSAL));
            verifyNoInteractions(mockWaitingListDao);
        }

        @Test
        void shouldHandTheSubmittedNoteAndDateToThePage_whenTheNoteIsRefused() throws Exception {
            String draft = "\r\n" + TOO_LONG;
            String date = "2026-01-02";
            postRowEdit(draft);
            getMockRequest().setParameter("waitingListBean[0].onListSince", date);

            runPage();

            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED))
                    .isEqualTo(draft);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.DATE_SUBMITTED)).isEqualTo(date);
        }

        @ParameterizedTest
        @ValueSource(strings = {"05/02/2026", "02-05-2026", "2026-02-31", "FAKE"})
        void shouldRefuseTheDateOnThePageAndChangeNoRow_whenItIsNotACalendarDate(String date) throws Exception {
            postRowEdit("FAKE typed");
            getMockRequest().setParameter("waitingListBean[0].onListSince", date);

            assertThat(runPage()).isEqualTo("continue");

            assertThat(getMockResponse().getStatus()).isEqualTo(400);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_ERRORS))
                    .asInstanceOf(InstanceOfAssertFactories.list(String.class)).singleElement().asString()
                    .contains("Date of Request", "yyyy-mm-dd");
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.DATE_REFUSED)).isEqualTo(true);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED)).isEqualTo("FAKE typed");
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.DATE_SUBMITTED)).isEqualTo(date);
            verifyNoInteractions(mockWaitingListDao);
        }

        @Test
        void shouldSaveTheNoteWhole_whenItFillsTheColumn() throws Exception {
            WaitingList current = new WaitingList();
            current.setDemographicNo(42);
            current.setPosition(3);
            when(mockWaitingListDao.findByWaitingListIdForUpdate(7)).thenReturn(List.of(current));
            postRowEdit(LONGEST);

            String result = runPage();

            assertThat(result).isEqualTo("continue");
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_ERRORS)).isNull();
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED)).isNull();
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.DATE_SUBMITTED)).isNull();
            ArgumentCaptor<WaitingList> saved = ArgumentCaptor.forClass(WaitingList.class);
            verify(mockWaitingListDao).saveEntity(saved.capture());
            assertThat(saved.getValue().getNote()).isEqualTo(LONGEST);
        }

        @Test
        void shouldAnswerConflictAndKeepThePatientOffTheList_whenTheEntryWasRemovedMeanwhile() throws Exception {
            // Someone took patient 42 off the list after this page was drawn: only history is left.
            WaitingList removed = new WaitingList();
            removed.setDemographicNo(42);
            removed.setHistory(true);
            when(mockWaitingListDao.findByWaitingListIdAndDemographicId(7, 42)).thenReturn(List.of(removed));
            WaitingList other = new WaitingList();
            other.setDemographicNo(43);
            when(mockWaitingListDao.findByWaitingListIdForUpdate(7)).thenReturn(List.of(other));
            postRowEdit("FAKE typed");

            assertThat(runPage()).isEqualTo("continue");

            verify(mockWaitingListDao, never()).saveEntity(any());
            verify(mockWaitingListDao, never()).merge(any(WaitingList.class));
            assertThat(getMockResponse().getStatus()).isEqualTo(409);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.ENTRY_GONE)).isEqualTo(true);
            assertThat(getMockRequest().getAttribute(WLSetupDisplayWaitingListController.NOTE_SUBMITTED)).isEqualTo("FAKE typed");
        }

        @Test
        void shouldKeepTheRepositionAction_whenNoRowWasEdited() throws Exception {
            addRequestParameter("update", "Y");
            addRequestParameter("waitingListId", "7");
            WaitingList row = new WaitingList();
            row.setPosition(3);
            when(mockWaitingListDao.findByWaitingListId(7)).thenReturn(List.of(row));

            assertThat(runPage()).isEqualTo("continue");

            assertThat(row.getPosition()).isEqualTo(1);
            verify(mockWaitingListDao).merge(row);
        }

        @Test
        void shouldReportFailure_whenTheSelectedRowCannotBeRead() throws Exception {
            postRowEdit("");
            when(mockWaitingListDao.findByWaitingListIdForUpdate(7))
                    .thenThrow(new IllegalStateException("Unavailable"));

            assertThat(runPage()).isEqualTo("failure");
        }

        @Test
        void shouldRefuseRowUpdateWithForbidden_whenPatientRecordIsLockedOut() throws Exception {
            SecurityInfoManager.PrivilegeSnapshot locked = org.mockito.Mockito.mock(SecurityInfoManager.PrivilegeSnapshot.class);
            when(locked.isAllowedAccessToPatientRecord(42)).thenReturn(false);
            when(locked.hasPrivilege(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
            when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(locked);
            postRowEdit("Attempted edit");

            assertThat(runPage()).isEqualTo(PageSupport.NONE);
            assertThat(getMockResponse().getStatus()).isEqualTo(403);
            verifyNoInteractions(mockWaitingListDao);
        }

        @Test
        void shouldFilterLockedPatients_fromDisplayedWaitingListCohort() throws Exception {
            SecurityInfoManager.PrivilegeSnapshot partial = org.mockito.Mockito.mock(SecurityInfoManager.PrivilegeSnapshot.class);
            when(partial.isAllowedAccessToPatientRecord(101)).thenReturn(true);
            when(partial.isAllowedAccessToPatientRecord(102)).thenReturn(false);
            when(partial.hasPrivilege(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
            when(mockSecurityInfoManager.readOnlySnapshot(eq(mockLoggedInInfo), any())).thenReturn(partial);

            getMockRequest().setMethod("GET");
            addRequestParameter("waitingListId", "7");
            var allowedRow = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.waitinglist.bean.WLPatientWaitingListBean.class);
            when(allowedRow.getDemographicNo()).thenReturn("101");
            var lockedRow = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.waitinglist.bean.WLPatientWaitingListBean.class);
            when(lockedRow.getDemographicNo()).thenReturn("102");
            java.util.List<io.github.carlos_emr.carlos.waitinglist.bean.WLPatientWaitingListBean> rows =
                    new java.util.ArrayList<>(List.of(allowedRow, lockedRow));

            try (MockedConstruction<WLWaitingListBeanHandler> list = mockConstruction(
                    WLWaitingListBeanHandler.class, (mock, ctx) -> when(mock.getWaitingList()).thenReturn(rows));
                 MockedConstruction<WLWaitingListNameBeanHandler> names = mockConstruction(WLWaitingListNameBeanHandler.class);
                 MockedConstruction<ProviderNameBeanHandler> providers = mockConstruction(ProviderNameBeanHandler.class);
                 MockedConstruction<ProviderData> provider = mockConstruction(ProviderData.class)) {
                WLSetupDisplayWaitingListController action = newController(WLSetupDisplayWaitingListController.class);
                injectField(action, "securityInfoManager", mockSecurityInfoManager);
                assertThat(executeAction(action)).isEqualTo("continue");
                assertThat(rows).containsExactly(allowedRow);
            }
        }
    }
}
