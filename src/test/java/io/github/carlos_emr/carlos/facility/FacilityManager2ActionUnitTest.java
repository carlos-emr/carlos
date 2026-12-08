/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.facility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dto.FacilityFormDto;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Administration &gt; Manage Facilities ({@code /FacilityManager}): every dispatch needs a session
 * with administration rights, read for the list and the forms and write for the two mutations,
 * and the two mutations ({@code save}, {@code delete}) accept only POST. Nothing reads or writes a
 * facility row before those checks pass.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Facility manager requires administration rights and POST for its writes")
class FacilityManager2ActionUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private FacilityDao facilities;
    private LoggedInInfo session;
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/FacilityManager");
        security = createAndRegisterMock(SecurityInfoManager.class);
        facilities = createAndRegisterMock(FacilityDao.class);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        session = mock(LoggedInInfo.class);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(session);
    }

    @AfterEach
    void tearDown() {
        sessions.close();
        servlet.close();
    }

    private void grant(String right) {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq(right), isNull())).thenReturn(true);
    }

    private void dispatch(String httpMethod, String method) {
        request.setMethod(httpMethod);
        if (method != null) {
            request.setParameter("method", method);
        }
        request.setParameter("id", "3");
    }

    @ParameterizedTest(name = "method={0} needs _admin {1}")
    @CsvSource(nullValues = "NONE", value = {"NONE, r, GET", "list, r, GET", "edit, r, GET", "add, r, GET",
            "save, w, POST", "delete, w, POST"})
    @DisplayName("should refuse every dispatch without a session before touching a facility")
    void shouldRefuseDispatch_whenThereIsNoSession(String method, String right, String httpMethod) {
        dispatch(httpMethod, method);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        // A signed-in administrator would be granted; the anonymous request still must not be.
        grant("r");
        grant("w");

        assertThatThrownBy(() -> new FacilityManager2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");

        verify(security).hasPrivilege(isNull(), eq("_admin"), eq(right), isNull());
        verifyNoInteractions(facilities);
    }

    @ParameterizedTest(name = "method={0} without _admin {1}")
    @CsvSource(nullValues = "NONE", value = {"NONE, r, GET", "list, r, GET", "edit, r, GET", "add, r, GET",
            "save, w, POST", "delete, w, POST"})
    @DisplayName("should refuse every dispatch for a caller without the administration right it needs")
    void shouldRefuseDispatch_whenTheAdministrationRightIsDenied(String method, String right, String httpMethod) {
        dispatch(httpMethod, method);
        // A reader is still refused a write: read never stands in for write.
        if ("w".equals(right)) {
            grant("r");
        }

        assertThatThrownBy(() -> new FacilityManager2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq(right), isNull());
        verifyNoInteractions(facilities);
    }

    @ParameterizedTest(name = "{1} method={0}")
    @CsvSource({"save, GET", "save, HEAD", "delete, GET", "delete, HEAD"})
    @DisplayName("should answer 405 and write nothing for a facility write not sent by POST")
    void shouldWriteNothing_whenAFacilityWriteIsNotPosted(String method, String httpMethod) throws Exception {
        dispatch(httpMethod, method);
        grant("r");
        grant("w");

        assertThat(new FacilityManager2Action().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(facilities, security);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "list"})
    @DisplayName("should list the active facilities for an administration reader")
    void shouldListFacilities_whenAdministrationReadIsGranted(String method) {
        dispatch("GET", method.isEmpty() ? null : method);
        grant("r");
        List<Facility> active = List.of(new Facility("FAKE Facility", "FAKE description"));
        when(facilities.findAll(true)).thenReturn(active);

        assertThat(new FacilityManager2Action().execute()).isEqualTo("list");

        assertThat(request.getAttribute("facilities")).isSameAs(active);
    }

    @Test
    @DisplayName("should open a facility's edit form for an administration reader")
    void shouldOpenEditForm_whenAdministrationReadIsGranted() {
        dispatch("GET", "edit");
        grant("r");
        Facility facility = new Facility("FAKE Facility", "FAKE description");
        facility.setId(3);
        when(facilities.find(Integer.valueOf(3))).thenReturn(facility);

        FacilityManager2Action action = new FacilityManager2Action();
        assertThat(action.execute()).isEqualTo("edit");

        assertThat(action.getFacility().getId()).isEqualTo(3);
        assertThat(action.getFacility().getName()).isEqualTo("FAKE Facility");
        assertThat(request.getAttribute("id")).isEqualTo(3);
    }

    @Test
    @DisplayName("should open a blank facility form for an administration reader")
    void shouldOpenBlankForm_whenAdministrationReadIsGranted() {
        dispatch("GET", "add");
        grant("r");

        FacilityManager2Action action = new FacilityManager2Action();
        assertThat(action.execute()).isEqualTo("edit");

        assertThat(action.getFacility().getId()).isNull();
        verifyNoInteractions(facilities);
    }

    @Test
    @DisplayName("should disable a facility posted for deletion by an administration writer")
    void shouldDisableFacility_whenDeletionIsPostedWithAdministrationWrite() {
        dispatch("POST", "delete");
        grant("w");
        Facility facility = new Facility("FAKE Facility", "FAKE description");
        facility.setId(3);
        when(facilities.find(Integer.valueOf(3))).thenReturn(facility);

        assertThat(new FacilityManager2Action().execute()).isEqualTo("list");

        assertThat(facility.isDisabled()).isTrue();
        verify(facilities).merge(facility);
    }

    @Test
    void shouldRefuseSaveBeforeWriting_whenTheSessionDisappearsAfterAuthorization() {
        dispatch("POST", "save");
        grant("w");
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(session).thenReturn(null);
        FacilityManager2Action action = new FacilityManager2Action();
        FacilityFormDto posted = new FacilityFormDto();
        posted.setName("FAKE New");
        posted.setDescription("FAKE description");
        action.setFacility(posted);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(facilities);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPreserveHicAndRegistrySettings_whenOmittedFromTheFacilityEdit(boolean omitSettings) {
        dispatch("POST", "save");
        grant("w");
        var existing = new Facility("FAKE Original", "FAKE description");
        existing.setId(3);
        existing.setHic(true);
        existing.setEnableHealthNumberRegistry(true);
        when(facilities.find(Integer.valueOf(3))).thenReturn(existing);
        if (!omitSettings) {
            request.setParameter("facility.hic", "false");
            request.setParameter("facility.enableHealthNumberRegistry", "false");
        }
        var posted = new FacilityFormDto();
        posted.setName("FAKE Renamed");
        posted.setDescription("FAKE description");
        var action = spy(new FacilityManager2Action());
        doReturn("Facility saved").when(action).getText(anyString(), anyString());
        action.setFacility(posted);

        assertThat(action.execute()).isEqualTo("list");

        verify(facilities).merge(existing);
        assertThat(existing.getName()).isEqualTo("FAKE Renamed");
        assertThat(existing.isHic()).isEqualTo(omitSettings);
        assertThat(existing.isEnableHealthNumberRegistry()).isEqualTo(omitSettings);
    }

    @Test
    @DisplayName("should save a new facility posted by an administration writer")
    void shouldPersistFacility_whenSaveIsPostedWithAdministrationWrite() {
        dispatch("POST", "save");
        request.removeParameter("id");
        grant("w");
        Facility current = new Facility("FAKE Current", "FAKE description");
        current.setId(1);
        when(session.getCurrentFacility()).thenReturn(current);
        FacilityFormDto posted = new FacilityFormDto();
        posted.setName("FAKE New");
        posted.setDescription("FAKE description");
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Facility>getArgument(0).setId(9);
            return null;
        }).when(facilities).persist(any(Facility.class));
        FacilityManager2Action action = spy(new FacilityManager2Action());
        doReturn("Facility saved").when(action).getText(anyString(), anyString());
        action.setFacility(posted);

        assertThat(action.execute()).isEqualTo("list");

        ArgumentCaptor<Facility> saved = ArgumentCaptor.forClass(Facility.class);
        verify(facilities).persist(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("FAKE New");
        assertThat(saved.getValue().getDescription()).isEqualTo("FAKE description");
        assertThat(saved.getValue().isDisabled()).isFalse();
        assertThat(request.getAttribute("id")).isEqualTo(9);
    }
}
