/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * The eChart loads its notes through {@code viewNotesOpt}, and ChartNotesAjax.jsp reads the logged-in
 * provider's stale date ({@code cme_note_date}) and single-line format ({@code cme_note_format}) from the
 * request. Without them, it applied a one-year stale date to everyone and never folded stale notes onto
 * one line.
 *
 * @since 2026-10-16
 */
@Tag("unit")
@DisplayName("eChart note list passes the stale-note preferences")
class CaseManagementViewStaleNotePreferencesUnitTest extends CarlosUnitTestBase {
    private CaseManagementViewController action;
    private MockHttpServletRequest request;
    private CaseManagementManager manager;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        request.setParameter("demographicNo", "101");
        request.getSession().setAttribute("userrole", "doctor");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("4249");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        manager = mock(CaseManagementManager.class);
        when(manager.isClientInProgramDomain("4249", "101")).thenReturn(true);
        NoteService noteService = mock(NoteService.class);
        when(noteService.findNotes(eq(user), any(NoteSelectionCriteria.class))).thenReturn(new NoteSelectionResult());
        PageRequests.open(request, new MockHttpServletResponse());
        action = newController(CaseManagementViewController.class, manager, security, noteService);
    }

    @AfterEach
    void closeThePageRequest() {
        PageRequests.clear();
    }

    private static UserProperty property(String name, String value) {
        UserProperty property = new UserProperty();
        property.setProviderNo("4249");
        property.setName(name);
        property.setValue(value);
        return property;
    }

    @Test
    @DisplayName("should pass the logged-in provider's stale date to the note list")
    void shouldPassStaleDate_whenProviderHasOne() {
        UserProperty staleDate = property(UserProperty.STALE_NOTEDATE, "-1");
        when(manager.getUserProperty("4249", UserProperty.STALE_NOTEDATE)).thenReturn(staleDate);

        assertThat(action.viewNotesOpt()).isEqualTo("ajaxDisplayNotes");

        assertThat(request.getAttribute(UserProperty.STALE_NOTEDATE)).isSameAs(staleDate);
        verify(manager).getUserProperty("4249", UserProperty.STALE_NOTEDATE);
    }

    @Test
    @DisplayName("should leave the note list's one-year default when the provider has no stale date")
    void shouldLeaveDefault_whenProviderHasNoStaleDate() {
        assertThat(action.viewNotesOpt()).isEqualTo("ajaxDisplayNotes");

        assertThat(request.getAttribute(UserProperty.STALE_NOTEDATE)).isNull();
    }

    @Test
    @DisplayName("should pass the logged-in provider's single-line format to the note list")
    void shouldPassSingleLineFormat_whenProviderHasOne() {
        UserProperty format = property(UserProperty.STALE_FORMAT, "yes");
        when(manager.getUserProperty("4249", UserProperty.STALE_FORMAT)).thenReturn(format);

        assertThat(action.viewNotesOpt()).isEqualTo("ajaxDisplayNotes");

        assertThat(request.getAttribute(UserProperty.STALE_FORMAT)).isSameAs(format);
        verify(manager).getUserProperty("4249", UserProperty.STALE_FORMAT);
    }

    @Test
    @DisplayName("should leave stale notes unfolded when the provider has no single-line format")
    void shouldLeaveNotesUnfolded_whenProviderHasNoFormat() {
        assertThat(action.viewNotesOpt()).isEqualTo("ajaxDisplayNotes");

        assertThat(request.getAttribute(UserProperty.STALE_FORMAT)).isNull();
    }
}
