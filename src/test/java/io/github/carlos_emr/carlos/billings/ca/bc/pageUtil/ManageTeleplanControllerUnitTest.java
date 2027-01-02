/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanAPI;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcBillingCodeService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService.PublishedFee;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanAccountService.LogOn;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** Teleplan is a mock here: no test may reach the real one. */
@DisplayName("ManageTeleplanController")
@Tag("unit")
@Tag("billing")
class ManageTeleplanControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/BC/ManageTeleplan";
    private static final String CANNOT_REACH_TELEPLAN =
            "Failed to connect to Teleplan. Please try again or contact support.";
    private static final String DOWNLOAD = "teleplan-synthetic-download";

    private static final TeleplanAccountService.Overview OVERVIEW = new TeleplanAccountService.Overview(true, "42");

    private final ClinicSettings settings = new ClinicSettings()
            .set("billregion", "BC").set("BILLING_SUPERUSER", "999998").set("dataCenterId", "T0000");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:w", "_admin.billing:w"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TeleplanAccountService account = mock(TeleplanAccountService.class);
    private final BcBillingCodeService billingCodes = mock(BcBillingCodeService.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final BcFeeScheduleService schedule = mock(BcFeeScheduleService.class);
    private final ManageBillingCodesViewModelAssembler billingCodesViewModel =
            mock(ManageBillingCodesViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ManageTeleplanController.class,
            () -> new ManageTeleplanController(account, patients, schedule, billingCodes,
                    mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanResponseLogDao.class),
                    rights, billingCodesViewModel));

    /** What Teleplan answers, whichever client asks it. */
    private final TeleplanAPI teleplan = mock(TeleplanAPI.class);
    private MockedConstruction<TeleplanAPI> clients;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        clients = mockConstruction(TeleplanAPI.class, withSettings().defaultAnswer(delegatesTo(teleplan)));
        when(account.logOn()).thenReturn(new LogOn("fake-user", "fake-pass"));
        when(account.overview()).thenReturn(OVERVIEW);
        answerTheLogOn(reply("SUCCESS", null, ""));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        clients.close();
        settings.close();
    }

    @Nested
    class Rights {

        @ParameterizedTest
        @ValueSource(strings = {"_billing:r", "_admin.billing:r"})
        void shouldOpenThePage_forEitherBillingRight(String right) throws Exception {
            held.clear();
            held.add(right);
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);

            assertPage("teleplan/ManageTeleplan");
            assertThat(clients.constructed()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"SetUserNameAndPassword", "SetPassword", "ChangePassword", "FetchSequenceNumber",
                "SetSequenceNumber", "FetchBillingCodes", "CommitBillingCodes", "UpdateDiagnosticCodes",
                "UpdateExplanatoryCodes", "FetchRemittance"})
        void shouldDoNothing_whenTheUserMayOnlyReadBilling(String operation) throws Exception {
            held.clear();
            held.addAll(Set.of("_billing:r", "_admin.billing:r"));

            post(operation);

            assertRefused();
        }

        /** Whether Teleplan hands over a remittance a second time is not known, so it must not be asked in vain. */
        @Test
        void shouldNotAskForTheRemittance_whenTheUserMayNotImportIt() throws Exception {
            held.remove("_admin.billing:w");

            post("FetchRemittance");

            assertRefused();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "FetchBillingCodes", "UpdateDiagnosticCodes", "UpdateExplanatoryCodes", "FetchRemittance"})
        void shouldAskTeleplan_forAnAdministratorWithoutTheBillingRight(String operation) throws Exception {
            held.remove("_billing:w");

            post(operation);

            assertThat(error()).isEqualTo(TeleplanMessages.NO_ANSWER);
            verify(teleplan).login("fake-user", "fake-pass");
        }

        /** The check sends the health number of a patient to Teleplan. */
        @Test
        void shouldNotCheckEligibility_forAnAdministratorWithoutTheBillingRight() throws Exception {
            held.remove("_billing:w");
            held.add("_admin.billing:r");

            post("CheckEligibility", "demographic", "42");

            assertRefused();
            verifyNoInteractions(patients);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "828693"})
        void shouldKeepTheLogOnAndTheSequence_whenTheUserIsNotTheBillingSuperuser(String superuser) throws Exception {
            settings.set("BILLING_SUPERUSER", superuser);

            for (String operation : List.of("SetUserNameAndPassword", "SetPassword", "ChangePassword",
                    "FetchSequenceNumber", "SetSequenceNumber")) {
                post(operation, "user", "fake-user", "pass", "fake-new", "newpass", "fake-new", "confpass", "fake-new",
                        "num", "42");
                assertRefused();
            }
        }

        @Test
        void shouldExposeViewModelRightsFlags_forSuperuserBillingWriteReadOnlyAndNonSuperuser() throws Exception {
            held.addAll(Set.of("_billing:r", "_admin.billing:r"));
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);
            assertThat(response.getStatus()).isEqualTo(200);
            ManageTeleplanViewModel full = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(full.canWriteBilling()).isTrue();
            assertThat(full.billingSuperuser()).isTrue();
            assertThat(full.canFetchRemittance()).isTrue();

            held.clear();
            held.addAll(Set.of("_billing:r", "_billing:w"));
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);
            assertThat(response.getStatus()).isEqualTo(200);
            ManageTeleplanViewModel billingOnly = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(billingOnly.canWriteBilling()).isTrue();
            assertThat(billingOnly.canFetchRemittance()).isFalse();

            held.clear();
            held.add("_billing:r");
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);
            assertThat(response.getStatus()).isEqualTo(200);
            ManageTeleplanViewModel readOnly = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(readOnly.canWriteBilling()).isFalse();
            assertThat(readOnly.canFetchRemittance()).isFalse();

            held.clear();
            held.addAll(Set.of("_billing:r", "_billing:w", "_admin.billing:r", "_admin.billing:w"));
            settings.set("BILLING_SUPERUSER", "");
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);
            assertThat(response.getStatus()).isEqualTo(200);
            ManageTeleplanViewModel blankSuperuser = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(blankSuperuser.billingSuperuser()).isFalse();

            settings.set("BILLING_SUPERUSER", "828693");
            request = pages.signedIn("GET", ADDRESS);
            response = pages.send(request);
            assertThat(response.getStatus()).isEqualTo(200);
            ManageTeleplanViewModel otherSuperuser = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(otherSuperuser.billingSuperuser()).isFalse();
        }

        private void assertRefused() {
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(clients.constructed()).isEmpty();
            verifyNoInteractions(account);
        }
    }

    @Nested
    class StoredLogOn {

        @Test
        void shouldStoreTheUserNameAndThePassword_whenBothAreEntered() throws Exception {
            post("SetUserNameAndPassword", "user", "fake-new-user", "pass", "fake-new-pass");

            assertPage("teleplan/ManageTeleplan");
            assertThat(message()).isEqualTo("The Teleplan user name and password were saved in CARLOS.");
            assertThat(error()).isNull();
            verify(account).saveLogOn("fake-new-user", "fake-new-pass");
        }

        @Test
        void shouldStoreThePasswordInCarlosOnly_whenItIsSet() throws Exception {
            post("SetPassword", "newpass", "fake-new-pass");

            assertThat(message()).isEqualTo(
                    "The Teleplan password was saved in CARLOS. It was not changed at Teleplan.");
            verify(account).savePassword("fake-new-pass");
            verifyNoInteractions(teleplan);
        }

        /** Both are needed for every log on, so an empty box must not erase what is stored. */
        @ParameterizedTest
        @CsvSource(nullValues = "MISSING", value = {
                "SetUserNameAndPassword, user,    fake-user, pass,     ''",
                "SetUserNameAndPassword, user,    fake-user, pass,     '  '",
                "SetUserNameAndPassword, user,    fake-user, pass,     MISSING",
                "SetUserNameAndPassword, user,    '',        pass,     fake-pass",
                "SetUserNameAndPassword, user,    MISSING,   pass,     fake-pass",
                "SetPassword,            newpass, '',        confpass, MISSING",
                "SetPassword,            newpass, '  ',      confpass, MISSING",
                "SetPassword,            newpass, MISSING,   confpass, MISSING",
                "ChangePassword,         newpass, '',        confpass, ''",
                "ChangePassword,         newpass, '  ',      confpass, '  '",
                "ChangePassword,         newpass, MISSING,   confpass, MISSING"
        })
        void shouldKeepTheStoredLogOn_whenABoxIsEmpty(String operation, String first, String firstValue, String second,
                String secondValue) throws Exception {
            post(operation, first, firstValue, second, secondValue);

            assertThat(error()).isEqualTo(operation.equals("SetUserNameAndPassword")
                    ? "Enter both the Teleplan user name and the password. Nothing was saved."
                    : "Enter the new Teleplan password. Nothing was saved.");
            assertThat(message()).isNull();
            verifyNothingStored();
            assertThat(clients.constructed()).isEmpty();
        }

        /** Teleplan accepts nothing else with an expired password, but it does take the change. */
        @ParameterizedTest
        @ValueSource(strings = {"SUCCESS", "EXPIRED.PASSWORD"})
        void shouldStoreTheNewPassword_whenTeleplanHasChangedIt(String logOn) throws Exception {
            answerTheLogOn(reply(logOn, null, ""));
            answerTheChange(reply("SUCCESS", null, ""));

            changePassword();

            assertThat(message()).isEqualTo("The Teleplan password was changed at Teleplan and saved in CARLOS.");
            assertThat(error()).isNull();
            verify(account).savePassword("fake-new-pass");
        }

        @Test
        void shouldAskNothingOfTeleplan_whenTheNewPasswordsDiffer() throws Exception {
            post("ChangePassword", "newpass", "fake-new-pass", "confpass", "fake-other-pass");

            assertThat(error()).isEqualTo("The two new passwords are not the same. The password was not changed.");
            verifyNothingStored();
            assertThat(clients.constructed()).isEmpty();
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "Synthetic refusal: used before | Synthetic refusal: used before",
                "'   '                          | Teleplan refused the password change and gave no reason. The password was not changed."
        })
        void shouldKeepTheStoredPassword_whenTeleplanRefusesTheChange(String reason, String shown) throws Exception {
            answerTheChange(reply("FAILURE", null, reason));

            changePassword();

            assertThat(error()).isEqualTo(shown);
            verifyNothingStored();
        }

        /** Teleplan may or may not have changed it, and the page says so. */
        @Test
        void shouldKeepTheStoredPassword_whenTeleplanDoesNotConfirmTheChange() throws Exception {
            changePassword();

            assertThat(error()).startsWith("Teleplan did not confirm the password change")
                    .contains("Teleplan may still have changed it");
            verify(teleplan).changePassword("fake-user", "fake-pass", "fake-new-pass", "fake-new-pass");
            verifyNothingStored();
        }

        @Test
        void shouldAskForNoChange_whenTheLogOnIsRefused() throws Exception {
            answerTheLogOn(reply("FAILURE", null, "SYNTHETIC LOG ON REFUSAL"));

            changePassword();

            assertNoChange("SYNTHETIC LOG ON REFUSAL");
        }

        @Test
        void shouldAskForNoChange_whenTheLogOnGetsNoReply() throws Exception {
            answerTheLogOn(null);

            changePassword();

            assertNoChange(TeleplanMessages.NO_ANSWER);
        }

        @Test
        void shouldAskForNoChange_whenTeleplanCannotBeReached() throws Exception {
            when(teleplan.login("fake-user", "fake-pass"))
                    .thenThrow(new IllegalStateException("synthetic connection failure"));

            changePassword();

            assertNoChange(CANNOT_REACH_TELEPLAN);
        }

        private void changePassword() throws Exception {
            post("ChangePassword", "newpass", "fake-new-pass", "confpass", "fake-new-pass");
        }

        private void answerTheChange(TeleplanResponse reply) {
            when(teleplan.changePassword("fake-user", "fake-pass", "fake-new-pass", "fake-new-pass")).thenReturn(reply);
        }

        private void assertNoChange(String reason) {
            assertThat(error()).isEqualTo(reason);
            verify(teleplan, never()).changePassword(anyString(), anyString(), anyString(), anyString());
            verifyNothingStored();
        }
    }

    @Nested
    class SequenceNumber {

        @ParameterizedTest
        @ValueSource(ints = {0, 42, 9999999})
        void shouldStoreTheNumber_whenItIsInRange(int number) throws Exception {
            post("SetSequenceNumber", "num", String.valueOf(number));

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isNull();
            assertStored(number);
        }

        /** Issue #5066: a refused number stored nothing, and the page did not say so. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "MISSING", value = {
                "12a      | The sequence number must be a whole number. Nothing was saved.",
                "''       | The sequence number must be a whole number. Nothing was saved.",
                "MISSING  | The sequence number must be a whole number. Nothing was saved.",
                "-1       | The sequence number must be from 0 to 9999999. Nothing was saved.",
                "10000000 | The sequence number must be from 0 to 9999999. Nothing was saved."
        })
        void shouldSayWhyAndStoreNothing_whenTheNumberIsRefused(String number, String reason) throws Exception {
            post("SetSequenceNumber", "num", number);

            assertThat(error()).isEqualTo(reason);
            verifyNothingStored();
        }

        /** Teleplan refuses a file with the highest number and names the last one that it has accepted. */
        @Test
        void shouldStoreTheLastNumber_whenTeleplanNamesIt() throws Exception {
            answerTheProbe(reply("FAILURE", null, "TETA-022 SEQ NUMBER ERROR. EXPECTED: 0262113 LAST COMMITTED:0262112"));

            post("FetchSequenceNumber");

            assertThat(error()).isNull();
            assertStored(262112);
        }

        @Test
        void shouldStartAgain_whenTeleplanAcceptsTheHighestNumber() throws Exception {
            answerTheProbe(reply("SUCCESS", null, ""));

            post("FetchSequenceNumber");

            assertThat(error()).isNull();
            assertStored(0);
        }

        @Test
        void shouldKeepTheStoredNumber_whenTeleplanDoesNotAnswer() throws Exception {
            post("FetchSequenceNumber");

            verify(teleplan).putMSPFile(any());
            assertThat(error()).startsWith("Teleplan did not answer, so the sequence number stored here was not changed.");
            verifyNothingStored();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "T00", "T00000"})
        void shouldSayWhatIsMissing_whenTheDataCentreNumberHasNotFiveCharacters(String dataCentre) throws Exception {
            settings.set("dataCenterId", dataCentre);

            post("FetchSequenceNumber");

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).startsWith("CARLOS needs the five-character Teleplan data centre number");
            assertThat(clients.constructed()).isEmpty();
            verifyNothingStored();
        }

        private void answerTheProbe(TeleplanResponse reply) throws Exception {
            when(teleplan.putMSPFile(any())).thenReturn(reply);
        }

        private void assertStored(int number) {
            verify(account).saveSequenceNumber(number);
        }
    }

    /** What the three lists of codes and the remittance have in common: a log on, then a file. */
    @Nested
    class Downloads {

        @ParameterizedTest
        @CsvSource(nullValues = "NONE", value = {
                "FetchBillingCodes, 3", "UpdateDiagnosticCodes, 2", "UpdateExplanatoryCodes, 1", "FetchRemittance, NONE"})
        void shouldSayThatTeleplanDidNotAnswer_whenNoReplyComes(String operation, String list) throws Exception {
            post(operation);

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isEqualTo(TeleplanMessages.NO_ANSWER);
            if (list == null) {
                verify(teleplan).getRemittance(true);
            } else {
                verify(teleplan).getAsciiFile(list);
            }
            verifyNoInteractions(billingCodes);
        }

        /** Teleplan answered, but refused the download or named no file. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "FetchBillingCodes      | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
                "UpdateDiagnosticCodes  | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
                "UpdateExplanatoryCodes | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
                "FetchRemittance        | FAILURE | TETA-999 SYNTHETIC REFUSAL | TETA-999 SYNTHETIC REFUSAL",
                "FetchBillingCodes      | SUCCESS | ''                         | Teleplan sent no file and gave no reason. Nothing was changed in CARLOS.",
                "FetchRemittance        | FAILURE | ' '                        | Teleplan sent no file and gave no reason. Nothing was changed in CARLOS.",
                "FetchRemittance        | SUCCESS | NO SYNTHETIC REMITTANCE    | NO SYNTHETIC REMITTANCE"
        })
        void shouldShowTeleplansReason_whenItSendsNoFile(String operation, String result, String reason, String shown)
                throws Exception {
            answerTheDownload(reply(result, null, reason));

            post(operation);

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isEqualTo(shown);
        }

        @Test
        void shouldNotImportARemittance_whenARefusalNamesAFile() throws Exception {
            answerTheDownload(reply("FAILURE", DOWNLOAD, "SYNTHETIC REFUSAL"));

            post("FetchRemittance");

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isEqualTo("SYNTHETIC REFUSAL");
            assertThat(request.getAttribute("filename")).isNull();
        }

        /** After an expired password Teleplan answers nothing until it is changed, so the text says what to do. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "FetchBillingCodes      | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
                "UpdateDiagnosticCodes  | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
                "UpdateExplanatoryCodes | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
                "FetchRemittance        | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
                "FetchSequenceNumber    | FAILURE          | SYNTHETIC LOG ON REFUSAL | SYNTHETIC LOG ON REFUSAL",
                "FetchBillingCodes      | FAILURE          | ''                       | CARLOS could not log on to Teleplan. Check the Teleplan user name and password stored in CARLOS.",
                "UpdateExplanatoryCodes | EXPIRED.PASSWORD | SYNTHETIC EXPIRY         | The Teleplan password has expired. The person who looks after the Teleplan account in CARLOS has to change it on this page, under \"Change Teleplan Password\", before Teleplan can be used again.",
                "FetchRemittance        | EXPIRED.PASSWORD | ''                       | The Teleplan password has expired. The person who looks after the Teleplan account in CARLOS has to change it on this page, under \"Change Teleplan Password\", before Teleplan can be used again."
        })
        void shouldShowWhyTheLogOnFailed_whenTeleplanRefusesIt(String operation, String result, String reason,
                String shown) throws Exception {
            answerTheLogOn(reply(result, null, reason));

            post(operation);

            assertNothingAskedAfterTheLogOn(shown);
        }

        @ParameterizedTest
        @ValueSource(strings = {"FetchBillingCodes", "UpdateDiagnosticCodes", "UpdateExplanatoryCodes",
                "FetchRemittance", "FetchSequenceNumber"})
        void shouldSayThatTeleplanCannotBeReached_whenTheLogOnGetsNoReply(String operation) throws Exception {
            answerTheLogOn(null);

            post(operation);

            assertNothingAskedAfterTheLogOn(CANNOT_REACH_TELEPLAN);
        }

        @Test
        void shouldGoOnToTheImport_whenTeleplanSendsARemittance() throws Exception {
            answerTheDownload(reply("SUCCESS", DOWNLOAD, ""));

            post("FetchRemittance");

            assertThat(response.getForwardedUrl()).isEqualTo("/billing/CA/BC/ProcessRemittance");
            assertThat(request.getAttribute("filename")).isEqualTo(DOWNLOAD);
            assertThat(error()).isNull();
        }

        private void assertNothingAskedAfterTheLogOn(String reason) {
            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isEqualTo(reason);
            verify(teleplan).login("fake-user", "fake-pass");
            verifyNoMoreInteractions(teleplan);
            verifyNothingStored();
        }
    }

    @Nested
    class CodeLists {

        private static final String TRAILER = "#TID=001;Result=SUCCESS;Filename=FAKE.txt;Msgs=;";

        @TempDir
        private Path documents;

        @BeforeEach
        void setUp() {
            settings.set("DOCUMENT_DIR", documents.toString()).set("msp_error_codes", null);
        }

        @Test
        void shouldListTheBillingCodes_whenTeleplanSendsThem() throws Exception {
            ManageBillingCodesViewModel expected = new ManageBillingCodesViewModel(List.of());
            when(billingCodesViewModel.assemble(List.of())).thenReturn(expected);
            sendFile(List.of());

            post("FetchBillingCodes");

            assertPage("teleplan/ManageBillingCodes");
            assertThat(request.getAttribute("page")).isSameAs(expected);
        }

        @Test
        void shouldRedirectToSecurityError_whenFetchingBillingCodesWithOnlyBillingWrite() throws Exception {
            held.remove("_admin.billing:w");
            held.remove("_admin:w");
            sendFile(List.of());

            post("FetchBillingCodes");

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).contains("/securityError?type=_admin&type=_admin.billing");
            verifyNoInteractions(billingCodesViewModel);
        }

        @Test
        void shouldAddNewCodesAndChangeThePriceOfKnownOnes_whenTheUserHasChosenThem() throws Exception {
            when(schedule.takeOver(List.of(new PublishedFee("00100", "FAKE KNOWN, WITH A COMMA", "31.50"),
                    new PublishedFee("99999", "FAKE NEW, WITH A COMMA", "12.00")))).thenReturn(1);

            post("CommitBillingCodes", "codes", "00100   31.50FAKE KNOWN, WITH A COMMA",
                    "codes", "99999   12.00FAKE NEW, WITH A COMMA                            ");

            assertPage("teleplan/ManageTeleplan");
            assertThat(message()).isEqualTo("The chosen billing codes were saved. New codes: 1. New prices: 1.");
        }

        /** A line that cannot be read is found before the first code is stored, not after half of them. */
        @ParameterizedTest
        @ValueSource(strings = {"", "99999", "99999   12.0", "99999   12.xxFAKE", "99999        FAKE"})
        void shouldStoreNothing_whenOneOfTheLinesCannotBeRead(String broken) throws Exception {
            post("CommitBillingCodes", "codes", "00100   31.50FAKE KNOWN", "codes", broken);

            assertThat(response.getStatus()).isEqualTo(400);
            verifyNoInteractions(schedule);
        }

        @Test
        void shouldSayThatNothingWasChanged_whenNoBillingCodeIsChosen() throws Exception {
            post("CommitBillingCodes");

            assertPage("teleplan/ManageTeleplan");
            assertThat(error()).isEqualTo("No billing code was chosen. Nothing was changed in CARLOS.");
        }

        @Test
        void shouldTakeOverTheDiagnosticCodes_whenTeleplanSendsItsList() throws Exception {
            when(billingCodes.addUnknownDiagnoses(Map.of("250", "FAKE KNOWN", "998", "FAKE NEW CODE WITH A LONG TEXT")))
                    .thenReturn(1);
            sendFile(List.of("REM FAKE LIST", "", "250  FAKE KNOWN", "998  FAKE NEW CODE WITH A", "998  LONG TEXT",
                    "     FAKE TEXT WITHOUT A CODE", "997", TRAILER));

            post("UpdateDiagnosticCodes");

            assertPage("teleplan/ManageTeleplan");
            assertThat(message())
                    .isEqualTo("Teleplan's list of diagnostic codes was read. New codes added in CARLOS: 1.");
        }

        /**
         * MSP's report prints a text in lines of 40 columns and cuts it there, inside a word too, so a blank at the
         * cut is the last column of one line or the first of the next. The texts are put together again as MSP wrote
         * them, saved, and shown as the result of the update.
         */
        @ParameterizedTest(name = "blanks kept at the end of a line: {0}")
        @ValueSource(booleans = {true, false})
        void shouldSaveAndShowTheExplanatoryCodes_forTextsThatRunOverSeveralLines(boolean blanksKept) throws Exception {
            SortedMap<String, String> codes = new TreeMap<>(Map.of(
                    "*Z", "FAKE SHORT TEXT.",
                    "ZA", "FAKE CLAIM REFUSED BECAUSE THE PATIENT PERMANENTLY MOVED OUT OF THE PROVINCE.",
                    "ZB", "FAKE CLAIM REFUSED. THIS PATIENT HAS NOT BEEN SEEN ON THE DATE OF SERVICE.",
                    "ZC", "FAKE CLAIMS HELD. PATIENT IS REGISTERED IN ANOTHER PROVINCE. PLEASE RESUBMIT AND ADD A NOTE."));
            Path stored = Files.createFile(documents.resolve("msp-codes.properties"));

            updateExplanatoryCodes(explanatoryCodeReport(codes, blanksKept), stored);

            Properties saved = new Properties();
            try (var in = Files.newInputStream(stored)) {
                saved.load(in);
            }
            assertThat(saved).containsExactlyInAnyOrderEntriesOf(codes);
            assertThat(error()).isNull();
            assertThat(message()).isEqualTo("""
                    The explanatory codes were updated. CARLOS now has these codes:
                    *Z -- FAKE SHORT TEXT.
                    ZA -- FAKE CLAIM REFUSED BECAUSE THE PATIENT PERMANENTLY MOVED OUT OF THE PROVINCE.
                    ZB -- FAKE CLAIM REFUSED. THIS PATIENT HAS NOT BEEN SEEN ON THE DATE OF SERVICE.
                    ZC -- FAKE CLAIMS HELD. PATIENT IS REGISTERED IN ANOTHER PROVINCE. PLEASE RESUBMIT AND ADD A NOTE.""");
        }

        @Test
        void shouldKeepTheStoredCodes_whenTheFileHoldsNoExplanatoryCodes() throws Exception {
            Path stored = Files.writeString(documents.resolve("msp-codes.properties"), "ZA=FAKE SHORT TEXT.");

            updateExplanatoryCodes(List.of("FAKE REPORT", TRAILER), stored);

            assertThat(message()).isNull();
            assertThat(error()).isEqualTo("Teleplan's file held no explanatory codes. Nothing was changed in CARLOS.");
            assertThat(stored).hasContent("ZA=FAKE SHORT TEXT.");
        }

        /** A directory stands where the codes are stored, so they cannot be written. */
        @Test
        void shouldReportNoUpdate_whenTheExplanatoryCodesCannotBeSaved() throws Exception {
            Path stored = Files.createDirectory(documents.resolve("msp-codes.properties"));

            updateExplanatoryCodes(explanatoryCodeReport(new TreeMap<>(Map.of("ZA", "FAKE SHORT TEXT.")), false), stored);

            assertThat(message()).isNull();
            assertThat(error()).isEqualTo("The explanatory codes could not be saved in CARLOS. Please contact support.");
        }

        private void updateExplanatoryCodes(List<String> report, Path stored) throws Exception {
            settings.set("msp_error_codes", stored.toString());
            sendFile(report);

            post("UpdateExplanatoryCodes");

            assertPage("teleplan/ManageTeleplan");
        }

        private void sendFile(List<String> lines) throws Exception {
            TeleplanResponse reply = reply("SUCCESS", DOWNLOAD, "");
            doReturn(Files.write(documents.resolve(DOWNLOAD), lines).toFile()).when(reply).getFile();
            answerTheDownload(reply);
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
    }

    @Nested
    class Eligibility {

        @TempDir
        private Path documents;

        @BeforeEach
        void setUp() {
            settings.set("DOCUMENT_DIR", documents.toString());
            held.add("_billing:r");
            Demographic patient = new Demographic();
            patient.setHin("9735353315");
            patient.setYearOfBirth("1980");
            patient.setMonthOfBirth("01");
            patient.setDateOfBirth("02");
            when(patients.getDemographic(any(), eq("42"))).thenReturn(patient);
        }

        @ParameterizedTest
        @CsvSource({"no, Failure", "NO, Failure", "YES, SUCCESS"})
        void shouldShowTeleplansLines_whenItSendsAFile(String covered, String result) throws Exception {
            TeleplanResponse reply = reply("SUCCESS", DOWNLOAD, "");
            doReturn(Files.writeString(documents.resolve(DOWNLOAD),
                    "claim <unsafe>\nELIG_ON_DOS: " + covered + "\n").toFile()).when(reply).getFile();
            answerTheCheck(reply);

            checkEligibility();

            CheckEligibilityViewModel page = (CheckEligibilityViewModel) request.getAttribute("page");
            assertThat(page.result()).isEqualTo(result);
            assertThat(page.hasMsgLines()).isTrue();
            assertThat(page.msgLines().stream().map(CheckEligibilityViewModel.Line::text).toList())
                    .isEqualTo(List.of("claim <unsafe>", "ELIG_ON_DOS: " + covered));
            assertThat(page.msgLines().get(1).eligibilityFailure()).isEqualTo("Failure".equals(result));
            assertThat(page.msgs()).isEmpty();
        }

        @Test
        void shouldShowTeleplansMessage_whenItSendsNoFile() throws Exception {
            answerTheCheck(reply("FAILURE", null, "SYNTHETIC REFUSAL"));

            checkEligibility();

            CheckEligibilityViewModel page = (CheckEligibilityViewModel) request.getAttribute("page");
            assertThat(page.result()).isEqualTo("FAILURE");
            assertThat(page.hasMsgLines()).isFalse();
            assertThat(page.msgs()).isEqualTo("SYNTHETIC REFUSAL");
        }

        @Test
        void shouldSayThatTeleplanDidNotAnswer_whenNoReplyComes() throws Exception {
            checkEligibility();

            assertThat(error()).isEqualTo(TeleplanMessages.NO_ANSWER);
            CheckEligibilityViewModel page = (CheckEligibilityViewModel) request.getAttribute("page");
            assertThat(page.result()).isEmpty();
            assertThat(page.error()).isEqualTo("Error in teleplan connection : " + TeleplanMessages.NO_ANSWER);
        }

        @Test
        void shouldShowWhyTheLogOnFailed_whenTeleplanRefusesIt() throws Exception {
            answerTheLogOn(reply("FAILURE", null, "SYNTHETIC LOG ON REFUSAL"));

            checkEligibility();

            assertNothingAsked("SYNTHETIC LOG ON REFUSAL");
        }

        @Test
        void shouldSayThatTeleplanCannotBeReached_whenTheLogOnGetsNoReply() throws Exception {
            answerTheLogOn(null);

            checkEligibility();

            assertNothingAsked(CANNOT_REACH_TELEPLAN);
        }

        @Test
        void shouldNotAskTeleplan_whenThePatientIsUnknown() throws Exception {
            post("CheckEligibility", "demographic", "43");

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(clients.constructed()).isEmpty();
        }

        private void checkEligibility() throws Exception {
            post("CheckEligibility", "demographic", "42");

            assertPage("checkEligibility");
        }

        private void answerTheCheck(TeleplanResponse reply) {
            when(teleplan.checkElig(eq("9735353315"), eq("1980"), eq("01"), eq("02"), anyString(), anyString(),
                    anyString(), eq(true), eq(true), eq(true))).thenReturn(reply);
        }

        private void assertNothingAsked(String reason) {
            assertThat(error()).isEqualTo(reason);
            CheckEligibilityViewModel page = (CheckEligibilityViewModel) request.getAttribute("page");
            assertThat(page.result()).isEmpty();
            assertThat(page.error()).isEqualTo("Error in teleplan connection : " + reason);
            verify(teleplan).login("fake-user", "fake-pass");
            verifyNoMoreInteractions(teleplan);
        }
    }

    /** @param fields names and values by turns; a field without a value is not sent */
    private void post(String operation, String... fields) throws Exception {
        request = pages.signedIn("POST", ADDRESS + operation);
        for (int i = 0; i < fields.length; i += 2) {
            if (fields[i + 1] != null) {
                request.addParameter(fields[i], fields[i + 1]);
            }
        }
        response = pages.send(request);
    }

    private void answerTheLogOn(TeleplanResponse reply) {
        when(teleplan.login("fake-user", "fake-pass")).thenReturn(reply);
    }

    private void answerTheDownload(TeleplanResponse reply) {
        when(teleplan.getAsciiFile(anyString())).thenReturn(reply);
        when(teleplan.getRemittance(true)).thenReturn(reply);
    }

    /** What Teleplan's last line says; without a file name there is no file to open. */
    private static TeleplanResponse reply(String result, String filename, String messages) {
        TeleplanResponse reply = mock(TeleplanResponse.class);
        when(reply.getResult()).thenReturn(result);
        when(reply.isSuccess()).thenReturn("SUCCESS".equals(result));
        when(reply.getMsgs()).thenReturn(messages);
        when(reply.getRealFilename()).thenReturn(filename);
        when(reply.getFile()).thenThrow(new SecurityException("synthetic: no file"));
        return reply;
    }

    private void verifyNothingStored() {
        verify(account, never()).saveLogOn(any(), any());
        verify(account, never()).savePassword(any());
        verify(account, never()).saveSequenceNumber(anyInt());
    }

    private void assertPage(String page) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
        if (page.equals("teleplan/ManageTeleplan")) {
            ManageTeleplanViewModel model = (ManageTeleplanViewModel) request.getAttribute("page");
            assertThat(model.userNameStored()).isEqualTo(OVERVIEW.userNameStored());
            assertThat(model.lastSequenceNumber()).isEqualTo(OVERVIEW.lastSequenceNumber());
            assertThat(model.dataCenterId()).isEqualTo(
                    io.github.carlos_emr.CarlosProperties.getInstance().getProperty("dataCenterId", "Not Set"));
        }
    }

    private String error() {
        return (String) request.getAttribute("error");
    }

    private String message() {
        return (String) request.getAttribute("message");
    }
}
