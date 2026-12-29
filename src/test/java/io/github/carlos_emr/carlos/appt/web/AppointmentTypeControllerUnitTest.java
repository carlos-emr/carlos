/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.appt.web;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.mockito.Mockito.verifyNoInteractions;

@DisplayName("AppointmentTypeController")
@Tag("unit")
@Tag("appointment")
class AppointmentTypeControllerUnitTest extends CarlosWebTestBase {

    private AppointmentTypeDao appointmentTypeDao;
    private SiteDao siteDao;
    private TestAppointmentTypeController action;
    private final AppointmentTypeForm form = new AppointmentTypeForm();
    private final PageMessages messages = PageRequests.messageKeys();

    @BeforeEach
    void setUpAction() {
        appointmentTypeDao = mock(AppointmentTypeDao.class);
        siteDao = mock(SiteDao.class);
        action = new TestAppointmentTypeController();
    }

    /** Only a clinic with several sites has its sites read. */
    @AfterEach
    void verifyNoSiteIsRead_unlessMultisitesAreEnabled() {
        if (!action.multisitesEnabled) {
            verifyNoInteractions(siteDao);
        }
    }

    @Test
    void shouldCreateAppointmentType_withValidatedValues() throws Exception {
        configureSave(" 30 ");
        form.setName("  Follow Up  ");
        form.setReason("  Follow-up reason  ");
        form.setNotes("  Bring results  ");
        form.setLocation("  Main  ");
        form.setResources("  Room 1  ");

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");

        ArgumentCaptor<AppointmentType> captor = ArgumentCaptor.forClass(AppointmentType.class);
        verify(appointmentTypeDao).persist(captor.capture());
        AppointmentType saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Follow Up");
        assertThat(saved.getDuration()).isEqualTo(30);
        assertThat(saved.getReason()).isEqualTo("Follow-up reason");
        assertThat(saved.getNotes()).isEqualTo("Bring results");
        assertThat(saved.getLocation()).isEqualTo("Main");
        assertThat(saved.getResources()).isEqualTo("Room 1");
    }

