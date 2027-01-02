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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the ONE ID administration pages show after a filter or a posted value was refused, and
 * whose calls the gateway log lists. The real pages are compiled and rendered. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID administration pages: refusals and the gateway log's columns")
@ExtendWith(MockInvocationReleaseExtension.class)
class OneIdAdminPagesJspIntegrationTest {

    private static final String AUDIT = "/WEB-INF/jsp/admin/oneid/audit.jsp";
    private static final String GATEWAY_LOG = "/WEB-INF/jsp/admin/oneid/gatewayLog.jsp";
    private static final String UAO = "/WEB-INF/jsp/admin/oneid/uao.jsp";
    private static final String RECOVERY = "/WEB-INF/jsp/admin/oneid/recovery.jsp";
    private static final List<String> LANGUAGES = List.of("en", "fr", "es", "pl", "pt-BR");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        server = JspRenderServer.builder(directory).jsp(AUDIT, GATEWAY_LOG, UAO, RECOVERY).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should show whose call and which patient's each row is, with the clinical service's own reference")
    void shouldShowUserAndPatient_forEachCall() throws Exception {
        Document html = server.render(GATEWAY_LOG, request -> {
            OneIdGatewayTransactionLog call = new OneIdGatewayTransactionLog();
            call.setStartedAt(Instant.parse("2026-12-05T15:05:00Z"));
            call.setInitiatingProviderNo("900201");
            call.setDemographicNo(4711);
            call.setServiceCode("DHIR");
            call.setXLobTxId("FAKE-LOB-1");
            OneIdGatewayTransactionLog withoutPatient = new OneIdGatewayTransactionLog();
            withoutPatient.setInitiatingProviderNo("900202");
            request.setAttribute("oneIdGatewayRows", List.of(call, withoutPatient));
        }).assertOk().document();

        List<String> headings = html.select("thead th").eachText();
        assertThat(headings).contains("Provider No", "Demographic No", "X-LobTxId");
        List<Element> rows = html.select("tbody tr");
        assertThat(rows).allSatisfy(row -> assertThat(row.select("td")).hasSameSizeAs(headings));
        assertThat(cell(rows.get(0), headings, "Provider No")).isEqualTo("900201");
        assertThat(cell(rows.get(0), headings, "Demographic No")).isEqualTo("4711");
        assertThat(cell(rows.get(0), headings, "X-LobTxId")).isEqualTo("FAKE-LOB-1");
        assertThat(cell(rows.get(1), headings, "Provider No")).isEqualTo("900202");
        assertThat(cell(rows.get(1), headings, "Demographic No")).isEmpty();
    }

