/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrSettingsViewModelAssembler.Outcome;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrSettingsUpdateCommand;
import io.github.carlos_emr.carlos.integration.dhdr.config.DhdrPrivileges;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettingsSaveOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrGatewayTimeoutResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSettingsPersister;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator.FieldError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSettingsViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.OptimisticLockException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.ResourceBundle;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * The two routes of the DHDR settings page (plan sections 11.5 and 13): each checks the
 * {@code _admin.dhdr.config} right before anything else, then the method, then that the install
 * is an Ontario one. The page passes the write right to its model and accepts only the two
 * outcomes its save redirects with; the save answers a saved or unchanged form with a 303 to the
 * page, shows an invalid form again as posted, shows the current settings after a conflict, and
 * keeps the posted form, without the failure's text, when saving fails. The resolvers, persister
 * and assembler are mocks, the validator is the real one; every value is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR settings actions")
class DhdrSettingsActionsUnitTest {

    private static final String PROVIDER = "999998";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final String OBJECT = DhdrPrivileges.ADMIN_CONFIG;
    private static final String REFUSAL = "missing required sec object (_admin.dhdr.config)";
    private static final OptionalInt TIMEOUT = OptionalInt.of(60);
    private static final String TARGET = "https://fake.example/fhir/StructureDefinition/fake-dispense";
    private static final String FAILURE_TEXT = "FAKE detail that must not reach the log";

    private static DhdrSettings settings(long version) {
        return new DhdrSettings(false, "FAKE DHDR Service", DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "fake/dhdr-bundle",
                "FHIR_iss", "PCOI_url", "hub.url", List.of(TARGET), DhdrSearchDefault.STANDARD,
                LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/disclaimer",
                "https://fake.example/formulary", "https://fake.example/eap", version);
    }

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo loggedIn = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DhdrAvailabilityResolver availabilityResolver = mock(DhdrAvailabilityResolver.class);
    private final DhdrGatewayTimeoutResolver timeoutResolver = mock(DhdrGatewayTimeoutResolver.class);
    private final DhdrSettingsViewModelAssembler assembler = mock(DhdrSettingsViewModelAssembler.class);
    /** The page exists whether or not DHDR is switched on, so the usual reading here is "switched off". */
    private final DhdrAvailability available = DhdrAvailability.disabled(settings(3L));
    private final DhdrSettingsViewModel model = new DhdrSettingsViewModel(true, null, true, null, List.of(), Map.of(),
            Map.of(), Map.of(), List.of(), List.of(), "DISABLED", "FAKE state", List.of(), "FAKE timeout", false);

    private MockedStatic<LoggedInInfo> login;

