/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.printing.PrivacyStatementAppendingFilter;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenRequest;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** {@code form/native}: what is asked of the lifecycle, and what the clinician sees when it refuses. */
@Tag("unit")
class NativeFormPageUnitTest {
    private static final int PATIENT = FakeForms.CHART;

    private final FakeForms site = new FakeForms();
    private final FormLifecycle forms = mock(FormLifecycle.class);
    private final FormHistory history = mock(FormHistory.class);
    private final FormAudit audit = WebFixture.audit();
    private final FormPlan plan = WebFixture.plan();
    private Exchange exchange;
    private String answer;

    @BeforeEach
    void setUp() {
        site.active.put("fake-visit", plan);
        when(history.form(any(), anyInt(), anyString())).thenReturn(new ChartForms(List.of(), List.of(), List.of()));
        when(site.security.hasPrivilege(any(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> site.grants.contains(call.getArgument(1) + ":" + call.getArgument(2))
                        && !site.locked.contains(Integer.valueOf(call.getArgument(3))));
        when(site.security.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> !site.locked.contains(call.getArgument(1)));
    }

    private String open(String... parameters) throws Exception {
        exchange = Exchange.get("/form/native", parameters);
        answer = null;
        var pages = new FormPageAssembler(mock(FactSource.class), mock(OperationCatalogue.class));
        answer = PageRequests.call(new NativeFormController(forms, pages, history, site, site.access(), site.security, mock(io.github.carlos_emr.carlos.managers.DemographicManager.class), audit), "show", exchange.request, exchange.response);
        return answer;
    }

    /** CARLOS answers a missing right with its own page, so nothing of this one may have been sent or prepared. */
    private void assertNothingShown() {
        assertThat(answer).isNull();
        assertThat(exchange.request.getAttribute("page")).isNull();
        assertThat(exchange.response.getContentAsByteArray()).isEmpty();
    }

    private void refuse(FormRefusal.Code code, String message) throws Exception {
        when(forms.open(any(), any(), any())).thenThrow(new FormRefusal(code, message));
    }

    private FormExplanation explanation(int status) {
        assertThat(exchange.response.getStatus()).isEqualTo(status);
        assertThat(answer).isEqualTo("form/engine/unavailable");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        return (FormExplanation) exchange.request.getAttribute("page");
    }

    private static HistoryEntry entry(String source, int id, HandlerProblem problem, String url) {
        return new HistoryEntry(new RecordRef(source, id), PATIENT, problem == null ? "fake-visit" : null, "FAKE clinic name", null, null, "101", true, null, problem, url);
    }

    @Test
    void shouldAskForExactlyWhatTheAddressSays_andGiveThePageItsData() throws Exception {
        when(forms.open(any(), any(), any())).thenReturn(WebFixture.opened(plan, WebFixture.record(plan, Answers.EMPTY)));

        assertThat(open("form", "fake-visit", "demographic_no", "7", "formId", "41", "entry", "visit", "page", "second", "appointmentNo", "5", "view", "edit",
                "reason", "a+b", "undeclared", "x")).isEqualTo("form/engine/form");

        verify(forms).open(same(WebFixture.USER), same(exchange.request.getSession()),
                eq(new OpenRequest("fake-visit", 7, "41", null, "visit", "second", 5, Map.of("reason", "a+b", "undeclared", "x"), false)));
        FormPage page = (FormPage) exchange.request.getAttribute("page");
        assertThat(WebFixture.JSON.readTree(page.json()).get("record").get("id").textValue()).isEqualTo("41");
        verify(audit).write(WebFixture.USER, FormAudit.Event.OPENED, "fake-visit", "fake-visit", "41", WebFixture.PATIENT, "edit");
    }

    @Test
    void shouldAllowNoInlineScript_onThePage() throws Exception {
        when(forms.open(any(), any(), any())).thenReturn(WebFixture.opened(plan, null));

        open("form", "fake-visit", "demographic_no", "7");

        String policy = exchange.response.getHeader("Content-Security-Policy");
        assertThat(policy).contains("script-src 'self';", "script-src-attr 'none'", "object-src 'none'", "base-uri 'self'", "form-action 'self'", "frame-ancestors 'self'")
                .doesNotContain("unsafe", "http:", "https:", "*");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(exchange.response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @ParameterizedTest
    @CsvSource(value = {"' FAKE statement ', FAKE statement", "'  ', ''", "NONE, ''"}, nullValues = "NONE")
    void shouldGiveThePageTheStatementOfTheClinic_forTheEndOfThePaper(String set, String printed) throws Exception {
        when(forms.open(any(), any(), any())).thenReturn(WebFixture.opened(plan, null));

        try (var site = mockStatic(CarlosProperties.class)) {
            site.when(CarlosProperties::getConfidentialityStatement).thenReturn(set);
            open("form", "fake-visit", "demographic_no", "7", "view", "print");
        }

        assertThat(((FormPage) exchange.request.getAttribute("page")).confidentiality()).isEqualTo(printed);
    }

    /** On a page that does not print the clinic's statement itself, it stays off the screen only while the browser accepts its style. */
    @Test
    void shouldAllowTheStyleOfTheConfidentialityStatement_asCarlosSendsIt() throws Exception {
        String key = "confidentiality_statement.v1";
        String before = CarlosProperties.getInstance().getProperty(key);
        var page = new MockHttpServletResponse();
        CarlosProperties.getInstance().setProperty(key, "FAKE statement");
        try {
            new PrivacyStatementAppendingFilter().doFilter(new MockHttpServletRequest("GET", "/form/nativeHandlers"), page, (_, response) -> {
                response.setContentType("text/html;charset=UTF-8");
                response.getWriter().write("<!doctype html><html></html>");
            });
        } finally {
            if (before == null) CarlosProperties.getInstance().remove(key);
            else CarlosProperties.getInstance().setProperty(key, before);
        }
        String added = page.getContentAsString();
        assertThat(added).contains("FAKE statement");
        String style = added.substring(added.indexOf('>', added.indexOf("<style")) + 1, added.indexOf("</style>"));

        String hash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(style.getBytes(StandardCharsets.UTF_8)));

        assertThat("style-src 'self' 'sha256-" + hash + "'").isIn(List.of(PageHeaders.POLICY.split("; ")));
    }

    @ParameterizedTest
    @CsvSource({"print,true", "history,true", "edit,false"})
    void shouldOpenReadOnly_exceptForAnEditor(String view, boolean readOnly) throws Exception {
        when(forms.open(any(), any(), any())).thenReturn(WebFixture.opened(plan, null));

        open("form", "fake-visit", "demographic_no", "7", "formId", "41", "view", view);

        verify(forms).open(any(), any(), eq(new OpenRequest("fake-visit", 7, "41", null, null, null, null, Map.of(), readOnly)));
    }

    @Test
    void shouldExplainAMissingHandler_underTheNameOfTheClinicAndWithTheWayBack() throws Exception {
        refuse(FormRefusal.Code.UNAVAILABLE, "FAKE reason for the clinician");
        when(history.form(any(), eq(PATIENT), eq("fake-visit"))).thenReturn(new ChartForms(List.of(), List.of(entry("fake-visit", 41, null, "/x")), List.of()));

        open("form", "fake-visit", "demographic_no", "7", "formId", "41");

        assertThat(explanation(503)).isEqualTo(new FormExplanation(503, "en", "This form cannot be opened", "FAKE clinic name", "FAKE reason for the clinician", PATIENT,
                List.of(new FormExplanation.Link("Saved records of this form", "/form/nativeHistory?form=fake-visit&demographic_no=7"),
                        new FormExplanation.Link("All forms of this patient", "/encounter/ViewFormlist?demographic_no=7"))));
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.UNAVAILABLE), eq(new FormAddress("fake-visit", null, 7, "41")), eq("unavailable"));
    }

    /** The name alone tells that a patient has such a form. */
    @Test
    void shouldNameAForm_onlyToSomebodyWhoMayKnowIt() throws Exception {
        site.install("fake-hidden", null, new Registration.Access(List.of(new Registration.Privilege("_fakeObject", true, false)), Set.of(), false));
        refuse(FormRefusal.Code.UNAVAILABLE, "FAKE reason");

        open("form", "fake-hidden", "demographic_no", "7");
        assertThat(explanation(503).form()).isNull();

        site.grants.add("_fakeObject:r");
        open("form", "fake-hidden", "demographic_no", "7");
        assertThat(explanation(503).form()).isEqualTo("FAKE fake-hidden");
    }

    /** Locum, psychiatrist and receptionist have the right of billing, and use the reports for WorkSafeBC with it. */
    @Test
    void shouldKnowOnlyTheFormsOfBilling_forAUserWithThatRightAlone() throws Exception {
        site.active.put("fake-claim", WebFixture.withRight(WebFixture.plan("fake-claim", "ab".repeat(32), null, Map.of()), "_billing"));
        site.grants.remove("_form:r");
        site.grants.remove("_form:w");
        site.grants.add("_billing:r");
        refuse(FormRefusal.Code.UNAVAILABLE, "FAKE reason");

        open("form", "fake-claim", "demographic_no", "7");
        assertThat(explanation(503).form()).isEqualTo("FAKE visit");
        assertThat(explanation(503).patient()).isEqualTo(PATIENT);
        assertThat(explanation(503).links()).isNotEmpty();

        assertThatThrownBy(() -> open("form", "fake-visit", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertNothingShown();
    }

    @Test
    void shouldNameTheRightThatIsMissing_whenTheFormBelongsToBilling() throws Exception {
        site.active.put("fake-claim", WebFixture.withRight(plan, "_billing"));
        refuse(FormRefusal.Code.DENIED, "FAKE");

        assertThatThrownBy(() -> open("form", "fake-claim", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
    }

    @Test
    void shouldStillExplain_whenTheNameCannotBeRead() throws Exception {
        refuse(FormRefusal.Code.UNAVAILABLE, "FAKE reason");
        when(history.form(any(), anyInt(), anyString())).thenThrow(new IllegalStateException("FAKE"));

        open("form", "fake-visit", "demographic_no", "7", "formId", "41");

        assertThat(explanation(503).form()).isNull();
    }

    /** A record of another patient and a record that does not exist look the same. */
    @Test
    void shouldAnswerNotFound_forARecordThatIsNotInThisChart() throws Exception {
        refuse(FormRefusal.Code.NOT_FOUND, "internal wording");

        open("form", "fake-visit", "demographic_no", "7", "formId", "999");

        FormExplanation page = explanation(404);
        assertThat(page.title()).isEqualTo("This saved form was not found");
        assertThat(page.text()).doesNotContain("internal", "999");
        assertThat(page.form()).isNull();
    }

    @Test
    void shouldSayWhereTheNewestRecordIs_whenItIsNotInThisChart() throws Exception {
        refuse(FormRefusal.Code.NOT_FOUND, "FAKE: the newest one is in a merged chart");

        open("form", "fake-visit", "demographic_no", "7", "formId", "latest");

        assertThat(explanation(404).text()).isEqualTo("FAKE: the newest one is in a merged chart");
        assertThat(explanation(404).form()).isNull();
    }

    @Test
    void shouldDenyLikeEveryPageOfCarlos_whenThePatientIsClosedToTheUser() throws Exception {
        refuse(FormRefusal.Code.DENIED, "FAKE");

        assertThatThrownBy(() -> open("form", "fake-visit", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");

        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), any(FormAddress.class), eq("denied"));
        assertNothingShown();
    }

    @Test
    void shouldAuditADeniedPrivilege_andPassItOn() throws Exception {
        when(forms.open(any(), any(), any())).thenThrow(new SecurityException("missing required sec object (_fakeObject)"));

        assertThatThrownBy(() -> open("form", "fake-visit", "demographic_no", "7")).isInstanceOf(SecurityException.class);

        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), any(FormAddress.class), eq("denied"));
    }

    @Test
    void shouldDenyAndAudit_whenTheChartIsClosedToTheUser() {
        site.locked.add(PATIENT);

        assertThatThrownBy(() -> open("form", "fake-visit", "demographic_no", "7", "formId", "1"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(site.security).hasPrivilege(WebFixture.USER, "_demographic", "r", "7");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq(new FormAddress("fake-visit", null, 7, "1")), eq("denied"));
        assertNothingShown();
        verifyNoInteractions(forms, history);
    }

    @Test
    void shouldDenyAndAudit_whenOpeningBySourceForBlockedPatient() {
        site.locked.add(PATIENT);

        assertThatThrownBy(() -> open("source", "fakeSource", "demographic_no", "7", "formId", "41"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(site.security).hasPrivilege(WebFixture.USER, "_demographic", "r", "7");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq(new FormAddress(null, "fakeSource", 7, "41")), eq("denied"));
        verifyNoInteractions(forms, history);
    }

    @Test
    void shouldDenyAndAudit_whenInvalidViewTargetsBlockedPatient() {
        site.locked.add(PATIENT);

        assertThatThrownBy(() -> open("form", "fake-visit", "demographic_no", "7", "view", "raw"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(site.security).hasPrivilege(WebFixture.USER, "_demographic", "r", "7");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq(new FormAddress("fake-visit", null, 7, null)), eq("denied"));
        assertNothingShown();
        verifyNoInteractions(forms, history);
    }

    @Test
    void shouldDenyAndAudit_whenPatientRecordAccessIsDeniedOnSourceOpen() {
        when(site.security.isAllowedAccessToPatientRecord(WebFixture.USER, PATIENT)).thenReturn(false);

        assertThatThrownBy(() -> open("source", "fakeSource", "demographic_no", "7", "formId", "41"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");

        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), eq(new FormAddress(null, "fakeSource", 7, "41")), eq("denied"));
        verifyNoInteractions(forms, history);
    }

    @Test
    void shouldSayThatTheFormCannotBeOpened_whenSomethingFails() throws Exception {
        when(forms.open(any(), any(), any())).thenThrow(new IllegalStateException("SECRET"));

        open("form", "fake-visit", "demographic_no", "7");

        assertThat(explanation(500).toString()).doesNotContain("SECRET");
    }

    @ParameterizedTest
    @ValueSource(strings = {"form=fake-visit", "form=fake-visit&demographic_no=0", "demographic_no=7", "demographic_no=7&source=fakeSource",
            "demographic_no=7&source=fakeSource&formId=latest", "form=fake-visit&demographic_no=7&demographic_no=8", "form=fake-visit&demographic_no=7&view=raw",
            "form=fake-visit&demographic_no=7&view=history",
            "form=fake-visit&demographic_no=7&appointmentNo=x", "form=../fake&demographic_no=7", "form=fake-visit&demographic_no=7&formId=41%20or%201"})
    void shouldRefuseAnAddress_thatIsIncompleteOrAmbiguous(String query) throws Exception {
        String[] parts = query.split("[=&]");
        for (int i = 0; i < parts.length; i++) parts[i] = FormUrls.decoded(parts[i]);

        open(parts);

        assertThat(explanation(400).title()).isEqualTo("The form cannot be opened with this link");
        verifyNoInteractions(forms);
    }

    @Test
    void shouldOpenARecordOfAnOldSource_withWhatIsInstalledForItNow() throws Exception {
        when(history.form(any(), eq(PATIENT), eq("fakeSource"))).thenReturn(new ChartForms(List.of(), List.of(entry("otherSource", 41, null, "/wrong"),
                entry("fakeSource", 41, null, "/form/native?form=fake-visit&demographic_no=7&formId=41")), List.of()));

        assertThat(open("source", "fakeSource", "demographic_no", "7", "formId", "41")).isEqualTo("redirect:/form/native?form=fake-visit&demographic_no=7&formId=41");

        verifyNoInteractions(forms);
    }

    @Test
    void shouldExplainARecordOfAnOldSource_whenNothingOpensIt() throws Exception {
        HandlerProblem missing = HandlerProblem.of(HandlerState.MISSING, null, "FAKE clinic name", "SECRET detail");
        when(history.form(any(), eq(PATIENT), eq("fakeSource"))).thenReturn(new ChartForms(List.of(), List.of(entry("fakeSource", 41, missing, "/x")), List.of()));

        open("source", "fakeSource", "demographic_no", "7", "formId", "41");

        FormExplanation page = explanation(503);
        assertThat(page.form()).isEqualTo("FAKE clinic name");
        assertThat(page.text()).contains("The saved record is kept").doesNotContain("SECRET");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.UNAVAILABLE), eq(new FormAddress(null, "fakeSource", 7, "41")), eq("missing"));
    }

    @Test
    void shouldAnswerNotFound_whenTheOldSourceHasNoSuchRecordOfThisPatient() throws Exception {
        open("source", "fakeSource", "demographic_no", "7", "formId", "41");

        explanation(404);
    }

    @Test
    void shouldSayThatTheListCouldNotBeRead_insteadOfNotFound() throws Exception {
        when(history.form(any(), anyInt(), eq("fakeSource")))
                .thenThrow(new HistoryUnavailable(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, "FAKE clinic name", "detail")));

        open("source", "fakeSource", "demographic_no", "7", "formId", "41");

        assertThat(explanation(503).text()).contains("could not be read");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldAcceptOnlyReads_forThePage(String method) throws Exception {
        exchange = Exchange.get("/form/native", "form", "fake-visit", "demographic_no", "7");
        exchange.request.setMethod(method);

        DeclaredMethods.refuse(new NativeFormController(forms, null, history, site, site.access(), site.security, mock(io.github.carlos_emr.carlos.managers.DemographicManager.class), audit), "show", exchange.request, exchange.response);

        assertThat(exchange.response.getStatus()).isEqualTo(405);
        verifyNoInteractions(forms, history, audit);
    }
}