    @Test
    void shouldSurfaceSavedMessage_onTheRedirectedRender() throws Exception {
        configureSave("30");
        form.setName("Follow Up");
        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        assertThat(messages.notes())
                .withFailMessage("the notice belongs on the redirected GET, not the POST")
                .isEmpty();

        mockRequest.removeAllParameters();
        mockRequest.setMethod("GET");
        TestAppointmentTypeController listAction = new TestAppointmentTypeController();
        PageMessages listActionMessages = PageRequests.messageKeys();
        assertThat(executeAction(listAction, listActionMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(listActionMessages.notes()).containsExactly("appointment.type.saved.message");

        // Single-shot: a refresh of the list must not repeat it.
        TestAppointmentTypeController refreshed = new TestAppointmentTypeController();
        PageMessages refreshedMessages = PageRequests.messageKeys();
        assertThat(executeAction(refreshed, refreshedMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(refreshedMessages.notes()).isEmpty();
    }

    @Test
    void shouldUpdateAppointmentType_thenRedirect() throws Exception {
        AppointmentType existing = mock(AppointmentType.class);
        when(appointmentTypeDao.find(42)).thenReturn(existing);
        configureSave("45");
        addRequestParameter("id", "42");
        form.setId(42);
        form.setName("Updated Type");

        String result = executeAction(action, messages, form);
        assertThat(result)
                .withFailMessage("result=%s errors=%s", result, messages.errors())
                .isEqualTo("redirect");

        verify(existing).setName("Updated Type");
        verify(existing).setDuration(45);
        verify(appointmentTypeDao).find(42);
        verify(appointmentTypeDao).merge(existing);
        verify(appointmentTypeDao, never()).persist(existing);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "30:00", "abc", "-1", "1441", "2147483647", "2147483648"})
    void shouldRejectSave_withoutMutationWhenDurationInvalid(String duration) throws Exception {
        configureSave(duration);
        form.setName("Invalid Duration");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).isNotEmpty();
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
        verify(appointmentTypeDao, never()).merge(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldAcceptDuration_atTheFullDayCeiling() throws Exception {
        configureSave("1440");
        form.setName("All Day Type");

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        ArgumentCaptor<AppointmentType> captor = ArgumentCaptor.forClass(AppointmentType.class);
        verify(appointmentTypeDao).persist(captor.capture());
        assertThat(captor.getValue().getDuration()).isEqualTo(1440);
    }

    @Test
    void shouldRejectSave_whenValuesExceedDatabaseColumns() throws Exception {
        configureSave("15");
        form.setName("Length Test");
        form.setReason("r".repeat(81));
        form.setNotes("n".repeat(81));
        form.setLocation("l".repeat(256));
        form.setResources("x".repeat(11));

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).containsExactlyInAnyOrder(
                "appointment.type.reason.length.error",
                "appointment.type.notes.length.error",
                "appointment.type.location.length.error",
                "appointment.type.resources.length.error");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void shouldAcceptValues_atAndImmediatelyBelowColumnLimits(int offset) throws Exception {
        configureSave("15");
        form.setName("n".repeat(50 + offset));
        form.setReason("r".repeat(80 + offset));
        form.setNotes("o".repeat(80 + offset));
        form.setLocation("l".repeat(255 + offset));
        form.setResources("x".repeat(10 + offset));

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        ArgumentCaptor<AppointmentType> captor = ArgumentCaptor.forClass(AppointmentType.class);
        verify(appointmentTypeDao).persist(captor.capture());
        AppointmentType saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("n".repeat(50 + offset));
        assertThat(saved.getDuration()).isEqualTo(15);
        assertThat(saved.getReason()).isEqualTo("r".repeat(80 + offset));
        assertThat(saved.getNotes()).isEqualTo("o".repeat(80 + offset));
        assertThat(saved.getLocation()).isEqualTo("l".repeat(255 + offset));
        assertThat(saved.getResources()).isEqualTo("x".repeat(10 + offset));
    }

    @Test
    void shouldAcceptLocation_whenMultisiteNameAtFullLength() throws Exception {
        Site site = mock(Site.class);
        String siteName = "s".repeat(255);
        when(site.getName()).thenReturn(siteName);
        when(site.getSiteId()).thenReturn(7);
        when(siteDao.getAllActiveSites()).thenReturn(List.of(site));
        action.enableMultisites();
        configureSave("15");
        form.setName("Multisite Type");
        form.setLocation(siteName);

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");

        ArgumentCaptor<AppointmentType> captor = ArgumentCaptor.forClass(AppointmentType.class);
        verify(appointmentTypeDao).persist(captor.capture());
        assertThat(captor.getValue().getLocation()).isEqualTo(siteName);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "Unknown Site"})
    void shouldRejectLocation_whenUnknownAndMultisitesEnabled(String location) throws Exception {
        Site site = mock(Site.class);
        when(site.getName()).thenReturn("Main Site");
        when(siteDao.getAllActiveSites()).thenReturn(List.of(site));
        action.enableMultisites();
        configureSave("15");
        form.setName("Multisite Type");
        form.setLocation(location);

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).contains("appointment.type.location.error");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldAcceptBlankLocation_whenMultisitesEnabled(String blankLocation) throws Exception {
        Site site = mock(Site.class);
        when(site.getName()).thenReturn("Main Site");
        when(siteDao.getAllActiveSites()).thenReturn(List.of(site));
        action.enableMultisites();
        configureSave("15");
        form.setName("Unassigned Type");
        form.setLocation(blankLocation);

        String result = executeAction(action, messages, form);
        assertThat(result)
                .withFailMessage("result=%s errors=%s", result, messages.errors())
                .isEqualTo("redirect");
        verify(appointmentTypeDao).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRetainStoredLocation_whenSiteNoLongerActive() throws Exception {
        AppointmentType existing = mock(AppointmentType.class);
        when(existing.getLocation()).thenReturn("Retired Site");
        when(appointmentTypeDao.find(42)).thenReturn(existing);
        Site site = mock(Site.class);
        when(site.getName()).thenReturn("Main Site");
        when(siteDao.getAllActiveSites()).thenReturn(List.of(site));
        action.enableMultisites();
        configureSave("15");
        addRequestParameter("id", "42");
        form.setId(42);
        form.setName("Legacy Type");
        form.setLocation("Retired Site");

        String result = executeAction(action, messages, form);
        assertThat(result)
                .withFailMessage("result=%s errors=%s", result, messages.errors())
                .isEqualTo("redirect");
        verify(existing).setLocation("Retired Site");
        verify(appointmentTypeDao).merge(existing);
    }

    @Test
    void shouldAllowFreeTextLocation_whenMultisiteHasNoActiveSites() throws Exception {
        when(siteDao.getAllActiveSites()).thenReturn(List.of());
        action.enableMultisites();
        configureSave("15");
        form.setName("Remote Type");
        form.setLocation("Remote");

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        verify(appointmentTypeDao).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"})
    void shouldRejectSave_withoutMutationWhenNameInvalid(String name) throws Exception {
        configureSave("15");
        form.setName(name);

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).containsExactly("appointment.type.name.error");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
        verify(appointmentTypeDao, never()).merge(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldCanonicaliseDuration_whenAnotherFieldFails() throws Exception {
        // The re-rendered value must satisfy the input's canonical-only pattern, or the browser
        // would block resubmission of a duration the server had already accepted.
        configureSave("  0030  ");
        form.setName("");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).containsExactly("appointment.type.name.error");
        assertThat(form.getDuration()).isEqualTo("30");
    }

    @Test
    void shouldPreserveSubmittedValues_whenValidationFails() throws Exception {
        configureSave("30:00");
        form.setName("Preserved Type");
        form.setReason("Preserved reason");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(form.getName()).isEqualTo("Preserved Type");
        assertThat(form.getDuration()).isEqualTo("30:00");
        assertThat(form.getReason()).isEqualTo("Preserved reason");
    }

    @Test
    void shouldLoadExistingType_forEdit() throws Exception {
        AppointmentType existing = mock(AppointmentType.class);
        when(existing.getId()).thenReturn(42);
        when(existing.getName()).thenReturn("Consult");
        when(existing.getDuration()).thenReturn(60);
        when(existing.getReason()).thenReturn("Consult reason");
        when(appointmentTypeDao.find(42)).thenReturn(existing);
        addRequestParameter("oper", "edit");
        addRequestParameter("no", "42");

        String result = executeAction(action, messages, form);
        assertThat(result)
                .withFailMessage("result=%s errors=%s", result, messages.errors())
                .isEqualTo(PageSupport.SUCCESS);
        verify(appointmentTypeDao).find(42);
        assertThat(form.getId()).isEqualTo(42);
        assertThat(form.getName()).isEqualTo("Consult");
        assertThat(form.getDuration()).isEqualTo("60");
        assertThat(form.getReason()).isEqualTo("Consult reason");
    }

    @Test
    void shouldTrimStoredLocation_whenLoadingForEdit() throws Exception {
        // The view matches this against the site options with a plain comparison, so legacy
        // padding must not survive into the form or an active site looks retired.
        AppointmentType existing = mock(AppointmentType.class);
        when(existing.getId()).thenReturn(42);
        when(existing.getDuration()).thenReturn(60);
        when(existing.getLocation()).thenReturn("  MHI Beaches  ");
        when(appointmentTypeDao.find(42)).thenReturn(existing);
        addRequestParameter("oper", "edit");
        addRequestParameter("no", "42");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(form.getLocation()).isEqualTo("MHI Beaches");
    }

    @Test
    void shouldTrimSiteNames_whenBuildingLocationOptions() throws Exception {
        Site site = mock(Site.class);
        when(site.getName()).thenReturn("  MHI Beaches  ");
        when(siteDao.getAllActiveSites()).thenReturn(List.of(site));
        action.enableMultisites();

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);

        @SuppressWarnings("unchecked")
        List<io.github.carlos_emr.carlos.util.LabelValueBean> options =
                (List<io.github.carlos_emr.carlos.util.LabelValueBean>) mockRequest.getAttribute("locationsList");
        assertThat(options).hasSize(1);
        assertThat(options.get(0).getLabel()).isEqualTo("MHI Beaches");
    }

    @Test
    void shouldIgnoreInvalidIdentifier_onPlainListView() throws Exception {
        mockRequest.setMethod("GET");
        addRequestParameter("id", "invalid");
        addRequestParameter("no", "also-invalid");

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.SUCCESS);
        assertThat(messages.errors()).isEmpty();
        verify(appointmentTypeDao, never()).find(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void shouldRejectSave_insteadOfCreatingWhenIdentifierInvalid() throws Exception {
        configureSave("30");
        addRequestParameter("id", "invalid");
        form.setName("Must Not Save");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRejectUpdate_whenTypeNoLongerExists() throws Exception {
        configureSave("30");
        addRequestParameter("id", "42");
        form.setId(42);
        form.setName("Missing Type");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).isNotEmpty();
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
        verify(appointmentTypeDao, never()).merge(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldDeleteExistingType_whenRequestIsPost() throws Exception {
        when(appointmentTypeDao.remove(42)).thenReturn(true);
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "del");
        addRequestParameter("no", "42");

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        verify(appointmentTypeDao).remove(42);

        mockRequest.removeAllParameters();
        mockRequest.setMethod("GET");
        TestAppointmentTypeController redirectedAction = new TestAppointmentTypeController();
        PageMessages redirectedActionMessages = PageRequests.messageKeys();
        assertThat(executeAction(redirectedAction, redirectedActionMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(redirectedActionMessages.notes())
                .containsExactly("appointment.type.deleted.message");

        TestAppointmentTypeController refreshedAction = new TestAppointmentTypeController();
        PageMessages refreshedActionMessages = PageRequests.messageKeys();
        assertThat(executeAction(refreshedAction, refreshedActionMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(refreshedActionMessages.notes()).isEmpty();
    }

    @Test
    void shouldHoldDeleteFlash_whenInterveningOperIsRejected() throws Exception {
        pendingDeleteFlash();

        // An unrecognised oper is not a mutation, but it is not a read render either: it must not
        // swallow the notice on its way to being rejected.
        mockRequest.removeAllParameters();
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "bogus");
        TestAppointmentTypeController rejected = new TestAppointmentTypeController();
        PageMessages rejectedMessages = PageRequests.messageKeys();
        assertThat(executeAction(rejected, rejectedMessages)).isEqualTo("failure");
        assertThat(rejectedMessages.errors()).containsExactly("appointment.type.oper.error");
        assertThat(rejectedMessages.notes()).isEmpty();

        mockRequest.removeAllParameters();
        mockRequest.setMethod("GET");
        TestAppointmentTypeController listAction = new TestAppointmentTypeController();
        PageMessages listActionMessages = PageRequests.messageKeys();
        assertThat(executeAction(listAction, listActionMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(listActionMessages.notes()).containsExactly("appointment.type.deleted.message");
    }

    @Test
    void shouldReplaceDeleteFlash_whenInterveningSaveSucceeds() throws Exception {
        pendingDeleteFlash();

        // A stale page's save must not render the previous notice on its own response; its own
        // newer outcome supersedes the pending one for the render that follows.
        mockRequest.removeAllParameters();
        TestAppointmentTypeController saveAction = new TestAppointmentTypeController();
        AppointmentTypeForm saveActionForm = new AppointmentTypeForm();
        PageMessages saveActionMessages = PageRequests.messageKeys();
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "save");
        saveActionForm.setName("Intervening Save");
        saveActionForm.setDuration("15");
        assertThat(executeAction(saveAction, saveActionMessages, saveActionForm)).isEqualTo("redirect");
        assertThat(saveActionMessages.notes()).isEmpty();

        mockRequest.removeAllParameters();
        mockRequest.setMethod("GET");
        TestAppointmentTypeController listAction = new TestAppointmentTypeController();
        PageMessages listActionMessages = PageRequests.messageKeys();
        assertThat(executeAction(listAction, listActionMessages)).isEqualTo(PageSupport.SUCCESS);
        assertThat(listActionMessages.notes()).containsExactly("appointment.type.saved.message");
    }

    private void pendingDeleteFlash() throws Exception {
        when(appointmentTypeDao.remove(42)).thenReturn(true);
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "del");
        addRequestParameter("no", "42");
        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
    }

    @Test
    void shouldReportFailure_whenDeleteTargetAlreadyGone() throws Exception {
        when(appointmentTypeDao.remove(42)).thenReturn(false);
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "del");
        addRequestParameter("no", "42");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).containsExactly("appointment.type.notfound.error");
        assertThat(messages.notes()).isEmpty();
    }

    @Test
    void shouldReportFailure_whenDeleteThrows() throws Exception {
        doThrow(new RuntimeException("database failure")).when(appointmentTypeDao).remove(42);
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "del");
        addRequestParameter("no", "42");

        assertThat(executeAction(action, messages, form)).isEqualTo("failure");
        assertThat(messages.errors()).containsExactly("appointment.type.delete.error");
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "del"})
    void shouldRejectMutations_whenRequestIsGet(String operation) throws Exception {
        mockRequest.setMethod("GET");
        addRequestParameter("oper", operation);

        assertThat(executeAction(action, messages, form)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
        verify(appointmentTypeDao, never()).remove(org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void shouldRejectCaller_whenOnlyClinicalAppointmentWriteIsGranted() {
        denyPrivilege("_admin.schedule", "w");
        denyPrivilege("_admin", "w");
        allowPrivilege("_appointment", "w");
        configureSave("30");
        form.setName("Blocked Type");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> executeAction(action, messages, form))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.schedule or _admin)");
        verify(appointmentTypeDao, never()).persist(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.schedule", "_admin"})
    void shouldAllowCaller_whenAdminScheduleOrFullAdminWriteIsGranted(String secObject) throws Exception {
        denyPrivilege("_admin.schedule", "w");
        denyPrivilege("_admin", "w");
        denyPrivilege("_appointment", "w");
        allowPrivilege(secObject, "w");
        configureSave("30");
        form.setName("Allowed Type");

        assertThat(executeAction(action, messages, form)).isEqualTo("redirect");
        verify(appointmentTypeDao).persist(org.mockito.ArgumentMatchers.any());
    }

    private void configureSave(String duration) {
        mockRequest.setMethod("POST");
        addRequestParameter("oper", "save");
        form.setDuration(duration);
    }

    private final class TestAppointmentTypeController extends AppointmentTypeController {
        private boolean multisitesEnabled;

        private TestAppointmentTypeController() {
            super(mockSecurityInfoManager, appointmentTypeDao, siteDao);
        }

        @Override
        protected boolean isMultisitesEnabled() {
            return multisitesEnabled;
        }

        private void enableMultisites() {
            this.multisitesEnabled = true;
        }
    }
}
