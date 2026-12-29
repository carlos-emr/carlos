/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("form")
class FormExistsControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servlet;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private final FakeForms site = new FakeForms();
    private final FormHistory history = mock(FormHistory.class);

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("GET", "/encounter/formExists");
        request.setContextPath("/clinic");
        request.setParameter("demographicNo", "123");
        request.setParameter("formname", "Caregiver");
        request.setParameter("appointmentNo", "11");
        response = new MockHttpServletResponse();
        login = mock(LoggedInInfo.class);
        request.getSession().setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", login);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_form", "r", "123")).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        site.register("Caregiver", "../form/formcaregiver.jsp?demographic_no=", "formCaregiver", 1);
        when(history.records(any(), anyInt(), anyString())).thenAnswer(call -> site.history().records(login, call.getArgument(1), call.getArgument(2)));
        registerMock(FormHistory.class, history);
        registerMock(FormCatalog.class, site);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servlet != null) servlet.close();
    }

    @Test
    void shouldReturnLatestShortcut_forClickedChart() throws Exception {
        site.row(123, "formCaregiver", 6, "2026-09-01T12:00:00", "101", null);
        site.row(123, "formCaregiver", 7, "2026-10-01T12:00:00", "101", null);
        assertThat(newController(FormExistsController.class).execute()).isEqualTo("none");
        var json = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(json.path("exists").asBoolean()).isTrue();
        assertThat(json.path("url").asText()).isEqualTo("/clinic/form/forwardshortcutname?formname=Caregiver&demographic_no=123&formId=latest&appointmentNo=11");
        assertThat(json.path("windowName").asText()).isEqualTo(Math.abs("Caregiver12301-10-2026 12:00:00".hashCode()) + "started");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        verify(security).hasPrivilege(login, "_form", "r", "123");
    }

    @Test
    void shouldReturnFalse_whenNoSavedFormExists() throws Exception {
        newController(FormExistsController.class).execute();
        assertThat(response.getContentAsString()).isEqualTo("{\"exists\":false}");
    }

    @Test
    void shouldWarnForRourke2009_whenEnabledAndAlreadySaved() throws Exception {
        request.setParameter("formname", "Rourke2009");
        site.register("Rourke2009", "../form/formrourke2009complete.jsp?demographic_no=", "formRourke2009", 2);
        site.row(123, "formRourke2009", 9, null, "101", null);
        newController(FormExistsController.class).execute();
        var result = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(result.path("exists").asBoolean()).isTrue();
        assertThat(result.path("url").asText()).contains("formname=Rourke2009&demographic_no=123&formId=latest");
    }

    @Test
    void shouldLetUserStartAnother_forFormThatIsRepeated() throws Exception {
        site.register("Annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 2);
        site.row(123, "formAnnual", 9, "2026-10-01", "101", null);
        request.setParameter("formname", "Annual");
        newController(FormExistsController.class).execute();
        assertThat(response.getContentAsString()).isEqualTo("{\"exists\":false}");
    }

    @Test
    void shouldFollowPackage_forInstalledForm() throws Exception {
        String chart = String.valueOf(FakeForms.CHART);
        when(security.hasPrivilege(login, "_form", "r", chart)).thenReturn(true);
        request.setParameter("demographicNo", chart);
        request.setParameter("formname", "note-alias");
        site.continued("note");
        site.saved("note", "m-note", 3, "2026-10-01");
        newController(FormExistsController.class).execute();
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).path("url").asText())
                .isEqualTo("/clinic/form/native?form=note&demographic_no=7&formId=latest&appointmentNo=11");
    }

    @Test
    void shouldFailCheck_whenRecordsCannotBeRead() throws Exception {
        site.failures.put("formCaregiver", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "formCaregiver"));
        assertThatThrownBy(() -> newController(FormExistsController.class).execute()).isInstanceOf(HistoryUnavailable.class);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "123x", " 123", "2147483648", "10000000000"})
    void shouldRejectInvalidPatient_beforeLookup(String patient) throws Exception {
        if (patient == null) request.removeParameter("demographicNo");
        else request.setParameter("demographicNo", patient);
        newController(FormExistsController.class).execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(history);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1&other=2", "2147483648", "10000000000", "-2"})
    void shouldRejectInvalidAppointment_beforeLookup(String appointment) throws Exception {
        request.setParameter("appointmentNo", appointment);
        newController(FormExistsController.class).execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(history);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647"})
    void shouldAcceptFullSignedIntegerIds_withoutTruncating(String id) throws Exception {
        request.setParameter("demographicNo", id);
        request.setParameter("appointmentNo", id);
        when(security.hasPrivilege(login, "_form", "r", id)).thenReturn(true);
        newController(FormExistsController.class).execute();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"exists\":false}");
        verify(security).hasPrivilege(login, "_form", "r", id);
        verify(history).records(login, Integer.parseInt(id), "Caregiver");
    }

    @Test
    void shouldDenyLookup_withoutFormPrivilege() {
        when(security.hasPrivilege(login, "_form", "r", "123")).thenReturn(false);
        var action = newController(FormExistsController.class);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        verifyNoInteractions(history);
    }

    /** The menu offers a form of billing to somebody who has only that right. */
    @Test
    void shouldAskForTheRightOfTheForm_whenItIsNotTheUsualOne() throws Exception {
        site.installFor("_billing", "bill", null);
        site.saved("bill", "m-bill", 2, "2025-01-02");
        request.setParameter("formname", "bill-alias");
        assertThatThrownBy(newController(FormExistsController.class)::execute).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(history);

        site.grants.remove("_form:r");
        site.grants.add("_billing:r");
        when(security.hasPrivilege(login, "_billing", "r", "123")).thenReturn(true);
        newController(FormExistsController.class).execute();
        assertThat(response.getContentAsString()).isEqualTo("{\"exists\":false}");
        verify(history).records(login, 123, "bill-alias");
    }

    @Test
    void shouldRejectPost_forReadOnlyEndpoint() throws Exception {
        request.setMethod("POST");
        newController(FormExistsController.class).execute();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET");
    }
}
