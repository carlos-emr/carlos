/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.nio.file.Path;
import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator.Scope;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.UnconfirmedSend;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.test.web.JspAccountRights;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The page offers only the practitioners, files and batches that its controllers accept from the user. */
@DisplayName("Generate Teleplan File page")
@Tag("integration")
@Tag("billing")
class TeleplanSubmissionJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp";
    private static final Scope CLINIC = new Scope(true, Set.of(), Set.of());
    private static final Scope OWN = new Scope(false, Set.of("999998"), Set.of("12345"));
    private static final Scope NOTHING = new Scope(false, Set.of(), Set.of());
    private static final String DOWNLOAD = "/carlos/billing/CA/BC/DownloadBilling?filename=";

    @TempDir
    static Path directory;
    private static final JspAccountRights ACCOUNT = new JspAccountRights();
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        ACCOUNT.hold(Map.of("_billing", "w")::get);
        List<BillActivity> batches = new ArrayList<>(List.of(
                batch(7, "A", "HJ_OWN", "12345", "12345"), batch(8, "S", "HJ_SENT", "12345", "12345"),
                batch(9, "A", "HJ_SHARED", "54321", "12345"), batch(10, "A", "HJ_OTHER", "54321", "54321"),
                batch(11, "A", "HJ_UNKNOWN", "12345", "12345"), batch(12, "A", "HJ_UNDER_WAY", "12345", "12345")));
        BillActivityDao activities = mock(BillActivityDao.class);
        when(activities.findCurrentByDateRange(any(), any())).thenReturn(batches);
        when(activities.findCurrentByFilename(any())).thenAnswer(asked -> batches.stream().filter(batch ->
                asked.getArgument(0).equals(batch.getOhipFilename())
                        || asked.getArgument(0).equals(batch.getHtmlFilename())).toList());
        TeleplanBatchSendService sends = mock(TeleplanBatchSendService.class);
        when(sends.unconfirmedSends()).thenReturn(Map.of(11, new UnconfirmedSend(42L, Instant.now(), true),
                12, new UnconfirmedSend(43L, Instant.now(), false)));
        List<ProviderData> practitioners = List.of(practitioner("12345", "OWN"), practitioner("54321", "OTHER"));
        ProviderDataDao providers = mock(ProviderDataDao.class);
        when(providers.findAllBilling("1")).thenReturn(practitioners);
        server = ACCOUNT.register(JspRenderServer.builder(directory)).jsp(PAGE).bean(BillActivityDao.class, activities)
                .bean(TeleplanBatchSendService.class, sends).bean(ProviderDataDao.class, providers).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldOfferEverything_whenTheUserMayBillForTheClinic() throws Exception {
        Document page = render(CLINIC, CLINIC, true);

        assertThat(page.select("form[method=post]")).singleElement().satisfies(form -> {
            assertThat(form.attr("action")).isEqualTo("/carlos/billing/CA/BC/GenerateTeleplanFile");
            assertThat(form.select("select[name=providers] option").eachAttr("value"))
                    .containsExactly("all", "12345", "54321");
        });
        assertThat(sent(page)).containsExactly("7", "9", "10", "11 again after 42");
        assertThat(page.select("a[href*=DownloadBilling]")).hasSize(12);
    }

    @Test
    void shouldOfferOnlyWhatTheControllersAccept_whenTheUserMayBillForHimself() throws Exception {
        Document page = render(OWN, OWN, false);

        assertThat(page.select("select[name=providers] option").eachAttr("value")).containsExactly("12345");
        assertThat(sent(page)).containsExactly("7", "11 again after 42");
        assertThat(page.select("a[href*=DownloadBilling]").eachAttr("href")).contains(
                        DOWNLOAD + "HJ_OWN%26&type=msp", DOWNLOAD + "HJ_OWN%26.html&type=html", DOWNLOAD + "HJ_SHARED%26.html&type=html")
                .noneMatch(link -> link.contains("HJ_SHARED%26&") || link.contains("HJ_OTHER"));
    }

    @Test
    void shouldOfferNoGeneration_whenTheUserMayOnlyReadBilling() throws Exception {
        Document page = render(OWN, NOTHING, false);

        assertThat(page.select("form")).isEmpty();
        assertThat(sent(page)).isEmpty();
        assertThat(page.select("a[href*=DownloadBilling]")).isNotEmpty();
    }

    @Test
    void shouldOfferNothing_whenNoScopeWasPublished() throws Exception {
        Document page = render(null, null, false);

        assertThat(page.select("form, a[href*=DownloadBilling]")).isEmpty();
        assertThat(sent(page)).isEmpty();
    }

    /** Another year's list belongs to this page; the preview, which the links once opened, has no list. */
    @Test
    void shouldOpenTheListOfAnotherYear_fromTheArchive() throws Exception {
        int year = Year.now().getValue();

        assertThat(render(CLINIC, CLINIC, true).select("#Layer2 a").eachAttr("href")).containsExactly(
                archive(year), archive(year - 1), archive(year - 2), archive(year - 3), archive(year - 4));
    }

    private static String archive(int year) {
        return "/carlos/billing/CA/BC/GenerateTeleplanFile?year=" + year;
    }

    /** The batches that the page can send, and after which upload one is sent again. */
    private static List<String> sent(Document page) {
        return page.select("button[onclick^=sendTeleplanFile]").stream().map(Element::attributes)
                .map(attributes -> attributes.get("onclick")
                        .replaceAll("sendTeleplanFile\\('(\\d+)', this\\);", "$1")
                        .replaceAll("sendTeleplanFile\\('(\\d+)', this, '(\\d+)'\\);", "$1 again after $2")).toList();
    }

    private static Document render(Scope read, Scope generate, boolean everybody) throws Exception {
        return server.render(PAGE, request -> {
            ACCOUNT.signIn(request);
            request.setAttribute(TeleplanSubmissionPage.SCOPE_ATTRIBUTE, read);
            request.setAttribute(TeleplanSubmissionPage.GENERATE_SCOPE_ATTRIBUTE, generate);
            request.setAttribute(TeleplanSubmissionPage.CAN_GENERATE_ALL_ATTRIBUTE, everybody);
        }).assertOk().document();
    }

    /** The names end in a character that a link must encode. */
    private static BillActivity batch(int id, String status, String name, String inClaimFile, String inReport) {
        BillActivity batch = mock(BillActivity.class);
        when(batch.getId()).thenReturn(id);
        when(batch.getStatus()).thenReturn(status);
        when(batch.getUpdateDateTime()).thenReturn(new Date());
        when(batch.getOhipFilename()).thenReturn(name + "&");
        when(batch.getHtmlFilename()).thenReturn(name + "&.html");
        when(batch.getTeleplanMspPractitioners()).thenReturn(List.of(inClaimFile));
        when(batch.getTeleplanHtmlPractitioners()).thenReturn(List.of(inReport));
        return batch;
    }

    private static ProviderData practitioner(String number, String name) {
        ProviderData practitioner = new ProviderData();
        practitioner.setOhipNo(number);
        practitioner.setLastName(name);
        practitioner.setFirstName("FAKE");
        return practitioner;
    }
}
