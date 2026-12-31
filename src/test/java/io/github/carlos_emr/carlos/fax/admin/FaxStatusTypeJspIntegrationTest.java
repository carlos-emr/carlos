/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.fax.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.fax.core.FaxPreviewService;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The page "Manage Faxes" and the table of its search: names, type of the fax (it also titles the preview) and buttons. */
@DisplayName("Manage Faxes, the page and its table")
@Tag("integration")
@Tag("fax")
class FaxStatusTypeJspIntegrationTest {
    private static final String LIST = "/WEB-INF/jsp/admin/faxStatusResults.jsp";
    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);
    private static final FaxJobDao FAXES = mock(FaxJobDao.class);
    private static final FaxClientLogDao LOGS = mock(FaxClientLogDao.class);
    private static final FaxConfigDao ACCOUNTS = mock(FaxConfigDao.class);
    private static final ProviderDataDao PROVIDERS = mock(ProviderDataDao.class);
    private static final DemographicDao PATIENTS = mock(DemographicDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(LIST, "/WEB-INF/jsp/admin/manageFaxes.jsp", "/WEB-INF/jsp/includes/spinner.jspf")
                .grantRole("admin", "x", RIGHTS)
                .controller(ManageFaxesController.class, () -> new ManageFaxesController(
                        new ManageFaxesViewModelAssembler(PROVIDERS, ACCOUNTS),
                        new FaxQueueViewModelAssembler(RIGHTS, FAXES, LOGS, ACCOUNTS, PROVIDERS, PATIENTS),
                        mock(FaxPreviewService.class), mock(FaxCancellationService.class), mock(FaxJobPersister.class),
                        mock(FaxManager.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "DOCUMENT,      FAKE-scan.pdf,                 DOCUMENT",
            "DOCUMENT,      FAKE-Consult-letter.pdf,       DOCUMENT",
            "DOCUMENT,      FAKE-prescription-history.pdf, DOCUMENT",
            "FORM,          FAKE-form.pdf,                 FORM",
            "EFORM,         FAKE-Consult-eform.pdf,        EFORM",
            "RX,            FAKE-scan.pdf,                 PRESCRIPTION",
            "CONSULTATION,  FAKE-scan.pdf,                 CONSULT",
            "FAKE_NEW_TYPE, FAKE-scan.pdf,                 FAX"})
    void shouldShowTheLoggedType_forOutgoingFax(String loggedType, String fileName, String shown) throws Exception {
        assertThat(type(outgoing(fileName), log(loggedType))).isEqualTo(shown);
    }

    @ParameterizedTest
    @CsvSource({
            "FAKE-scan.pdf,             EFORM",
            "FAKE-Consult-letter.pdf,   CONSULT",
            "FAKE-prescription.pdf,     PRESCRIPTION"})
    void shouldGuessFromTheFileName_withoutLoggedType(String fileName, String shown) throws Exception {
        assertThat(type(outgoing(fileName))).isEqualTo(shown);
        assertThat(type(outgoing(fileName), log(null))).isEqualTo(shown);
    }

    @Test
    void shouldShowReceivedFax_forIncomingFax() throws Exception {
        FaxJob received = outgoing("FAKE-Consult.pdf");
        received.setDirection(FaxJob.Direction.IN);
        received.setStatus(FaxJob.STATUS.RECEIVED);

        assertThat(type(received)).isEqualTo("RECEIVED FAX");
    }

    @BeforeEach
    void storeAccountsAndNames() {
        reset(RIGHTS, PROVIDERS, PATIENTS, LOGS);
        when(RIGHTS.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        FaxConfig usable = account("4165550101", FaxConfig.ProviderType.SRFAX, true);
        FaxConfig retired = account("4165550102", FaxConfig.ProviderType.MIDDLEWARE, false);
        FaxConfig off = account("4165550103", FaxConfig.ProviderType.SRFAX, false);
        when(ACCOUNTS.findAll(any(), any())).thenReturn(List.of(usable, retired, off));
    }

    private static FaxConfig account(String line, FaxConfig.ProviderType provider, boolean active) {
        FaxConfig account = new FaxConfig();
        account.setFaxNumber(line);
        account.setFaxUser("FAKE<" + line);
        account.setProviderType(provider);
        account.setActive(active);
        return account;
    }

    /** The one row of a search that finds this fax. */
    private static Element row(FaxJob fax, FaxClientLog... logs) throws Exception {
        when(FAXES.getFaxStatusByDateDemographicProviderStatusTeam(any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(fax));
        when(LOGS.findClientLogbyFaxIds(List.of(7001))).thenReturn(List.of(logs));
        return server.open("/admin/ManageFaxesSearch").post().render(setup -> PageServletFixture.signIn(setup.getSession()))
                .assertOk().document().expectFirst("#content tbody tr");
    }

    private static String type(FaxJob fax, FaxClientLog... logs) throws Exception {
        return row(fax, logs).expectFirst("#faxType_7001").text();
    }

    private static List<String> actions(FaxJob fax) throws Exception {
        return row(fax).select("button").eachAttr("data-fax-action");
    }

    @ParameterizedTest
    @CsvSource({
            "ERROR,     4165550101, OUT, view resend complete",
            "ERROR,     4165550103, OUT, view complete",
            "ERROR,     ,           IN,  view complete",
            "COMPLETE,  4165550101, OUT, view resend",
            "COMPLETE,  4165550102, OUT, view",
            "WAITING,   4165550101, OUT, view cancel",
            "WAITING,   4165550102, OUT, view cancel",
            "WAITING,   4165550103, OUT, view",
            "SENT,      4165550101, OUT, view cancel",
            "SENT,      4165550102, OUT, view",
            "UNKNOWN,   4165550102, OUT, view delivered notDelivered",
            "UNKNOWN,   ,           OUT, view",
            "UNKNOWN,   4165550101, IN,  view",
            "RECEIVED,  4165550101, IN,  view",
            "RESENT,    4165550101, OUT, view",
            "CANCELLED, 4165550101, OUT, view",
            "RESOLVED,  4165550101, OUT, view",
            ",          4165550101, OUT, view"})
    void shouldOfferOnlyWhatIsPossible_forStatusAndLine(FaxJob.STATUS status, String line, FaxJob.Direction direction,
            String actions) throws Exception {
        FaxJob fax = outgoing("FAKE.pdf");
        fax.setStatus(status);
        fax.setFax_line(line);
        fax.setDirection(direction);

        assertThat(String.join(" ", actions(fax))).isEqualTo(actions);
    }

    @Test
    void shouldOfferOnlyTheView_withoutTheRightToChange() throws Exception {
        when(RIGHTS.hasPrivilege(any(), anyString(), eq("w"), nullable(String.class))).thenReturn(false);
        FaxJob fax = outgoing("FAKE.pdf");
        fax.setFax_line("4165550101");

        assertThat(actions(fax)).containsExactly("view");
    }

    @Test
    void shouldOfferTheLocalCancellation_onlyForRetiredLineThatNeverSent() throws Exception {
        FaxJob fax = outgoing("FAKE.pdf");
        fax.setFax_line("4165550102");
        assertThat(row(fax).expectFirst("#cancel_7001").attr("data-local-only")).isEqualTo("true");
        fax.setFax_line("4165550101");
        assertThat(row(fax).expectFirst("#cancel_7001").attr("data-local-only")).isEqualTo("false");
        fax.setFax_line("4165550102");
        fax.setJobId(5L);
        assertThat(row(fax).select("#cancel_7001")).isEmpty();
    }

    @Test
    void shouldShowNamesAsText_forProviderPatientAndProviderAnswer() throws Exception {
        ProviderData provider = new ProviderData();
        provider.setLastName("FAKE<b>Last");
        provider.setFirstName("First");
        when(PROVIDERS.find((Object) "999998")).thenReturn(provider);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE\"<Patient");
        patient.setFirstName("Ann");
        when(PATIENTS.getDemographic("12")).thenReturn(patient);
        FaxJob fax = outgoing("FAKE.pdf");
        fax.setStatus(FaxJob.STATUS.ERROR);
        fax.setFax_line("4165550101");
        fax.setOscarUser("999998");
        fax.setUser("FAKE&account");
        fax.setDemographicNo(12);
        fax.setRecipient("FAKE <Clinic>");
        fax.setStatusString("No \"answer\" <1>");
        fax.setDestination("555-\"0100");

        Element row = row(fax);

        assertThat(row.child(1).text()).isEqualTo("FAKE<b>Last, First(FAKE&account)");
        assertThat(row.expectFirst("#patientName_7001").text()).isEqualTo(patient.getDisplayName()).contains("<Patient");
        assertThat(row.child(3).text()).isEqualTo("FAKE <Clinic>");
        assertThat(row.child(5).text()).isEqualTo("No \"answer\" <1>").isEqualTo(row.child(5).attr("title"));
        assertThat(row.expectFirst("#resend_7001").attr("data-destination")).isEqualTo("555-\"0100");
        String cell = row.expectFirst("[data-job-id=7001]").attr("data-status");
        assertThat(row.getElementById(cell).text()).isEqualTo("ERROR");
    }

    @Test
    @DisplayName("should show the number of a provider or patient that is not there any more, and no name for none")
    void shouldShowNumber_forMissingRecord() throws Exception {
        FaxJob fax = outgoing("FAKE.pdf");
        fax.setOscarUser("555");
        fax.setDemographicNo(13);
        fax.setStamp(null);
        assertThat(row(fax).child(1).text()).isEqualTo("555()");
        assertThat(row(fax).child(2).text()).isEqualTo("13");
        assertThat(row(fax).child(6).text()).isEmpty();
        fax.setOscarUser(null);
        fax.setDemographicNo(0);
        assertThat(row(fax).child(1).text()).isEqualTo("N/A()");
        assertThat(row(fax).child(2).text()).isEqualTo("N/A");
    }

    @Test
    void shouldFillTheListsOfTheSearch_onThePage() throws Exception {
        ProviderData second = provider("2", "FAKE-Zed", "Zoe");
        ProviderData first = provider("1", "FAKE-<Alpha", "Al");
        when(PROVIDERS.findAll(false)).thenReturn(List.of(second, first));

        Document page = server.open("/admin/ViewManageFaxes").header("Accept-Language", "en")
                .render(setup -> PageServletFixture.signIn(setup.getSession())).assertOk().document();

        Element form = page.expectFirst("#reportForm");
        assertThat(form.attr("action")).endsWith("/admin/ManageFaxesSearch");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.select("[name=method]")).isEmpty();
        assertThat(form.select("[name=oscarUser] option").eachAttr("value")).containsExactly("-1", "1", "2");
        assertThat(form.select("[name=oscarUser] option").eachText()).contains("FAKE-<Alpha, Al", "FAKE-Zed, Zoe");
        assertThat(form.select("[name=team] option").eachText()).contains("FAKE<4165550101");
        assertThat(form.select("[name=status] option")).hasSize(FaxJob.STATUS.values().length + 1);
        assertThat(form.expectFirst("[name=status] option[value=RESENT]").text()).isEqualTo("RE-SENT");
        assertThat(page.expectFirst("script[src*=manageFaxes.js]").attr("data-resend-prompt")).isNotBlank();
    }

    private static ProviderData provider(String number, String last, String first) {
        ProviderData provider = new ProviderData();
        provider.set(number);
        provider.setLastName(last);
        provider.setFirstName(first);
        return provider;
    }

    private static FaxJob outgoing(String fileName) {
        FaxJob fax = new FaxJob();
        fax.setId(7001);
        fax.setDirection(FaxJob.Direction.OUT);
        fax.setStatus(FaxJob.STATUS.WAITING);
        fax.setFile_name(fileName);
        fax.setStamp(new Date());
        return fax;
    }

    private static FaxClientLog log(String transactionType) {
        FaxClientLog log = new FaxClientLog();
        log.setFaxId(7001);
        log.setTransactionType(transactionType);
        return log;
    }
}
