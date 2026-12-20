/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.controller;

import static io.github.carlos_emr.carlos.form.structured.WalkFixture.blank;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.definition;
import static io.github.carlos_emr.carlos.form.structured.WalkFixture.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.NativeReportIssue;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import java.util.Map;
import java.util.List;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

@Tag("unit")
@Tag("form")
class NativeFormControllerUnitTest {
    @ParameterizedTest
    @CsvSource({"CONTENT_TOO_LONG,contentTooLong", "AMBIGUOUS_ORDER,ambiguousOrder", "HISTORICAL_FIELDS,historicalFields"})
    void savedReportRefusalExplainsTheIssueWithoutClaimingASave(NativeReportIssue.Reason reason, String key) {
        var request = new MockHttpServletRequest("GET", "/form");
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response, new NativeReportIssue(reason));
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getHeader("X-Native-Report-Issue")).isEqualTo(reason.name());
        assertThat(response.containsHeader("X-Native-Form-Id")).isFalse();
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.report." + key);
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"Rourke2009,save", "Rourke2017,exit", "Rourke2020,autosaveAjax"})
    void staleLegacyEditorSavesExplainHowToRecover(String form, String command) {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        request.addParameter("form_class", form);
        request.addParameter("submit", command);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response, new RehabSubmission.Stale());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Native-Reopen")).isEqualTo("1");
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
        assertThat(response.getErrorMessage()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"GET,save,", "POST,printAll,", "POST,,", "POST,save,structuredEditor", "POST,save,nativePatch"})
    void staleReportsAndStructuredRequestsDoNotGetLegacySaveAdvice(String method, String command, String editor) {
        var request = new MockHttpServletRequest(method, "/form/formname");
        if (command != null) request.addParameter("submit", command);
        if (editor != null) request.addParameter(editor, "present");
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response, new RehabSubmission.Stale());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.containsHeader("X-Native-Reopen")).isFalse();
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isNull();
    }

    @Test
    void onlyStorageContractFailuresOfferAnInstallationNotice() {
        var request = new MockHttpServletRequest();
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response, new java.io.IOException("sensitive path"));
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isNull();
        response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response,
                new io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isEqualTo(Boolean.TRUE);
    }

    @Test
    void anAmbiguousArchiveTimestampIsAnExplicitFailedSave() {
        var request = new MockHttpServletRequest();
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reject(request, response,
                new io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ArchiveTimeMismatch());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(request.getAttribute("nativeFormArchiveTimeMismatch")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("nativeFormStorageUnavailable")).isNull();
    }

    @Test
    void reportReceiptIdentifiesDurableSaveWithoutReusingAnExpiredEditor() {
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        NativeFormController.reportReceipt(response, 21, Map.of("structuredEditor", "rotated"));
        assertThat(response.getHeader("X-Native-Form-Id")).isEqualTo("21");
        assertThat(response.getHeader("X-Native-Editor")).isEqualTo("rotated");
        assertThat(response.containsHeader("X-Native-Reopen")).isFalse();
        response.reset();
        NativeFormController.reportReceipt(response, 22, Map.of("reopenRequired", true));
        assertThat(response.getHeader("X-Native-Form-Id")).isEqualTo("22");
        assertThat(response.containsHeader("X-Native-Editor")).isFalse();
        assertThat(response.getHeader("X-Native-Reopen")).isEqualTo("1");
    }

    @Test
    void committedAutosaveReportsSavedRevisionEvenWhenNextEditorIsUnavailable() {
        assertThat(NativeFormController.committedAutosave(7, () -> Map.of("structuredEditor", "issued")))
                .isEqualTo(Map.of("formId", 7, "structuredEditor", "issued"));
        assertThat(NativeFormController.committedAutosave(7, () -> {
            throw new RehabSubmission.Stale();
        })).isEqualTo(Map.of("formId", 7, "reopenRequired", true));
        assertThat(NativeFormController.committedAutosave(7, () -> {
            throw new java.io.IOException("Package no longer available");
        })).isEqualTo(Map.of("formId", 7, "reopenRequired", true));
        assertThatThrownBy(() -> NativeFormController.committedAutosave(0, Map::of))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static MockHttpServletRequest request() {
        var request = new MockHttpServletRequest("POST", "/form/formname");
        post(blank()).forEach(request::addParameter);
        request.addParameter("CSRF-TOKEN", "filtered");
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "exit"})
    void nativeSavesKeepTheirOperation(String action) {
        var request = request();
        request.setParameter("submit", action);
        assertThat(NativeFormController.parameters(request, definition()))
                .containsEntry("submit", action).doesNotContainKey("CSRF-TOKEN");
    }

    @Test
    void rangeAcknowledgementIsAvailableOnlyWhenTheWorkflowOffersConfirmation() {
        var request = request();
        request.setParameter("confirmedRanges", "distance");
        var d = definition();
        assertThatThrownBy(() -> NativeFormController.parameters(request, d))
                .isInstanceOf(IllegalArgumentException.class);
        var workflow = """
                {"format":1,"ranges":[{"minimum":0,"maximum":100,"fields":["distance"],"confirmation":"Confirm?"}]}
                """;
        var withConfirmation = new Definition(d.family(), d.view(), d.formClass(), d.table(), d.bindings(),
                d.digest(), d.title(), d.json(), Map.of("assets/workflow.json", workflow), null, d.views());
        assertThat(NativeFormController.parameters(request, withConfirmation)).containsEntry("confirmedRanges", "distance");
        request.addParameter("confirmedRanges", "distance");
        assertThatThrownBy(() -> NativeFormController.parameters(request, withConfirmation))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "c_lastVisited", "ID", "demographicNo", "provider_no",
            "formId", "demographic_no", "submit", "distance"})
    void rejectsUnknownAndRepeatedInputs(String key) {
        var request = request();
        request.addParameter(key, "1");
        var form = definition();
        assertThatThrownBy(() -> NativeFormController.parameters(request, form))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"graph", "printAll", "saveFormLetter", "saveExit", ""})
    void unsupportedOperationsAreNeverDispatched(String action) {
        var request = request();
        request.setParameter("submit", action);
        var form = definition();
        assertThatThrownBy(() -> NativeFormController.parameters(request, form))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ticketIsBoundToTheOpeningSessionAccountProviderPatientAndSource() {
        var user = new Security();
        user.setSecurityNo(78);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInSecurity()).thenReturn(user);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var editors = NativeEditors.forSession(new MockHttpSession());
        String token = editors.issue(actor, definition(), blank());
        assertThat(NativeEditors.forSession(new MockHttpSession()).pending(token, actor, 12, 0)).isNull();
        assertThatThrownBy(() -> editors.pending(token, actor, 11, 0)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> editors.pending(token, actor, 12, 8)).isInstanceOf(SecurityException.class);
        user.setSecurityNo(79);
        assertThatThrownBy(() -> editors.pending(token, actor, 12, 0)).isInstanceOf(SecurityException.class);
        user.setSecurityNo(78);
        when(actor.getLoggedInProviderNo()).thenReturn("126");
        assertThatThrownBy(() -> editors.pending(token, actor, 12, 0)).isInstanceOf(SecurityException.class);
        when(actor.getLoggedInProviderNo()).thenReturn("125");
        var opening = editors.pending(token, actor, 12, 0);
        assertThat(opening.fingerprint()).isEqualTo(blank().fingerprint());
        assertThat(opening.key()).isEqualTo(definition().key());
        assertThat(editors.pending(token, actor, 12, 0)).isEqualTo(opening);
        editors.committed(token);
        assertThat(editors.pending(token, actor, 12, 0)).isNull();
    }

    @Test
    void sparsePatchPreservesOmissionAndMapsActualBooleansOnly() {
        var d = new Definition("page-value-service", "formBCAR2020pg1", "BCAR2020", "formBCAR2020",
                definition().bindings(), "test", "Sample", "{}", Map.of(), null,
                List.of("formBCAR2020pg1", "formBCAR2020pg2"));
        var request = new MockHttpServletRequest("POST", "/form/formname");
        for (var key : List.of("formCreated", "studyID", "formId", "demographic_no", "structuredEditor",
                "confirmedIncomplete")) request.setParameter(key, "");
        request.setParameter("form_class", d.formClass());
        request.setParameter("form_link", d.view() + ".jsp");
        request.setParameter("submit", "save");
        request.setParameter("nextPage", "2");
        request.setParameter("nativePatch", """
                {"Q1tried":true,"Q1FullTandem10":false,"distance":"1.5"}
                """);
        assertThat(NativeFormController.parameters(request, d)).containsEntry("Q1tried", "on")
                .containsEntry("Q1FullTandem10", "").containsEntry("distance", "1.5")
                .doesNotContainKeys("Q1Cmt", "nextPage", "nativePatch");
        for (var bad : List.of("\"Q1tried\":\"on\"", "\"distance\":true", "\"distance\":null",
                "\"alien\":false", "\"Q1tried\":false,\"Q1tried\":true")) {
            request.setParameter("nativePatch", "{" + bad + "}");
            assertThatThrownBy(() -> NativeFormController.parameters(request, d))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        request.setParameter("nativePatch", "{\"distance\":\"" + "a".repeat(9000) + "\"}");
        assertThat(NativeFormController.parameters(request, d).get("distance")).hasSize(9000);
        request.setParameter("nextPage", "3");
        assertThatThrownBy(() -> NativeFormController.parameters(request, d))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview", "previewall", "printall"})
    void autosaveCannotRequestAReport(String command) {
        var request = request();
        request.setParameter("structuredEditor", "01234567-89ab-cdef-0123-456789abcdef");
        request.setParameter("submit", command);
        request.addHeader("X-Native-Autosave", "1");
        var response = new org.springframework.mock.web.MockHttpServletResponse();

        var actor = mock(LoggedInInfo.class);
        assertThatThrownBy(() -> NativeFormController.submit(request, response, actor))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid report command");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.isCommitted()).isFalse();
    }
}
