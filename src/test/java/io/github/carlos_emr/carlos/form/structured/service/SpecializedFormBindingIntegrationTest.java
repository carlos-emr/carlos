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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord;
import io.github.carlos_emr.carlos.form.structured.specialized.MedicationReview;
import io.github.carlos_emr.carlos.form.structured.specialized.RhForm;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Synthetic charts against full external packages and a request-scoped mock ledger. */
@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class SpecializedFormBindingIntegrationTest {
    @TempDir Path temp;

    private NativeFormRegistry.Definition installed(String id, String view, String family, String formClass)
            throws Exception {
        var json = new ObjectMapper();
        var root = Path.of(System.getProperty("carlos.forms.test.root")).toAbsolutePath();
        var manifest = Files.readAllBytes(root.resolve(id).resolve("manifest.json"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(manifest));
        var catalog = temp.resolve("catalog.json");
        json.writeValue(catalog.toFile(), Map.of("format", 2, "releases", List.of(Map.of("id", id,
                "views", List.of(view), "family", family, "table", view,
                "formClass", formClass, "active", digest, "manifests", List.of(digest), "required", true))));
        var definition = new NativeFormRegistry().lookup(view, root.toString(), catalog.toString(), null).orElseThrow();
        assertThat(definition.release().digest()).isEqualTo(digest);
        return definition;
    }

    private static LoggedInInfo clinician() {
        var actor = mock(LoggedInInfo.class);
        var account = mock(Security.class);
        when(account.getSecurityNo()).thenReturn(87);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("0413");
        return actor;
    }

    @Test
    void shouldPreserveUnlinkedRhHistoryAndSupplyNeutralProviderLabels() throws Exception {
        var definition = installed("rh-immune-globulin", RhForm.VIEW, "pregnancy-prevention", "RhImmuneGlobulin");
        var actor = clinician();
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var request = new MockHttpServletRequest();
        request.getSession(true);
        request.setMethod("GET");
        request.setParameter("formId", "50");
        var snapshot = new PregnancyRecord.Snapshot(Map.of("motherSurname", "Example", "edd", "2025-11-02 00:00:00"),
                new PregnancyRecord.Active("", "", "", ""), "a".repeat(64), true);
        var json = new ObjectMapper();
        try (var registry = mockStatic(NativeFormRegistry.class, CALLS_REAL_METHODS);
             var spring = mockStatic(SpringUtils.class);
             var records = mockStatic(PregnancyRecord.class)) {
            var ledger = mock(NativeFormLedger.class);
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(policy);
            spring.when(() -> SpringUtils.getBean(NativeFormLedger.class)).thenReturn(ledger);
            registry.when(() -> NativeFormRegistry.resolve(RhForm.VIEW, 42, 50)).thenReturn(Optional.of(definition));
            records.when(() -> PregnancyRecord.load(actor, 42, 50, null)).thenReturn(snapshot);
            for (var locale : List.of(Locale.CANADA, Locale.CANADA_FRENCH)) {
                request.setPreferredLocales(List.of(locale));
                request.removeAttribute("nativePage");
                var response = new MockHttpServletResponse();
                assertThat(RhForm.open(request, response, actor, RhForm.VIEW, "42")).isEqualTo(RhForm.Response.VIEW);
                assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
                var page = (NativeFormPage) request.getAttribute("nativePage");
                var payload = json.readTree(page.scriptData());
                assertThat(payload.path("readOnly").booleanValue()).isTrue();
                assertThat(payload.at("/record/motherSurname").textValue()).isEqualTo("Example");
                assertThat(payload.at("/record/edd").textValue()).isEqualTo("2025-11-02");
                assertThat(payload.at("/context/injections").isArray()).isTrue();
                assertThat(payload.at("/context/injections").isEmpty()).isTrue();
                assertThat(payload.at("/context/eventLabels/provider").textValue())
                        .isEqualTo(Locale.CANADA.equals(locale) ? "Provider:" : "Fourn.:");
                assertThat(payload.at("/context/eventLabels/ineligible").textValue()).isNotBlank();
                assertThat(payload.at("/context/eventLabels/unknown").textValue())
                        .isEqualTo(Locale.CANADA.equals(locale) ? "Status not known" : "Statut inconnu");
            }
        }
    }

    @Test
    void importedHistoryAndEditableDraftHaveDistinctControllerTickets() throws Exception {
        var json = new ObjectMapper();
        var definition = installed("bpmh", "formBPMH", "native-medication-review", "BPMH");
        var actor = clinician();
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var ledger = mock(NativeFormLedger.class);
        var request = new MockHttpServletRequest();
        request.getSession(true);
        request.setMethod("GET");
        var patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setFirstName("Example");
        patient.setLastName("Demo");
        patient.setYearOfBirth("2001");
        patient.setMonthOfBirth("03");
        patient.setDateOfBirth("12");
        var review = new BpmhForm2Bean();
        review.setDemographicNo("42");
        review.setDemographic(patient);
        review.setFormId("50");
        review.setConfirm(true);
        review.setNote("Health notes <preserved> à\r\n");
        var item = new BpmhDrug();
        item.setReportedMedication("TEST ONLY");
        item.setPatientReportedUse("Synthetic use");
        item.setInstruction("Line 1\nLine 2");
        review.setDrugs(List.of(item));

        try (var registry = mockStatic(NativeFormRegistry.class, CALLS_REAL_METHODS);
             var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(policy);
            spring.when(() -> SpringUtils.getBean(NativeFormLedger.class)).thenReturn(ledger);
            registry.when(() -> NativeFormRegistry.resolve("formBPMH", 42, 50)).thenReturn(Optional.of(definition));
            registry.when(() -> NativeFormRegistry.resolve("formBPMH", 42, 0)).thenReturn(Optional.of(definition));
            var history = SpecializedForms.select(request, actor, "formBPMH", 42, 50, "open").orElseThrow();
            assertThatThrownBy(() -> history.project(null, Locale.ENGLISH, null))
                    .isInstanceOf(IllegalArgumentException.class);
            for (String path : List.of("form//BPMH", "/formBPMH", "formBPMH.do/", "a/".repeat(20_000) + ".")) {
                assertThatThrownBy(() -> history.project(null, Locale.ENGLISH, path))
                        .isInstanceOf(IllegalArgumentException.class);
            }
            for (var locale : List.of(Locale.ENGLISH, Locale.CANADA_FRENCH, Locale.of("es"), Locale.of("pl"),
                    Locale.of("pt", "BR"))) {
                request.setPreferredLocales(List.of(locale));
                var page = MedicationReview.page(history, request, review);
                assertThat(page.language()).startsWith(locale.getLanguage());
                assertThat(page.scriptData()).doesNotContain("<preserved>");
                var payload = json.readTree(page.scriptData());
                assertThat(payload.path("readOnly").booleanValue()).isTrue();
                assertThat(payload.at("/record/form.note").textValue()).isEqualTo(review.getNote());
                assertThat(payload.at("/record/form.confirm").booleanValue()).isTrue();
                assertThat(payload.at("/context/medication/rows/0/instruction").textValue()).isEqualTo(item.getInstruction());
                assertThat(payload.at("/context/medication").has("submission")).isFalse();
                assertThat(payload.at("/context/medication/rows/0").has("version")).isFalse();
            }
            String historical = MedicationReview.page(history, request, review).editor();
            request.setParameter("structuredEditor", historical);
            request.setMethod("POST");
            var print = SpecializedForms.select(request, actor, "formBPMH", 42, 50, "print").orElseThrow();
            var printEdits = Map.of("review", "digest");
            assertThatThrownBy(() -> print.save(printEdits, () -> 51)).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> SpecializedForms.select(request, actor, "formBPMH", 42, 50, "save"))
                    .isInstanceOf(SecurityException.class);
            request.removeParameter("structuredEditor");
            review.setFormId("0");
            var opening = SpecializedForms.select(request, actor, "formBPMH", 42, 0, "open").orElseThrow();
            var draft = MedicationReview.page(opening, request, review);
            assertThat(draft.editor()).isNotEqualTo(historical);
            request.setParameter("structuredEditor", draft.editor());
            assertThatThrownBy(() -> SpecializedForms.select(request, actor, "formBPMH", 42, 0, "save", "page2/51"))
                    .isInstanceOf(RehabSubmission.Stale.class);
            var writable = SpecializedForms.select(request, actor, "formBPMH", 42, 0, "save").orElseThrow();
            var reviewEdits = Map.of("review", "digest");
            assertThatThrownBy(() -> writable.save(reviewEdits, () -> 51))
                    .isInstanceOf(IllegalStateException.class);
            when(ledger.save(any(), any(), any(), any())).thenAnswer(call -> {
                NativeFormLedger.Command command = call.getArgument(1);
                assertThat(command.patient()).isEqualTo(42);
                assertThat(command.release()).isEqualTo(definition.release());
                return call.getArgument(3, IntSupplier.class).getAsInt();
            });
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                assertThat(writable.save(Map.of("review", "digest"), () -> 51)).isEqualTo(51);
            } finally {
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
            when(actor.getLoggedInProviderNo()).thenReturn("0414");
            assertThatThrownBy(() -> SpecializedForms.select(request, actor, "formBPMH", 42, 0, "save"))
                    .isInstanceOf(SecurityException.class);
            request.setParameter("structuredEditor", new String[]{historical, draft.editor()});
            assertThatThrownBy(() -> SpecializedForms.select(request, actor, "formBPMH", 42, 0, "save"))
                    .isInstanceOf(RehabSubmission.Stale.class);
        }
    }
}
