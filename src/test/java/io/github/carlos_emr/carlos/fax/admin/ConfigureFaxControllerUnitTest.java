/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.admin;

import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.fax.core.FaxImporter;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ConfigureFaxController}: the GET/HEAD 405 gate on the mutator
 * dispatch targets (configure/restartFaxScheduler), the {@code _admin.fax}
 * privilege gate, fax-number normalization, sentinel-preserving password handling,
 * and non-exposure of submitted credentials in the JSON response.
 *
 * <p>This is the focused conditional-mutator test required by
 * {@code MutatorActionGetRejectionContractUnitTest} for this action.</p>
 */
@DisplayName("ConfigureFaxController unit tests")
@Tag("unit")
@Tag("fax")
class ConfigureFaxControllerUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should keep response-write failures private while refusing a GET scheduler restart")
    void shouldKeepResponseFailurePrivate_whenErrorCannotBeWritten() {
        setUpCommonMocks();
        request.setMethod("GET");
        request.setParameter("method", "restartFaxScheduler");
        response = new MockHttpServletResponse() {
            @Override
            public void sendError(int status, String message) throws java.io.IOException {
                throw new java.io.IOException("PRIVATE_RESPONSE_MESSAGE", new IllegalStateException("PRIVATE_RESPONSE_CAUSE"));
            }
        };
        try (var context = mockStatic(CurrentRequest.class);
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ConfigureFaxController.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(ConfigureFaxController.class).execute()).isEqualTo(ConfigureFaxController.NONE);
            verify(faxManager, never()).restartFaxScheduler(any());
            assertThat(logs.messages()).anyMatch(message -> message.contains("Error sending error response"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_RESPONSE");
            assertThat(logs.events()).isNotEmpty().allMatch(event -> event.getThrown() == null);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "restartFaxScheduler,false", "restartFaxScheduler,true",
            "getPendingIncomingFaxes,false", "getPendingIncomingFaxes,true",
            "getFaxSchedularStatus,false", "getFaxSchedularStatus,true"
    })
    @DisplayName("should bound scheduler and pending-import diagnostics for runtime and security failures")
    void shouldKeepSchedulerDiagnosticsPrivate_whenBackendFails(String method, boolean securityFailure) throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), isNull()))
                .thenReturn(true);
        RuntimeException failure = securityFailure
                ? new SecurityException("PRIVATE_SCHEDULER_MESSAGE", new IllegalStateException("PRIVATE_SCHEDULER_CAUSE"))
                : new IllegalStateException("PRIVATE_SCHEDULER_MESSAGE", new IllegalStateException("PRIVATE_SCHEDULER_CAUSE"));
        var importer = mock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class);
        registerMock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class, importer);
        switch (method) {
            case "restartFaxScheduler" -> org.mockito.Mockito.doThrow(failure).when(faxManager).restartFaxScheduler(any());
            case "getPendingIncomingFaxes" -> when(importer.listPendingIncomingFaxes()).thenThrow(failure);
            case "getFaxSchedularStatus" -> when(faxManager.getFaxSchedularStatus(any())).thenThrow(failure);
            default -> throw new AssertionError("Unexpected test method");
        }
        request.setMethod("POST");
        request.setParameter("method", method);
        try (var context = mockStatic(CurrentRequest.class);
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ConfigureFaxController.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false").doesNotContain("PRIVATE_SCHEDULER");
            assertThat(logs.messages()).anyMatch(message -> message.contains(failure.getClass().getSimpleName()));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_SCHEDULER");
            assertThat(logs.events()).isNotEmpty().allMatch(event -> event.getThrown() == null);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,0", "true,1", "false,0", "false,1"})
    void shouldReturnAPendingTotalOnlyAfterACompleteScan_whenListingIncomingFaxes(boolean complete, int size)
            throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("r"), isNull()))
                .thenReturn(true);
        var importer = mock(FaxImporter.class);
        registerMock(FaxImporter.class, importer);
        var inbox = new FaxImporter.PendingInbox(
                size == 0 ? List.of() : List.of(java.util.Map.of("fileName", "pending.pdf")), complete);
        when(importer.listPendingIncomingFaxes()).thenReturn(inbox);
        request.setMethod("POST");
        request.setParameter("method", "getPendingIncomingFaxes");
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            var result = OBJECT_MAPPER.readTree(response.getContentAsString());
            assertThat(result.get("success").asBoolean()).isEqualTo(complete);
            assertThat(result.has("count")).isEqualTo(complete);
            if (complete) assertThat(result.get("count").asInt()).isEqualTo(size);
            assertThat(result.get("faxes").size()).isEqualTo(size);
        }
    }

    @Test
    @DisplayName("should hide unexpected backend argument errors while preserving authored field-validation messages")
    void shouldKeepBackendArgumentErrorPrivate_whenConfigurationSaveFails() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>());
        request.setMethod("POST");
        setSrfaxAccountRowParams("0", "4165550100", "test-secret-pw");
        org.mockito.Mockito.doThrow(new IllegalArgumentException("PRIVATE_BACKEND_MESSAGE",
                        new IllegalStateException("PRIVATE_BACKEND_CAUSE")))
                .when(faxConfigDao).saveEntity(any(FaxConfig.class));
        try (var context = mockStatic(CurrentRequest.class);
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ConfigureFaxController.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            verify(faxConfigDao).saveEntity(any(FaxConfig.class));
            assertThat(response.getContentAsString()).contains("\"success\":false")
                    .contains("There was a problem saving your configuration")
                    .doesNotContain("PRIVATE_BACKEND", "test-secret-pw");
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_BACKEND", "test-secret-pw");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private FaxManager faxManager;
    private FaxConfigDao faxConfigDao;
    private FaxProviderClientFactory providerClientFactory;
    private FaxProviderClient providerClient;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private Field secretKeySpecField;
    private Object originalSecretKeySpec;

    /**
     * Seeds a deterministic AES key directly into {@code EncryptionUtils.SECRET_KEY_SPEC} so
     * {@code FaxConfig.setFaxPasswd}/{@code getFaxPasswd} can round-trip without the Startup
     * listener/CarlosProperties. Same save-and-restore pattern as StartupUnitTest.
     */
    @BeforeEach
    void seedEncryptionKey() throws Exception {
        secretKeySpecField = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        secretKeySpecField.setAccessible(true);
        originalSecretKeySpec = secretKeySpecField.get(null);
        secretKeySpecField.set(null, new SecretKeySpec(new byte[16], "AES"));
    }

    @AfterEach
    void restoreEncryptionKey() throws Exception {
        secretKeySpecField.set(null, originalSecretKeySpec);
    }

    private void setUpCommonMocks() {
        securityInfoManager = mock(SecurityInfoManager.class);
        faxManager = mock(FaxManager.class);
        faxConfigDao = mock(FaxConfigDao.class);

        request = new MockHttpServletRequest();
        // Messages resolve from oscarResources for the request locale; pin English so the
        // substring assertions below are deterministic on any JVM default locale.
        request.setPreferredLocales(java.util.List.of(java.util.Locale.ENGLISH));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        response = new MockHttpServletResponse();

        // Register mocks BEFORE construction: the action resolves SecurityInfoManager and
        // FaxManager via SpringUtils.getBean in field initializers, FaxConfigDao at call time.
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(FaxManager.class, faxManager);
        registerMock(FaxConfigDao.class, faxConfigDao);
        registerMock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class,
                mock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class));

        // testConnection() resolves the provider client through the factory at call time.
        providerClientFactory = mock(FaxProviderClientFactory.class);
        providerClient = mock(FaxProviderClient.class);
        registerMock(FaxProviderClientFactory.class, providerClientFactory);
    }

    /** Stubs the factory to hand back the mocked provider client for any config. */
    private void stubProviderClient() throws FaxProviderException {
        when(providerClientFactory.getClient(any(FaxConfig.class))).thenReturn(providerClient);
    }

    /** Sets the form fields testConnection() reads (same names the Configure Fax form posts). */
    private void setTestConnectionParams(String id, String faxUser, String faxPassword) {
        request.setParameter("method", "testConnection");
        request.setParameter("id", id);
        request.setParameter("faxUser", faxUser);
        request.setParameter("faxPassword", faxPassword);
        request.setParameter("providerType", "SRFAX");
    }

    private void grantConfigureWrite(boolean granted) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("w"), isNull()))
                .thenReturn(granted);
    }

    /** Sets the full SRFax account-row parameter arrays configure() reads via getParameterValues. */
    private void setSrfaxAccountRowParams(String id, String faxNumber, String faxPassword) {
        request.setParameter("method", "configure");
        request.setParameter("id", id);
        request.setParameter("faxUser", "123456");
        request.setParameter("faxPassword", faxPassword);
        request.setParameter("inboxQueue", "1");
        request.setParameter("activeState", "true");
        request.setParameter("faxNumber", faxNumber);
        request.setParameter("senderEmail", "fax-admin@example.com");
        request.setParameter("accountName", "Main line");
        request.setParameter("downloadState", "true");
        request.setParameter("providerType", "SRFAX");
    }

    @Test
    @DisplayName("should send 405 on GET with method configure before any side effect")
    void shouldSend405_onGetConfigure() {
        setUpCommonMocks();
        request.setMethod("GET");
        setSrfaxAccountRowParams("1", "4165550100", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getErrorMessage()).isEqualTo("Method not allowed");
            // The verb gate must fire before the config rows are touched.
            verifyNoInteractions(faxConfigDao);
        }
    }

    @Test
    @DisplayName("should send 405 on GET with method restartFaxScheduler before any side effect")
    void shouldSend405_onGetRestartFaxScheduler() {
        setUpCommonMocks();
        request.setMethod("GET");
        request.setParameter("method", "restartFaxScheduler");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verify(faxManager, never()).restartFaxScheduler(any());
        }
    }

    @Test
    @DisplayName("should return scheduler status on POST with method getFaxSchedularStatus")
    void shouldReturnSchedulerStatus_onPostStatusPoll() throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax.restart"), eq("r"), isNull()))
                .thenReturn(true);
        ObjectNode status = OBJECT_MAPPER.createObjectNode();
        status.put("schedulerRunning", true);
        when(faxManager.getFaxSchedularStatus(any(LoggedInInfo.class))).thenReturn(status);

        request.setMethod("POST");
        request.setParameter("method", "getFaxSchedularStatus");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verify(faxManager).getFaxSchedularStatus(any(LoggedInInfo.class));
            assertThat(response.getContentAsString()).contains("schedulerRunning");
        }
    }

    @Test
    @DisplayName("should return scheduler status on GET because the status poll stays verb-open")
    void shouldReturnSchedulerStatus_onGetStatusPoll() throws Exception {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax.restart"), eq("r"), isNull()))
                .thenReturn(true);
        ObjectNode status = OBJECT_MAPPER.createObjectNode();
        status.put("schedulerRunning", false);
        when(faxManager.getFaxSchedularStatus(any(LoggedInInfo.class))).thenReturn(status);

        request.setMethod("GET");
        request.setParameter("method", "getFaxSchedularStatus");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verify(faxManager).getFaxSchedularStatus(any(LoggedInInfo.class));
            assertThat(response.getStatus()).isNotEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getContentAsString()).contains("schedulerRunning");
        }
    }

    @Test
    @DisplayName("should throw SecurityException when the admin fax write privilege is missing on configure")
    void shouldThrowSecurityException_whenConfigureWritePrivilegeMissing() {
        setUpCommonMocks();
        grantConfigureWrite(false);
        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            ConfigureFaxController action = newController(ConfigureFaxController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin.fax)");
            verifyNoInteractions(faxConfigDao);
        }
    }

    @Test
    @DisplayName("should return the digits unchanged for a plain ten digit number")
    void shouldReturnDigitsUnchanged_forPlainTenDigitNumber() {
        assertThat(ConfigureFaxController.normalizeFaxNumber("4165550100")).isEqualTo("4165550100");
    }

    @Test
    @DisplayName("should strip punctuation and a leading country code from an eleven digit number")
    void shouldStripCountryCodeAndPunctuation_fromElevenDigitNumber() {
        assertThat(ConfigureFaxController.normalizeFaxNumber("1 (416) 555-0100")).isEqualTo("4165550100");
    }

    @Test
    @DisplayName("should strip dashes from a formatted ten digit number")
    void shouldStripDashes_fromFormattedTenDigitNumber() {
        assertThat(ConfigureFaxController.normalizeFaxNumber("416-555-0100")).isEqualTo("4165550100");
    }

    @ParameterizedTest
    @ValueSource(strings = {"+6045550123", "604-555-0123 x22", "555-0123 x456", "604-555-0123 office", "310-0123"})
    void shouldRejectNonDomesticOrAnnotatedAccounts_whenSettingANewLine(String number) {
        assertThatThrownBy(() -> ConfigureFaxController.normalizeFaxNumber(number))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10-digit North American number");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveLegacyLine_onlyForUnchangedAccountBinding(boolean changeBinding) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        FaxConfig account = storedSrfaxAccount(1, "123456", "0116834000");
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of(account));
        when(faxConfigDao.getCountAll()).thenReturn(1);
        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "0116834000", "test-secret-pw");
        if (changeBinding) request.setParameter("faxUser", "654321");
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            if (changeBinding) {
                assertThat(response.getContentAsString()).contains("10-digit North American number");
                verify(faxConfigDao, never()).saveEntity(any());
            } else {
                verify(faxConfigDao).saveEntity(account);
                assertThat(account.getFaxNumber()).isEqualTo("0116834000");
            }
        }
    }

    @Test
    @DisplayName("should throw IllegalArgumentException for a nine digit number")
    void shouldThrowIllegalArgumentException_forNineDigitNumber() {
        assertThatThrownBy(() -> ConfigureFaxController.normalizeFaxNumber("416555010"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10-digit North American number");
    }

    @Test
    @DisplayName("should throw IllegalArgumentException for a twelve digit number")
    void shouldThrowIllegalArgumentException_forTwelveDigitNumber() {
        assertThatThrownBy(() -> ConfigureFaxController.normalizeFaxNumber("124165550100"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10-digit North American number");
    }

    @Test
    @DisplayName("should throw IllegalArgumentException for a null fax number")
    void shouldThrowIllegalArgumentException_forNullFaxNumber() {
        assertThatThrownBy(() -> ConfigureFaxController.normalizeFaxNumber(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10-digit North American number");
    }

    @Test
    @DisplayName("should return the row validation error without persisting when a fax number is invalid")
    void shouldReturnRowValidationError_whenFaxNumberInvalid() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>());

        request.setMethod("POST");
        // New SRFax row ("0" id) whose fax number cannot normalize to 10 digits.
        setSrfaxAccountRowParams("0", "12345", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            String body = response.getContentAsString();
            assertThat(body)
                    .contains("\"success\":false")
                    .contains("Fax number must be a 10-digit North American number.");
            // The IllegalArgumentException aborts the save loop (and the wipe-path fallback
            // save further down) before any row is persisted.
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @Test
    @DisplayName("should preserve the stored fax password when the mask sentinel is submitted")
    void shouldPreserveStoredFaxPassword_whenMaskSentinelSubmitted() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser("123456");
        stored.setFaxNumber("4165550100");
        stored.setActive(true);
        stored.setFaxPasswd("stored-secret-value");

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(stored)));
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "416-555-0100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> savedCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(faxConfigDao).saveEntity(savedCaptor.capture());
            // The sentinel round-trip must leave the stored (encrypted-at-rest) credential
            // intact: getFaxPasswd() decrypts back to the originally stored plain text.
            assertThat(savedCaptor.getValue().getFaxPasswd()).isEqualTo("stored-secret-value");
            assertThat(savedCaptor.getValue().getFaxNumber()).isEqualTo("4165550100");
            assertThat(response.getContentAsString()).contains("\"success\":true");
        }
    }

    @Test
    void shouldRejectActiveDownloader_forInboxAlreadyUsedOnAnotherLine() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        var first = storedSrfaxAccount(1, "123456", "4165550100");
        var second = storedSrfaxAccount(4, "123456", "4165550199");
        second.setActive(true);
        second.setDownload(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(first, second)));
        when(faxConfigDao.getCountAll()).thenReturn(2);
        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            verify(faxConfigDao, never()).saveEntity(any(FaxConfig.class));
            assertThat(response.getContentAsString()).contains("inbox already assigned");
        }
    }

    @Test
    @DisplayName("should keep a stored account the form did not post when the shown account is saved")
    void shouldKeepAccountsTheFormDidNotPost_whenSavingTheShownAccount() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        FaxConfig shown = storedSrfaxAccount(1, "123456", "4165550100");
        // Configure Fax renders and posts the first account only. A second one exists when a
        // clinic added a fax line, or kept a legacy relay, directly in the database.
        FaxConfig notShown = storedSrfaxAccount(4, "654321", "4165550199");

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(shown, notShown)));
        when(faxConfigDao.getCountAll()).thenReturn(2);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "416-555-0100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> savedCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(faxConfigDao).saveEntity(savedCaptor.capture());
            assertThat(savedCaptor.getValue().getId()).isEqualTo(1);
            verify(faxConfigDao, never()).remove(any(Object.class));
            assertThat(response.getContentAsString()).contains("\"success\":true");
        }
    }

    @Test
    @DisplayName("should refuse a save that posts no account instead of deleting every stored account")
    void shouldRefuseSaveAndKeepEveryAccount_whenNoAccountIsPosted() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(
                storedSrfaxAccount(1, "123456", "4165550100"), storedSrfaxAccount(4, "654321", "4165550199"))));
        when(faxConfigDao.getCountAll()).thenReturn(2);

        request.setMethod("POST");
        request.setParameter("method", "configure");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verify(faxConfigDao, never()).remove(any(Object.class));
            verify(faxConfigDao, never()).saveEntity(any(FaxConfig.class));
            assertThat(response.getContentAsString()).contains("\"success\":false")
                    .contains("the fax account is missing");
        }
    }

    @Test
    @DisplayName("should refuse a save whose only posted account id is blank instead of reporting a save")
    void shouldRefuseSaveAndSaveNothing_whenThePostedAccountIdIsBlank() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(
                storedSrfaxAccount(1, "123456", "4165550100"))));
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams(" ", "416-555-0100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verify(faxConfigDao, never()).saveEntity(any(FaxConfig.class));
            verify(faxConfigDao, never()).remove(any(Object.class));
            assertThat(response.getContentAsString()).contains("\"success\":false")
                    .contains("the fax account is missing");
        }
    }

    @Test
    @DisplayName("should start fax polling for a kept active account when the shown account is saved inactive")
    void shouldStartPollingForTheKeptActiveAccount_whenTheShownAccountIsSavedInactive() {
        setUpCommonMocks();
        grantConfigureWrite(true);

        FaxConfig shown = storedSrfaxAccount(1, "123456", "4165550100");
        FaxConfig notShownButActive = storedSrfaxAccount(4, "654321", "4165550199");
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(shown, notShownButActive)));
        when(faxConfigDao.getCountAll()).thenReturn(2);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "416-555-0100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        request.setParameter("activeState", "false");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(shown.isActive()).isFalse();
            verify(faxManager).startFaxSchedulerIfNotRunning(any());
        }
    }

    @Test
    @DisplayName("should leave fax polling alone when no stored account is active after the save")
    void shouldNotStartPolling_whenNoAccountIsActiveAfterTheSave() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(
                storedSrfaxAccount(1, "123456", "4165550100"))));
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "416-555-0100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        request.setParameter("activeState", "false");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getContentAsString()).contains("\"success\":true");
            verify(faxManager, never()).startFaxSchedulerIfNotRunning(any());
        }
    }

    private static FaxConfig storedSrfaxAccount(int id, String accountNumber, String faxNumber) {
        FaxConfig stored = new FaxConfig();
        stored.setId(id);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser(accountNumber);
        stored.setFaxNumber(faxNumber);
        stored.setActive(true);
        stored.setFaxPasswd("stored-secret-value");
        return stored;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"relay", "provider", "siteUser", "faxUser", "plaintext"})
    void shouldKeepStoredCredentialsBoundToTheirApprovedRelayAndAccount(String change) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        stored.setUrl("https://203.0.113.10/relay");
        stored.setFaxUser("123456");
        stored.setFaxPasswd("synthetic-fax-password");
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of(stored));

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        request.setParameter("providerType", "provider".equals(change) ? "SRFAX" : "MIDDLEWARE");
        request.setParameter("siteUser", "siteUser".equals(change) ? "AnotherSite" : "SyntheticSite");
        request.setParameter("faxUser", "faxUser".equals(change) ? "654321" : "123456");
        request.setParameter("sitePasswd", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        request.setParameter("faxUrl", switch (change) {
            case "relay" -> "https://203.0.113.10/new-relay";
            case "plaintext" -> "http://203.0.113.10/relay";
            default -> stored.getUrl();
        });
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(OBJECT_MAPPER.readTree(response.getContentAsString()).get("success").asBoolean()).isFalse();
            verify(faxConfigDao, never()).saveEntity(any());
            assertThat(stored.getUrl()).isEqualTo("https://203.0.113.10/relay");
            assertThat(stored.getFaxUser()).isEqualTo("123456");
        }
    }

    @Test
    @DisplayName("should reject new relay accounts for both HTTP and HTTPS")
    void shouldRejectBothSchemes_whenConfiguringRetiredAccount() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of());
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("-1", "4165550100", "fresh-fax-password");
        request.setParameter("providerType", "MIDDLEWARE");
        request.setParameter("siteUser", "SyntheticSite");
        request.setParameter("sitePasswd", "fresh-site-password");
        request.setParameter("faxUser", "123456");
        request.setParameter("faxUrl", "http://203.0.113.10/relay");

        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();

            var httpJson = OBJECT_MAPPER.readTree(response.getContentAsString());
            assertThat(httpJson.get("success").asBoolean()).isFalse();
            assertThat(httpJson.get("message").asText()).contains("Only SRFax");
            verify(faxConfigDao, never()).saveEntity(any());

            response = new org.springframework.mock.web.MockHttpServletResponse();
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            request.setParameter("faxUrl", "https://203.0.113.10/relay");
            newController(ConfigureFaxController.class).execute();

            var httpsJson = OBJECT_MAPPER.readTree(response.getContentAsString());
            assertThat(httpsJson.get("success").asBoolean()).isFalse();
            assertThat(httpsJson.get("message").asText()).contains("Only SRFax");
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @Test
    @DisplayName("should never echo a submitted fax password in the configure success response")
    void shouldNotEchoSubmittedPassword_inConfigureSuccessResponse() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser("srfax-account-1");
        stored.setFaxNumber("4165550100");
        stored.setActive(true);

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(stored)));
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> savedCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(faxConfigDao).saveEntity(savedCaptor.capture());
            // The new credential is applied (encrypted at rest, decrypts back)...
            assertThat(savedCaptor.getValue().getFaxPasswd()).isEqualTo("test-secret-pw");

            String body = response.getContentAsString();
            // ...and the success response never carries the submitted credential.
            assertThat(body).contains("\"success\":true");
            assertThat(body).doesNotContain("test-secret-pw");
        }
    }

    @Test
    @DisplayName("should prevent an implicit migration when the submitted provider is absent")
    void shouldKeepRetiredAccount_whenNoProviderSubmitted() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);

        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        stored.setFaxUser("srfax-account-1");
        stored.setFaxNumber("4165550100");
        stored.setActive(true);

        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(stored)));
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", "test-secret-pw");
        request.removeParameter("providerType");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verify(faxConfigDao, never()).saveEntity(any());
            assertThat(stored.getProviderType()).isEqualTo(FaxConfig.ProviderType.MIDDLEWARE);
            assertThat(response.getContentAsString()).contains("\"success\":false", "manual migration");
        }
    }

    @Test
    @DisplayName("should send 405 on GET with method testConnection before contacting the provider")
    void shouldSend405_onGetTestConnection() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("GET");
        setTestConnectionParams("1", "123456", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            // Submitted credentials must never travel to the provider on a GET.
            verifyNoInteractions(providerClientFactory, providerClient, faxConfigDao, faxManager, securityInfoManager);
        }
    }

    @Test
    @DisplayName("should throw SecurityException when the admin fax write privilege is missing on testConnection")
    void shouldThrowSecurityException_whenTestConnectionWritePrivilegeMissing() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(false);
        stubProviderClient();
        request.setMethod("POST");
        setTestConnectionParams("1", "123456", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            ConfigureFaxController action = newController(ConfigureFaxController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin.fax)");
            verifyNoInteractions(providerClientFactory, providerClient);
        }
    }

    @Test
    @DisplayName("should return a success JSON body when the provider verifies the connection")
    void shouldReturnSuccessJson_whenProviderVerifiesConnection() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("POST");
        // -1 is the form's "no stored row yet" id: a brand-new account being tested before save.
        setTestConnectionParams("-1", "123456", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> probeCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(providerClient).verifyConnection(probeCaptor.capture());
            // The probe carries the submitted values and the SRFax provider type...
            assertThat(probeCaptor.getValue().getFaxUser()).isEqualTo("123456");
            assertThat(probeCaptor.getValue().getFaxPasswd()).isEqualTo("test-secret-pw");
            assertThat(probeCaptor.getValue().getProviderType()).isEqualTo(FaxConfig.ProviderType.SRFAX);
            // ...nothing is persisted, and the JSON body reports success.
            verify(faxConfigDao, never()).saveEntity(any());
            assertThat(response.getContentAsString())
                    .contains("\"success\":true")
                    .contains("Connection successful");
            assertThat(result).isEqualTo(PageSupport.NONE);
        }
    }

    @Test
    @DisplayName("should report bounded provider failure details when verification fails")
    void shouldKeepProviderFailurePrivate_whenVerificationFails() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        org.mockito.Mockito.doThrow(new FaxProviderException(
                "PRIVATE_CONNECTION_MESSAGE", new IllegalStateException("PRIVATE_CONNECTION_CAUSE"), 401))
                .when(providerClient).verifyConnection(any(FaxConfig.class));
        request.setMethod("POST");
        setTestConnectionParams("-1", "123456", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ConfigureFaxController.class)) {
                newController(ConfigureFaxController.class).execute();
                assertThat(logs.messages()).anyMatch(message -> message.contains("HTTP 401"));
                assertThat(logs.messages().toString()).doesNotContain("PRIVATE_CONNECTION");
                assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            }

            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Connection failed")
                    .contains("Provider HTTP 401")
                    .doesNotContain("PRIVATE_CONNECTION");
        }
    }

    @Test
    @DisplayName("should use the stored password when the mask sentinel is submitted for testConnection")
    void shouldUseStoredPassword_whenMaskSentinelSubmittedForTestConnection() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = importerWithCappedBackoff();

        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser("123456");
        stored.setFaxPasswd("stored-secret-value");
        when(faxConfigDao.find(1)).thenReturn(stored);

        request.setMethod("POST");
        setTestConnectionParams("1", "123456", ConfigureFaxController.PASSWORD_MASK_SENTINEL);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> probeCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(providerClient).verifyConnection(probeCaptor.capture());
            // The sentinel never reaches the provider; the stored credential is tested instead.
            assertThat(probeCaptor.getValue().getFaxPasswd()).isEqualTo("stored-secret-value");
            assertThat(response.getContentAsString()).contains("\"success\":true");
            assertThat(importer.getPollingFailures()).containsOnlyKeys(2);
        }
    }

    @Test
    @DisplayName("should ask for the password when the mask sentinel is submitted with no stored config")
    void shouldRejectTest_whenSentinelSubmittedWithoutStoredConfig() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("POST");
        setTestConnectionParams("-1", "123456", ConfigureFaxController.PASSWORD_MASK_SENTINEL);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            verifyNoInteractions(providerClient);
            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Enter the SRFax password");
        }
    }

    @Test
    @DisplayName("should never echo the submitted credentials in the testConnection response")
    void shouldNotEchoCredentials_inTestConnectionResponse() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        org.mockito.Mockito.doThrow(new FaxProviderException("SRFax API communication failure"))
                .when(providerClient).verifyConnection(any(FaxConfig.class));
        request.setMethod("POST");
        setTestConnectionParams("-1", "987654", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            String body = response.getContentAsString();
            assertThat(body).contains("\"success\":false");
            assertThat(body).doesNotContain("test-secret-pw");
            assertThat(body).doesNotContain("987654");
        }
    }

    @Test
    @DisplayName("should send 405 with Allow: POST on PUT with method testConnection before contacting the provider")
    void shouldSend405_onPutTestConnection() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("PUT");
        setTestConnectionParams("1", "123456", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            // The gate is POST-only, not merely "not GET": a PUT/PATCH/DELETE body must not
            // carry credentials to the provider either.
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(providerClientFactory, providerClient);
        }
    }

    @Test
    @DisplayName("should reject a non-numeric account number on testConnection without contacting the provider")
    void shouldRejectTestConnection_whenAccountNumberNotNumeric() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("POST");
        // The classic mistake: the SRFax login email typed into the account-number field.
        setTestConnectionParams("-1", "someone@example.com", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            // The digits check runs before the client is resolved, so neither the factory nor
            // the client may be touched.
            verifyNoInteractions(providerClientFactory, providerClient);
            String body = response.getContentAsString();
            assertThat(body)
                    .contains("\"success\":false")
                    .contains("digits only")
                    .contains("not your login email");
            assertThat(body).doesNotContain("someone@example.com");
        }
    }

    @Test
    @DisplayName("should return a validation error without persisting when the account number is not numeric")
    void shouldReturnRowValidationError_whenAccountNumberNotNumeric() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>());

        request.setMethod("POST");
        setSrfaxAccountRowParams("0", "4165550100", "test-secret-pw");
        request.setParameter("faxUser", "someone@example.com");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("digits only");
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @Test
    @DisplayName("should persist the trimmed account number when the submitted value has surrounding whitespace")
    void shouldPersistTrimmedAccountNumber_whenSubmittedWithWhitespace() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>());
        when(faxConfigDao.getCountAll()).thenReturn(1);

        request.setMethod("POST");
        setSrfaxAccountRowParams("0", "4165550100", "test-secret-pw");
        request.setParameter("faxUser", "  123456 ");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            ArgumentCaptor<FaxConfig> savedCaptor = ArgumentCaptor.forClass(FaxConfig.class);
            verify(faxConfigDao).saveEntity(savedCaptor.capture());
            // The stored access_id is exactly the validated digits, matching what the probe sends.
            assertThat(savedCaptor.getValue().getFaxUser()).isEqualTo("123456");
        }
    }

    @Test
    @DisplayName("should accept a numeric account number for the digits-only rule")
    void shouldAcceptDigits_forSrfaxAccountNumberRule() {
        assertThat(ConfigureFaxController.isSrfaxAccountNumber(" 440000 ")).isTrue();
        assertThat(ConfigureFaxController.isSrfaxAccountNumber("someone@example.com")).isFalse();
        assertThat(ConfigureFaxController.isSrfaxAccountNumber("")).isFalse();
        assertThat(ConfigureFaxController.isSrfaxAccountNumber(null)).isFalse();
    }

    private static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> rejectedMutationMethods() {
        return java.util.stream.Stream.of("configure", "restartFaxScheduler", "testConnection")
                .flatMap(mutator -> java.util.stream.Stream.of("GET", "HEAD", "PUT", "PATCH", "DELETE",
                        "OPTIONS", "TRACE", "post", "PoSt", "POſT")
                        .map(verb -> org.junit.jupiter.params.provider.Arguments.of(mutator, verb)));
    }

    @ParameterizedTest(name = "{1} with method {0} is refused with 405")
    @org.junit.jupiter.params.provider.MethodSource("rejectedMutationMethods")
    @DisplayName("should send 405 with Allow: POST on every non-POST mutator verb")
    void shouldSend405_onNonPostMutatorVerbs(String mutator, String verb) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod(verb);
        setTestConnectionParams("1", "123456", "test-secret-pw");
        request.setParameter("method", mutator);

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(providerClientFactory, providerClient, faxConfigDao, faxManager, securityInfoManager);
        }
    }

    @Test
    @DisplayName("should report the provider as unsupported when testConnection targets a MIDDLEWARE row")
    void shouldReturnUnsupportedProviderMessage_whenTestConnectionProviderIsMiddleware() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        // Legacy middleware has no connection-test implementation. Return the known safe
        // unsupported-provider message without needing a provider exception as UI text.
        request.setMethod("POST");
        // Middleware rows carry a relay username, so the SRFax digits rule must not apply.
        setTestConnectionParams("1", "relay-user", "test-secret-pw");
        request.setParameter("providerType", "MIDDLEWARE");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            String body = response.getContentAsString();
            assertThat(body)
                    .contains("\"success\":false")
                    .contains("Only SRFax");
            assertThat(body).doesNotContain("test-secret-pw");
            verifyNoInteractions(providerClientFactory, providerClient);
        }
    }

    @Test
    @DisplayName("should reject the retired provider regardless of the relay URL")
    void shouldRejectRetiredProvider_whenTestingConnectionWithEitherScheme() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();

        request.setMethod("POST");
        setTestConnectionParams("", "relay-user", "fresh-fax-password");
        request.setParameter("providerType", "MIDDLEWARE");
        request.setParameter("faxUrl", "http://203.0.113.10/relay");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            var httpJson = OBJECT_MAPPER.readTree(response.getContentAsString());
            assertThat(httpJson.get("success").asBoolean()).isFalse();
            assertThat(httpJson.get("message").asText()).contains("Only SRFax");
            verifyNoInteractions(providerClientFactory, providerClient);

            response = new org.springframework.mock.web.MockHttpServletResponse();
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
            request.setParameter("faxUrl", "https://203.0.113.10/relay");

            newController(ConfigureFaxController.class).execute();

            var httpsJson = OBJECT_MAPPER.readTree(response.getContentAsString());
            assertThat(httpsJson.get("success").asBoolean()).isFalse();
            assertThat(httpsJson.get("message").asText())
                    .contains("Only SRFax");
            verifyNoInteractions(providerClientFactory, providerClient);
        }
    }

    @Test
    @DisplayName("should return a sanitized validation failure when testConnection posts an unknown provider type")
    void shouldReturnValidationFailure_whenTestConnectionProviderTypeInvalid() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setMethod("POST");
        // -1 is the form's "no stored row" marker, so configId is null: the message must be
        // built without a NullPointerException and without a literal "null" id.
        setTestConnectionParams("-1", "123456", "test-secret-pw");
        request.setParameter("providerType", "BOGUS<script>");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            // resolveProviderType throws IllegalArgumentException: it must be caught and
            // rendered as a JSON failure (not escape as an HTML error page), with the raw
            // input sanitized, and before the client is ever resolved.
            String body = response.getContentAsString();
            assertThat(body)
                    .contains("\"success\":false")
                    .contains("Invalid provider type. Only SRFax");
            assertThat(body).doesNotContain("<script>").doesNotContain("null");
            verifyNoInteractions(providerClientFactory, providerClient);
        }
    }

    @Test
    @DisplayName("should refuse to re-save a legacy row whose stored account number is not numeric")
    void shouldReturnRowValidationError_whenStoredLegacyAccountNumberNotNumeric() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        // A row saved before the digits rule existed, holding the login email as access_id.
        FaxConfig legacy = new FaxConfig();
        legacy.setId(1);
        legacy.setProviderType(FaxConfig.ProviderType.SRFAX);
        legacy.setFaxUser("someone@example.com");
        legacy.setFaxPasswd("stored-secret");
        legacy.setFaxNumber("4165550100");
        List<FaxConfig> stored = new ArrayList<>();
        stored.add(legacy);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(stored);

        request.setMethod("POST");
        // Re-submitting the row unchanged, password left as the mask sentinel.
        setSrfaxAccountRowParams("1", "4165550100", "**********");
        request.setParameter("faxUser", "someone@example.com");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            // The rule applies to legacy rows too: the admin is told to fix the value rather
            // than silently re-persisting an access_id SRFax will keep rejecting.
            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("digits only");
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @Test
    @DisplayName("should answer in the page language when the first preferred locale has no bundle")
    void shouldResolveMessageInPageLanguage_whenFirstPreferredLocaleHasNoBundle() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        // The fmt taglib renders this page in French for "de-DE,fr" (no German bundle); the
        // JSON response must pick the same bundle rather than the JVM default locale.
        request.setPreferredLocales(List.of(Locale.GERMANY, Locale.FRENCH));
        request.setMethod("POST");
        setTestConnectionParams("-1", "", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Saisissez le num")
                    .doesNotContain("Enter the SRFax account number");
        }
    }

    @Test
    @DisplayName("should fall back to English when no preferred locale has a bundle")
    void shouldFallBackToEnglish_whenNoPreferredLocaleHasBundle() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        request.setPreferredLocales(List.of(Locale.GERMANY));
        request.setMethod("POST");
        setTestConnectionParams("-1", "", "test-secret-pw");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ConfigureFaxController.class).execute();

            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Enter the SRFax account number to test the connection.");
        }
    }

    private io.github.carlos_emr.carlos.fax.core.FaxImporter importerWithCappedBackoff() {
        var importer = new io.github.carlos_emr.carlos.fax.core.FaxImporter(faxConfigDao,
                mock(io.github.carlos_emr.carlos.commn.dao.FaxJobDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class), providerClientFactory);
        Object backoff = org.springframework.test.util.ReflectionTestUtils.getField(importer, "pollBackoff");
        for (int attempt = 0; attempt < 7; attempt++) {
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(backoff, "failed", Integer.valueOf(1));
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(backoff, "failed", Integer.valueOf(2));
        }
        assertThat(importer.getPollingFailures().get(1).attempts()).isEqualTo(7);
        assertThat(importer.getPollingFailures().get(1).nextRetry()).isAfter(java.time.Instant.now().plusSeconds(3500));
        registerMock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class, importer);
        return importer;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldClearSavedAccountBackoff_onlyAfterConfigurationSaveSucceeds(boolean failSave) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        var importer = importerWithCappedBackoff();
        var original = importer.getPollingFailures();
        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser("123456");
        stored.setFaxNumber("4165550100");
        stored.setActive(true);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(new ArrayList<>(List.of(stored)));
        when(faxConfigDao.getCountAll()).thenReturn(1);
        if (failSave) org.mockito.Mockito.doThrow(new IllegalStateException("FAKE save refusal"))
                .when(faxConfigDao).saveEntity(any(FaxConfig.class));
        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", "FAKE-updated-password");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(OBJECT_MAPPER.readTree(response.getContentAsString()).get("success").asBoolean())
                    .isEqualTo(!failSave);
            if (failSave) assertThat(importer.getPollingFailures()).isEqualTo(original);
            else assertThat(importer.getPollingFailures()).containsOnlyKeys(2);
            assertThat(importer.getPollingFailures().get(2)).isEqualTo(original.get(2));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "1,true,SRFAX,123456,FAKE-probed-password,true",
            "1,true,SRFAX,123456,FAKE-stored-password,false",
            "1,true,SRFAX,654321,FAKE-probed-password,false",
            "1,false,MIDDLEWARE,123456,FAKE-probed-password,false",
            "1,true,,,,false",
            "1,false,SRFAX,123456,FAKE-probed-password,false",
            "0,true,,,,false"
    })
    void shouldClearBackoff_onlyForVerifiedPersistedSettings(String account, boolean success,
            FaxConfig.ProviderType storedProvider, String storedUser, String storedPassword, boolean clearsBackoff)
            throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = importerWithCappedBackoff();
        var original = importer.getPollingFailures();
        if (storedProvider != null) {
            FaxConfig stored = new FaxConfig();
            stored.setId(1);
            stored.setProviderType(storedProvider);
            stored.setFaxUser(storedUser);
            stored.setFaxPasswd(storedPassword);
            when(faxConfigDao.find(1)).thenReturn(stored);
        }
        if (!success && storedProvider != FaxConfig.ProviderType.MIDDLEWARE) org.mockito.Mockito.doThrow(new IllegalStateException("FAKE provider refusal"))
                .when(providerClient).verifyConnection(any(FaxConfig.class));
        request.setMethod("POST");
        setTestConnectionParams(account, "123456", "FAKE-probed-password");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(OBJECT_MAPPER.readTree(response.getContentAsString()).get("success").asBoolean()).isEqualTo(success);
            if (storedProvider == FaxConfig.ProviderType.MIDDLEWARE) verifyNoInteractions(providerClient);
            if (clearsBackoff) assertThat(importer.getPollingFailures()).containsOnlyKeys(2);
            else assertThat(importer.getPollingFailures()).isEqualTo(original);
            assertThat(importer.getPollingFailures().get(2)).isEqualTo(original.get(2));
        }
    }

    @Test
    void shouldPreserveNewBackoff_whenAProbeStartedBeforeConfigurationSave() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = importerWithCappedBackoff();
        var otherAccount = importer.getPollingFailures().get(2);
        Object backoff = org.springframework.test.util.ReflectionTestUtils.getField(importer, "pollBackoff");
        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        stored.setFaxUser("123456");
        stored.setFaxPasswd("FAKE-probed-password");
        when(faxConfigDao.find(1)).thenReturn(stored);
        org.mockito.Mockito.doAnswer(call -> {
            importer.resetPollingBackoff(1);
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(backoff, "failed", 1);
            return null;
        }).when(providerClient).verifyConnection(any(FaxConfig.class));
        request.setMethod("POST");
        setTestConnectionParams("1", "123456", "FAKE-probed-password");

        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
        }

        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(importer.getPollingFailures()).containsKeys(1, 2);
        assertThat(importer.getPollingFailures().get(1).attempts()).isOne();
        assertThat(importer.getPollingFailures().get(2)).isEqualTo(otherAccount);
    }

    @Test
    void shouldKeepProbeSuccessful_whenPollingStateCannotBeLoaded() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = mock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class);
        when(importer.beginPollingBackoffProbe(1)).thenThrow(new IllegalStateException("FAKE unavailable state"));
        registerMock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class, importer);
        request.setMethod("POST");
        setTestConnectionParams("1", "123456", "FAKE-probed-password");

        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
        }

        assertThat(response.getContentAsString()).contains("\"success\":true");
        verify(providerClient).verifyConnection(any(FaxConfig.class));
    }

    @Test
    void shouldKeepProbeSuccessful_whenPersistedSettingsCannotBeReadAfterVerification() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = importerWithCappedBackoff();
        var original = importer.getPollingFailures();
        FaxConfig stored = new FaxConfig();
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        when(faxConfigDao.find(1)).thenReturn(stored).thenThrow(new IllegalStateException("FAKE lookup failure"));
        request.setMethod("POST");
        setTestConnectionParams("1", "123456", "FAKE-probed-password");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
        }
        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(importer.getPollingFailures()).isEqualTo(original);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, -1, 99, 1})
    void shouldResetOnlyTheNamedPersistedAccount_withoutTouchingOtherBackoff(Integer accountId) {
        setUpCommonMocks();
        var importer = importerWithCappedBackoff();
        var original = importer.getPollingFailures();
        importer.resetPollingBackoff(accountId);
        if (Integer.valueOf(1).equals(accountId)) assertThat(importer.getPollingFailures()).containsOnlyKeys(2);
        else assertThat(importer.getPollingFailures()).isEqualTo(original);
        assertThat(importer.getPollingFailures().get(2)).isEqualTo(original.get(2));
    }

    private void submitTwoSrfaxAccounts() {
        var accounts = new ArrayList<FaxConfig>();
        for (int id : new int[]{1, 2}) {
            FaxConfig stored = new FaxConfig();
            stored.setId(id);
            stored.setProviderType(FaxConfig.ProviderType.SRFAX);
            accounts.add(stored);
        }
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(accounts);
        when(faxConfigDao.getCountAll()).thenReturn(2);
        request.setMethod("POST");
        setSrfaxAccountRowParams("1", "4165550100", "FAKE-updated-password");
        for (String key : new String[]{"id", "faxUser", "faxPassword", "inboxQueue", "activeState",
                "faxNumber", "senderEmail", "accountName", "downloadState", "providerType"}) {
            String first = request.getParameter(key);
            String second = switch (key) {
                case "id" -> "2";
                case "faxNumber" -> "4165550101";
                case "faxUser" -> "654321";
                default -> first;
            };
            request.setParameter(key, new String[]{first, second});
        }
    }

    @Test
    void shouldResetAnAccountWhoseSaveCommitted_evenWhenALaterAccountSaveFails() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        var importer = importerWithCappedBackoff();
        var secondFailure = importer.getPollingFailures().get(2);
        submitTwoSrfaxAccounts();
        org.mockito.Mockito.doAnswer(call -> {
            if (((FaxConfig) call.getArgument(0)).getId().equals(2)) {
                throw new IllegalStateException("FAKE second account save refusal");
            }
            return null;
        }).when(faxConfigDao).saveEntity(any(FaxConfig.class));
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(OBJECT_MAPPER.readTree(response.getContentAsString()).get("success").asBoolean()).isFalse();
            assertThat(importer.getPollingFailures()).containsOnlyKeys(2);
            assertThat(importer.getPollingFailures().get(2)).isEqualTo(secondFailure);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldCompleteConfiguration_whenPollingBackoffResetFails(boolean schedulerFails) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        var importer = org.mockito.Mockito.spy(importerWithCappedBackoff());
        registerMock(io.github.carlos_emr.carlos.fax.core.FaxImporter.class, importer);
        org.mockito.Mockito.doThrow(new IllegalStateException("FAKE private reset failure"))
                .when(importer).resetPollingBackoff(1);
        if (schedulerFails) {
            org.mockito.Mockito.doThrow(new IllegalStateException("FAKE private scheduler failure"))
                    .when(faxManager).startFaxSchedulerIfNotRunning(any(LoggedInInfo.class));
        }
        submitTwoSrfaxAccounts();
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
        }
        var result = OBJECT_MAPPER.readTree(response.getContentAsString());
        assertThat(result.get("success").asBoolean()).isTrue();
        String message = result.get("message").asText();
        assertThat(message).contains("Configuration saved", "Fax polling retry reset failed for account IDs [1]")
                .doesNotContain("FAKE private");
        assertThat(message.contains("fax scheduler failed to start")).isEqualTo(schedulerFails);
        verify(faxConfigDao, org.mockito.Mockito.times(2)).saveEntity(any(FaxConfig.class));
        verify(importer).resetPollingBackoff(2);
        assertThat(importer.getPollingFailures()).containsOnlyKeys(1);
    }

    @Test
    void shouldRefuseLineReuse_whenAnInactiveRetiredAccountOwnsTheNumber() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        FaxConfig retired = new FaxConfig();
        retired.setId(12);
        retired.setFaxNumber("4165550100");
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of(retired));
        request.setMethod("POST");
        setSrfaxAccountRowParams("-1", "1-416-555-0100", "test-only");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", "Reconcile");
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @Test
    void shouldRejectDuplicateLines_beforeSavingAnyAccount() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        submitTwoSrfaxAccounts();
        request.setParameter("faxNumber", new String[]{"4165550100", "1-416-555-0100"});
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", "already assigned");
            verify(faxConfigDao, never()).saveEntity(any());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "-1,'',password is required",
            "-1,masked,Re-enter the password",
            "1,masked,Re-enter the password",
            "1,'',Re-enter the password",
            "99,new,account changed",
            "-1,new,already assigned"
    })
    void shouldRequireFreshCredentialsAndUniqueOwnership_whenSavingALine(String id, String credential,
            String expected) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        FaxConfig stored = new FaxConfig();
        stored.setId(1);
        stored.setFaxNumber("4165550100");
        stored.setFaxUser("654321");
        stored.setProviderType(FaxConfig.ProviderType.SRFAX);
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of(stored));
        request.setMethod("POST");
        setSrfaxAccountRowParams(id, "4165550100",
                "masked".equals(credential) ? ConfigureFaxController.PASSWORD_MASK_SENTINEL : credential);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", expected);
            verify(faxConfigDao, never()).saveEntity(any());
            assertThat(stored.getFaxUser()).isEqualTo("654321");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"siteUser", "sitePasswd"})
    void shouldRejectOldRelayFields_evenWithExplicitSrfaxProvider(String field) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        request.setMethod("POST");
        setSrfaxAccountRowParams("-1", "4165550100", "FAKE-new");
        request.setParameter(field, "FAKE-unused");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", "Relay settings").doesNotContain("FAKE");
            verify(faxConfigDao, never()).saveEntity(any());
            verifyNoInteractions(providerClientFactory);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"absent", "short", "blank"})
    void shouldPreserveExistingPasswords_whenTheAccountIsUnchangedAndNoPasswordIsSupplied(String mode) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        submitTwoSrfaxAccounts();
        FaxConfig first = storedSrfaxAccount(1, "123456", "4165550100");
        FaxConfig second = storedSrfaxAccount(2, "654321", "14165550101");
        when(faxConfigDao.findAll(isNull(), isNull())).thenReturn(List.of(first, second));
        request.setParameter("faxNumber", new String[]{"4165550100", "14165550101"});
        switch (mode) {
            case "absent" -> request.removeParameter("faxPassword");
            case "short" -> request.setParameter("faxPassword", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
            default -> request.setParameter("faxPassword", new String[]{"", ""});
        }
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":true");
            for (FaxConfig account : List.of(first, second)) {
                verify(faxConfigDao).saveEntity(account);
                assertThat(account.getFaxPasswd()).isEqualTo("stored-secret-value");
            }
            assertThat(second.getFaxNumber()).isEqualTo("4165550101");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRejectMaskedProbe_whenStoredAccountDiffersOrHasNoPassword(boolean differentUser) throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        FaxConfig stored = storedSrfaxAccount(1, "123456", "4165550100");
        if (!differentUser) stored.setFaxPasswd("");
        when(faxConfigDao.find(1)).thenReturn(stored);
        request.setMethod("POST");
        setTestConnectionParams("1", differentUser ? "654321" : "123456", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", "Enter the SRFax password");
            verifyNoInteractions(providerClientFactory);
        }
    }

    @Test
    void shouldKeepPollingBackoff_whenProviderChangesDuringConnectionTest() throws Exception {
        setUpCommonMocks();
        grantConfigureWrite(true);
        stubProviderClient();
        var importer = importerWithCappedBackoff();
        var original = importer.getPollingFailures();
        FaxConfig current = storedSrfaxAccount(1, "123456", "4165550100");
        FaxConfig retired = storedSrfaxAccount(1, "123456", "4165550100");
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        when(faxConfigDao.find(1)).thenReturn(current, retired);
        request.setMethod("POST");
        setTestConnectionParams("1", "123456", ConfigureFaxController.PASSWORD_MASK_SENTINEL);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ConfigureFaxController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":true");
            assertThat(importer.getPollingFailures()).isEqualTo(original);
        }
    }
}
