/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class FormExistsControllerUnitTest {
    private static final String NONE = "{\"exists\":false}";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final FormHistory history = mock(FormHistory.class);
    private final FakeForms site = new FakeForms();
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(security, FormExistsController.class,
                () -> new FormExistsController(site, security, history));
        request = pages.signedIn("GET", "/encounter/formExists");
        request.setParameter("demographicNo", "123");
        request.setParameter("formname", "Caregiver");
        request.setParameter("appointmentNo", "11");
        grant("_form", "123");
        site.register("Caregiver", "../form/formcaregiver.jsp?demographic_no=", "formCaregiver", 1);
        when(history.records(any(), anyInt(), anyString()))
                .thenAnswer(call -> site.history().records(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void grant(String right, String patient) {
        when(security.hasPrivilege(any(), eq(right), eq("r"), eq(patient))).thenReturn(true);
    }

    private JsonNode check() throws Exception {
        response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(200);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private void assertRefusedBeforeLookup(int status) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(status);
        verifyNoInteractions(history);
    }

    @Test
    void shouldReturnLatestShortcut_forClickedChart() throws Exception {
        site.row(123, "formCaregiver", 6, "2026-09-01T12:00:00", "101", null);
        site.row(123, "formCaregiver", 7, "2026-10-01T12:00:00", "101", null);
        JsonNode json = check();
        assertThat(json.path("exists").asBoolean()).isTrue();
        assertThat(json.path("url").asText()).isEqualTo("/carlos/form/forwardshortcutname?formname=Caregiver&demographic_no=123&formId=latest&appointmentNo=11");
        assertThat(json.path("windowName").asText()).isEqualTo(Math.abs("Caregiver12301-10-2026 12:00:00".hashCode()) + "started");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        verify(security).hasPrivilege(any(), eq("_form"), eq("r"), eq("123"));
    }

    @Test
    void shouldReturnFalse_whenNoSavedFormExists() throws Exception {
        check();
        assertThat(response.getContentAsString()).isEqualTo(NONE);
    }

    @Test
    void shouldWarnForRourke2009_whenEnabledAndAlreadySaved() throws Exception {
        request.setParameter("formname", "Rourke2009");
        site.register("Rourke2009", "../form/formrourke2009complete.jsp?demographic_no=", "formRourke2009", 2);
        site.row(123, "formRourke2009", 9, null, "101", null);
        JsonNode result = check();
        assertThat(result.path("exists").asBoolean()).isTrue();
        assertThat(result.path("url").asText()).contains("formname=Rourke2009&demographic_no=123&formId=latest");
    }

    @Test
    void shouldLetUserStartAnother_forFormThatIsRepeated() throws Exception {
        site.register("Annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 2);
        site.row(123, "formAnnual", 9, "2026-10-01", "101", null);
        request.setParameter("formname", "Annual");
        check();
        assertThat(response.getContentAsString()).isEqualTo(NONE);
    }

    @Test
    void shouldFollowPackage_forInstalledForm() throws Exception {
        String chart = String.valueOf(FakeForms.CHART);
        grant("_form", chart);
        request.setParameter("demographicNo", chart);
        request.setParameter("formname", "note-alias");
        site.continued("note");
        site.saved("note", "m-note", 3, "2026-10-01");
        assertThat(check().path("url").asText())
                .isEqualTo("/carlos/form/native?form=note&demographic_no=7&formId=latest&appointmentNo=11");
    }

    @Test
    void shouldFailCheck_whenRecordsCannotBeRead() throws Exception {
        site.failures.put("formCaregiver", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "formCaregiver"));
        response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "123x", " 123", "2147483648", "10000000000"})
    void shouldRejectInvalidPatient_beforeLookup(String patient) throws Exception {
        if (patient == null) request.removeParameter("demographicNo");
        else request.setParameter("demographicNo", patient);
        assertRefusedBeforeLookup(400);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void shouldRejectMissingForm_beforeLookup(String form) throws Exception {
        request.removeParameter("formname");
        if (form != null) {
            request.setParameter("formname", form);
        }
        assertRefusedBeforeLookup(400);
    }

    @Test
    void shouldRefuse_whenNobodyIsSignedIn() throws Exception {
        request.setSession(new MockHttpSession());
        assertRefusedBeforeLookup(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1&other=2", "2147483648", "10000000000", "-2"})
    void shouldRejectInvalidAppointment_beforeLookup(String appointment) throws Exception {
        request.setParameter("appointmentNo", appointment);
        assertRefusedBeforeLookup(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647"})
    void shouldAcceptFullSignedIntegerIds_withoutTruncating(String id) throws Exception {
        request.setParameter("demographicNo", id);
        request.setParameter("appointmentNo", id);
        grant("_form", id);
        check();
        assertThat(response.getContentAsString()).isEqualTo(NONE);
        verify(security).hasPrivilege(any(), eq("_form"), eq("r"), eq(id));
        verify(history).records(any(), eq(Integer.parseInt(id)), eq("Caregiver"));
    }

    @Test
    void shouldDenyLookup_withoutFormPrivilege() throws Exception {
        when(security.hasPrivilege(any(), eq("_form"), eq("r"), eq("123"))).thenReturn(false);
        assertRefusedBeforeLookup(403);
    }

    /** The menu offers a form of billing to somebody who has only that right. */
    @Test
    void shouldAskForTheRightOfTheForm_whenItIsNotTheUsualOne() throws Exception {
        site.installFor("_billing", "bill", null);
        site.saved("bill", "m-bill", 2, "2025-01-02");
        request.setParameter("formname", "bill-alias");
        assertRefusedBeforeLookup(403);

        site.grants.remove("_form:r");
        site.grants.add("_billing:r");
        grant("_billing", "123");
        check();
        assertThat(response.getContentAsString()).isEqualTo(NONE);
        verify(history).records(any(), eq(123), eq("bill-alias"));
    }

    @Test
    void shouldRejectPost_forReadOnlyEndpoint() throws Exception {
        request.setMethod("POST");
        response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }
}