    @Test
    @DisplayName("should mark the filter that cannot be read, keep what was typed, and not say that nothing matches")
    void shouldMarkTheFilter_whenItCannotBeRead() throws Exception {
        for (String language : LANGUAGES) {
            Document html = server.request(GATEWAY_LOG).parameter("demographicNo", "5123456789")
                    .header("Accept-Language", language)
                    .render(request -> {
                        request.setAttribute("oneIdGatewayRows", List.of());
                        request.setAttribute("oneIdGatewayFilterErrors", Map.of(
                                "demographicNo", "oneid.admin.gatewayLog.filterInvalid",
                                "fromDate", "oneid.admin.gatewayLog.filterFromAfterTo"));
                    }).assertOk().document();

            assertThat(html.select("input.is-invalid").eachAttr("name")).as(language)
                    .containsExactly("fromDate", "demographicNo");
            assertThat(html.select("input.is-invalid")).allSatisfy(input -> {
                Element message = html.getElementById(input.attr("aria-describedby"));
                assertThat(message).as(language).isNotNull();
                assertThat(message.text()).as(language).isNotBlank();
            });
            assertThat(html.getElementById("gwDemographicNo").val()).isEqualTo("5123456789");
            assertThat(html.select(".alert-danger[role=alert]")).as(language).hasSize(1);
            assertThat(html.select("table, nav")).as(language).isEmpty();
            assertThat(html.text()).as(language).doesNotContain("???");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"providerUnknown", "uaoUpiTooLong", "friendlyNameTooLong", "assignmentNotFound"})
    @DisplayName("should say in the administrator's language why an assignment was refused")
    void shouldSayWhyTheAssignmentWasRefused_forEachLanguage(String error) throws Exception {
        assertExplainedInEveryLanguage(UAO, "oneIdUaoErrorKey", "oneid.admin.uao.error." + error);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"noLink", "refused"})
    @DisplayName("should say in the operator's language why a link was not removed")
    void shouldSayWhyTheLinkWasNotRemoved_forEachLanguage(String error) throws Exception {
        assertExplainedInEveryLanguage(RECOVERY, "oneIdRecoveryErrorKey", "oneid.admin.recovery.unlink." + error);
    }

    @Test
    @DisplayName("should list the linked accounts by name, each with a button that removes its link")
    void shouldOfferToRemoveTheLink_forEachLinkedAccount() throws Exception {
        Document html = server.render(RECOVERY, request -> {
            request.setAttribute("oneIdActiveLinks", List.of(link(4201), link(4203)));
            request.setAttribute("oneIdAccountNames",
                    Map.of(4201, "FAKE-<b>Clinician</b>, FAKE (fakeclinician)", 4203, "4203"));
        }).assertOk().document();

        List<Element> rows = html.select("tr:has(input[name=targetSecurityNo])");
        assertThat(rows).extracting(row -> row.selectFirst("input[name=targetSecurityNo]").val())
                .containsExactly("4201", "4203");
        assertThat(rows.get(0).text()).contains("FAKE-<b>Clinician</b>, FAKE (fakeclinician)").contains("Dec 5, 2026");
        assertThat(rows.get(1).text()).contains("4203");
        assertThat(rows).allSatisfy(row -> {
            Element form = row.selectFirst("form");
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.attr("action")).isEqualTo("/carlos/admin/oneId/recoveryEmergencyUnlink");
            assertThat(form.select("button[type=submit]")).hasSize(1);
            Element reason = form.selectFirst("select[name=reason][required]");
            // One click alone must not remove a link: a reason has to be chosen first.
            assertThat(reason.select("option").eachAttr("value")).containsExactly(
                    "", "CREDENTIAL_LOST", "ACCOUNT_COMPROMISE", "STAFF_DEPARTURE", "ADMIN_RECOVERY");
            assertThat(form.selectFirst("label").attr("for")).isEqualTo(reason.id());
        });
        assertThat(html.select("input[type=number]")).as("nobody is asked for a security number").isEmpty();
    }

    @Test
    @DisplayName("should say how many functions, links and tokens a reconciliation has ended")
    void shouldSayWhatWasEnded_afterAReconciliation() throws Exception {
        for (String language : LANGUAGES) {
            Document html = server.request(RECOVERY).header("Accept-Language", language).render(request -> {
                request.setAttribute("oneIdRecoverySuccess", true);
                request.setAttribute("oneIdSupportRef", "FAKE-REF-1");
                request.setAttribute("oneIdReconcileSummary",
                        new OneIdLifecycleInvalidationService.ReconciliationSummary(2, 17, 1005, "FAKE-REF-1"));
            }).assertOk().document();

            assertThat(html.selectFirst(".alert-success").text()).as(language)
                    .containsPattern("(?s)\\b2\\b.*\\b17\\b.*\\b1.?005\\b").contains("FAKE-REF-1");
            assertThat(html.text()).as(language).doesNotContain("???");
        }
    }

    private static OneIdAccountLink link(int securityNo) {
        OneIdAccountLink link = new OneIdAccountLink();
        link.setSecurityNo(securityNo);
        link.setLinkedAt(Instant.parse("2026-12-05T15:05:00Z"));
        return link;
    }

    @Test
    @DisplayName("should list a recorded event with its time")
    void shouldListTheEvent_withItsTime() throws Exception {
        OneIdSecurityAudit event = event("ONEID_LINK");

        Document html = server.render(AUDIT, request -> request.setAttribute("oneIdAuditRows", List.of(event)))
                .assertOk().document();

        List<String> headings = html.select("thead th").eachText();
        Element row = html.selectFirst("tbody tr");
        assertThat(cell(row, headings, "Timestamp (UTC)")).isEqualTo("2026-12-05T15:05:00Z");
        assertThat(cell(row, headings, "Event Type")).isEqualTo("ONEID_LINK");
        assertThat(cell(row, headings, "Support Reference")).isEqualTo("FAKE-REF-1");
    }

    @Test
    @DisplayName("should say whose account it was, who did it and the details")
    void shouldNameTheAccountAndTheActor_forEachEvent() throws Exception {
        OneIdSecurityAudit unlinked = event("ONEID_UNLINK");
        unlinked.setSecurityNo(4201);
        unlinked.setActorSecurityNo(4202);
        unlinked.setDetailSummary("reasonCode=STAFF_DEPARTURE");
        OneIdSecurityAudit withoutAccount = event("ONEID_CLEANUP");

        Document html = server.render(AUDIT, request -> {
            request.setAttribute("oneIdAuditRows", List.of(unlinked, withoutAccount));
            request.setAttribute("oneIdAccountNames", Map.of(4201, "FAKE-<b>Clinician</b>, FAKE (fakeclinician)",
                    4202, "FAKE-Operator, FAKE (fakeoperator)"));
        }).assertOk().document();

        List<String> headings = html.select("thead th").eachText();
        List<Element> rows = html.select("tbody tr");
        assertThat(rows).hasSize(2).allSatisfy(row -> assertThat(row.select("td")).hasSameSizeAs(headings));
        assertThat(cell(rows.get(0), headings, "Affected Account"))
                .isEqualTo("FAKE-<b>Clinician</b>, FAKE (fakeclinician)");
        assertThat(cell(rows.get(0), headings, "Carried Out By")).isEqualTo("FAKE-Operator, FAKE (fakeoperator)");
        assertThat(cell(rows.get(0), headings, "Details")).isEqualTo("reasonCode=STAFF_DEPARTURE");
        assertThat(cell(rows.get(1), headings, "Affected Account")).isEmpty();
        assertThat(cell(rows.get(1), headings, "Carried Out By")).isEmpty();
    }

    @Test
    @DisplayName("should show the total and lead to the other pages with the filters kept")
    void shouldLeadToTheOtherPages_withTheFiltersKept() throws Exception {
        for (String language : LANGUAGES) {
            Document html = server.request(AUDIT).header("Accept-Language", language)
                    .parameter("securityNo", "fake&clinician").parameter("eventType", "ONEID_LINK")
                    .parameter("supportRef", "FAKE-REF-1")
                    .render(request -> auditPage(request, 2)).assertOk().document();

            String filters = "&securityNo=fake%26clinician&eventType=ONEID_LINK&supportRef=FAKE-REF-1";
            assertThat(html.select("nav a").eachAttr("href")).as(language).containsExactly(
                    "/carlos/admin/oneId/audit?page=1" + filters, "/carlos/admin/oneId/audit?page=3" + filters);
            assertThat(html.selectFirst("nav").text()).as(language).contains("101").contains("(2 / 3)");
            assertThat(html.selectFirst("form input[name=securityNo]").val()).isEqualTo("fake&clinician");
            assertThat(html.select("form label")).as(language).hasSize(3).allSatisfy(label ->
                    assertThat(html.getElementById(label.attr("for"))).isNotNull());
            assertThat(html.text()).as(language).doesNotContain("???");
        }
        assertThat(server.render(AUDIT, request -> auditPage(request, 1)).assertOk().document()
                .select("nav a").eachText()).containsExactly("Next");
        assertThat(server.render(AUDIT, request -> auditPage(request, 3)).assertOk().document()
                .select("nav a").eachText()).containsExactly("Previous");
    }

    @Test
    @DisplayName("should say that no login has the typed name, and not that no event matches")
    void shouldMarkTheAccount_whenThereIsNoSuchLogin() throws Exception {
        for (String language : LANGUAGES) {
            Document html = server.request(AUDIT).header("Accept-Language", language)
                    .parameter("securityNo", "fakenobody")
                    .render(request -> {
                        auditPage(request, 1);
                        request.setAttribute("oneIdAuditAccountUnknown", true);
                    }).assertOk().document();

            Element input = html.selectFirst("input[name=securityNo]");
            assertThat(input.hasClass("is-invalid")).as(language).isTrue();
            assertThat(html.getElementById(input.attr("aria-describedby")).text()).as(language).isNotBlank();
            assertThat(input.val()).isEqualTo("fakenobody");
            assertThat(html.select("table, nav")).as(language).isEmpty();
            assertThat(html.text()).as(language).doesNotContain("???");
        }
    }

    @Test
    @DisplayName("should say that no event matches when the list is empty")
    void shouldSayThatNothingMatches_whenTheListIsEmpty() throws Exception {
        for (String language : LANGUAGES) {
            Document html = server.request(AUDIT).header("Accept-Language", language)
                    .render(request -> request.setAttribute("oneIdAuditRows", List.of())).assertOk().document();

            assertThat(html.select("tbody td")).as(language).singleElement()
                    .satisfies(cell -> assertThat(cell.text()).isNotBlank().doesNotContain("???"));
        }
    }

    private static void auditPage(HttpServletRequest request, int page) {
        request.setAttribute("oneIdAuditRows", List.of(event("ONEID_LINK")));
        request.setAttribute("oneIdAuditTotal", 101L);
        request.setAttribute("oneIdAuditPage", page);
        request.setAttribute("oneIdAuditTotalPages", 3);
    }

    private static OneIdSecurityAudit event(String type) {
        OneIdSecurityAudit event = new OneIdSecurityAudit();
        event.setEventTime(Instant.parse("2026-12-05T15:05:00Z"));
        event.setEventType(type);
        event.setOutcome("SUCCESS");
        event.setReasonCode("USER_REQUEST");
        event.setSupportRef("FAKE-REF-1");
        return event;
    }

    private static void assertExplainedInEveryLanguage(String page, String attribute, String key) throws Exception {
        Set<String> texts = new HashSet<>();
        for (String language : LANGUAGES) {
            Document html = server.request(page).header("Accept-Language", language)
                    .render(request -> request.setAttribute(attribute, key)).assertOk().document();
            assertThat(html.select(".alert-danger[role=alert]")).as(language).hasSize(1);
            String text = html.selectFirst(".alert-danger").text();
            assertThat(text).as(language).isNotBlank().doesNotContain("???");
            texts.add(text);
        }
        assertThat(texts).as("one translation for each language").hasSameSizeAs(LANGUAGES);
    }

    private static String cell(Element row, List<String> headings, String heading) {
        return row.select("td").get(headings.indexOf(heading)).text();
    }
}
