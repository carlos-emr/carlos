/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongConsumer;

import jakarta.persistence.PersistenceException;
import jakarta.persistence.PessimisticLockException;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.config.Configurator;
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
import org.mockito.MockedConstruction;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanNotSentException;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService.LogOn;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.BatchUpload;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanScopeResolver;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.entities.Billactivity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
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
import static org.mockito.Mockito.withSettings;

/**
 * A batch goes to Teleplan at most once, and the page says of every Send what became of it (issue #7011). Teleplan is
 * a mock here: no test may reach the real one.
 */
@DisplayName("TeleplanSendController")
@Tag("unit")
@Tag("billing")
class TeleplanSendControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/BC/ManageTeleplanSendFile";
    private static final String BATCH = "7";
    private static final String CLAIM_FILE = "H1201231_120000_001";
    private static final String CHECK_WITH_MSP = "CARLOS could not confirm that Teleplan received this batch, so it is "
            + "still shown as not sent. Check with MSP whether these claims arrived before sending the batch again, so "
            + "they are not submitted twice.";
    private static final String FILE_NOT_READABLE = "The claim file for this batch could not be read on the server, so "
            + "nothing was sent to Teleplan. Ask your CARLOS administrator to check the file before sending the batch "
            + "again.";

    @TempDir
    private Path claims;
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TeleplanBatchSendService batches = mock(TeleplanBatchSendService.class);
    private final BillActivityDao activities = mock(BillActivityDao.class);
    private final ProviderDataDao providerData = mock(ProviderDataDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final TeleplanAccountService account = mock(TeleplanAccountService.class);
    private final TeleplanScopeResolver scopeResolver =
            new TeleplanScopeResolver(rights, providerData, mock(SiteDao.class), providers);
    private final TeleplanSubmissionViewModelAssembler submissionViewModel =
            new TeleplanSubmissionViewModelAssembler(activities, providerData,
                    mock(TeleplanBatchSendService.class), scopeResolver);
    private final TeleplanSendController controller = new TeleplanSendController(
            batches, activities, scopeResolver, account,
            mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao.class),
            submissionViewModel);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Model model = new ExtendedModelMap();

    private final TeleplanAPI teleplan = mock(TeleplanAPI.class);
    private MockedConstruction<TeleplanAPI> clients;
    private MockedConstruction<BillActivityDAO> storedBatches;

    @BeforeEach
    void setUp() throws Exception {
        settings.set("HOME_DIR", claims.toString());
        Files.writeString(claims.resolve(CLAIM_FILE), "synthetic claim file");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        user.setLoggedInProvider(provider);
        grant("_admin.billing", "r");
        grant("_admin.billing", "w");

        Billactivity batch = new Billactivity();
        batch.setOhipfilename(CLAIM_FILE);
        storedBatches = mockConstruction(BillActivityDAO.class,
                (dao, _) -> when(dao.getBillactivityByID(BATCH)).thenReturn(List.of(batch)));
        when(account.logOn()).thenReturn(new LogOn("fake-user", "fake-pass"));
        clients = mockConstruction(TeleplanAPI.class, withSettings().defaultAnswer(delegatesTo(teleplan)));
        answerTheLogOn("SUCCESS", "");
        TeleplanResponse reply = mock(TeleplanResponse.class);
        when(teleplan.putMSPFileForSend(any())).thenReturn(reply);
    }

    @AfterEach
    void tearDown() {
        storedBatches.close();
        clients.close();
        settings.close();
    }

    @Test
    void shouldSendTheBatchOfTheForm_whenTheUserMayWriteBilling() throws Exception {
        MockHttpServletRequest request = post();

        assertThat(request.getAttribute("error")).isNull();
        verify(batches).sendOnce(eq(7), eq(42L), any(), any());
    }

    @Test
    void shouldSendNothing_whenTheUserMayOnlyReadBilling() throws Exception {
        revoke("_admin.billing", "w");
        grant("_billing", "r");

        try (PageServletFixture pages = PageServletFixture.with(rights, TeleplanSendController.class, () -> controller)) {
            assertThat(pages.send(form(pages)).getStatus()).isEqualTo(403);
        }

        verifyNoInteractions(batches);
        assertThat(clients.constructed()).isEmpty();
    }

    /** The claim file of the batch goes out, and a clinic-wide administrator goes on with all practitioners. */
    @Test
    void shouldUploadTheClaimFile_whenAnAdministratorSendsTheBatch() throws Exception {
        letTheServiceUpload(Outcome.SENT);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isNull();
        verify(batches).sendOnce(eq(7), isNull(), any(), any());
        verifyUploaded();
        TeleplanSubmissionViewModel page = (TeleplanSubmissionViewModel) model.getAttribute("page");
        assertThat(page.canGenerateAll()).isTrue();
        assertThat(page.canGenerate()).isTrue();
        assertThat(storedBatches.constructed()).allSatisfy(dao -> verify(dao, never()).setStatusToSent(any()));
    }

    @Test
    void shouldUploadTheClaimFile_whenItHoldsOnlyTheClaimsOfTheUser() throws Exception {
        scopeTheUserToPractitioner("12345");
        putClaimsIntoTheFile("12345");
        letTheServiceUpload(Outcome.SENT);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isNull();
        verifyUploaded();
        TeleplanSubmissionViewModel page = (TeleplanSubmissionViewModel) model.getAttribute("page");
        assertThat(page.canGenerateAll()).isFalse();
    }

    @Test
    void shouldRefuseTheSend_whenTheFileHoldsClaimsOfAnotherPractitioner() {
        scopeTheUserToPractitioner("12345");
        putClaimsIntoTheFile("54321");

        assertThatThrownBy(() -> send(BATCH, null)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin.billing)");

        verifyNoInteractions(batches);
        verifyNoInteractions(account);
        assertThat(clients.constructed()).isEmpty();
    }

    /** Send again names the unconfirmed upload that the page warned about; what is not a number names none. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NONE", value = {
            "1765000000123 | 1765000000123",
            "' 42 '        | 42",
            "abc           | NONE",
            "''            | NONE"
    })
    void shouldPassOnTheUpload_thatASendAgainNames(String posted, Long expected) {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenReturn(new SendResult(Outcome.SENT, null));

        send(BATCH, posted);

        verify(batches).sendOnce(eq(7), eq(expected), any(), any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "99"})
    void shouldSendNothing_whenTheBatchCannotBeFound(String id) {
        send(id, null);

        assertThat(model.getAttribute("error")).isEqualTo("This batch could not be found. Nothing was sent to Teleplan.");
        verifyNoInteractions(batches);
        assertThat(clients.constructed()).isEmpty();
    }

    /**
     * The upload would fail on opening the file, before anything went to Teleplan, and be reported as an upload of
     * unknown outcome: the user would ask MSP for claims that were never sent.
     */
    @Test
    void shouldSendNothing_whenTheClaimFileIsMissing() throws Exception {
        Files.delete(claims.resolve(CLAIM_FILE));

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(FILE_NOT_READABLE);
        verifyNoInteractions(batches);
    }

    /** The file is a stub, because a test that runs as root can read every real one. */
    @Test
    void shouldSendNothing_whenTheClaimFileCannotBeRead() {
        File unreadable = mock(File.class);
        when(unreadable.isFile()).thenReturn(true);

        try (var paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            paths.when(() -> PathValidationUtils.validatePath(eq(CLAIM_FILE), any(File.class))).thenReturn(unreadable);
            send(BATCH, null);
        }

        verify(unreadable).canRead();
        assertThat(model.getAttribute("error")).isEqualTo(FILE_NOT_READABLE);
        verifyNoInteractions(batches);
    }

    /** A log on sends no claims, so a failed one is a batch that was not sent. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NONE", value = {
            "NONE    | CARLOS could not log in to Teleplan, so nothing was sent. The batch is still shown as not sent and can be sent again. If this keeps happening, check the Teleplan user name and password set up in CARLOS.",
            "FAILURE | SYNTHETIC LOG ON REFUSAL"
    })
    void shouldSayThatNothingWasSent_whenTheLogOnFails(String result, String shown) throws Exception {
        answerTheLogOn(result, "SYNTHETIC LOG ON REFUSAL");
        letTheServiceUpload(Outcome.SENT);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(shown);
        verify(teleplan).login("fake-user", "fake-pass");
        verify(teleplan, never()).putMSPFileForSend(any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NONE", value = {
            "ALREADY_SENT            | NONE | This batch has already been sent to Teleplan. It was not sent again.",
            "NOT_FOUND               | NONE | This batch could not be found. Nothing was sent to Teleplan.",
            "NOT_SENT                | NONE | CARLOS could not reach Teleplan, so nothing was sent. The batch is still shown as not sent and can be sent again.",
            "OUTCOME_UNKNOWN         | NONE | " + CHECK_WITH_MSP,
            "REFUSED_BY_TELEPLAN     | Invalid file: synthetic reason | Invalid file: synthetic reason",
            "REFUSED_BY_TELEPLAN     | NONE | Teleplan did not accept this batch and gave no reason. It is still shown as not sent.",
            "REFUSED_BY_TELEPLAN     | ' '  | Teleplan did not accept this batch and gave no reason. It is still shown as not sent.",
            "EARLIER_SEND_UNCONFIRMED | NONE | CARLOS could not confirm an earlier upload of this batch, so this Send sent nothing. Check with MSP whether those claims arrived. Only if they did not, use Send again beside the batch below.",
            "UPLOAD_IN_PROGRESS      | NONE | Another Send of this batch, or of a batch sharing its claim file, is still under way, so this one sent nothing. Wait for it to finish, then open the Teleplan submission page again to see how it ended: the batch will show as sent; as not sent, with Send offered again, if that Send did not go through; or with a warning beside it, if CARLOS could not confirm that upload."
    })
    void shouldSayWhatHappened_whenTheBatchIsNotMarkedSent(Outcome outcome, String reason, String message) {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenReturn(new SendResult(outcome, reason));

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(message);
        TeleplanSubmissionViewModel page = (TeleplanSubmissionViewModel) model.getAttribute("page");
        assertThat(page.canGenerateAll()).isTrue();
        // Only the service lets the upload start, once it has claimed the file: no log on, no upload beside it.
        assertThat(clients.constructed()).isEmpty();
    }

    /** Nothing went out: either another Send holds the batch, or the database failed before the upload. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "true  | Another Send of this batch, or of a batch sharing its claim file, is still under way, so this one sent nothing. Wait for it to finish, then open the Teleplan submission page again to see how it ended: the batch will show as sent; as not sent, with Send offered again, if that Send did not go through; or with a warning beside it, if CARLOS could not confirm that upload.",
            "false | CARLOS could not start sending this batch, so nothing was sent to Teleplan. The batch is still shown as not sent and can be sent again. If this keeps happening, ask your CARLOS administrator to check the server log."
    })
    void shouldSayWhetherToWait_whenTheSendCannotStart(boolean busy, String message) {
        PersistenceException failure = new PessimisticLockException("synthetic");
        when(batches.sendOnce(anyInt(), any(), any(), any()))
                .thenThrow(busy ? new TeleplanBatchSendService.BatchBusyException(failure) : failure);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(message);
        assertThat(clients.constructed()).isEmpty();
        verify(batches, never()).settleFailedSend(anyInt(), anyLong(), anyBoolean());
    }

    /**
     * The upload was recorded, then the send failed. It is settled, and only it: ended if the file may have gone out,
     * so that the page warns and offers Send again at once, and removed if it did not.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSettleItsOwnUpload_whenTheSendFailsAfterRecordingIt(boolean uploaded) throws Exception {
        letTheServiceFailAfterRecordingUpload42(uploaded);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(uploaded ? CHECK_WITH_MSP
                : "CARLOS could not start sending this batch, so nothing was sent to Teleplan. The batch is still shown "
                + "as not sent and can be sent again. If this keeps happening, ask your CARLOS administrator to check "
                + "the server log.");
        verify(teleplan, times(uploaded ? 1 : 0)).putMSPFileForSend(any());
        verify(batches).sendOnce(eq(7), isNull(), any(), any());
        verify(batches).settleFailedSend(7, 42L, uploaded);
        verifyNoMoreInteractions(batches);
    }

    @Test
    void shouldStillSendTheUserToMsp_whenTheUploadCannotBeSettled() {
        letTheServiceFailAfterRecordingUpload42(true);
        doThrow(new DataAccessResourceFailureException("synthetic")).when(batches).settleFailedSend(7, 42L, true);

        send(BATCH, null);

        assertThat(model.getAttribute("error")).isEqualTo(CHECK_WITH_MSP);
    }

    @Test
    void shouldLogTheOutcome_whenDebugLoggingIsOn() {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenReturn(new SendResult(Outcome.SENT, null));
        String logger = TeleplanSendController.class.getName();
        Level previous = LogManager.getLogger(logger).getLevel();
        try (LogCapture log = LogCapture.forLogger(logger)) {
            Configurator.setLevel(logger, Level.DEBUG);

            send(BATCH, null);

            assertThat(log.messages()).contains("sendFile End SENT");
        } finally {
            Configurator.setLevel(logger, previous);
        }
    }

    private void send(String id, String reconciledAttempt) {
        assertThat(controller.send(id, reconciledAttempt, null, user, Locale.ENGLISH, model))
                .isEqualTo("billing/CA/BC/TeleplanSubmission");
    }

    /** Sends the form for batch 7 and upload 42 through the page servlet. */
    private MockHttpServletRequest post() throws Exception {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenReturn(new SendResult(Outcome.SENT, null));
        try (PageServletFixture pages = PageServletFixture.with(rights, TeleplanSendController.class, () -> controller)) {
            MockHttpServletRequest request = form(pages);
            assertThat(pages.send(request).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp");
            return request;
        }
    }

    private static MockHttpServletRequest form(PageServletFixture pages) {
        MockHttpServletRequest request = pages.signedIn("POST", ADDRESS);
        request.addParameter("id", BATCH);
        request.addParameter("reconciledAttempt", "42");
        return request;
    }

    private void answerTheLogOn(String result, String reason) {
        TeleplanResponse reply = result == null ? null : mock(TeleplanResponse.class);
        if (reply != null) {
            when(reply.getResult()).thenReturn(result);
            when(reply.getMsgs()).thenReturn(reason);
        }
        when(teleplan.login("fake-user", "fake-pass")).thenReturn(reply);
    }

    /** As the real service does: the upload runs once, and a batch that never reached Teleplan is not sent. */
    private void letTheServiceUpload(Outcome outcome) {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenAnswer(sent -> {
            try {
                sent.<BatchUpload>getArgument(2).upload();
            } catch (TeleplanNotSentException _) {
                return new SendResult(Outcome.NOT_SENT, null);
            }
            return new SendResult(outcome, null);
        });
    }

    private void letTheServiceFailAfterRecordingUpload42(boolean uploads) {
        when(batches.sendOnce(anyInt(), any(), any(), any())).thenAnswer(sent -> {
            sent.<LongConsumer>getArgument(3).accept(42L);
            if (uploads) {
                sent.<BatchUpload>getArgument(2).upload();
            }
            throw new TransactionSystemException("synthetic commit failure");
        });
    }

    private void verifyUploaded() throws Exception {
        verify(teleplan).putMSPFileForSend(argThat(file ->
                file.toPath().toAbsolutePath().normalize().equals(claims.resolve(CLAIM_FILE).toAbsolutePath().normalize())));
    }

    /** The user may write billing, but only for the practitioner number that nobody else holds. */
    private void scopeTheUserToPractitioner(String practitioner) {
        revoke("_admin.billing", "r");
        revoke("_admin.billing", "w");
        grant("_billing", "w");
        ProviderData own = new ProviderData();
        own.set("999998");
        own.setOhipNo(practitioner);
        when(providerData.findByProviderNo("999998")).thenReturn(own);
        when(providers.getBillableProvidersByOHIPNo(practitioner)).thenReturn(List.of(user.getLoggedInProvider()));
    }

    private void putClaimsIntoTheFile(String practitioner) {
        BillActivity batch = mock(BillActivity.class);
        when(batch.getOhipFilename()).thenReturn(CLAIM_FILE);
        when(batch.getTeleplanMspPractitioners()).thenReturn(List.of(practitioner));
        when(activities.findCurrentByFilename(CLAIM_FILE)).thenReturn(List.of(batch));
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), nullable(String.class))).thenReturn(true);
    }

    private void revoke(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), nullable(String.class))).thenReturn(false);
    }
}