    @BeforeEach
    void setUp() {
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedIn);
        when(loggedIn.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(any(), eq(OBJECT), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq(OBJECT), eq("w"), isNull())).thenReturn(true);
        when(availabilityResolver.resolve()).thenReturn(available);
        when(timeoutResolver.readTimeoutSeconds()).thenReturn(TIMEOUT);
        when(assembler.assemble(any(), anyBoolean(), any(), any(), any(), any(), any())).thenReturn(model);
        request.setContextPath("/carlos");
    }

    @AfterEach
    void tearDown() {
        login.close();
    }

    private void assertAnsweredWithoutPage(int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(request.getAttribute("model")).isNull();
    }

    @Nested
    @DisplayName("admin/dhdr/settings")
    class View {

        private final ViewDhdrSettingsController action =
                new ViewDhdrSettingsController(security, providerOf(availabilityResolver), providerOf(timeoutResolver), providerOf(assembler));

        static Stream<DhdrAvailability> ontarioStates() {
            return Stream.of(DhdrAvailability.schemaNotReady(), DhdrAvailability.disabled(settings(3L)),
                    DhdrAvailability.notSetUp(List.of(DhdrAvailability.Missing.ONE_ID_PROFILE), settings(3L)),
                    DhdrAvailability.available(settings(3L)));
        }

        @Test
        @DisplayName("should show the stored settings, with the write right and the gateway timeout, to a reader")
        void shouldShowStoredSettings_forReader() throws Exception {
            request.setMethod("GET");

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("model")).isSameAs(model);
            ArgumentCaptor<ResourceBundle> bundle = ArgumentCaptor.forClass(ResourceBundle.class);
            verify(assembler).assemble(same(available), eq(true), isNull(), eq(List.of()), isNull(), eq(TIMEOUT),
                    bundle.capture());
            assertThat(bundle.getValue().containsKey("dhdr.settings.outcome.SAVED")).isTrue();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        }

        @Test
        @DisplayName("should show the form read-only to a user without the write right")
        void shouldShowReadOnlyForm_withoutWriteRight() throws Exception {
            request.setMethod("GET");
            when(security.hasPrivilege(any(), eq(OBJECT), eq("w"), isNull())).thenReturn(false);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(available), eq(false), isNull(), eq(List.of()), isNull(), eq(TIMEOUT),
                    any(ResourceBundle.class));
        }

        @ParameterizedTest
        @EnumSource(value = Outcome.class, names = {"SAVED", "UNCHANGED"})
        @DisplayName("should report the outcome the save redirected with")
        void shouldShowRedirectedOutcome_forSaveResult(Outcome outcome) throws Exception {
            request.setMethod("GET");
            request.setParameter("outcome", outcome.name());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(available), eq(true), isNull(), eq(List.of()), eq(outcome), eq(TIMEOUT),
                    any(ResourceBundle.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "CONFLICT", "INVALID", "FAILED", "saved", " SAVED", "SAVED ",
                "<script>alert(1)</script>"})
        @DisplayName("should ignore any other outcome value, so the parameter cannot put text on the page")
        void shouldIgnoreOutcome_forOtherValues(String value) throws Exception {
            request.setMethod("GET");
            request.setParameter("outcome", value);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(available), eq(true), isNull(), eq(List.of()), isNull(), eq(TIMEOUT),
                    any(ResourceBundle.class));
        }

        @ParameterizedTest
        @MethodSource("ontarioStates")
        @DisplayName("should show the page on an Ontario install whether or not DHDR is on or its settings readable")
        void shouldShowPage_forEveryOntarioState(DhdrAvailability state) throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(state);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(state), eq(true), isNull(), eq(List.of()), isNull(), eq(TIMEOUT),
                    any(ResourceBundle.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "POST"})
        @DisplayName("should refuse a user without the read right before checking anything else")
        void shouldRefuse_withoutReadRight(String method) {
            request.setMethod(method);
            when(security.hasPrivilege(any(), eq(OBJECT), eq("r"), isNull())).thenReturn(false);

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class).hasMessage(REFUSAL);

            verifyNoInteractions(availabilityResolver, timeoutResolver, assembler);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Allow")).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"POST", "PUT", "DELETE"})
        @DisplayName("should answer 405 with Allow GET to any other method, before reading anything")
        void shouldRejectMethod_otherThanGet(String method) throws Exception {
            request.setMethod(method);

            DeclaredMethods.refuse(action, "execute", request, response);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(availabilityResolver, timeoutResolver, assembler);
        }

        @Test
        @DisplayName("should answer 404 on an install that is not an Ontario one")
        void shouldHidePage_outsideOntario() throws Exception {
            request.setMethod("GET");
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.notOntario());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertAnsweredWithoutPage(404);
            verifyNoInteractions(timeoutResolver, assembler);
            verify(security, never()).hasPrivilege(any(), eq(OBJECT), eq("w"), isNull());
        }
    }

    @Nested
    @DisplayName("admin/dhdr/settings/save")
    class Save {

        private final DhdrSettingsValidator validator =
                mock(DhdrSettingsValidator.class, delegatesTo(new DhdrSettingsValidator()));
        private final DhdrSettingsPersister persister = mock(DhdrSettingsPersister.class);
        private final DhdrSearchService searchService = mock(DhdrSearchService.class);
        private final SaveDhdrSettingsController action = new SaveDhdrSettingsController(providerOf(availabilityResolver),
                providerOf(validator), providerOf(persister), providerOf(timeoutResolver), providerOf(searchService), providerOf(assembler));

        static Stream<RuntimeException> staleRowFailures() {
            return Stream.of(new OptimisticLockingFailureException("FAKE stale row"),
                    new ObjectOptimisticLockingFailureException(DhdrConfig.class, DhdrConfig.SINGLETON_ID),
                    new OptimisticLockException("FAKE stale row"));
        }

        @BeforeEach
        void setUpSave() {
            when(searchService.today()).thenReturn(TODAY);
        }

        /** A form that passes every rule, rendered from version 3 of the settings. */
        private Map<String, String> validForm() {
            Map<String, String> form = new HashMap<>();
            form.put(DhdrSettingsValidator.VERSION, "3");
            form.put(DhdrSettingsValidator.ENABLED, "true");
            form.put(DhdrSettingsValidator.SERVICE_LABEL, "FAKE DHDR Service");
            form.put(DhdrSettingsValidator.QUERY_PROFILE, "DOCUMENT_BUNDLE_2025");
            form.put(DhdrSettingsValidator.ENDPOINT_VALUE, "fake/dhdr-bundle");
            form.put(DhdrSettingsValidator.FHIR_ISSUER_TOOLBAR_KEY, "FHIR_iss");
            form.put(DhdrSettingsValidator.PCOI_TOOLBAR_KEY, "PCOI_url");
            form.put(DhdrSettingsValidator.CMS_TOOLBAR_KEY, "hub.url");
            form.put(DhdrSettingsValidator.CONSENT_TARGETS, TARGET);
            form.put(DhdrSettingsValidator.DEFAULT_SEARCH_MODE, "DAYS_BACK");
            form.put(DhdrSettingsValidator.DEFAULT_SEARCH_DAYS, "90");
            form.put(DhdrSettingsValidator.ALL_EVENTS_FROM_DATE, "1900-01-01");
            form.put(DhdrSettingsValidator.PAGE_SIZE, "50");
            form.put(DhdrSettingsValidator.MAX_EVENTS, "1000");
            form.put(DhdrSettingsValidator.SEARCH_DEADLINE_SECONDS, "120");
            form.put(DhdrSettingsValidator.MIN_TOKEN_SECONDS_FOR_OVERRIDE, "300");
            form.put(DhdrSettingsValidator.DISCLAIMER_INFO_URL, "https://fake.example/disclaimer");
            form.put(DhdrSettingsValidator.ODB_FORMULARY_URL, "https://fake.example/formulary");
            form.put(DhdrSettingsValidator.EAP_URL, "https://fake.example/eap");
            return form;
        }

        private void posting(Map<String, String> form) {
            request.setMethod("POST");
            form.forEach((name, value) -> {
                if (value != null) {
                    request.setParameter(name, value);
                }
            });
            request.setParameter("CSRF-TOKEN", "FAKE-TOKEN");
        }

        /** The form as the action reads it: every field, {@code null} where it was not posted. */
        private Map<String, String> asRead(Map<String, String> form) {
            Map<String, String> read = new LinkedHashMap<>();
            for (String field : DhdrSettingsValidator.FIELDS) {
                read.put(field, form.get(field));
            }
            return read;
        }

        @ParameterizedTest
        @EnumSource(value = DhdrSettingsSaveOutcome.class, names = {"SAVED", "UNCHANGED"})
        @DisplayName("should save the checked form and answer 303 to the page with the outcome")
        void shouldRedirectToPage_afterSaveOrNoChange(DhdrSettingsSaveOutcome outcome) throws Exception {
            Map<String, String> form = validForm();
            posting(form);
            when(persister.save(any(), any())).thenReturn(outcome);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            verify(validator).validate(asRead(form), TODAY);
            ArgumentCaptor<DhdrSettingsUpdateCommand> command = ArgumentCaptor.forClass(DhdrSettingsUpdateCommand.class);
            verify(persister).save(same(loggedIn), command.capture());
            assertThat(command.getValue()).isEqualTo(new DhdrSettingsValidator().validate(form, TODAY).command());
            assertThat(command.getValue().expectedVersion()).isEqualTo(3L);
            assertThat(response.getStatus()).isEqualTo(303);
            assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/dhdr/settings?outcome=" + outcome.name());
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(request.getAttribute("model")).isNull();
            verifyNoInteractions(assembler, timeoutResolver);
        }

        @Test
        @DisplayName("should show a form with problems again as posted, with its problems, and save nothing")
        void shouldReshowPostedForm_whenInvalid() throws Exception {
            Map<String, String> form = validForm();
            form.put(DhdrSettingsValidator.SERVICE_LABEL, " ");
            form.put(DhdrSettingsValidator.PAGE_SIZE, "0");
            form.remove(DhdrSettingsValidator.ENABLED);
            posting(form);

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("model")).isSameAs(model);
            verify(assembler).assemble(same(available), eq(true), eq(asRead(form)), eq(List.of(
                            new FieldError(DhdrSettingsValidator.SERVICE_LABEL, DhdrSettingsValidator.REQUIRED, null,
                                    null),
                            new FieldError(DhdrSettingsValidator.PAGE_SIZE, DhdrSettingsValidator.OUT_OF_RANGE, "1",
                                    "100"))),
                    eq(Outcome.INVALID), eq(TIMEOUT), any(ResourceBundle.class));
            verifyNoInteractions(persister);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Location")).isNull();
        }

        @Test
        @DisplayName("should show the current settings, not the posted ones, when someone else saved first")
        void shouldShowCurrentSettings_onConflict() throws Exception {
            DhdrAvailability current = DhdrAvailability.disabled(settings(4L));
            when(availabilityResolver.resolve()).thenReturn(available, current);
            when(persister.save(any(), any())).thenReturn(DhdrSettingsSaveOutcome.CONFLICT);
            posting(validForm());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(availabilityResolver, times(2)).resolve();
            verify(assembler).assemble(same(current), eq(true), isNull(), eq(List.of()), eq(Outcome.CONFLICT),
                    eq(TIMEOUT), any(ResourceBundle.class));
            assertThat(request.getAttribute("model")).isSameAs(model);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Location")).isNull();
        }

        @ParameterizedTest
        @MethodSource("staleRowFailures")
        @DisplayName("should treat a save the row's version column refuses as a conflict")
        void shouldShowConflict_whenRowVersionRefusesSave(RuntimeException stale) throws Exception {
            DhdrAvailability current = DhdrAvailability.disabled(settings(4L));
            when(availabilityResolver.resolve()).thenReturn(available, current);
            when(persister.save(any(), any())).thenThrow(stale);
            posting(validForm());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(current), eq(true), isNull(), eq(List.of()), eq(Outcome.CONFLICT),
                    eq(TIMEOUT), any(ResourceBundle.class));
        }

        @Test
        @DisplayName("should report a failure, with the migration notice, when the settings row is missing")
        void shouldShowFailure_whenRowMissing() throws Exception {
            when(persister.save(any(), any())).thenReturn(DhdrSettingsSaveOutcome.NOT_FOUND);
            posting(validForm());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(eq(DhdrAvailability.schemaNotReady()), eq(true), isNull(), eq(List.of()),
                    eq(Outcome.FAILED), eq(TIMEOUT), any(ResourceBundle.class));
            assertThat(response.getHeader("Location")).isNull();
        }

        @Test
        @DisplayName("should keep the posted form and log only the kind of failure when saving fails")
        void shouldKeepPostedValues_whenSaveFails() throws Exception {
            Map<String, String> form = validForm();
            posting(form);
            when(persister.save(any(), any())).thenThrow(new IllegalStateException(FAILURE_TEXT));

            try (LogCapture capture = LogCapture.forLogger(SaveDhdrSettingsController.class)) {
                assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

                assertThat(capture.events()).singleElement().extracting(event -> event.getLevel())
                        .isEqualTo(Level.ERROR);
                assertThat(capture.messages()).singleElement().asString()
                        .contains(IllegalStateException.class.getName()).doesNotContain(FAILURE_TEXT);
            }
            verify(assembler).assemble(same(available), eq(true), eq(asRead(form)), eq(List.of()), eq(Outcome.FAILED),
                    eq(TIMEOUT), any(ResourceBundle.class));
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Location")).isNull();
        }

        @Test
        @DisplayName("should let a refusal from the persister through rather than show a failure")
        void shouldRethrowRefusal_fromPersister() {
            posting(validForm());
            when(persister.save(any(), any())).thenThrow(new SecurityException(REFUSAL));

            assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class).hasMessage(REFUSAL);

            verifyNoInteractions(assembler);
        }

        @Test
        @DisplayName("should save nothing, and name the migration, while the settings cannot be read")
        void shouldNotSave_whenSettingsUnreadable() throws Exception {
            DhdrAvailability unreadable = DhdrAvailability.schemaNotReady();
            when(availabilityResolver.resolve()).thenReturn(unreadable);
            posting(validForm());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.SUCCESS);

            verify(assembler).assemble(same(unreadable), eq(true), isNull(), eq(List.of()), eq(Outcome.FAILED),
                    eq(TIMEOUT), any(ResourceBundle.class));
            verifyNoInteractions(validator, persister, searchService);
        }

        @ParameterizedTest
        @ValueSource(strings = {"POST", "GET"})
        @DisplayName("should refuse a user without the write right before checking anything else")
        void shouldRefuse_withoutWriteRight(String method) {
            posting(validForm());
            request.setMethod(method);
            when(security.hasPrivilege(any(), eq(OBJECT), eq("w"), isNull())).thenReturn(false);

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class).hasMessage(REFUSAL);

            verifyNoInteractions(availabilityResolver, validator, persister, searchService, timeoutResolver,
                    assembler);
            assertThat(response.getHeader("Allow")).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "PUT", "DELETE"})
        @DisplayName("should answer 405 with Allow POST to any other method, before reading or saving anything")
        void shouldRejectMethod_otherThanPost(String method) throws Exception {
            posting(validForm());
            request.setMethod(method);

            DeclaredMethods.refuse(action, "execute", request, response);

            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(availabilityResolver, validator, persister, searchService, assembler);
        }

        @Test
        @DisplayName("should answer 404, and save nothing, on an install that is not an Ontario one")
        void shouldHideRoute_outsideOntario() throws Exception {
            when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.notOntario());
            posting(validForm());

            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertAnsweredWithoutPage(404);
            verifyNoInteractions(validator, persister, searchService, timeoutResolver, assembler);
        }
    }
}
