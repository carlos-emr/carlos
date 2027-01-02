/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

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
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanSubmission;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchPublisher;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportCoordinator;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanExportErrors;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanScopeResolver;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The user has a practitioner number that nobody else holds, and the rights that each test gives. */
@DisplayName("TeleplanFileController")
@Tag("unit")
@Tag("billing")
class TeleplanFileControllerUnitTest {

    private static final String USER = "999998";
    private static final String PRACTITIONER = "12345";
    private static final String OTHER_PRACTITIONER = "54321";

    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderDataDao providerData = mock(ProviderDataDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final TeleplanExportCoordinator exports = mock(TeleplanExportCoordinator.class);
    private final TeleplanBatchPublisher publisher = mock(TeleplanBatchPublisher.class);
    private final BillingmasterDAO bills = mock(BillingmasterDAO.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final BillActivityDao activities = mock(BillActivityDao.class);
    private final TeleplanSubmissionViewModelAssembler submissionViewModel =
            mock(TeleplanSubmissionViewModelAssembler.class);
    private final TeleplanSimulationViewModelAssembler simulationViewModel =
            mock(TeleplanSimulationViewModelAssembler.class);
    private final TeleplanFileController controller = new TeleplanFileController(rights,
            new TeleplanScopeResolver(rights, providerData, mock(SiteDao.class), providers), exports, publisher, bills,
            patients, activities,
            mock(io.github.carlos_emr.carlos.commn.dao.BillingDao.class),
            mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao.class),
            mock(io.github.carlos_emr.carlos.commn.dao.BillingServiceDao.class),
            mock(io.github.carlos_emr.carlos.commn.dao.PropertyDao.class),
            mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.LogTeleplanTxDao.class),
            mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanSubmissionLinkDao.class),
            submissionViewModel,
            simulationViewModel);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Model model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private final TeleplanSubmission submission = mock(TeleplanSubmission.class);
    private boolean moreInvoices;
    private MockedConstruction<TeleplanFileWriter> writers;
    private MockedConstruction<BillActivityDAO> sequences;

    @BeforeEach
    void setUp() throws Exception {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        Provider provider = new Provider();
        provider.setProviderNo(USER);
        user.setLoggedInProvider(provider);
        ProviderData own = practitioner(USER, PRACTITIONER);
        when(providerData.findByProviderNo(USER)).thenReturn(own);
        when(providerData.findAllBilling("1")).thenReturn(List.of(own, practitioner("102", OTHER_PRACTITIONER)));
        when(providers.getBillableProvidersByOHIPNo(PRACTITIONER)).thenReturn(List.of(provider));

        when(exports.generate(any())).thenAnswer(export -> export.<Callable<?>>getArgument(0).call());
        doAnswer(batch -> batch.<Supplier<TeleplanBatchPublisher.Batch>>getArgument(1).get())
                .when(publisher).publish(nullable(String.class), any());
        when(submission.getNumClaims()).thenReturn(1);
        when(submission.getHtmlFile()).thenReturn("preview");
        cover(PRACTITIONER);
        writers = mockConstruction(TeleplanFileWriter.class, (writer, _) -> {
            when(writer.getSubmission(any(), eq(false), any(), any())).thenReturn(submission);
            when(writer.hasMoreInvoices()).thenReturn(moreInvoices);
            when(writer.preview(any(), any(), any(), any(), any())).thenReturn(submission);
        });
        sequences = mockConstruction(BillActivityDAO.class, (sequence, _) -> {
            when(sequence.getNextMonthlySequence("")).thenReturn("1");
            when(sequence.getMonthCode()).thenReturn("J");
        });
    }

    @AfterEach
    void tearDown() {
        writers.close();
        sequences.close();
    }

    @Nested
    class Opening {

        /** The menu opens the page and a link names a year; a GET made and stored a claim file (issue #4439). */
        @ParameterizedTest
        @ValueSource(strings = {
                "/billing/CA/BC/GenerateTeleplanFile", "/billing/CA/BC/ViewBillingTeleplanGroupReport"})
        void shouldShowThePageAndMakeNoFile_whenTheUserMayReadBilling(String address) throws Exception {
            held.add("_billing:r");

            assertThat(send("GET", address, "year", "2025").getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp");

            assertNothingRead();
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/billing/CA/BC/GenerateTeleplanFile", "/billing/CA/BC/ViewBillingTeleplanGroupReport"})
        void shouldRefuseThePage_whenTheUserMayOnlyReadReports(String address) throws Exception {
            held.addAll(Set.of("_report:r", "_admin.reporting:r", "_admin:r"));

            assertThat(send("GET", address).getStatus()).isEqualTo(403);
        }

        /** The page offers only what the user may generate, send and download. */
        @ParameterizedTest
        @CsvSource({"_billing:r, false, true, false", "_billing:w, true, true, false", "_admin.billing:w, true, true, true"})
        void shouldTellThePageWhatToOffer_whenItIsOpened(String right, boolean generatesOwn, boolean readsOwn,
                boolean generatesAll) {
            held.add(right);
            TeleplanSubmissionViewModelAssembler realAssembler = new TeleplanSubmissionViewModelAssembler(
                    activities, providerData, mock(io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.class),
                    new TeleplanScopeResolver(rights, providerData, mock(SiteDao.class), providers));
            when(submissionViewModel.assemble(eq("2025"), eq(user), nullable(String.class), eq(false)))
                    .thenAnswer(call -> realAssembler.assemble(
                            call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3)));

            controller.show("2025", user, model);

            TeleplanSubmissionViewModel page = (TeleplanSubmissionViewModel) model.getAttribute("page");
            assertThat(page.thisYear()).isEqualTo("2025");
            assertThat(page.canGenerate()).isEqualTo(generatesOwn);
            assertThat(page.canGenerateAll()).isEqualTo(generatesAll);
            assertThat(page.providers().stream().map(TeleplanSubmissionViewModel.ProviderOption::ohipNo).toList())
                    .isEqualTo(generatesAll ? List.of(PRACTITIONER, OTHER_PRACTITIONER)
                            : (generatesOwn ? List.of(PRACTITIONER) : List.of()));
            assertThat(readsOwn).isTrue();
        }
    }

    @Nested
    class Generation {

        @BeforeEach
        void setUp() {
            held.addAll(Set.of("_billing:r", "_billing:w"));
        }

        @Test
        void shouldMakeTheFile_whenTheFormNamesThePractitioner() throws Exception {
            MockHttpServletResponse answer =
                    send("POST", "/billing/CA/BC/GenerateTeleplanFile", "providers", PRACTITIONER);

            assertThat(answer.getStatus()).isEqualTo(200);
            assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp");
            assertThat(billed()).containsExactly(PRACTITIONER);
            verify(submission).prepareBatch(startsWith("HJ"), eq("J"), eq("1"), eq(USER), any(TeleplanSubmission.BatchDaos.class));
        }

        /** What the writer has made goes to the directory of the clinic as it is, to the byte. */
        @Test
        void shouldPublishTheTextOfTheWriterUnchanged_whenTheFileIsMade() throws Exception {
            var made = new TeleplanBatchPublisher.Batch("HJ001", "VS1A12340000001\r\nC02A1234 \u00c9\r\n",
                    "<html>FAKE</html>", () -> 1);
            when(submission.prepareBatch(anyString(), anyString(), anyString(), anyString(), any(TeleplanSubmission.BatchDaos.class))).thenReturn(made);
            List<TeleplanBatchPublisher.Batch> published = new ArrayList<>();
            doAnswer(batch -> published.add(batch.<Supplier<TeleplanBatchPublisher.Batch>>getArgument(1).get()))
                    .when(publisher).publish(eq("/FAKE/home"), any());

            try (ClinicSettings _ = new ClinicSettings().set("HOME_DIR", "/FAKE/home").set("dataCenterId", "A1234")) {
                generate(PRACTITIONER);
            }

            assertThat(error()).isNull();
            assertThat(published).singleElement().isSameAs(made);
            verify(writers.constructed().getFirst()).getSubmission(eq(user), eq(false), any(), eq("A1234"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"_billing:r", "_admin.billing:w"})
        void shouldMakeNoFile_whenTheUserMayNotWriteBilling(String right) throws Exception {
            held.clear();
            held.add(right);

            assertThat(send("POST", "/billing/CA/BC/GenerateTeleplanFile", "providers", PRACTITIONER).getStatus())
                    .isEqualTo(403);
            assertNothingRead();
        }

        @Test
        void shouldBillEveryPractitioner_whenAnAdministratorChoosesAll() throws Exception {
            held.add("_admin.billing:w");
            cover(PRACTITIONER, OTHER_PRACTITIONER);

            generate("all");

            assertThat(error()).isNull();
            assertThat(billed()).containsExactly(PRACTITIONER, OTHER_PRACTITIONER);
            verify(submission).prepareBatch(anyString(), anyString(), anyString(), anyString(), any(TeleplanSubmission.BatchDaos.class));
        }

        /** All practitioners would mark the claims of everybody as billed. */
        @ParameterizedTest
        @ValueSource(strings = {"all", OTHER_PRACTITIONER})
        void shouldMakeNoFile_whenTheSelectionReachesPastTheUser(String selection) {
            assertThatThrownBy(() -> generate(selection)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            assertNothingRead();
        }

        /**
         * A corrected invoice can carry a claim of another practitioner under the user's own number, and a claim without
         * a practitioner cannot be told apart from one.
         */
        @ParameterizedTest
        @NullSource
        @ValueSource(strings = OTHER_PRACTITIONER)
        void shouldMakeNoFile_whenAClaimOfAnotherPractitionerWouldGoOut(String practitioner) {
            cover(PRACTITIONER, practitioner);

            assertThatThrownBy(() -> generate(PRACTITIONER)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");

            verify(submission, never()).prepareBatch(any(), any(), any(), any(), any());
            assertThat(sequences.constructed()).isEmpty();
        }

        /** An empty batch was written and took a number of the sequence. */
        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "  "})
        void shouldAskForAPractitioner_whenNoneIsChosen(String selection) {
            generate(selection);

            assertThat(error()).isEqualTo("Select a provider to generate the Teleplan file.");
            assertNothingRead();
        }

        @Test
        void shouldKeepTheSequence_whenThePractitionerHasNoClaims() {
            when(submission.getNumClaims()).thenReturn(0);

            generate(PRACTITIONER);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(error()).isEqualTo("No eligible claims in the selected Teleplan batch");
            assertThat(sequences.constructed()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldTellThePageWhetherClaimsRemain_whenTheFileIsMade(boolean remaining) {
            moreInvoices = remaining;

            generate(PRACTITIONER);

            assertThat(model.getAttribute("teleplanMoreInvoices")).isEqualTo(remaining);
            assertThat(error()).isNull();
        }

        @Test
        void shouldAskToTryAgain_whileAnotherExportRuns() throws Exception {
            doThrow(new IllegalStateException("Another Teleplan export is running; retry when it finishes"))
                    .when(exports).generate(any());

            generate(PRACTITIONER);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(error()).isEqualTo("Another Teleplan export is running; retry when it finishes");
            assertThat(writers.constructed()).isEmpty();
        }

        @Test
        void shouldNameTheInvoiceToCorrect_whenOneClaimStopsTheFile() {
            when(submission.prepareBatch(anyString(), anyString(), anyString(), anyString(), any(TeleplanSubmission.BatchDaos.class))).thenThrow(
                    new TeleplanExportErrors.InvoiceFailure("41",
                            new IllegalArgumentException("Teleplan records require printable ASCII characters")));

            generate(PRACTITIONER);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(error()).isEqualTo("Invoice 41 \u2014 Teleplan records require printable ASCII characters");
        }

        private void generate(String selection) {
            TeleplanSubmissionViewModel page = new TeleplanSubmissionViewModel(
                    "2026", "#B1D3EF", List.of("2026"), true, true, List.of(), List.of(), null, moreInvoices);
            when(submissionViewModel.assemble(nullable(String.class), eq(user), nullable(String.class),
                    eq(moreInvoices))).thenReturn(page);
            assertThat(controller.generate(selection, null, user, response, model))
                    .isEqualTo("billing/CA/BC/TeleplanSubmission");
            assertThat(model.containsAttribute("page")).isTrue();
        }

        private Object error() {
            return model.getAttribute("error");
        }

        private List<String> billed() throws Exception {
            var chosen = ArgumentCaptor.forClass(io.github.carlos_emr.carlos.providers.data.ProviderData[].class);
            verify(writers.constructed().getFirst()).getSubmission(any(), eq(false), chosen.capture(), any());
            return practitionerNumbers(chosen);
        }
    }

    @Nested
    class Simulation {

        private static final String ADDRESS = "/billing/CA/BC/SimulateTeleplanFile";

        @BeforeEach
        void setUp() {
            held.addAll(Set.of("_billing:r", "_admin.billing:w"));
        }

        @ParameterizedTest
        @CsvSource(nullValues = "OPEN", value = {
                "2026-11-01, 2026-11-01, 2026-11-01, 2026-11-01",
                "'',         2026-11-01, OPEN,       2026-11-01",
                "2026-11-01, OPEN,       2026-11-01, OPEN",
                "OPEN,       OPEN,       OPEN,       OPEN"
        })
        void shouldPreviewTheFileWithoutMakingOne_whenAPractitionerIsChosen(String from, String through,
                LocalDate first, LocalDate last) throws Exception {
            assertThat(send("GET", ADDRESS, "providers", PRACTITIONER, "xml_vdate", from,
                    "xml_appointment_date", through).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/billing/CA/BC/TeleplanSimulation.jsp");

            var chosen = ArgumentCaptor.forClass(io.github.carlos_emr.carlos.providers.data.ProviderData[].class);
            verify(writers.constructed().getFirst()).preview(any(), chosen.capture(), any(), eq(first), eq(last));
            assertThat(practitionerNumbers(chosen)).containsExactly(PRACTITIONER);
            verify(submission, never()).prepareBatch(any(), any(), any(), any(), any());
            assertThat(sequences.constructed()).isEmpty();
            verifyNoInteractions(publisher);
        }

        @Test
        void shouldPreviewEveryPractitioner_whenAllAreChosen() throws Exception {
            TeleplanSimulationViewModelAssembler realAssembler = new TeleplanSimulationViewModelAssembler(providerData);
            when(simulationViewModel.assemble(eq("all"), nullable(String.class), nullable(String.class),
                    nullable(String.class), eq("preview")))
                    .thenAnswer(call -> realAssembler.assemble(call.getArgument(0), call.getArgument(1),
                            call.getArgument(2), call.getArgument(3), call.getArgument(4)));

            controller.simulate("all", null, null, user, model);

            TeleplanSimulationViewModel page = (TeleplanSimulationViewModel) model.getAttribute("page");
            assertThat(page.hasReport()).isTrue();
            assertThat(page.fallbackText()).isEqualTo("preview");
            var chosen = ArgumentCaptor.forClass(io.github.carlos_emr.carlos.providers.data.ProviderData[].class);
            verify(writers.constructed().getFirst()).preview(any(), chosen.capture(), any(), eq(null), eq(null));
            assertThat(practitionerNumbers(chosen)).containsExactly(PRACTITIONER, OTHER_PRACTITIONER);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", " "})
        void shouldOnlyShowTheForm_whenNoPractitionerIsChosen(String selection) throws Exception {
            TeleplanSimulationViewModel empty = new TeleplanSimulationViewModel(
                    List.of(), selection, "2026-11-01", null, null, false, List.of(), null);
            when(simulationViewModel.assemble(nullable(String.class), eq("2026-11-01"), eq(null), eq(null), eq(null)))
                    .thenReturn(empty);

            assertThat(controller.simulate(selection, "2026-11-01", null, user, model))
                    .isEqualTo("billing/CA/BC/TeleplanSimulation");

            assertThat(model.getAttribute("page")).isSameAs(empty);
            assertNothingRead();
        }

        @ParameterizedTest
        @CsvSource({"invalid, 2026-11-01", "2026-11-01, 2026-13-01", "2026-11-02, 2026-11-01"})
        void shouldAnswer400_whenTheDatesAreNoPeriod(String from, String through) throws Exception {
            assertThat(send("GET", ADDRESS, "providers", PRACTITIONER, "xml_vdate", from,
                    "xml_appointment_date", through).getStatus()).isEqualTo(400);
            assertNothingRead();
        }

        /** The preview shows claims of every practitioner, so it needs the right to administer billing as well. */
        @ParameterizedTest
        @CsvSource({"_billing:r, _admin.billing:r, 403", "_admin.billing:w, _admin:w, 403", "_billing:r, _admin:w, 200",
                "_billing:r, _admin.billing:w, 200"})
        void shouldNeedBothRights_beforeTheFormIsShown(String first, String second, int status) throws Exception {
            held.clear();
            held.addAll(Set.of(first, second));

            assertThat(send("GET", ADDRESS).getStatus()).isEqualTo(status);
            assertNothingRead();
        }
    }

    /** The links of the list of batches led to an address that nothing answered (issue #4439). */
    @Nested
    class Download {

        private static final String ADDRESS = "/billing/CA/BC/DownloadBilling";
        private static final String CLAIM_FILE = "HJ261022_101500_001";
        private static final String REPORT = "HJ261022_101500_001.html";
        private static final String CLAIMS = "VS1FAKE00001\r\nC02FAKE0000100100\r\n";

        @TempDir
        private Path files;
        private final ClinicSettings settings = new ClinicSettings();
        private MockedStatic<LogAction> audit;

        @BeforeEach
        void setUp() throws IOException {
            settings.set("HOME_DIR", files.toString());
            Files.writeString(files.resolve(CLAIM_FILE), CLAIMS, StandardCharsets.ISO_8859_1);
            Files.writeString(files.resolve(REPORT), "<html>report</html>", StandardCharsets.ISO_8859_1);
            held.add("_billing:r");
            nameInABatchOf(PRACTITIONER);
            audit = mockStatic(LogAction.class);
        }

        @AfterEach
        void tearDown() {
            audit.close();
            settings.close();
        }

        @Test
        void shouldHandOutTheFileAndRecordIt_whenItIsInTheScopeOfTheUser() throws Exception {
            MockHttpServletResponse answer = download(CLAIM_FILE, "msp");

            assertThat(answer.getStatus()).isEqualTo(200);
            assertThat(answer.getContentAsString(StandardCharsets.ISO_8859_1)).isEqualTo(CLAIMS);
            assertThat(answer.getContentLength()).isEqualTo(CLAIMS.length());
            assertThat(answer.getContentType()).startsWith("application/octet-stream");
            assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(answer.getHeader("Content-Disposition"))
                    .isEqualTo("attachment; filename=\"" + CLAIM_FILE + "\"");
            audit.verify(() -> LogAction.addLogStrict(eq(USER), eq(LogConst.READ), eq(LogConst.CON_BILLING),
                    eq(CLAIM_FILE), any(), nullable(String.class), nullable(String.class)));
        }

        @Test
        void shouldHandOutNothing_whenTheAuditEntryCannotBeWritten() throws Exception {
            audit.when(() -> LogAction.addLogStrict(any(), any(), any(), eq(CLAIM_FILE), any(), any(), any()))
                    .thenThrow(new IllegalStateException("synthetic audit failure"));

            MockHttpServletResponse answer = download(CLAIM_FILE, "msp");

            assertThat(answer.getStatus()).isEqualTo(500);
            assertThat(answer.getContentAsByteArray()).isEmpty();
            assertThat(answer.getHeader("Content-Disposition")).isNull();
            assertThat(answer.getContentType()).isNull();
        }

        @ParameterizedTest
        @CsvSource(nullValues = "NONE", value = {
                CLAIM_FILE + ", NONE,    200",
                CLAIM_FILE + ", msp,     200",
                REPORT + ",     html,    200",
                REPORT + ",     msp,     404",
                CLAIM_FILE + ", html,    404",
                CLAIM_FILE + ", invalid, 400"
        })
        void shouldHandOutOnlyTheWantedKind_whenTheLinkNamesOne(String name, String type, int status) throws Exception {
            MockHttpServletResponse answer = download(name, type);

            assertThat(answer.getStatus()).isEqualTo(status);
            assertThat(answer.getContentAsByteArray().length > 0).isEqualTo(status == 200);
        }

        @Test
        void shouldRefuseTheFile_whenItHoldsClaimsOfAnotherPractitioner() throws Exception {
            nameInABatchOf(OTHER_PRACTITIONER);

            assertRefused(download(CLAIM_FILE, null), 403);
        }

        @Test
        void shouldRefuseTheFile_whenItIsOfAnotherSite() throws Exception {
            held.addAll(Set.of("_admin.billing:r", "_site_access_privacy:r"));
            ProviderData own = practitioner(USER, PRACTITIONER);
            when(providerData.findByProviderSite(USER)).thenReturn(List.of(own));
            nameInABatchOf(OTHER_PRACTITIONER);

            try (var sites = mockStatic(IsPropertiesOn.class)) {
                sites.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
                assertRefused(download(CLAIM_FILE, null), 403);
            }
        }

        @Test
        void shouldRefuseTheFile_whenTheUserMayNotReadBilling() throws Exception {
            held.clear();

            assertRefused(download(CLAIM_FILE, null), 403);
            verifyNoInteractions(activities);
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = {"", "../" + CLAIM_FILE, "sub/" + CLAIM_FILE, "..", ".hidden", "/etc/passwd", "a\\b"})
        void shouldAnswer400_whenTheNameIsNotOneFileName(String name) throws Exception {
            assertRefused(download(name, null), 400);
            verifyNoInteractions(activities);
        }

        /** HOME_DIR holds other files of the billing too. */
        @Test
        void shouldAnswer404_whenNoBatchNamesTheFile() throws Exception {
            Files.writeString(files.resolve("OTHER_FILE"), "FAKE other billing output", StandardCharsets.ISO_8859_1);

            assertRefused(download("OTHER_FILE", null), 404);
        }

        @Test
        void shouldAnswer404_whenTheFileIsNotOnDisk() throws Exception {
            Files.delete(files.resolve(CLAIM_FILE));

            assertRefused(download(CLAIM_FILE, null), 404);
        }

        @Test
        void shouldAnswer404_whenTheClinicHasNoDirectoryForTheFiles() throws Exception {
            settings.set("HOME_DIR", null);

            assertRefused(download(CLAIM_FILE, null), 404);
        }

        private MockHttpServletResponse download(String name, String type) throws Exception {
            return send("GET", ADDRESS, "filename", name, "type", type);
        }

        private void nameInABatchOf(String practitioner) {
            BillActivity batch = new BillActivity();
            batch.setOhipFilename(CLAIM_FILE);
            batch.setHtmlFilename(REPORT);
            batch.recordTeleplanMspPractitioners(List.of(practitioner));
            batch.recordTeleplanHtmlPractitioners(List.of(practitioner));
            when(activities.findCurrentByFilename(CLAIM_FILE)).thenReturn(List.of(batch));
            when(activities.findCurrentByFilename(REPORT)).thenReturn(List.of(batch));
        }

        private void assertRefused(MockHttpServletResponse answer, int status) throws Exception {
            assertThat(answer.getStatus()).isEqualTo(status);
            assertThat(answer.getContentAsByteArray()).isEmpty();
            audit.verifyNoInteractions();
        }
    }

    /** @param fields names and values by turns; a field without a value is not sent */
    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        try (ClinicSettings _ = new ClinicSettings().set("billregion", "BC");
             PageServletFixture pages = PageServletFixture.with(rights, TeleplanFileController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            for (int i = 0; i < fields.length; i += 2) {
                if (fields[i + 1] != null) {
                    request.addParameter(fields[i], fields[i + 1]);
                }
            }
            return pages.send(request);
        }
    }

    private void cover(String... practitioners) {
        when(submission.getCoveredPractitioners()).thenReturn(new HashSet<>(Arrays.asList(practitioners)));
    }

    private static ProviderData practitioner(String providerNo, String number) {
        ProviderData practitioner = new ProviderData();
        practitioner.set(providerNo);
        practitioner.setOhipNo(number);
        return practitioner;
    }

    private static List<String> practitionerNumbers(
            ArgumentCaptor<io.github.carlos_emr.carlos.providers.data.ProviderData[]> chosen) {
        return Arrays.stream(chosen.getValue())
                .map(io.github.carlos_emr.carlos.providers.data.ProviderData::getOhip_no).toList();
    }

    private void assertNothingRead() {
        verify(providerData, never()).findAllBilling(anyString());
        assertThat(writers.constructed()).isEmpty();
        assertThat(sequences.constructed()).isEmpty();
        verifyNoInteractions(bills, patients, submission);
    }
}
