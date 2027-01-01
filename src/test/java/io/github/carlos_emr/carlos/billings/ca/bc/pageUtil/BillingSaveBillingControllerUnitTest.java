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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit coverage for BC billing-save request guards and direct-response failure contracts.
 *
 * <p>The action writes billing records, appointment updates, and archive rows, so these tests pin
 * the pre-write rejection paths that keep malformed or unauthenticated requests from mutating
 * billing state.</p>
 */
@DisplayName("BillingSaveBillingController")
@Tag("unit")
@Tag("billing")
class BillingSaveBillingControllerUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private AppointmentArchiveDao appointmentArchiveDao;
    @Mock private OscarAppointmentDao appointmentDao;
    @Mock private BillingmasterDAO billingmasterDAO;
    @Mock private GstSettingsService gstSettingsService;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final RecordingTransactionManager transactionManager = new RecordingTransactionManager();

    /** {@code FormSubmissionGuard.MESSAGE_KEY_ATTRIBUTE}: why the refusal page says the save was refused. */
    private static final String REFUSAL_MESSAGE_KEY = "formSubmissionMessageKey";

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class);
        createAndRegisterMock(BillingBcFormViewModelAssembler.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(AppointmentArchiveDao.class, appointmentArchiveDao);
        registerMock(OscarAppointmentDao.class, appointmentDao);
        registerMock(BillingmasterDAO.class, billingmasterDAO);
        registerMock(GstSettingsService.class, gstSettingsService);
        registerMock(PlatformTransactionManager.class, transactionManager);
        when(gstSettingsService.getCurrentPercent()).thenReturn(BigDecimal.ZERO);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    @DisplayName("should include context path when building receipt redirect")
    void shouldIncludeContextPath_whenBuildingReceiptRedirect() {
        String redirectUrl = BillingSaveBillingController.receiptRedirectUrl(
                "/carlos", List.of("101", "102 303"));

        assertThat(redirectUrl)
                .isEqualTo("/carlos/billing/CA/BC/billingViewReceipt?billing_no=101&billing_no=102+303");
    }

    @Test
    @DisplayName("should use root-relative billing route when context path is empty")
    void shouldUseRootRelativeBillingRoute_whenContextPathIsEmpty() {
        String redirectUrl = BillingSaveBillingController.receiptRedirectUrl("", List.of("101"));

        assertThat(redirectUrl)
                .isEqualTo("/billing/CA/BC/billingViewReceipt?billing_no=101");
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "addAnother", "printReceipt"})
    @DisplayName("should reject GET before billing writes")
    void shouldRejectGetBeforeBillingWrites_whenSavingBilling(String handler) throws Exception {
        request.setMethod("GET");

        DeclaredMethods.refuse(newController(BillingSaveBillingController.class), handler, request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, billingmasterDAO, appointmentDao, appointmentArchiveDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "addAnother", "printReceipt"})
    @DisplayName("should reject HEAD before billing writes")
    void shouldRejectHeadBeforeBillingWrites_whenSavingBilling(String handler) throws Exception {
        request.setMethod("HEAD");

        DeclaredMethods.refuse(newController(BillingSaveBillingController.class), handler, request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, billingmasterDAO, appointmentDao, appointmentArchiveDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "addAnother", "printReceipt"})
    @DisplayName("should redirect unauthenticated request when session user attribute is missing")
    void shouldRefuse_whenNobodyIsSignedIn(String handler) {
        request.setMethod("POST");

        assertThatThrownBy(() -> PageRequests.answer(newController(BillingSaveBillingController.class), handler, securityInfoManager, request, response))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(securityInfoManager, billingmasterDAO, appointmentDao, appointmentArchiveDao);
    }

    @Test
    @DisplayName("should send bad request when billing session bean is missing")
    void shouldSendBadRequest_whenBillingSessionBeanIsMissing() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        reviewOfNoOpenBill();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Billing session expired.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should localize expired billing session when request locale is French")
    void shouldLocalizeExpiredBillingSession_whenRequestLocaleIsFrench() throws Exception {
        request.setMethod("POST");
        request.addPreferredLocale(Locale.FRENCH);
        request.getSession().setAttribute("user", "100");
        reviewOfNoOpenBill();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("La session de facturation a expir\u00e9.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should propagate IOException when expired session response body write fails")
    void shouldPropagateIOException_whenExpiredSessionResponseBodyWriteFails() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        reviewOfNoOpenBill();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        IOException writeFailure = new IOException("client disconnected");
        HttpServletResponse throwingResponse = mock(HttpServletResponse.class);
        when(throwingResponse.getWriter()).thenThrow(new IllegalStateException("writer already used"));
        when(throwingResponse.getOutputStream()).thenReturn(failingOutputStream(writeFailure));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            assertThatThrownBy(() -> newController(BillingSaveBillingController.class).save(request, throwingResponse))
                    .isSameAs(writeFailure);
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should write expired session body after output stream obtained")
    void shouldWriteExpiredSessionBody_whenOutputStreamWasAlreadyObtained() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        reviewOfNoOpenBill();
        response.getOutputStream();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             LogCapture capture = LogCapture.forLogger(BcBillingSessionSupport.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Billing session expired.");
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Response writer unavailable")
                        .contains("falling back to output stream");
            });
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should reject malformed appointment number before billing writes")
    void shouldRejectMalformedAppointmentNumber_beforeBillingWrites() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = minimalBillingSessionBean("bad\r\nvalue");
        bean.getBillItem().add(mock(BillingBillingManager.BillingItem.class));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Malformed appointment number \"badvalue\". "
                    + "Please return to billing and re-select the appointment.");
            assertThat(bean.getApptNo()).isEqualTo("bad\r\nvalue");
            verifyNoInteractions(appointmentDao, appointmentArchiveDao, billingmasterDAO);
        }
    }

    @Test
    @DisplayName("should reject malformed appointment number after output stream obtained")
    void shouldRejectMalformedAppointmentNumber_whenOutputStreamWasAlreadyObtained() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = minimalBillingSessionBean("bad-value");
        bean.getBillItem().add(mock(BillingBillingManager.BillingItem.class));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        response.getOutputStream();

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result;
            try (LogCapture capture = LogCapture.forLogger(BcBillingSessionSupport.class)) {
                result = newController(BillingSaveBillingController.class).save(request, response);

                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("Response writer unavailable")
                            .contains("falling back to output stream")
                            .contains("uri=");
                });
            }

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Malformed appointment number \"bad-value\". "
                    + "Please return to billing and re-select the appointment.");
            verifyNoInteractions(appointmentDao, appointmentArchiveDao, billingmasterDAO);
        }
    }

    @Test
    @DisplayName("should localize malformed appointment number when request locale is French")
    void shouldLocalizeMalformedAppointmentNumber_whenRequestLocaleIsFrench() throws Exception {
        request.setMethod("POST");
        request.addPreferredLocale(Locale.FRENCH);
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = minimalBillingSessionBean("not-a-number");
        bean.getBillItem().add(mock(BillingBillingManager.BillingItem.class));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).isEqualTo("Num\u00e9ro de rendez-vous non valide "
                    + "\"not-a-number\". Veuillez retourner \u00e0 la facturation et s\u00e9lectionner "
                    + "de nouveau le rendez-vous.");
            verifyNoInteractions(appointmentDao, appointmentArchiveDao, billingmasterDAO);
        }
    }

    @Test
    @DisplayName("should substitute appointment number when translated pattern has apostrophe")
    void shouldSubstituteAppointmentNumber_whenTranslatedPatternHasApostrophe() {
        assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                "L'identifiant de rendez-vous \"{0}\" est invalide.", "abc123"))
                .isEqualTo("L'identifiant de rendez-vous \"abc123\" est invalide.");
    }

    @Test
    @DisplayName("should preserve already escaped apostrophe in translated pattern")
    void shouldPreserveAlreadyEscapedApostrophe_whenTranslatedPatternIsValid() {
        assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                "L''identifiant de rendez-vous \"{0}\" est invalide.", "abc123"))
                .isEqualTo("L'identifiant de rendez-vous \"abc123\" est invalide.");
    }

    @Test
    @DisplayName("should not warn when appointment number contains placeholder text")
    void shouldNotWarn_whenAppointmentNumberContainsPlaceholderText() {
        try (LogCapture capture = LogCapture.forLogger(BillingSaveBillingController.class)) {
            assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                    "Malformed appointment number \"{0}\".", "bad-{0}"))
                    .isEqualTo("Malformed appointment number \"bad-{0}\".");

            assertThat(capture.events()).noneSatisfy(event -> assertThat(event.getMessage()
                    .getFormattedMessage()).contains("placeholder unsubstituted"));
        }
    }

    @Test
    @DisplayName("should preserve plain text appointment number before direct response body")
    void shouldPreservePlainTextAppointmentNumber_beforeDirectResponseBody() {
        assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                "Malformed appointment number \"{0}\".", "<script>alert(1)</script>"))
                .isEqualTo("Malformed appointment number \"<script>alert(1)</script>\".");
    }

    @Test
    @DisplayName("should warn when message pattern leaves placeholder unsubstituted")
    void shouldWarn_whenMessagePatternLeavesPlaceholderUnsubstituted() {
        try (LogCapture capture = LogCapture.forLogger(BillingSaveBillingController.class)) {
            assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                    "Malformed appointment number '{0}'.", "abc123"))
                    .isEqualTo("Malformed appointment number 'abc123'.");

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("retrying with escaped single quotes");
            });
        }
    }

    @Test
    @DisplayName("should warn and use fallback when message pattern is invalid")
    void shouldWarnAndUseFallback_whenMessagePatternIsInvalid() {
        try (LogCapture capture = LogCapture.forLogger(BillingSaveBillingController.class)) {
            assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                    "Malformed appointment number \"{O}\".", "abc123"))
                    .isEqualTo("Malformed appointment number \"abc123\". "
                            + "Please return to billing and re-select the appointment.");

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("message pattern is invalid");
            });
        }
    }

    @Test
    @DisplayName("should not retry quote recovery when invalid pattern fallback contains placeholder text")
    void shouldNotRetryQuoteRecovery_whenInvalidPatternFallbackContainsPlaceholderText() {
        try (LogCapture capture = LogCapture.forLogger(BillingSaveBillingController.class)) {
            assertThat(BillingSaveBillingController.formatMalformedAppointmentMessage(
                    "Malformed appointment number \"{O}\".", "bad-{0}"))
                    .isEqualTo("Malformed appointment number \"bad-{0}\". "
                            + "Please return to billing and re-select the appointment.");

            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("message pattern is invalid");
            });
            assertThat(capture.events()).noneSatisfy(event -> assertThat(event.getMessage()
                    .getFormattedMessage()).contains("retrying with escaped single quotes"));
        }
    }

    @Test
    @DisplayName("should treat null literal appointment number as unlinked billing")
    void shouldTreatNullLiteralAppointmentNumber_asUnlinkedBilling() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        stageBill(minimalBillingSessionBean("NuLl"));
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
            verifyNoInteractions(appointmentDao, appointmentArchiveDao, billingmasterDAO);
        }
    }

    @Test
    @DisplayName("should use English fallback when billing message key is missing")
    void shouldUseEnglishFallback_whenBillingMessageKeyIsMissing() {
        try (LogCapture capture = LogCapture.forLogger(BcBillingSessionSupport.class)) {
            assertThat(BcBillingSessionSupport.message(Locale.ENGLISH,
                    "billing.billingSave.missingRoundSevenKey", "fallback value."))
                    .isEqualTo("fallback value.");
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Missing billing save resource bundle key")
                        .contains("billing.billingSave.missingRoundSevenKey");
            });
        }
    }

    @Test
    @DisplayName("should use English locale when billing message locale is null")
    void shouldUseEnglishLocale_whenBillingMessageLocaleIsNull() {
        assertThat(BcBillingSessionSupport.message(null,
                "billing.billingSave.sessionExpired", "fallback value."))
                .isEqualTo("Billing session expired.");
    }

    @Test
    @DisplayName("should resolve localized malformed billing request message")
    void shouldResolveLocalizedMalformedBillingRequestMessage_whenLocaleIsFrench() {
        assertThat(BcBillingSessionSupport.message(Locale.FRENCH,
                "billing.billingSave.malformedBillingRequest", "fallback value."))
                .isEqualTo("Demande de facturation non valide. Veuillez retourner "
                        + "\u00e0 la facturation et r\u00e9essayer.");
    }

    @Test
    @DisplayName("should skip appointment archive when numeric appointment is not found")
    void shouldSkipAppointmentArchive_whenNumericAppointmentIsNotFound() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        stageBill(minimalBillingSessionBean("123"));
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        when(appointmentDao.findForUpdate(123)).thenReturn(null);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
            verify(appointmentDao).findForUpdate(123);
            verify(appointmentArchiveDao, never()).archiveAppointment(any());
            verify(appointmentDao, never()).merge(any());
            verifyNoInteractions(billingmasterDAO);
        }
    }

    @Test
    @DisplayName("should save bill update appointment and redirect receipt when session is valid")
    void shouldSaveBillUpdateAppointmentAndRedirectReceipt_whenSessionIsValid() throws Exception {
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.addParameter("dispPrice+00100", "125.50");
        request.addParameter("WCBid", "77");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        BillingBillingManager.BillingItem item = new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 2);
        bean.getBillItem().add(item);
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        Appointment appointment = new Appointment();
        appointment.setId(123);
        appointment.setStatus("N");
        when(appointmentDao.findForUpdate(123)).thenReturn(appointment);
        doAnswer(invocation -> {
            Billing billing = invocation.getArgument(0);
            ReflectionTestUtils.setField(billing, "id", 456);
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
        doAnswer(invocation -> {
            Billingmaster master = invocation.getArgument(0);
            master.setBillingmasterNo(789);
            return null;
        }).when(billingmasterDAO).save(any(Billingmaster.class));
        ArgumentCaptor<Billing> billingCaptor = ArgumentCaptor.forClass(Billing.class);
        ArgumentCaptor<Billingmaster> masterCaptor = ArgumentCaptor.forClass(Billingmaster.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedConstruction<BillingHistoryDAO> archiveConstruction =
                     mockConstruction(BillingHistoryDAO.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);
            BillingSaveBillingController action = newController(BillingSaveBillingController.class);

            String result = action.printReceipt(request, response);

            assertThat(result).isNull();
            assertThat(response.getRedirectedUrl())
                    .isEqualTo("/carlos/billing/CA/BC/billingViewReceipt?billing_no=456");
            verify(appointmentArchiveDao).archiveAppointment(appointment);
            verify(appointmentDao).merge(appointment);
            assertThat(appointment.getLastUpdateUser()).isEqualTo("100");
            // Locked before its claim is inserted, as the appointment unbill locks it first.
            InOrder lockOrder = inOrder(appointmentDao, billingmasterDAO);
            lockOrder.verify(appointmentDao).findForUpdate(123);
            lockOrder.verify(billingmasterDAO).save(any(Billing.class));
            verify(appointmentDao, never()).find(anyInt());
            verify(billingmasterDAO).save(billingCaptor.capture());
            verify(billingmasterDAO).save(masterCaptor.capture());
            assertThat(archiveConstruction.constructed()).hasSize(1);
            verify(archiveConstruction.constructed().get(0)).createBillingHistoryArchive("789");
        }

        Billing savedBilling = billingCaptor.getValue();
        assertThat(savedBilling.getAppointmentNo()).isEqualTo(123);
        assertThat(savedBilling.getDemographicNo()).isEqualTo(22);
        assertThat(savedBilling.getProviderNo()).isEqualTo("200");
        assertThat(savedBilling.getTotal()).isEqualTo("251.00");

        Billingmaster savedMaster = masterCaptor.getValue();
        assertThat(savedMaster.getBillingNo()).isEqualTo(456);
        assertThat(savedMaster.getBillAmount()).isEqualTo("251.00");
        assertThat(savedMaster.getPaymentMethod()).isEqualTo(3);
        assertThat(savedMaster.getWcbId()).isEqualTo(77);
    }

    @Test
    @DisplayName("should bill the patient of the bill its form names, not a bill another window opened later")
    void shouldBillNamedBillsPatient_whenAnotherWindowOpenedABillLater() throws Exception {
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean windowA = populatedBillingSessionBean("0");
        windowA.setPatientNo("22");
        windowA.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(windowA);
        String windowAKey = request.getParameter(BcBillStaging.KEY_PARAMETER);
        // Issue #4673: a bill opened in another window, for another patient, used to replace this
        // window's bill in the session, so this save billed that patient.
        BillingSessionBean windowB = populatedBillingSessionBean("0");
        windowB.setPatientNo("33");
        stageBill(windowB);
        String windowBKey = request.getParameter(BcBillStaging.KEY_PARAMETER);
        request.setParameter(BcBillStaging.KEY_PARAMETER, windowAKey);
        reviewToken();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        doAnswer(invocation -> {
            Billing billing = invocation.getArgument(0);
            ReflectionTestUtils.setField(billing, "id", 456);
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
        ArgumentCaptor<Billing> billingCaptor = ArgumentCaptor.forClass(Billing.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);
            BillingSaveBillingController action = newController(BillingSaveBillingController.class);

            assertThat(action.save(request, response)).isEqualTo(BillingSaveBillingController.SAVED_VIEW);

            verify(billingmasterDAO).save(billingCaptor.capture());
        }
        assertThat(billingCaptor.getValue().getDemographicNo()).isEqualTo(22);
        // The page is handed the save's copy of window A's bill.
        assertThat(((BillingSessionBean) request.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).getPatientNo())
                .isEqualTo("22");

        // Saved, the bill is the first to go when other windows open bills, before window B's,
        // which is still being written.
        for (int i = 2; i <= BcBillStaging.MAX_ENTRIES; i++) {
            MockHttpServletRequest opener = new MockHttpServletRequest();
            opener.setSession(request.getSession());
            BcBillStaging.open(opener, populatedBillingSessionBean("0"));
        }
        assertThat(resumeBill(windowAKey)).isNull();
        assertThat(resumeBill(windowBKey).getPatientNo()).isEqualTo("33");
    }

    private BillingSessionBean resumeBill(String key) {
        MockHttpServletRequest step = new MockHttpServletRequest();
        step.setSession(request.getSession());
        step.setParameter(BcBillStaging.KEY_PARAMETER, key);
        return BcBillStaging.resume(step);
    }

    @Test
    @DisplayName("should refuse a save that names no bill even when another window has one open")
    void shouldRefuseSave_whenFormNamesNoBillButAnotherWindowHasOne() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean otherWindow = populatedBillingSessionBean("0");
        otherWindow.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(otherWindow);
        // A review that names no bill: its token is bound to no bill either.
        request.removeParameter(BcBillStaging.KEY_PARAMETER);
        reviewToken();
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            assertThat(newController(BillingSaveBillingController.class).save(request, response)).isNull();

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).isEqualTo("Billing session expired.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should reject malformed payment type before billing writes")
    void shouldRejectMalformedPaymentType_beforeBillingWrites() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("0");
        bean.setPaymentType("bad");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getContentAsString())
                    .isEqualTo("Malformed billing request. Please return to billing and retry.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should reject malformed WCB id before billing writes")
    void shouldRejectMalformedWcbId_beforeBillingWrites() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("0");
        bean.setWcbId("bad");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getContentAsString())
                    .isEqualTo("Malformed billing request. Please return to billing and retry.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should reject malformed price override before billing writes")
    void shouldRejectMalformedPriceOverride_beforeBillingWrites() throws Exception {
        request.setMethod("POST");
        request.addParameter("dispPrice+00100", "not-a-price");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getContentAsString())
                    .isEqualTo("Malformed billing request. Please return to billing and retry.");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @Test
    @DisplayName("should reject malformed final price override before billing writes")
    void shouldRejectMalformedFinalPriceOverride_beforeBillingWrites() throws Exception {
        request.setMethod("POST");
        request.addParameter("dispPrice+00100", "125.50");
        request.addParameter("dispPrice+00101", " ");
        request.addParameter("dispPrice+00102", "not-a-price");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        BillingBillingManager manager = new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class));
        bean.getBillItem().add(manager.new BillingItem("00100", "Office visit", "100.00", "100", 1));
        bean.getBillItem().add(manager.new BillingItem("00101", "Follow-up", "50.00", "50", 1));
        bean.getBillItem().add(manager.new BillingItem("00102", "Procedure", "75.00", "75", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Infinity", "NaN"})
    @DisplayName("should reject non-finite price override before billing writes")
    void shouldRejectNonFinitePriceOverride_beforeBillingWrites(String priceOverride) throws Exception {
        request.setMethod("POST");
        request.addParameter("dispPrice+00100", priceOverride);
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isNull();
            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @ParameterizedTest
    @CsvSource({"T,'',T,'','',''", "B,' ',T,,'',''", "T,61235,T,'',T,''", "'',61235,B,61236,'',B"})
    @DisplayName("should save the preselected referral type only when a practitioner number was entered")
    void shouldStoreNoReferralType_withoutAPractitionerNumber(String type1, String number1, String type2, String number2,
            String stored1, String stored2) throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        bean.setReferType1(type1);
        bean.setReferral1(number1);
        bean.setReferType2(type2);
        bean.setReferral2(number2);
        stageBill(bean);
        doAnswer(invocation -> {
            ReflectionTestUtils.setField((Billing) invocation.getArgument(0), "id", 456);
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
        ArgumentCaptor<Billingmaster> saved = ArgumentCaptor.forClass(Billingmaster.class);

        assertThat(saveAs("")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);

        verify(billingmasterDAO).save(saved.capture());
        assertThat(saved.getValue().getReferralFlag1()).isEqualTo(stored1);
        assertThat(saved.getValue().getReferralNo1()).isEqualTo(number1);
        assertThat(saved.getValue().getReferralFlag2()).isEqualTo(stored2);
    }

    @Test
    @DisplayName("should ignore blank price override when saving billing")
    void shouldIgnoreBlankPriceOverride_whenSavingBilling() throws Exception {
        request.setMethod("POST");
        request.addParameter("dispPrice+00100", " ");
        request.getSession().setAttribute("user", "100");
        BillingSessionBean bean = populatedBillingSessionBean("123");
        bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                .new BillingItem("00100", "Office visit", "100.00", "100", 1));
        stageBill(bean);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        doAnswer(invocation -> {
            Billing billing = invocation.getArgument(0);
            ReflectionTestUtils.setField(billing, "id", 456);
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
        doAnswer(invocation -> {
            Billingmaster master = invocation.getArgument(0);
            master.setBillingmasterNo(789);
            return null;
        }).when(billingmasterDAO).save(any(Billingmaster.class));

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);

            String result = newController(BillingSaveBillingController.class).save(request, response);

            assertThat(result).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
            assertThat(response.getStatus()).isEqualTo(200);
            verify(billingmasterDAO).save(any(Billing.class));
            verify(billingmasterDAO).save(any(Billingmaster.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "addAnother", "printReceipt"})
    @DisplayName("should throw security exception when user lacks billing write privilege")
    void shouldThrowSecurityException_whenUserLacksBillingWritePrivilege(String handler) {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(false);

            assertThatThrownBy(() -> DeclaredRights.check(newController(BillingSaveBillingController.class), handler, securityInfoManager, request))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseAnotherBill_whenMandatoryRuleListIsMissing(boolean missingTimeRules) throws Exception {
        stageSavableBill(1);
        reviewToken();
        var rules = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class);
        if (missingTimeRules) {
            when(rules.findTimeRules()).thenReturn(null);
        } else {
            when(rules.findAllConditionRules()).thenReturn(null);
        }

        assertThat(saveAs("Another Bill")).isNull();
        assertThat(response.getStatus()).isEqualTo(503);
        verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        assertThat(revisionOfNamedBill()).isEqualTo(request.getParameter(BcBillStaging.REVISION_PARAMETER));
    }

    @Test
    void shouldRefuseFinalSave_whenMandatoryRulesCannotBeRead() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "100");
        stageBill(populatedBillingSessionBean("123"));
        LoggedInInfo info=mock(LoggedInInfo.class);
        var rules=createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class);
        when(rules.findTimeRules()).thenThrow(new jakarta.persistence.PersistenceException("synthetic sensitive failure"));
        when(securityInfoManager.hasPrivilege(info, "_billing", "w", null)).thenReturn(true);
        try (MockedStatic<LoggedInInfo> login=mockStatic(LoggedInInfo.class)) {
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
            assertThat(newController(BillingSaveBillingController.class).save(request, response)).isNull();
            assertThat(response.getStatus()).isEqualTo(503);
            verifyNoInteractions(billingmasterDAO, appointmentDao, appointmentArchiveDao);
        }
    }

    private BillingSessionBean minimalBillingSessionBean(String apptNo) {
        BillingSessionBean bean = new BillingSessionBean();
        bean.setApptNo(apptNo);
        bean.setEncounter("E");
        bean.setBillingType("MSP");
        bean.setPaymentType("1");
        bean.setBillItem(new java.util.ArrayList<>());
        return bean;
    }

    @Test
    @DisplayName("should bill nothing again when the saved review is submitted a second time")
    void shouldBillNothingAgain_whenTheSavedReviewIsSubmittedASecondTime() throws Exception {
        stageSavableBill(1);
        reviewToken();

        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
        nextRequest();
        // Issue #7115: a double click or a reload of the saved page re-posts the same review.
        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);

        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        verify(billingmasterDAO, times(1)).save(any(Billingmaster.class));
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should reopen the same receipt when a saved receipt review is submitted again")
    void shouldReopenTheSameReceipt_whenASavedReceiptReviewIsSubmittedAgain() throws Exception {
        stageSavableBill(2);
        reviewToken();

        assertThat(saveAs("saveAndPrintReceipt")).isNull();
        String receipt = response.getRedirectedUrl();
        nextRequest();
        assertThat(saveAs("saveAndPrintReceipt")).isNull();

        assertThat(receipt).isEqualTo("/carlos/billing/CA/BC/billingViewReceipt?billing_no=456&billing_no=457");
        assertThat(response.getRedirectedUrl()).isEqualTo(receipt);
        verify(billingmasterDAO, times(2)).save(any(Billing.class));
    }

    @Test
    @DisplayName("Another Bill preserves a concurrent Continue and reports the committed save even on replay")
    void shouldKeepNewerDraft_whenContinueRunsDuringAnotherBill() throws Exception {
        stageSavableBill(1);
        reviewToken();
        MockHttpServletRequest edit = new MockHttpServletRequest();
        edit.setSession(request.getSession());
        edit.setParameter(BcBillStaging.KEY_PARAMETER, request.getParameter(BcBillStaging.KEY_PARAMETER));
        AtomicReference<String> draftRevision = new AtomicReference<>();
        doAnswer(invocation -> {
            BillingSessionBean draft = BcBillStaging.resume(edit);
            draft.setDx1("FAKE-401");
            BcBillStaging.save(edit, draft);
            draftRevision.set(BcBillStaging.revision(edit));
            ReflectionTestUtils.setField(invocation.getArgument(0, Billing.class), "id", 456);
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));

        assertThat(saveAs("Another Bill")).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(revisionOfNamedBill()).isEqualTo(draftRevision.get());
        assertThat(response.getContentAsString()).contains("Bill saved", "newer draft");
        nextRequest();
        assertThat(saveAs("Another Bill")).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(revisionOfNamedBill()).isEqualTo(draftRevision.get());
        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        assertThat(BcBillStaging.resume(edit).getDx1()).isEqualTo("FAKE-401");
    }

    @Test
    @DisplayName("should show the next bill form again when an Another Bill save is submitted again")
    void shouldShowTheNextBillForm_whenAnAnotherBillSaveIsSubmittedAgain() throws Exception {
        stageSavableBill(1);
        reviewToken();

        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);
        nextRequest();
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);

        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        // The bill stays open for the next one.
        assertThat(request.getAttribute(BcBillStaging.BEAN_ATTRIBUTE)).isNotNull();
    }

    @Test
    @DisplayName("should report the bill expired when an Another Bill save is repeated after the bill was dropped")
    void shouldReportTheBillExpired_whenAnAnotherBillRepeatFindsNoBill() throws Exception {
        stageSavableBill(1);
        reviewToken();
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);

        // The session dropped the open bill meanwhile (BcBillStaging's cap, or the user logged out).
        nextRequest();
        request.getSession().removeAttribute(BcBillStaging.class.getName() + ".bills");
        assertThat(saveAs("Another Bill")).isNull();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(billingmasterDAO, times(1)).save(any(Billing.class));
    }

    @Test
    @DisplayName("should store nothing and allow a retry when a later line fails")
    void shouldStoreNothingAndAllowARetry_whenALaterLineFails() throws Exception {
        stageSavableBill(2);
        reviewToken();
        AtomicInteger lines = new AtomicInteger();
        doAnswer(invocation -> {
            if (lines.incrementAndGet() == 2) {
                throw new IllegalStateException("synthetic failure storing the second claim line");
            }
            invocation.<Billingmaster>getArgument(0).setBillingmasterNo(780 + lines.get());
            return null;
        }).when(billingmasterDAO).save(any(Billingmaster.class));

        assertThatThrownBy(() -> saveAs("Save Bill")).isInstanceOf(IllegalStateException.class);

        // One transaction: the first line's writes roll back with the second's, nothing commits.
        assertThat(transactionManager.rollbacks).isEqualTo(1);
        assertThat(transactionManager.commits).isZero();
        // The bill is still open and its review can be submitted again.
        nextRequest();
        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a review posted without a token, billing nothing again")
    void shouldRefuseWithConflict_whenTheReviewIsPostedWithoutAToken() throws Exception {
        stageSavableBill(1);
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);

        // "Another Bill" keeps the bill open. Every review page issues a token, so a post without
        // one (with the bill's current revision, even) came from none and bills nothing.
        nextRequest();
        request.removeParameter(FormSubmissionGuard.PARAMETER);
        request.setParameter(BcBillStaging.REVISION_PARAMETER, revisionOfNamedBill());
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute(REFUSAL_MESSAGE_KEY)).isEqualTo("global.formSubmission.stale");
        verify(billingmasterDAO, times(1)).save(any(Billing.class));
    }

    @Test
    @DisplayName("should bill a bill once when two reviews of it are saved one after the other")
    void shouldRefuseWithConflict_whenAnotherReviewOfTheSameBillWasSaved() throws Exception {
        stageSavableBill(1);
        String firstReview = request.getParameter(FormSubmissionGuard.PARAMETER);
        // The same bill reviewed again (a second window, or the review reloaded): another token.
        reviewToken();
        String secondReview = request.getParameter(FormSubmissionGuard.PARAMETER);
        request.setParameter(FormSubmissionGuard.PARAMETER, firstReview);
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.BILLING_FORM_VIEW);

        nextRequest();
        request.setParameter(FormSubmissionGuard.PARAMETER, secondReview);
        assertThat(saveAs("Another Bill")).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute(REFUSAL_MESSAGE_KEY)).isEqualTo("global.formSubmission.stale");
        verify(billingmasterDAO, times(1)).save(any(Billing.class));
        assertThat(transactionManager.commits).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a second review's save while the first is still saving the bill")
    void shouldRefuseWithConflict_whileAnotherReviewIsSavingTheSameBill() throws Exception {
        stageSavableBill(1);
        // The first review's save has taken the bill and is still writing it.
        MockHttpServletRequest first = new MockHttpServletRequest();
        first.setSession(request.getSession());
        first.setParameters(request.getParameterMap());
        assertThat(BcBillStaging.beginSave(first, revisionOfNamedBill()).outcome())
                .isEqualTo(BcBillStaging.SaveStart.STARTED);
        reviewToken();

        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute(REFUSAL_MESSAGE_KEY)).isEqualTo("global.formSubmission.inProgress");
        verify(billingmasterDAO, never()).save(any(Billing.class));

        // The first save ended without billing (it failed): the second review may now save it, once.
        BcBillStaging.endSave(first);
        nextRequest();
        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);
        verify(billingmasterDAO, times(1)).save(any(Billing.class));
    }

    @Test
    @DisplayName("should refuse a review rendered before the bill last changed")
    void shouldRefuseWithConflict_whenTheBillChangedAfterTheReviewWasRendered() throws Exception {
        stageSavableBill(1);
        // Back to the bill form and Continue: the bill is stored again, perhaps with other codes.
        MockHttpServletRequest step = new MockHttpServletRequest();
        step.setSession(request.getSession());
        step.setParameter(BcBillStaging.KEY_PARAMETER, request.getParameter(BcBillStaging.KEY_PARAMETER));
        BcBillStaging.save(step, BcBillStaging.resume(step));

        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute(REFUSAL_MESSAGE_KEY)).isEqualTo("global.formSubmission.stale");
        verify(billingmasterDAO, never()).save(any(Billing.class));
    }

    @Test
    @DisplayName("should refuse with a conflict when the token was issued for another bill")
    void shouldRefuseWithConflict_whenTheTokenWasIssuedForAnotherBill() throws Exception {
        stageSavableBill(1);
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_SAVE, "AAAAAAAAAAAAAAAAAAAAAA"));

        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.REFUSED_VIEW);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(billingmasterDAO, never()).save(any(Billing.class));
    }

    @Test
    @DisplayName("should store invoice headers and claim lines only within the save's transaction")
    void shouldJoinTheCallersTransaction_forBillAndClaimLineWrites() throws Exception {
        for (Class<?> entity : List.of(Billing.class, Billingmaster.class)) {
            Method save = BillingmasterDAO.class.getMethod("save", entity);
            assertThat(save.getAnnotation(Transactional.class)).as(entity.getSimpleName()).isNotNull();
            assertThat(save.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
        }
        assertThat(Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingCreateBillingController.java")))
                .contains("request.setAttribute(\"formSubmissionToken\"")
                .contains("FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_SAVE, billKey)")
                .contains("request.setAttribute(\"billRevision\", BcBillStaging.revision(request))");
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingCreated.jsp")))
                .contains("name=\"carlosFormSubmission\" value=\"${carlos:forHtmlAttribute(formSubmissionToken)}\"")
                .contains("name=\"" + BcBillStaging.REVISION_PARAMETER
                        + "\" value=\"${carlos:forHtmlAttribute(billRevision)}\"")
                .contains("action=\"${pageContext.request.contextPath}/billing/CA/BC/SaveBilling\"")
                .contains("formaction=\"${pageContext.request.contextPath}/billing/CA/BC/SaveBillingAddAnother\"")
                .contains("formaction=\"${pageContext.request.contextPath}/billing/CA/BC/SaveBillingPrintReceipt\"");
    }

    /** Stages a WCB bill with {@code lines} service lines and no appointment, and numbers its saves. */
    private void stageSavableBill(int lines) {
        stageSavableBill(lines, populatedBillingSessionBean("0"));
    }

    private void stageSavableBill(int lines, BillingSessionBean bean) {
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.getSession().setAttribute("user", "100");
        for (int i = 0; i < lines; i++) {
            bean.getBillItem().add(new BillingBillingManager(gstSettingsService, mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class))
                    .new BillingItem("0010" + i, "Office visit", "100.00", "100", 1));
        }
        stageBill(bean);
        AtomicInteger invoices = new AtomicInteger(455);
        doAnswer(invocation -> {
            Billing saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", invoices.incrementAndGet());
            return null;
        }).when(billingmasterDAO).save(any(Billing.class));
    }

    /**
     * Renders a review of the bill the form names: its token and the bill's revision, as
     * {@code billingCreated.jsp} does.
     */
    private void reviewToken() {
        String key = request.getParameter(BcBillStaging.KEY_PARAMETER);
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_BC_SAVE, key));
        request.setParameter(BcBillStaging.REVISION_PARAMETER, revisionOfNamedBill());
    }

    /** The revision of the bill the form names, as its review page renders it. */
    private String revisionOfNamedBill() {
        // The page shows the revision of the copy its request was handed, as Continue hands it.
        MockHttpServletRequest page = new MockHttpServletRequest();
        page.setSession(request.getSession());
        page.setParameter(BcBillStaging.KEY_PARAMETER, request.getParameter(BcBillStaging.KEY_PARAMETER));
        BcBillStaging.resume(page);
        return BcBillStaging.revision(page);
    }

    /** A review whose bill is no longer open: saved, dropped, or its session lost. */
    private void reviewOfNoOpenBill() {
        request.setParameter(BcBillStaging.KEY_PARAMETER, "AAAAAAAAAAAAAAAAAAAAAA");
        reviewToken();
    }

    /** A repeat of the last request (same session and form), with a fresh response. */
    private void nextRequest() {
        MockHttpServletRequest repeat = new MockHttpServletRequest();
        repeat.setMethod(request.getMethod());
        repeat.setContextPath(request.getContextPath());
        repeat.setSession(request.getSession());
        repeat.setParameters(request.getParameterMap());
        request = repeat;
        response = new MockHttpServletResponse();
    }

    private String saveAs(String submit) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("100");
        try (MockedStatic<LoggedInInfo> loggedInInfoMock = mockStatic(LoggedInInfo.class);
             MockedConstruction<BillingHistoryDAO> ignored = mockConstruction(BillingHistoryDAO.class)) {
            loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                    .thenReturn(true);
            BillingSaveBillingController action = newController(BillingSaveBillingController.class);
            if ("Another Bill".equals(submit)) {
                return action.addAnother(request, response);
            }
            if ("saveAndPrintReceipt".equals(submit)) {
                return action.printReceipt(request, response);
            }
            return action.save(request, response);
        }
    }

    /**
     * Begins, commits and rolls back nothing, but runs Spring's transaction synchronization as a
     * real transaction manager does, so the review's claim learns whether the save committed.
     */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private int commits;
        private int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }

    private BillingSessionBean populatedBillingSessionBean(String apptNo) {
        BillingSessionBean bean = minimalBillingSessionBean(apptNo);
        bean.setEncounter("O");
        bean.setBillingType("WCB");
        bean.setPatientNo("22");
        bean.setPatientName("Test Patient");
        bean.setPatientFirstName("Test");
        bean.setPatientLastName("Patient");
        bean.setPatientDoB("1980-01-02");
        bean.setPatientPHN("1234567890");
        bean.setPatientSex("M");
        bean.setBillingProvider("200");
        bean.setApptProviderNo("201");
        bean.setBillingPracNo("PRAC");
        bean.setBillingGroupNo("GROUP");
        bean.setBillRegion("BC");
        bean.setVisitLocation("00");
        bean.setVisitType("O");
        bean.setServiceDate("2026-05-17");
        bean.setAdmissionDate("2026-05-17");
        bean.setGrandtotal("251.00");
        bean.setPaymentType("3");
        bean.setWcbId("77");
        bean.setCorrespondenceCode("C");
        bean.setDependent("00");
        bean.setAfterHours("0");
        bean.setSubmissionCode("0");
        bean.setService_to_date("");
        bean.setDx1("001");
        bean.setDx2("");
        bean.setDx3("");
        bean.setReferral1("");
        bean.setReferral2("");
        bean.setReferType1("");
        bean.setReferType2("");
        bean.setFacilityNum("");
        bean.setFacilitySubNum("");
        bean.setShortClaimNote("");
        bean.setMessageNotes("");
        bean.setMva_claim_code("");
        bean.setIcbc_claim_no("");
        bean.setBillItem(new java.util.ArrayList<>());
        return bean;
    }

    private static ServletOutputStream failingOutputStream(IOException failure) {
        return new ServletOutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw failure;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setWriteListener(WriteListener writeListener) {
                // Not used by synchronous unit tests.
            }
        };
    }

    /**
     * Opens {@code bill} the way the bill form's own request does, in this test's session, and
     * renders its review on the save request: its key, token and revision ({@link BcBillStaging}).
     */
    private void stageBill(BillingSessionBean bill) {
        MockHttpServletRequest opener = new MockHttpServletRequest();
        opener.setSession(request.getSession());
        request.setParameter(BcBillStaging.KEY_PARAMETER, BcBillStaging.open(opener, bill));
        reviewToken();
    }

    @ParameterizedTest
    @CsvSource({"BC,66,9012372173,66,''", "'',66,9012372173,66,''", "ON,AB,0000000000,00,9012372173AB"})
    void shouldSaveSeparatePatientFields_whenBillingNewbornOrOtherProvince(String province, String version,
            String phn, String dependent, String registration) throws Exception {
        Demographic patient = new Demographic();
        patient.setHin("9012372173");
        patient.setHcType(province);
        patient.setVer(version);
        BillingSessionBean bean = populatedBillingSessionBean("0");
        bean.setPatientHCType(province);
        bean.setPatientPHN(TeleplanClaimFields.patientNumber(patient, bean.getBillRegion()));
        bean.setDependent(TeleplanClaimFields.defaultDependent(patient, bean.getBillRegion()));
        stageSavableBill(1, bean);

        assertThat(saveAs("Save Bill")).isEqualTo(BillingSaveBillingController.SAVED_VIEW);

        var saved = ArgumentCaptor.forClass(Billingmaster.class);
        verify(billingmasterDAO).save(saved.capture());
        assertThat(saved.getValue().getPhn()).isEqualTo(phn);
        assertThat(saved.getValue().getDependentNum()).isEqualTo(dependent);
        assertThat(saved.getValue().getOinRegistrationNo()).isEqualTo(registration);
    }
}
