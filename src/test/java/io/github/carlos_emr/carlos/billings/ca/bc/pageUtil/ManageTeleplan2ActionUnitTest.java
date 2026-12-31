/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeImportService;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanLogOnException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanSequenceDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanService;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanUserPassDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.SortedMap;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("ManageTeleplan2Action method guard")
@Tag("unit")
@Tag("security")
class ManageTeleplan2ActionUnitTest extends CarlosUnitTestBase {

    /** What the Teleplan pages say when the log on to Teleplan fails before anything is asked of it. */
    private static final String CANNOT_REACH_TELEPLAN =
            "Failed to connect to Teleplan. Please try again or contact support.";

    private AutoCloseable mockitoCloseable;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private DemographicManager demographicManager;
    @Mock private LoggedInInfo loggedInInfo;
    @Mock private TeleplanAPI teleplanApi;
    @Mock private TeleplanResponse teleplanResponse;

    /** How many times the last {@link #sendAsClinicBillingAdmin} logged in to Teleplan. */
    private int teleplanLogins;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DemographicManager.class, demographicManager);
        request = new MockHttpServletRequest("GET", "/billing/CA/BC/ManageTeleplan");
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldImportOnlySelectedFees_whenCommittingTheTeleplanSchedule() throws Exception {
        var importer = createAndRegisterMock(BcFeeImportService.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.addParameter("method", "commitUpdateBillingCodes");
        assertThat(new ManageTeleplan2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(importer);

        String[] selected = {"0010015.00   FAKE description"};
        request.addParameter("codes", selected);
        assertThat(new ManageTeleplan2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(importer).importFees(selected);
    }

    @Test
    void shouldDispatchEligibilityPost_whenTeleplanResponseFileContainsDeniedDos() throws Exception {
        Path documentDir = Files.createTempDirectory("teleplan-docs");
        Path responseFile = Files.writeString(documentDir.resolve("elig-response.txt"),
                "claim <unsafe>\nELIG_ON_DOS: no\n");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        request.setMethod("POST");
        request.addParameter("method", "checkElig");
        request.addParameter("demographic", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);

        Demographic demographic = new Demographic();
        demographic.setHin("9735353315");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("02");
        when(demographicManager.getDemographic(loggedInInfo, "42")).thenReturn(demographic);
        when(teleplanResponse.getResult()).thenReturn("SUCCESS");
        when(teleplanResponse.isSuccess()).thenReturn(true);
        when(teleplanResponse.getRealFilename()).thenReturn(responseFile.getFileName().toString());
        when(teleplanResponse.getFile()).thenReturn(responseFile.toFile());
        when(teleplanResponse.toString()).thenReturn("teleplan response");
        when(teleplanApi.checkElig(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(),
                anyString(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(teleplanResponse);

        try (var _ = mockConstruction(
                TeleplanUserPassDAO.class,
                (mock, context) -> when(mock.getUsernamePassword()).thenReturn(new String[]{"u", "p"}));
             var _ = mockConstruction(
                     TeleplanService.class,
                     (mock, context) -> when(mock.getTeleplanAPI("u", "p")).thenReturn(teleplanApi))) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo("checkElig");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Allow")).isNull();
        } finally {
            if (previousDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            }
        }

        assertThat(request.getAttribute("Result")).isEqualTo("Failure");
        @SuppressWarnings("unchecked")
        List<String> msgLines = (List<String>) request.getAttribute("MsgsLines");
        assertThat(msgLines).containsExactly("claim <unsafe>", "ELIG_ON_DOS: no");
        assertThat(request.getAttribute("Msgs")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "setUserName",
            "updateBillingCodes",
            "updateteleplanICDCodesList",
            "updateExplanatoryCodesList",
            "commitUpdateBillingCodes",
            "getSequenceNumber",
            "setSequenceNumber",
            "sendFile",
            "remit",
            "setPass",
            "changePass",
            "checkElig"
    })
    @DisplayName("should reject GET when Teleplan method dispatch requested")
    void shouldRejectGet_whenTeleplanMethodDispatchRequested(String method) throws Exception {
        request.addParameter("method", method);

        try (MockedConstruction<TeleplanUserPassDAO> teleplanUserPassDao =
                     mockConstruction(TeleplanUserPassDAO.class)) {
            String result = new ManageTeleplan2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(teleplanUserPassDao.constructed()).isEmpty();
            verifyNoInteractions(securityInfoManager);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"unknown"})
    void shouldRenderManageTeleplan_whenNoWriteOrEligibilityDispatchIsRequested(String dispatch) throws Exception {
        if (dispatch != null) {
            request.addParameter("method", dispatch);
        }
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);

        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class)) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(userPassDao.constructed()).isEmpty();
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_billing", "r", null);
        }
    }

    @Test
    void shouldChangePassword_forTheConfiguredBillingSuperuser() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        when(teleplanResponse.isSuccess()).thenReturn(true);
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class,
                     (client, context) -> {
                         when(client.login("fake-user", "fake-old-password")).thenReturn(teleplanResponse);
                         when(client.changePassword(
                                 "fake-user", "fake-old-password", "fake-new-password", "fake-new-password"))
                                 .thenReturn(teleplanResponse);
                     })) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            assertThat(api.constructed()).hasSize(1);
            assertThat(userPassDao.constructed()).hasSize(1);
            verify(userPassDao.constructed().getFirst()).saveUpdatePasssword("fake-new-password");
        }
    }

    /**
     * A billing writer whose scope is its own practitioner number cannot send a batch whose claim file holds another
     * practitioner's claims: the refusal comes before Teleplan is contacted or the batch is marked sent.
     */
    @Test
    void shouldRefuseToSendABatch_whenItsClaimFileHoldsAnotherPractitionersClaims() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        scopeCallerToPractitioner("999998", "12345");
        var batch = mock(io.github.carlos_emr.carlos.billing.CA.model.BillActivity.class);
        when(batch.getOhipFilename()).thenReturn("H1201231_120000_001");
        when(batch.getTeleplanMspPractitioners()).thenReturn(List.of("54321"));
        when(createAndRegisterMock(io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao.class)
                .findCurrentByFilename("H1201231_120000_001")).thenReturn(List.of(batch));
        var legacyBatch = new io.github.carlos_emr.carlos.entities.Billactivity();
        legacyBatch.setOhipfilename("H1201231_120000_001");

        try (var _ =
                     mockConstruction(io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO.class,
                             (dao, context) -> when(dao.getBillactivityByID("7")).thenReturn(List.of(legacyBatch)));
             MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class);
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class)) {
            assertThatThrownBy(() -> postAs("999998", null, "sendFile", "42", "7"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            assertThat(userPassDao.constructed()).isEmpty();
            assertThat(service.constructed()).isEmpty();
            verifyNoInteractions(sender);
        }
    }

    /**
     * The same restricted writer sends a batch whose claim file holds only its own practitioner's claims: the file
     * under HOME_DIR goes to Teleplan, the batch is marked sent, and the page it returns to keeps the caller's scope.
     */
    @Test
    void shouldSendTheBatchAndMarkItSent_whenItsClaimFileHoldsOnlyTheCallersClaims(@TempDir Path homeDir)
            throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        scopeCallerToPractitioner("999998", "12345");
        var batch = mock(io.github.carlos_emr.carlos.billing.CA.model.BillActivity.class);
        when(batch.getOhipFilename()).thenReturn("H1201231_120000_001");
        when(batch.getTeleplanMspPractitioners()).thenReturn(List.of("12345"));
        when(createAndRegisterMock(io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao.class)
                .findCurrentByFilename("H1201231_120000_001")).thenReturn(List.of(batch));
        var legacyBatch = new io.github.carlos_emr.carlos.entities.Billactivity();
        legacyBatch.setOhipfilename("H1201231_120000_001");
        Files.writeString(homeDir.resolve("H1201231_120000_001"), "synthetic claim file");
        when(teleplanApi.putMSPFileForSend(any(File.class))).thenReturn(teleplanResponse);
        TeleplanBatchSendService sender = uploadingSender(TeleplanBatchSendService.Outcome.SENT);
        String previousHome = CarlosProperties.getInstance().getProperty("HOME_DIR");
        CarlosProperties.getInstance().setProperty("HOME_DIR", homeDir.toString());

        try (MockedConstruction<io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO> legacyDao =
                     mockConstruction(io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO.class,
                             (dao, context) -> when(dao.getBillactivityByID("7")).thenReturn(List.of(legacyBatch)));
             var _ = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (client, context) -> when(client.getTeleplanAPIForSend("fake-user", "fake-pass")).thenReturn(teleplanApi))) {
            assertThat(postAs("999998", null, "sendFile", "42", "7")).isEqualTo("submission");

            org.mockito.ArgumentCaptor<File> sent = org.mockito.ArgumentCaptor.forClass(File.class);
            verify(teleplanApi).putMSPFileForSend(sent.capture());
            assertThat(sent.getValue().toPath().toAbsolutePath().normalize())
                    .isEqualTo(homeDir.resolve("H1201231_120000_001").toAbsolutePath().normalize());
            verify(sender).sendOnce(eq(7), any(), any(), any());
            verify(legacyDao.constructed().getFirst(), never()).setStatusToSent(any());
            assertThat(request.getAttribute("error")).isNull();
            assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE))
                    .isEqualTo(Boolean.FALSE);
        } finally {
            if (previousHome == null) CarlosProperties.getInstance().remove("HOME_DIR");
            else CarlosProperties.getInstance().setProperty("HOME_DIR", previousHome);
        }
    }

    /**
     * The login to Teleplan happens after the claim commits, and sends no claims: when it fails the
     * page says nothing was sent. A clinic-wide billing administrator is not checked, and the page it returns to
     * offers All Providers.
     */
    @Test
    void shouldSayNothingWasSent_whenTheLoginToTeleplanFails(@TempDir Path homeDir) throws Exception {
        TeleplanBatchSendService sender = runningSender();

        assertThat(sendAsClinicBillingAdmin(homeDir, true, true)).isEqualTo("submission");

        assertThat(request.getAttribute("error")).isEqualTo("CARLOS could not log in to Teleplan, so nothing was "
                + "sent. The batch is still shown as not sent and can be sent again. If this keeps happening, check "
                + "the Teleplan user name and password set up in CARLOS.");
        assertThat(teleplanLogins).isEqualTo(1);
        verify(sender).sendOnce(eq(7), isNull(), any(), any());
        verify(teleplanApi, never()).putMSPFileForSend(any(File.class));
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.GENERATE_SCOPE_ATTRIBUTE))
                .isEqualTo(new io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator.Scope(
                        true, java.util.Set.of(), java.util.Set.of()));
    }

    /**
     * Teleplan is logged in to only once the file is claimed: a Send refused because another holds it never
     * waits on a login, so it cannot upload after the other's outcome turned out unknown.
     */
    @Test
    void shouldNotLogIn_whenTheSendIsRefusedBeforeItsUpload(@TempDir Path homeDir) throws Exception {
        answeringSender(new TeleplanBatchSendService.SendResult(
                TeleplanBatchSendService.Outcome.EARLIER_SEND_UNCONFIRMED, null));

        sendAsClinicBillingAdmin(homeDir);

        assertThat(request.getAttribute("error")).isEqualTo("CARLOS could not confirm an earlier upload of this "
                + "batch, so this Send sent nothing. Check with MSP whether those claims arrived. Only if they did "
                + "not, use Send again beside the batch below.");
        assertThat(teleplanLogins).isZero();
        verify(teleplanApi, never()).putMSPFileForSend(any(File.class));
    }

    /** Send again names the unconfirmed upload the page warned about; anything that is not a number names none. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NONE", value = {
            "1765000000123 | 1765000000123",
            "' 42 '        | 42",
            "abc           | NONE",
            "''            | NONE"
    })
    @DisplayName("should pass on the upload a Send again names")
    void shouldPassOnTheUpload_thatASendAgainNames(String posted, Long expected, @TempDir Path homeDir)
            throws Exception {
        TeleplanBatchSendService sender = uploadingSender(TeleplanBatchSendService.Outcome.SENT);
        request.addParameter("reconciledAttempt", posted);

        sendAsClinicBillingAdmin(homeDir);

        verify(sender).sendOnce(eq(7), eq(expected), any(), any());
    }

    /**
     * Issue #7011: every way a Send can end returns to the submission page and says what happened. A batch already
     * sent is not uploaded again; a failure after the upload started, or a commit that fails after Teleplan accepted
     * it, asks the user to check with MSP rather than send again; a failure before it says nothing was sent.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALREADY_SENT        | false | This batch has already been sent to Teleplan. It was not sent again.",
            "NOT_FOUND           | false | This batch could not be found. Nothing was sent to Teleplan.",
            "NOT_SENT            | true  | CARLOS could not reach Teleplan, so nothing was sent. The batch is still shown as not sent and can be sent again.",
            "OUTCOME_UNKNOWN     | true  | CARLOS could not confirm that Teleplan received this batch, so it is still shown as not sent. Check with MSP whether these claims arrived before sending the batch again, so they are not submitted twice.",
            "REFUSED_BY_TELEPLAN | true  | Teleplan did not accept this batch and gave no reason. It is still shown as not sent.",
            "UPLOAD_IN_PROGRESS  | false | Another Send of this batch, or of a batch sharing its claim file, is still under way, so this one sent nothing. Wait for it to finish, then open the Teleplan submission page again to see how it ended: the batch will show as sent; as not sent, with Send offered again, if that Send did not go through; or with a warning beside it, if CARLOS could not confirm that upload."
    })
    @DisplayName("should say what happened when a Send does not mark the batch sent")
    void shouldSayWhatHappened_whenSendDoesNotMarkTheBatchSent(TeleplanBatchSendService.Outcome outcome,
            boolean uploads, String message, @TempDir Path homeDir) throws Exception {
        TeleplanBatchSendService sender = uploads ? uploadingSender(outcome)
                : answeringSender(new TeleplanBatchSendService.SendResult(outcome, null));

        sendAsClinicBillingAdmin(homeDir);

        assertThat(request.getAttribute("error")).isEqualTo(message);
        verify(sender).sendOnce(eq(7), any(), any(), any());
        verify(teleplanApi, times(uploads ? 1 : 0)).putMSPFileForSend(any(File.class));
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE))
                .isEqualTo(Boolean.TRUE);
    }

    /** Teleplan's own reason for refusing a batch is shown as before. */
    @Test
    void shouldShowTeleplansReason_whenTeleplanRefusesTheBatch(@TempDir Path homeDir) throws Exception {
        answeringSender(new TeleplanBatchSendService.SendResult(
                TeleplanBatchSendService.Outcome.REFUSED_BY_TELEPLAN, "Invalid file: synthetic reason"));

        sendAsClinicBillingAdmin(homeDir);

        assertThat(request.getAttribute("error")).isEqualTo("Invalid file: synthetic reason");
    }

    /** Teleplan refusing the batch with a blank reason reads as a refusal with no reason, not as an empty error. */
    @Test
    void shouldSayTeleplanGaveNoReason_whenItsReasonIsBlank(@TempDir Path homeDir) throws Exception {
        answeringSender(new TeleplanBatchSendService.SendResult(
                TeleplanBatchSendService.Outcome.REFUSED_BY_TELEPLAN, " \t "));

        sendAsClinicBillingAdmin(homeDir);

        assertThat(request.getAttribute("error"))
                .isEqualTo("Teleplan did not accept this batch and gave no reason. It is still shown as not sent.");
    }

    /** With debug logging on, the end of a Send logs its outcome, and the page still reports a plain success. */
    @Test
    void shouldLogTheOutcome_whenDebugLoggingIsOn(@TempDir Path homeDir) throws Exception {
        answeringSender(new TeleplanBatchSendService.SendResult(TeleplanBatchSendService.Outcome.SENT, null));
        String logger = ManageTeleplan2Action.class.getName();
        org.apache.logging.log4j.Level previous = org.apache.logging.log4j.LogManager.getLogger(logger).getLevel();
        try (io.github.carlos_emr.carlos.test.logging.LogCapture capture =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(logger)) {
            org.apache.logging.log4j.core.config.Configurator.setLevel(logger, org.apache.logging.log4j.Level.DEBUG);

            assertThat(sendAsClinicBillingAdmin(homeDir)).isEqualTo("submission");

            assertThat(capture.messages()).contains("sendFile End SENT");
        } finally {
            org.apache.logging.log4j.core.config.Configurator.setLevel(logger, previous);
        }
        assertThat(request.getAttribute("error")).isNull();
    }

    /**
     * The send service throws when it cannot start: another Send of the batch holds it ({@code busy}), or anything
     * else, such as the database being unavailable ({@code broken}); either way nothing went to Teleplan, and only the
     * first is a reason to wait for another Send. Thrown after the upload started ({@code settling}), it comes from
     * settling the upload (the commit that marks the batch sent), so Teleplan may hold the claims and the user must
     * check before resending.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "busy     | Another Send of this batch, or of a batch sharing its claim file, is still under way, so this one sent nothing. Wait for it to finish, then open the Teleplan submission page again to see how it ended: the batch will show as sent; as not sent, with Send offered again, if that Send did not go through; or with a warning beside it, if CARLOS could not confirm that upload.",
            "broken   | CARLOS could not start sending this batch, so nothing was sent to Teleplan. The batch is still shown as not sent and can be sent again. If this keeps happening, ask your CARLOS administrator to check the server log.",
            "settling | CARLOS could not confirm that Teleplan received this batch, so it is still shown as not sent. Check with MSP whether these claims arrived before sending the batch again, so they are not submitted twice.",
            "recorded | CARLOS could not start sending this batch, so nothing was sent to Teleplan. The batch is still shown as not sent and can be sent again. If this keeps happening, ask your CARLOS administrator to check the server log."
    })
    @DisplayName("should tell the user whether anything may have been sent when the send fails")
    void shouldSayWhetherAnythingWasSent_whenTheSendServiceThrows(String failure, String message,
            @TempDir Path homeDir) throws Exception {
        boolean uploadStarted = "settling".equals(failure);
        // Whether the failed Send had committed its upload's records, and told the page its upload number.
        boolean recorded = uploadStarted || "recorded".equals(failure);
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        when(sender.sendOnce(eq(7), any(), any(), any())).thenAnswer(invocation -> {
            switch (failure) {
                case "busy" -> throw new TeleplanBatchSendService.BatchBusyException(
                        new jakarta.persistence.PessimisticLockException("synthetic lock held"));
                case "broken" -> throw new jakarta.persistence.PersistenceException("synthetic: database unavailable");
                case "recorded" -> {
                    // Records committed, then a failure before the upload started (removing them after a refused
                    // login, say): nothing went out.
                    invocation.<java.util.function.LongConsumer>getArgument(3).accept(42L);
                    throw new org.springframework.transaction.TransactionSystemException("synthetic commit failure");
                }
                default -> {
                    invocation.<java.util.function.LongConsumer>getArgument(3).accept(42L);
                    invocation.<TeleplanBatchSendService.BatchUpload>getArgument(2).upload();
                    throw new org.springframework.transaction.TransactionSystemException("synthetic commit failure");
                }
            }
        });

        assertThat(sendAsClinicBillingAdmin(homeDir)).isEqualTo("submission");

        assertThat(request.getAttribute("error")).isEqualTo(message);
        verify(teleplanApi, times(uploadStarted ? 1 : 0)).putMSPFileForSend(any(File.class));
        assertThat(teleplanLogins).isEqualTo(uploadStarted ? 1 : 0);
        // The send service records an upload before it starts; the page itself records nothing. Once the records were
        // committed, the page has the service settle that upload, and only it: marked ended once it may have gone
        // out, so the warning offers Send again at once, and removed when it never did.
        verify(sender).sendOnce(eq(7), any(), any(), any());
        verify(sender, times(recorded ? 1 : 0)).settleFailedSend(7, 42L, uploadStarted);
        org.mockito.Mockito.verifyNoMoreInteractions(sender);
    }

    /**
     * Marking the failed Send's upload ended can fail too (the database is down). The user is still told to check
     * with MSP; the page then shows the upload as under way until it is taken to have ended.
     */
    @Test
    void shouldStillAskTheUserToCheckWithMsp_whenTheUploadCannotBeMarkedEnded(@TempDir Path homeDir)
            throws Exception {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        when(sender.sendOnce(eq(7), any(), any(), any())).thenAnswer(invocation -> {
            invocation.<java.util.function.LongConsumer>getArgument(3).accept(42L);
            invocation.<TeleplanBatchSendService.BatchUpload>getArgument(2).upload();
            throw new org.springframework.transaction.TransactionSystemException("synthetic commit failure");
        });
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic"))
                .when(sender).settleFailedSend(7, 42L, true);

        assertThat(sendAsClinicBillingAdmin(homeDir)).isEqualTo("submission");

        assertThat(request.getAttribute("error")).isEqualTo("CARLOS could not confirm that Teleplan received this "
                + "batch, so it is still shown as not sent. Check with MSP whether these claims arrived before sending "
                + "the batch again, so they are not submitted twice.");
        verify(sender).settleFailedSend(7, 42L, true);
    }

    /**
     * A batch whose claim file cannot be read on the server is not sent. The upload would have failed on opening the
     * file, before anything went to Teleplan, and been reported as an upload of unknown outcome, asking the user to
     * check with MSP for claims that were never sent.
     */
    @Test
    void shouldSendNothingAndSaySo_whenTheBatchsClaimFileIsMissing(@TempDir Path homeDir) throws Exception {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);

        assertThat(sendAsClinicBillingAdmin(homeDir, false)).isEqualTo("submission");

        assertThat(request.getAttribute("error")).isEqualTo("The claim file for this batch could not be read on the "
                + "server, so nothing was sent to Teleplan. Ask your CARLOS administrator to check the file before "
                + "sending the batch again.");
        verifyNoInteractions(sender);
        verify(teleplanApi, never()).putMSPFileForSend(any(File.class));
    }

    /**
     * A claim file that is present but that CARLOS may not read is refused the same way as a missing one. The file
     * is a stub: a root-run test cannot make a real file unreadable, because root reads every file.
     */
    @Test
    void shouldSendNothingAndSaySo_whenTheBatchsClaimFileCannotBeRead(@TempDir Path homeDir) throws Exception {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        File unreadable = mock(File.class);
        when(unreadable.isFile()).thenReturn(true);
        when(unreadable.canRead()).thenReturn(false);

        try (MockedStatic<io.github.carlos_emr.carlos.utility.PathValidationUtils> paths = mockStatic(
                io.github.carlos_emr.carlos.utility.PathValidationUtils.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            paths.when(() -> io.github.carlos_emr.carlos.utility.PathValidationUtils.validatePath(
                    eq("H1201231_120000_001"), any(File.class))).thenReturn(unreadable);

            assertThat(sendAsClinicBillingAdmin(homeDir)).isEqualTo("submission");
        }

        assertThat(request.getAttribute("error")).isEqualTo("The claim file for this batch could not be read on the "
                + "server, so nothing was sent to Teleplan. Ask your CARLOS administrator to check the file before "
                + "sending the batch again.");
        verify(unreadable).canRead();
        verifyNoInteractions(sender);
        verify(teleplanApi, never()).putMSPFileForSend(any(File.class));
    }

    /** A missing or malformed batch id used to end on an error page; now nothing is sent and the page says so. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "99"})
    @DisplayName("should send nothing and say so when the batch cannot be found")
    void shouldSendNothing_whenTheBatchCannotBeFound(String id) throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class);
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);

        try (var _ =
                     mockConstruction(io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO.class,
                             (dao, context) -> when(dao.getBillactivityByID(anyString())).thenReturn(List.of()));
             MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class);
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class)) {
            assertThat(postAs("999998", null, "sendFile", "42", id)).isEqualTo("submission");

            assertThat(request.getAttribute("error"))
                    .isEqualTo("This batch could not be found. Nothing was sent to Teleplan.");
            assertThat(userPassDao.constructed()).isEmpty();
            assertThat(service.constructed()).isEmpty();
            verifyNoInteractions(sender);
        }
    }

    /** Registers a send service that runs the upload it is given once and then reports {@code outcome}. */
    private TeleplanBatchSendService uploadingSender(TeleplanBatchSendService.Outcome outcome) {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        when(sender.sendOnce(eq(7), any(), any(), any())).thenAnswer(invocation -> {
            invocation.<TeleplanBatchSendService.BatchUpload>getArgument(2).upload();
            return new TeleplanBatchSendService.SendResult(outcome, null);
        });
        return sender;
    }

    /**
     * Registers a send service that runs the upload it is given once and reports, as the real one does,
     * {@code NOT_SENT} when it says nothing reached Teleplan and {@code SENT} when it returns.
     */
    private TeleplanBatchSendService runningSender() {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        when(sender.sendOnce(eq(7), any(), any(), any())).thenAnswer(invocation -> {
            try {
                invocation.<TeleplanBatchSendService.BatchUpload>getArgument(2).upload();
            } catch (io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException _) {
                return new TeleplanBatchSendService.SendResult(TeleplanBatchSendService.Outcome.NOT_SENT, null);
            }
            return new TeleplanBatchSendService.SendResult(TeleplanBatchSendService.Outcome.SENT, null);
        });
        return sender;
    }

    /** Registers a send service that answers {@code result} without uploading anything. */
    private TeleplanBatchSendService answeringSender(TeleplanBatchSendService.SendResult result) {
        TeleplanBatchSendService sender = createAndRegisterMock(TeleplanBatchSendService.class);
        when(sender.sendOnce(eq(7), any(), any(), any())).thenReturn(result);
        return sender;
    }

    /** A clinic-wide billing administrator sends batch 7, whose claim file is under {@code homeDir}. */
    private String sendAsClinicBillingAdmin(Path homeDir) throws Exception {
        return sendAsClinicBillingAdmin(homeDir, true, false);
    }

    /** As {@link #sendAsClinicBillingAdmin(Path, boolean, boolean)}, with a login that succeeds. */
    private String sendAsClinicBillingAdmin(Path homeDir, boolean withClaimFile) throws Exception {
        return sendAsClinicBillingAdmin(homeDir, withClaimFile, false);
    }

    /**
     * A clinic-wide billing administrator sends batch 7; its claim file is written under {@code homeDir} only when
     * {@code withClaimFile} is set, and the login to Teleplan fails when {@code loginFails} is. Records in
     * {@link #teleplanLogins} how many times the action logged in.
     */
    private String sendAsClinicBillingAdmin(Path homeDir, boolean withClaimFile, boolean loginFails)
            throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class);
        var legacyBatch = new io.github.carlos_emr.carlos.entities.Billactivity();
        legacyBatch.setOhipfilename("H1201231_120000_001");
        if (withClaimFile) {
            Files.writeString(homeDir.resolve("H1201231_120000_001"), "synthetic claim file");
        }
        when(teleplanApi.putMSPFileForSend(any(File.class))).thenReturn(teleplanResponse);
        String previousHome = CarlosProperties.getInstance().getProperty("HOME_DIR");
        CarlosProperties.getInstance().setProperty("HOME_DIR", homeDir.toString());
        try (MockedConstruction<io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO> legacyDao =
                     mockConstruction(io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO.class,
                             (dao, context) -> when(dao.getBillactivityByID("7")).thenReturn(List.of(legacyBatch)));
             var _ = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class,
                     (client, context) -> {
                         if (loginFails) {
                             when(client.getTeleplanAPIForSend("fake-user", "fake-pass"))
                                     .thenThrow(new Exception("synthetic login refused"));
                         } else {
                             when(client.getTeleplanAPIForSend("fake-user", "fake-pass")).thenReturn(teleplanApi);
                         }
                     })) {
            String result = postAs("999998", null, "sendFile", "42", "7");
            verify(legacyDao.constructed().getFirst(), never()).setStatusToSent(any());
            teleplanLogins = service.constructed().size();
            return result;
        } finally {
            if (previousHome == null) CarlosProperties.getInstance().remove("HOME_DIR");
            else CarlosProperties.getInstance().setProperty("HOME_DIR", previousHome);
        }
    }

    /** Scopes the caller's billing to its own provider record holding {@code practitioner}, held by no one else. */
    private void scopeCallerToPractitioner(String providerNo, String practitioner) {
        var callerRecord = new io.github.carlos_emr.carlos.commn.model.ProviderData();
        callerRecord.set(providerNo);
        callerRecord.setOhipNo(practitioner);
        when(createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class)
                .findByProviderNo(providerNo)).thenReturn(callerRecord);
        var holder = new io.github.carlos_emr.carlos.commn.model.Provider();
        holder.setProviderNo(providerNo);
        when(createAndRegisterMock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class)
                .getBillableProvidersByOHIPNo(practitioner)).thenReturn(List.of(holder));
    }

    /** As {@link #postAs(String, String, String, String)}, naming the batch {@code id} a sendFile posts. */
    private String postAs(String providerNo, String superUser, String method, String num, String id) throws Exception {
        request.addParameter("id", id);
        return postAs(providerNo, superUser, method, num);
    }

    /** A login with billing read access posting one of the superuser writes, with BILLING_SUPERUSER set to {@code superUser}. */
    private String postAs(String providerNo, String superUser, String method) throws Exception {
        return postAs(providerNo, superUser, method, "42");
    }

    /** As {@link #postAs(String, String, String)}, with {@code num} as the posted sequence number. */
    private String postAs(String providerNo, String superUser, String method, String num) throws Exception {
        request.setMethod("POST");
        request.addParameter("method", method);
        request.addParameter("num", num);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(providerNo);
        String previous = CarlosProperties.getInstance().getProperty("BILLING_SUPERUSER");
        if (superUser == null) CarlosProperties.getInstance().remove("BILLING_SUPERUSER");
        else CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", superUser);
        try {
            return new ManageTeleplan2Action().execute();
        } finally {
            if (previous == null) CarlosProperties.getInstance().remove("BILLING_SUPERUSER");
            else CarlosProperties.getInstance().setProperty("BILLING_SUPERUSER", previous);
        }
    }

    /**
     * A Teleplan download whose reply carries no result (none came, the exchange failed once the request was sent, or
     * Teleplan redirected it, which is not followed) is reported on the Teleplan page instead of failing with an
     * error page. Each download asks for its own file (none for the remittance).
     */
    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "updateBillingCodes, 3",
            "updateteleplanICDCodesList, 2",
            "updateExplanatoryCodesList, 1",
            "remit, NONE"})
    @DisplayName("should say Teleplan did not answer when a download gets no reply")
    void shouldSayTeleplanDidNotAnswer_whenADownloadGetsNoReply(String method, String fileCode) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        var diagnosticCodes = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao.class);
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass")).thenReturn(teleplanApi))) {
            assertThat(postAs("999998", "999998", method)).isEqualTo(ActionSupport.SUCCESS);
        }

        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_TELEPLAN_ANSWER);
        if (fileCode == null) {
            verify(teleplanApi).getRemittance(true);
        } else {
            verify(teleplanApi).getAsciiFile(fileCode);
        }
        verifyNoInteractions(diagnosticCodes);
    }

    /**
     * The other side of the check above: a download Teleplan answers goes on to the reply, as before the check was
     * added. Each reply here is an empty synthetic file in a temporary DOCUMENT_DIR, so the code, diagnostic and
     * explanatory lists add nothing; the remittance names the reply's file. Only the download's own file is answered,
     * so one that asked for another file would read as unanswered.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "NONE", value = {
            "updateBillingCodes, 3, codelist",
            "updateteleplanICDCodesList, 2, success",
            "updateExplanatoryCodesList, 1, success",
            "remit, NONE, remit"})
    @DisplayName("should go on to Teleplan's reply when a download is answered")
    void shouldGoOnToTheReply_whenADownloadIsAnswered(String method, String fileCode, String result,
            @TempDir Path documents) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        var diagnosticCodes = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao.class);
        TeleplanResponse reply = mock(TeleplanResponse.class);
        when(reply.isSuccess()).thenReturn(true);
        when(reply.getFile()).thenReturn(Files.createFile(documents.resolve("teleplan-synthetic-download")).toFile());
        when(reply.getRealFilename()).thenReturn("teleplan-synthetic-download");
        if (fileCode == null) {
            when(teleplanApi.getRemittance(true)).thenReturn(reply);
        } else {
            when(teleplanApi.getAsciiFile(fileCode)).thenReturn(reply);
        }
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousErrorCodes = CarlosProperties.getInstance().getProperty("msp_error_codes");
        // The explanatory codes are saved to DOCUMENT_DIR unless msp_error_codes names a file.
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documents.toString());
        CarlosProperties.getInstance().remove("msp_error_codes");
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass")).thenReturn(teleplanApi))) {
            assertThat(postAs("999998", "999998", method)).isEqualTo(result);
        } finally {
            if (previousDocumentDir == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
            if (previousErrorCodes != null) CarlosProperties.getInstance().setProperty("msp_error_codes", previousErrorCodes);
        }

        assertThat(request.getAttribute("error")).isNotEqualTo(ManageTeleplan2Action.NO_TELEPLAN_ANSWER);
        if (fileCode == null) {
            assertThat(request.getAttribute("filename")).isEqualTo("teleplan-synthetic-download");
        } else {
            verify(teleplanApi).getAsciiFile(fileCode);
            verify(reply).getFile();
        }
        verify(diagnosticCodes, never()).persist(any());
    }

    /**
     * MSP's report prints a text in lines of 40 columns and cuts it there, inside a word too, so a blank at the cut is
     * the last column of one line or the first of the next. The texts are put together again as MSP wrote them, saved,
     * and shown as the result of the update.
     */
    @ParameterizedTest(name = "blanks kept at the end of a line: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should save and show the explanatory codes as MSP wrote them")
    void shouldSaveAndShowTheExplanatoryCodes_forTextsThatRunOverSeveralLines(boolean blanksKept,
            @TempDir Path documents) throws Exception {
        SortedMap<String, String> codes = new TreeMap<>(Map.of(
                "*Z", "FAKE SHORT TEXT.",
                "ZA", "FAKE CLAIM REFUSED BECAUSE THE PATIENT PERMANENTLY MOVED OUT OF THE PROVINCE.",
                "ZB", "FAKE CLAIM REFUSED. THIS PATIENT HAS NOT BEEN SEEN ON THE DATE OF SERVICE.",
                "ZC", "FAKE CLAIMS HELD. PATIENT IS REGISTERED IN ANOTHER PROVINCE. PLEASE RESUBMIT AND ADD A NOTE."));
        Path stored = Files.createFile(documents.resolve("msp-codes.properties"));

        updateExplanatoryCodes(explanatoryCodeReport(codes, blanksKept), documents, stored);

        Properties saved = new Properties();
        try (var in = Files.newInputStream(stored)) {
            saved.load(in);
        }
        assertThat(saved).containsExactlyInAnyOrderEntriesOf(codes);
        assertThat(request.getAttribute("error")).isNull();
        assertThat(request.getAttribute("message")).isEqualTo("""
                The explanatory codes were updated. CARLOS now has these codes:
                *Z -- FAKE SHORT TEXT.
                ZA -- FAKE CLAIM REFUSED BECAUSE THE PATIENT PERMANENTLY MOVED OUT OF THE PROVINCE.
                ZB -- FAKE CLAIM REFUSED. THIS PATIENT HAS NOT BEEN SEEN ON THE DATE OF SERVICE.
                ZC -- FAKE CLAIMS HELD. PATIENT IS REGISTERED IN ANOTHER PROVINCE. PLEASE RESUBMIT AND ADD A NOTE.""");
    }

    @Test
    @DisplayName("should say that nothing changed when Teleplan's file holds no explanatory codes")
    void shouldSayNothingChanged_whenTheFileHoldsNoExplanatoryCodes(@TempDir Path documents) throws Exception {
        Path stored = Files.writeString(documents.resolve("msp-codes.properties"), "ZA=FAKE SHORT TEXT.");

        updateExplanatoryCodes(List.of("FAKE REPORT", TRAILER), documents, stored);

        assertThat(request.getAttribute("message")).isNull();
        assertThat(request.getAttribute("error"))
                .isEqualTo("Teleplan's file held no explanatory codes. Nothing was changed in CARLOS.");
        assertThat(stored).hasContent("ZA=FAKE SHORT TEXT.");
    }

    /** A directory stands where the codes are stored, so they cannot be written. */
    @Test
    @DisplayName("should not report an update of the explanatory codes that was not saved")
    void shouldNotReportAnUpdate_whenTheExplanatoryCodesCannotBeSaved(@TempDir Path documents) throws Exception {
        Path stored = Files.createDirectory(documents.resolve("msp-codes.properties"));

        updateExplanatoryCodes(explanatoryCodeReport(new TreeMap<>(Map.of("ZA", "FAKE SHORT TEXT.")), false),
                documents, stored);

        assertThat(request.getAttribute("message")).isNull();
        assertThat(request.getAttribute("error"))
                .isEqualTo("The explanatory codes could not be saved in CARLOS. Please contact support.");
    }

    private static final String TRAILER = "#TID=001;Result=SUCCESS;Filename=FAKE.txt;Msgs=;";

    /** Presses Update Explanatory Codes with Teleplan answering {@code report}; the clinic keeps its codes in {@code stored}. */
    private void updateExplanatoryCodes(List<String> report, Path documents, Path stored) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        Path file = Files.write(documents.resolve("teleplan-synthetic-download"), report);
        TeleplanResponse reply = teleplanReply("SUCCESS", file.getFileName().toString(), "");
        when(reply.getFile()).thenReturn(file.toFile());
        when(teleplanApi.getAsciiFile("1")).thenReturn(reply);
        CarlosProperties properties = CarlosProperties.getInstance();
        String previousDocumentDir = properties.getProperty("DOCUMENT_DIR");
        String previousErrorCodes = properties.getProperty("msp_error_codes");
        properties.setProperty("DOCUMENT_DIR", documents.toString());
        properties.setProperty("msp_error_codes", stored.toString());
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass")).thenReturn(teleplanApi))) {
            assertThat(postAs("999998", "999998", "updateExplanatoryCodesList")).isEqualTo(ActionSupport.SUCCESS);
        } finally {
            if (previousDocumentDir == null) properties.remove("DOCUMENT_DIR");
            else properties.setProperty("DOCUMENT_DIR", previousDocumentDir);
            if (previousErrorCodes == null) properties.remove("msp_error_codes");
            else properties.setProperty("msp_error_codes", previousErrorCodes);
        }
    }

    /** A made-up report: the code, two blanks, and the text in lines of 40 columns below each other. */
    private static List<String> explanatoryCodeReport(SortedMap<String, String> codes, boolean blanksKept) {
        List<String> report = new ArrayList<>(List.of("FAKE REPORT", "", " CODE TEXT", " ---- ----"));
        codes.forEach((code, text) -> {
            for (int from = 0; from < text.length(); from += 40) {
                String piece = text.substring(from, Math.min(from + 40, text.length()));
                String line = (from == 0 ? " " + code + "  " : "     ") + piece;
                report.add(blanksKept ? "%-80s".formatted(line) : line.stripTrailing());
            }
            report.add("");
        });
        report.add(TRAILER);
        return report;
    }

    /**
     * Teleplan answered, but refused the download or named no file. Teleplan's own message is shown on the Teleplan
     * page, or a fixed text when it gave none, and nothing is read or stored.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "updateBillingCodes         | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
            "updateteleplanICDCodesList | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
            "updateExplanatoryCodesList | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
            "remit                      | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
            "updateBillingCodes         | SUCCESS | ''                         | Teleplan sent no file and gave no reason. Nothing was changed in CARLOS.",
            "remit                      | FAILURE | ' '                        | Teleplan sent no file and gave no reason. Nothing was changed in CARLOS.",
            "remit                      | SUCCESS | NO SYNTHETIC REMITTANCE    | NO SYNTHETIC REMITTANCE"
    })
    @DisplayName("should show Teleplan's reason when it sends no file")
    void shouldShowTeleplansReason_whenItSendsNoFile(String method, String result, String reason, String shown)
            throws Exception {
        assertThat(askTeleplan(method, teleplanReply("SUCCESS", null, ""), teleplanReply(result, null, reason)))
                .isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("error")).isEqualTo(shown);
    }

    /** A refusal that names a file is a refusal all the same. */
    @Test
    @DisplayName("should not import a file that comes with a refusal")
    void shouldNotGoOnToTheImport_whenARefusalNamesAFile() throws Exception {
        assertThat(askTeleplan("remit", teleplanReply("SUCCESS", null, ""),
                teleplanReply("FAILURE", "teleplan-synthetic-download", "SYNTHETIC REFUSAL"))).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("error")).isEqualTo("SYNTHETIC REFUSAL");
        assertThat(request.getAttribute("filename")).isNull();
    }

    /**
     * Teleplan refused the log on, so nothing was asked of it. Its reason is shown on the Teleplan page; an expired
     * password gets a text that says what to do, because Teleplan answers nothing until it is changed.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "updateBillingCodes         | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
            "updateteleplanICDCodesList | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
            "updateExplanatoryCodesList | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
            "remit                      | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
            "getSequenceNumber          | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
            "updateBillingCodes         | FAILURE          | ''                       | CARLOS could not log on to Teleplan. Check the Teleplan user name and password stored in CARLOS.",
            "updateExplanatoryCodesList | EXPIRED.PASSWORD | SYNTHETIC EXPIRY         | The Teleplan password has expired. The person who looks after the Teleplan account in CARLOS has to change it on this page, under \"Change Teleplan Password\", before Teleplan can be used again.",
            "remit                      | EXPIRED.PASSWORD | ''                       | The Teleplan password has expired. The person who looks after the Teleplan account in CARLOS has to change it on this page, under \"Change Teleplan Password\", before Teleplan can be used again."
    })
    @DisplayName("should show why Teleplan refused the log on")
    void shouldShowWhyTheLogOnWasRefused_whenTeleplanRefusesIt(String method, String result, String reason,
            String shown) throws Exception {
        assertThat(askTeleplan(method, teleplanReply(result, null, reason), null)).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("error")).isEqualTo(shown);
    }

    /** A code-list download whose log on Teleplan does not answer is reported on the Teleplan page. */
    @ParameterizedTest
    @ValueSource(strings = {"updateBillingCodes", "updateteleplanICDCodesList", "updateExplanatoryCodesList"})
    @DisplayName("should say Teleplan cannot be reached when it does not answer the log on of a code list download")
    void shouldSayTeleplanCannotBeReached_whenTheLogOnOfACodeListGetsNoReply(String method) throws Exception {
        assertThat(askTeleplan(method, null, null)).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute("error")).isEqualTo(CANNOT_REACH_TELEPLAN);
    }

    /**
     * Posts {@code method} as a billing administrator to a Teleplan that answers the log on with {@code logOn} and a
     * download with {@code reply}. A log on that is not a success must be the last thing asked of Teleplan.
     */
    private String askTeleplan(String method, TeleplanResponse logOn, TeleplanResponse reply) throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        String previousDataCenter = CarlosProperties.getInstance().getProperty("dataCenterId");
        CarlosProperties.getInstance().setProperty("dataCenterId", "T0000");
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class, (client, context) -> {
                 when(client.login("fake-user", "fake-pass")).thenReturn(logOn);
                 when(client.getAsciiFile(anyString())).thenReturn(reply);
                 when(client.getRemittance(true)).thenReturn(reply);
             })) {
            String page = postAs("999998", "999998", method);
            if (logOn == null || !logOn.isSuccess()) {
                verify(api.constructed().getFirst()).login("fake-user", "fake-pass");
                verifyNoMoreInteractions(api.constructed().getFirst());
            }
            return page;
        } finally {
            if (previousDataCenter == null) CarlosProperties.getInstance().remove("dataCenterId");
            else CarlosProperties.getInstance().setProperty("dataCenterId", previousDataCenter);
        }
    }

    /** A reply of Teleplan's with the fields its trailer carries; without a file name there is no file to open. */
    private static TeleplanResponse teleplanReply(String result, String filename, String messages) {
        TeleplanResponse reply = mock(TeleplanResponse.class);
        when(reply.getResult()).thenReturn(result);
        when(reply.isSuccess()).thenReturn("SUCCESS".equals(result));
        when(reply.isFailure()).thenReturn("FAILURE".equals(result));
        when(reply.getMsgs()).thenReturn(messages);
        when(reply.getRealFilename()).thenReturn(filename);
        if (filename == null) {
            when(reply.getFile()).thenThrow(new SecurityException("synthetic: no file name"));
        }
        return reply;
    }

    /** An eligibility check whose reply carries no result is reported on the eligibility page. */
    @Test
    void shouldSayTeleplanDidNotAnswer_whenAnEligibilityCheckGetsNoReply() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "checkElig");
        request.addParameter("demographic", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        Demographic demographic = new Demographic();
        demographic.setHin("9735353315");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("01");
        demographic.setDateOfBirth("02");
        when(demographicManager.getDemographic(loggedInInfo, "42")).thenReturn(demographic);

        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass")).thenReturn(teleplanApi))) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo("checkElig");
        }

        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_TELEPLAN_ANSWER);
        assertThat(request.getAttribute("Result")).isNull();
    }

    /**
     * A password change whose reply carries no result keeps the stored password: Teleplan may or may not have changed
     * it, and the page says so.
     */
    @Test
    void shouldKeepTheStoredPassword_whenTeleplanDoesNotConfirmThePasswordChange() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        TeleplanResponse loginOk = mock(TeleplanResponse.class);
        when(loginOk.isSuccess()).thenReturn(true);
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class,
                     (client, context) -> when(client.login("fake-user", "fake-old-password")).thenReturn(loginOk))) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            verify(api.constructed().getFirst())
                    .changePassword("fake-user", "fake-old-password", "fake-new-password", "fake-new-password");
            verify(userPassDao.constructed().getFirst(), never()).saveUpdatePasssword(anyString());
        }

        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_PASSWORD_CHANGE_ANSWER);
    }

    /**
     * A download whose log on Teleplan refuses or does not answer is reported on the Teleplan page instead of failing
     * with an error page, and nothing is asked of Teleplan or stored.
     */
    @ParameterizedTest
    @ValueSource(strings = {"remit", "getSequenceNumber"})
    @DisplayName("should say Teleplan cannot be reached when a download cannot log on")
    void shouldSayTeleplanCannotBeReached_whenADownloadCannotLogOn(String method) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        String previousDataCenter = CarlosProperties.getInstance().getProperty("dataCenterId");
        CarlosProperties.getInstance().setProperty("dataCenterId", "T0000");
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class,
                     (teleplan, context) -> when(teleplan.getTeleplanAPI("fake-user", "fake-pass"))
                             .thenThrow(new TeleplanLogOnException("synthetic log on refusal")));
             MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class)) {
            assertThat(postAs("999998", "999998", method)).isEqualTo(ActionSupport.SUCCESS);
            verify(service.constructed().getFirst(), never()).getSequenceNumber(any(), anyString());
            assertThat(sequenceDao.constructed()).isEmpty();
        } finally {
            if (previousDataCenter == null) CarlosProperties.getInstance().remove("dataCenterId");
            else CarlosProperties.getInstance().setProperty("dataCenterId", previousDataCenter);
        }

        assertThat(request.getAttribute("error")).isEqualTo(CANNOT_REACH_TELEPLAN);
        verifyNoInteractions(teleplanApi);
    }

    /** An eligibility check whose log on fails is reported on the eligibility page, with no result. */
    @Test
    @DisplayName("should say Teleplan cannot be reached when an eligibility check cannot log on")
    void shouldSayTeleplanCannotBeReached_whenAnEligibilityCheckCannotLogOn() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "checkElig");
        request.addParameter("demographic", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        when(demographicManager.getDemographic(loggedInInfo, "42")).thenReturn(new Demographic());

        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass"))
                             .thenThrow(new TeleplanLogOnException("synthetic log on refusal")))) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo("checkElig");
        }

        assertThat(request.getAttribute("error")).isEqualTo(CANNOT_REACH_TELEPLAN);
        assertThat(request.getAttribute("Result")).isNull();
        verifyNoInteractions(teleplanApi);
    }

    @Test
    @DisplayName("should surface Teleplan refusal message when eligibility log on is refused")
    void shouldSurfaceTeleplanLogOnRefusal_whenCheckEligLogOnIsRefused() throws Exception {
        request.setMethod("POST");
        request.addParameter("method", "checkElig");
        request.addParameter("demographic", "42");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        when(demographicManager.getDemographic(loggedInInfo, "42")).thenReturn(new Demographic());

        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (service, context) -> when(service.getTeleplanAPI("fake-user", "fake-pass"))
                             .thenThrow(new TeleplanLogOnException("FAILURE", "Synthetic bad Teleplan password")))) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo("checkElig");
        }

        assertThat(request.getAttribute("error")).isEqualTo("Synthetic bad Teleplan password");
        assertThat(request.getAttribute("Result")).isNull();
    }

    @Test
    @DisplayName("should surface Teleplan refusal message when sendFile log on is refused")
    void shouldSurfaceTeleplanLogOnRefusal_whenSendFileLogOnIsRefused(@TempDir Path homeDir) throws Exception {
        runningSender();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("w"), nullable(String.class)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class);
        var legacyBatch = new io.github.carlos_emr.carlos.entities.Billactivity();
        legacyBatch.setOhipfilename("H1201231_120000_001");
        Files.writeString(homeDir.resolve("H1201231_120000_001"), "synthetic claim file");
        String previousHome = CarlosProperties.getInstance().getProperty("HOME_DIR");
        CarlosProperties.getInstance().setProperty("HOME_DIR", homeDir.toString());
        try (var _ = mockConstruction(io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO.class,
                     (dao, context) -> when(dao.getBillactivityByID("7")).thenReturn(List.of(legacyBatch)));
             var _ = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             var _ = mockConstruction(TeleplanService.class,
                     (client, context) -> when(client.getTeleplanAPIForSend("fake-user", "fake-pass"))
                             .thenThrow(new TeleplanLogOnException("FAILURE", "Synthetic Teleplan send refusal")))) {
            assertThat(postAs("999998", null, "sendFile", "42", "7")).isEqualTo("submission");
        } finally {
            if (previousHome == null) CarlosProperties.getInstance().remove("HOME_DIR");
            else CarlosProperties.getInstance().setProperty("HOME_DIR", previousHome);
        }

        assertThat(request.getAttribute("error")).isEqualTo("Synthetic Teleplan send refusal");
    }

    /** A password change whose log on fails asks Teleplan for no change and keeps the stored password. */
    @Test
    @DisplayName("should keep the stored password when Teleplan cannot be reached for a password change")
    void shouldKeepTheStoredPassword_whenTeleplanCannotBeReachedForAPasswordChange() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class,
                     (client, context) -> when(client.login("fake-user", "fake-old-password"))
                             .thenThrow(new IllegalStateException("synthetic connection failure")))) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            verify(api.constructed().getFirst(), never())
                    .changePassword(anyString(), anyString(), anyString(), anyString());
            verify(userPassDao.constructed().getFirst(), never()).saveUpdatePasssword(anyString());
        }

        assertThat(request.getAttribute("error")).isEqualTo(CANNOT_REACH_TELEPLAN);
    }

    @Test
    @DisplayName("should stop before changePassword when login returns null")
    void shouldStopBeforeChangePassword_whenLoginReturnsNull() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class)) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            verify(api.constructed().getFirst(), never())
                    .changePassword(anyString(), anyString(), anyString(), anyString());
            verify(userPassDao.constructed().getFirst(), never()).saveUpdatePasssword(anyString());
        }

        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_TELEPLAN_ANSWER);
    }

    /** A password change whose two new passwords differ goes no further: Teleplan is not contacted. */
    @Test
    @DisplayName("should contact Teleplan for nothing when the new passwords differ")
    void shouldContactTeleplanForNothing_whenTheNewPasswordsDiffer() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-other-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class);
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class)) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            assertThat(api.constructed()).isEmpty();
            assertThat(userPassDao.constructed()).isEmpty();
        }
        assertThat(request.getAttribute("error"))
                .isEqualTo("The two new passwords are not the same. The password was not changed.");
    }

    /** A box left empty must not erase the stored user name or password; both are needed to log on to Teleplan. */
    @ParameterizedTest
    @CsvSource(nullValues = "MISSING", value = {
            "setUserName, user, fake-user,    pass,     ''",
            "setUserName, user, fake-user,    pass,     '  '",
            "setUserName, user, fake-user,    pass,     MISSING",
            "setUserName, user, '',           pass,     fake-pass",
            "setUserName, user, MISSING,      pass,     fake-pass",
            "setPass,     newpass, '',        confpass, MISSING",
            "setPass,     newpass, '  ',      confpass, MISSING",
            "setPass,     newpass, MISSING,   confpass, MISSING",
            "changePass,  newpass, '',        confpass, ''",
            "changePass,  newpass, '  ',      confpass, '  '",
            "changePass,  newpass, MISSING,   confpass, MISSING"
    })
    @DisplayName("should keep the stored log on when a box was left empty")
    void shouldKeepTheStoredLogOn_whenABoxWasLeftEmpty(String method, String first, String firstValue, String second,
            String secondValue) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        if (firstValue != null) request.addParameter(first, firstValue);
        if (secondValue != null) request.addParameter(second, secondValue);
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class);
             MockedConstruction<TeleplanAPI> api = mockConstruction(TeleplanAPI.class)) {
            assertThat(postAs("999998", "999998", method)).isEqualTo(ActionSupport.SUCCESS);
            assertThat(api.constructed()).isEmpty();
            assertThat(userPassDao.constructed()).isEmpty();
        }
        assertThat(request.getAttribute("error")).isEqualTo(method.equals("setUserName")
                ? "Enter both the Teleplan user name and the password. Nothing was saved."
                : "Enter the new Teleplan password. Nothing was saved.");
        assertThat(request.getAttribute("message")).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "setUserName | The Teleplan user name and password were saved in CARLOS.",
            "setPass     | The Teleplan password was saved in CARLOS. It was not changed at Teleplan.",
            "changePass  | The Teleplan password was changed at Teleplan and saved in CARLOS."
    })
    @DisplayName("should confirm that the Teleplan log on was saved")
    void shouldConfirmTheSave_whenTheTeleplanLogOnWasStored(String method, String confirmation) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        when(teleplanResponse.isSuccess()).thenReturn(true);
        request.addParameter("user", "fake-new-user");
        request.addParameter("pass", "fake-new-password");
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             var _ = mockConstruction(TeleplanAPI.class, (client, context) -> {
                 when(client.login("fake-user", "fake-old-password")).thenReturn(teleplanResponse);
                 when(client.changePassword(
                         "fake-user", "fake-old-password", "fake-new-password", "fake-new-password")).thenReturn(teleplanResponse);
             })) {
            assertThat(postAs("999998", "999998", method)).isEqualTo(ActionSupport.SUCCESS);
            verify(userPassDao.constructed().getFirst()).saveUpdatePasssword("fake-new-password");
            verify(userPassDao.constructed().getFirst(), times(method.equals("setUserName") ? 1 : 0))
                    .saveUpdateUsername("fake-new-user");
        }
        assertThat(request.getAttribute("message")).isEqualTo(confirmation);
        assertThat(request.getAttribute("error")).isNull();
    }

    /** A password change Teleplan refuses shows Teleplan's own reason and keeps the stored password. */
    @Test
    @DisplayName("should show Teleplan's reason when Teleplan refuses the password change")
    void shouldShowTeleplansReason_whenTeleplanRefusesThePasswordChange() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        TeleplanResponse loginOk = mock(TeleplanResponse.class);
        when(loginOk.isSuccess()).thenReturn(true);
        when(teleplanResponse.isSuccess()).thenReturn(false);
        when(teleplanResponse.getMsgs()).thenReturn("Synthetic refusal: the new password was used before");
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             var _ = mockConstruction(TeleplanAPI.class,
                     (client, context) -> {
                         when(client.login("fake-user", "fake-old-password")).thenReturn(loginOk);
                         when(client.changePassword(
                                 "fake-user", "fake-old-password", "fake-new-password", "fake-new-password"))
                                 .thenReturn(teleplanResponse);
                     })) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            verify(userPassDao.constructed().getFirst(), never()).saveUpdatePasssword(anyString());
        }

        assertThat(request.getAttribute("error")).isEqualTo("Synthetic refusal: the new password was used before");
    }

    @Test
    @DisplayName("should show fallback message when Teleplan refuses password change without a message")
    void shouldShowFallbackMessage_whenTeleplanRefusesPasswordChangeWithoutReason() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        TeleplanResponse loginExpired = mock(TeleplanResponse.class);
        when(loginExpired.isSuccess()).thenReturn(false);
        when(loginExpired.getResult()).thenReturn("EXPIRED.PASSWORD");
        when(teleplanResponse.isSuccess()).thenReturn(false);
        when(teleplanResponse.getMsgs()).thenReturn("   ");
        request.addParameter("newpass", "fake-new-password");
        request.addParameter("confpass", "fake-new-password");
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class,
                     (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-old-password"}));
             var _ = mockConstruction(TeleplanAPI.class,
                     (client, context) -> {
                         when(client.login("fake-user", "fake-old-password")).thenReturn(loginExpired);
                         when(client.changePassword(
                                 "fake-user", "fake-old-password", "fake-new-password", "fake-new-password"))
                                 .thenReturn(teleplanResponse);
                     })) {
            assertThat(postAs("999998", "999998", "changePass")).isEqualTo(ActionSupport.SUCCESS);
            verify(userPassDao.constructed().getFirst(), never()).saveUpdatePasssword(anyString());
        }

        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.PASSWORD_CHANGE_REFUSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"setSequenceNumber", "getSequenceNumber", "setUserName", "setPass", "changePass"})
    @DisplayName("should refuse the superuser writes when the login is not the billing superuser")
    void shouldRefuseSuperuserWrite_whenTheLoginIsNotTheBillingSuperuser(String method) {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class);
             MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class)) {
            assertThatThrownBy(() -> postAs("828693", "999998", method))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("BILLING_SUPERUSER");
            assertThat(sequenceDao.constructed()).isEmpty();
            assertThat(userPassDao.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"setSequenceNumber", "changePass"})
    void shouldRefuseSuperuserWrite_whenNoBillingSuperuserIsConfigured(String method) {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class);
             MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class)) {
            assertThatThrownBy(() -> postAs("999998", null, method))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("BILLING_SUPERUSER");
            assertThat(sequenceDao.constructed()).isEmpty();
            assertThat(userPassDao.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "setUserName", "updateBillingCodes", "updateteleplanICDCodesList", "updateExplanatoryCodesList",
            "commitUpdateBillingCodes", "getSequenceNumber", "setSequenceNumber", "sendFile", "remit",
            "setPass", "changePass"
    })
    void shouldRefuseTeleplanWrite_whenSuperuserOnlyHasBillingRead(String method) {
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class);
             MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class)) {
            assertThatThrownBy(() -> postAs("999998", "999998", method))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_billing or _admin.billing");
            assertThat(sequenceDao.constructed()).isEmpty();
            assertThat(userPassDao.constructed()).isEmpty();
        }
    }

    /**
     * The remittance import needs the billing administration right. Whether Teleplan offers a remittance it has already
     * handed over again is not known, so a caller the import would turn away is refused before Teleplan is asked.
     */
    @Test
    @DisplayName("should refuse Get Remittance before Teleplan is contacted without the billing administration right")
    void shouldRefuseTheRemittanceBeforeContactingTeleplan_withoutTheBillingAdministrationRight() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "r", null)).thenReturn(true);
        try (MockedConstruction<TeleplanUserPassDAO> userPassDao = mockConstruction(TeleplanUserPassDAO.class);
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class)) {
            assertThatThrownBy(() -> postAs("999998", "999998", "remit"))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            assertThat(userPassDao.constructed()).isEmpty();
            assertThat(service.constructed()).isEmpty();
        }
    }

    /** Either billing right opens the page, as it opens Generate Teleplan File. */
    @ParameterizedTest
    @ValueSource(strings = {"_admin.billing", "_billing"})
    @DisplayName("should open the page for either billing right")
    void shouldOpenThePage_forEitherBillingRight(String heldObject) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, heldObject, "r", null)).thenReturn(true);

        assertThat(new ManageTeleplan2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    @DisplayName("should refuse the page to an account without a billing right")
    void shouldRefuseThePage_withoutABillingRight() {
        assertThatThrownBy(() -> new ManageTeleplan2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing or _billing)");
    }

    /** The billing administration right alone also carries the page's writes, the remittance included. */
    @ParameterizedTest
    @ValueSource(strings = {"updateBillingCodes", "updateteleplanICDCodesList", "updateExplanatoryCodesList", "remit"})
    @DisplayName("should ask Teleplan for an administrator who does not hold the billing right")
    void shouldAskTeleplan_forAnAdministratorWithoutTheBillingRight(String method) throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao.class);
        holdOnlyBillingAdministration();
        request.setMethod("POST");
        request.addParameter("method", method);
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class,
                     (teleplan, context) -> when(teleplan.getTeleplanAPI("fake-user", "fake-pass"))
                             .thenReturn(teleplanApi))) {
            assertThat(new ManageTeleplan2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(service.constructed().getFirst()).getTeleplanAPI("fake-user", "fake-pass");
        }
        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_TELEPLAN_ANSWER);
    }

    /** An eligibility check sends one patient's health number to Teleplan, so administration alone does not carry it. */
    @Test
    @DisplayName("should refuse an eligibility check without the billing right")
    void shouldRefuseTheEligibilityCheck_forAnAdministratorWithoutTheBillingRight() {
        holdOnlyBillingAdministration();
        request.setMethod("POST");
        request.addParameter("method", "checkElig");
        request.addParameter("demographic", "42");
        try (MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class)) {
            assertThatThrownBy(() -> new ManageTeleplan2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            assertThat(service.constructed()).isEmpty();
            verifyNoInteractions(demographicManager);
        }
    }

    private void holdOnlyBillingAdministration() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_billing", "_admin.billing"})
    void shouldStoreSequence_forBillingSuperuserWithWritePrivilege(String writeObject) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, writeObject, "w", null)).thenReturn(true);
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class)) {
            assertThat(postAs("999998", "999998", "setSequenceNumber")).isEqualTo(ActionSupport.SUCCESS);
            assertThat(sequenceDao.constructed()).hasSize(1);
            verify(sequenceDao.constructed().get(0)).saveUpdateSequence(42);
        }
    }

    /** Posts Manually Set Sequence # with {@code number}, as the billing superuser. */
    private String postSequence(String number) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        return postAs("999998", "999998", "setSequenceNumber", number);
    }

    /** Issue #5066: a refused sequence number stored nothing and the page said nothing. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "12a      | The sequence number must be a whole number. Nothing was saved.",
            "''       | The sequence number must be a whole number. Nothing was saved.",
            "-1       | The sequence number must be from 0 to 9999999. Nothing was saved.",
            "10000000 | The sequence number must be from 0 to 9999999. Nothing was saved."
    })
    @DisplayName("should say why and store nothing when the sequence number is refused")
    void shouldSayWhyAndStoreNothing_whenSequenceNumberIsRefused(String number, String message) throws Exception {
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class)) {
            assertThat(postSequence(number)).isEqualTo(ActionSupport.SUCCESS);
            assertThat(sequenceDao.constructed()).isEmpty();
        }
        assertThat(request.getAttribute("error")).isEqualTo(message);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 42, 9999999})
    @DisplayName("should store the sequence with no message when the number is in range")
    void shouldStoreSequenceWithoutMessage_whenNumberIsInRange(int number) throws Exception {
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class)) {
            assertThat(postSequence(String.valueOf(number))).isEqualTo(ActionSupport.SUCCESS);
            assertThat(sequenceDao.constructed()).hasSize(1);
            verify(sequenceDao.constructed().get(0)).saveUpdateSequence(number);
        }
        assertThat(request.getAttribute("error")).isNull();
    }

    /**
     * Get Sequence # whose probe Teleplan does not answer (no reply with a result, here as the service reports it)
     * keeps the stored sequence and says so, rather than failing with an error page.
     */
    @Test
    @DisplayName("should keep the stored sequence and say so when Teleplan does not answer the sequence probe")
    void shouldKeepTheStoredSequence_whenTeleplanDoesNotAnswerTheSequenceProbe() throws Exception {
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = fetchSequence(OptionalInt.empty())) {
            assertThat(sequenceDao.constructed()).isEmpty();
        }
        assertThat(request.getAttribute("error")).isEqualTo(ManageTeleplan2Action.NO_SEQUENCE_ANSWER);
    }

    /** The other side: a sequence Teleplan names (0 when it accepted the probe) is stored, with no message. */
    @ParameterizedTest
    @ValueSource(ints = {0, 262112})
    @DisplayName("should store the sequence Teleplan names when it answers the sequence probe")
    void shouldStoreTheSequence_whenTeleplanAnswersTheSequenceProbe(int number) throws Exception {
        try (MockedConstruction<TeleplanSequenceDAO> sequenceDao = fetchSequence(OptionalInt.of(number))) {
            assertThat(sequenceDao.constructed()).singleElement()
                    .satisfies(dao -> verify(dao).saveUpdateSequence(number));
        }
        assertThat(request.getAttribute("error")).isNull();
    }

    /**
     * Posts Get Sequence # as the billing superuser, with a five-character dataCenterId, the service logged on and
     * answering the probe with {@code answer}. Returns the sequence DAO's constructions, still open for checking.
     */
    private MockedConstruction<TeleplanSequenceDAO> fetchSequence(OptionalInt answer) throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        String previousDataCenter = CarlosProperties.getInstance().getProperty("dataCenterId");
        CarlosProperties.getInstance().setProperty("dataCenterId", "T0000");
        MockedConstruction<TeleplanSequenceDAO> sequenceDao = mockConstruction(TeleplanSequenceDAO.class);
        try (var _ = mockConstruction(TeleplanUserPassDAO.class,
                (dao, context) -> when(dao.getUsernamePassword()).thenReturn(new String[] {"fake-user", "fake-pass"}));
             MockedConstruction<TeleplanService> service = mockConstruction(TeleplanService.class,
                     (teleplan, context) -> {
                         when(teleplan.getTeleplanAPI("fake-user", "fake-pass")).thenReturn(teleplanApi);
                         when(teleplan.getSequenceNumber(teleplanApi, "T0000")).thenReturn(answer);
                     })) {
            assertThat(postAs("999998", "999998", "getSequenceNumber")).isEqualTo(ActionSupport.SUCCESS);
            verify(service.constructed().getFirst()).getSequenceNumber(teleplanApi, "T0000");
            return sequenceDao;
        } catch (Exception | AssertionError e) {
            sequenceDao.close();
            throw e;
        } finally {
            if (previousDataCenter == null) CarlosProperties.getInstance().remove("dataCenterId");
            else CarlosProperties.getInstance().setProperty("dataCenterId", previousDataCenter);
        }
    }
}
