/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/**
 * The refresh of the shared outcomes dashboard ({@code POST /web/dashboard/OutcomesDashboard}, issues #5335, #6659, #6820).
 *
 * <p>Nothing is sent: {@link OutcomesDashboardServiceUnitTest} covers the publication itself.</p>
 *
 * @since 2026-11-26
 */
@Tag("unit")
@DisplayName("OutcomesDashboardController")
class OutcomesDashboardControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADDRESS = "/web/dashboard/OutcomesDashboard";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DashboardManager dashboards = mock(DashboardManager.class);
    private final ProviderManager2 providers = mock(ProviderManager2.class);
    private final OutcomesDashboardService outcomes = mock(OutcomesDashboardService.class);
    private final ProviderDataDao providerDataDao = mock(ProviderDataDao.class);
    private final ReportCohortAccessResolver cohortAccessResolver = new ReportCohortAccessResolver(
            security, providerDataDao, mock(DemographicDao.class), mock(SiteDao.class), IsPropertiesOn::isMultisitesEnable);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final Provider provider = new Provider();
    private IndicatorTemplate metricA;
    private IndicatorTemplate metricB;
    private IntegrationPages pages;

    @BeforeEach
    void authorizedUserWithTwoSharedIndicators() throws IOException {
        // Parsing an indicator template loads the dashboard handlers, which bind this bean statically.
        createAndRegisterMock(DemographicExtDao.class);
        registerMock(DashboardManager.class, dashboards);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(login, "_dashboardDisplay", "r", null)).thenReturn(true);
        metricA = sharedTemplate(17, "Metric A");
        metricB = sharedTemplate(18, "Metric B");
        when(dashboards.getIndicatorLibrary(login, true)).thenReturn(List.of(metricA, metricB));
        when(providers.getProvider(login, "999998")).thenReturn(provider);
        when(outcomes.isDashboardSharingEnabled("999998")).thenReturn(true);
        pages = IntegrationPages.around(
                new OutcomesDashboardController(dashboards, providers, security, outcomes, cohortAccessResolver), security)
                .as(login);
    }

    private static IndicatorTemplate sharedTemplate(int id, String metricSetName) throws IOException {
        IndicatorTemplate template = new IndicatorTemplate();
        template.setId(id);
        template.setShared(true);
        template.setActive(true);
        template.setTemplate(new ClassPathResource("dashboard/synthetic-shared.xml").getContentAsString(StandardCharsets.UTF_8)
                .replaceAll("(<sharedMetricSetName>)[^<]*", "$1" + metricSetName));
        return template;
    }

    private static String encode(String json) {
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String queriesOf(String username, String... names) {
        String list = names.length == 0 ? "" : "\"" + String.join("\",\"", names) + "\"";
        return encode("{\"username\":\"" + username + "\",\"queryList\":[" + list + "]}");
    }

    private void refresh(String username, String... names) throws Exception {
        pages.post(ADDRESS, "data", queriesOf(username, names));
    }

    private void assertPublished(int count) throws Exception {
        assertThat(pages.response().getStatus()).isEqualTo(200);
        assertThat(pages.response().getContentType()).startsWith("application/json");
        assertThat(body().get("published").asInt()).isEqualTo(count);
    }

    private void assertRefused(int status, String reason) throws Exception {
        assertThat(pages.response().getStatus()).isEqualTo(status);
        assertThat(body().get("error").asText()).isEqualTo(reason);
    }

    private JsonNode body() throws IOException {
        return new ObjectMapper().readTree(pages.response().getContentAsString());
    }

    private void verifyNothingPublished() throws IOException {
        verify(outcomes, never()).sendProviderIndicatorData(any(), any(), any());
    }

    @Test
    @DisplayName("publishes each matched metric set and reports how many were delivered")
    void shouldPublishEachMatchedMetricSet_andReportTheCount() throws Exception {
        when(outcomes.sendProviderIndicatorData(any(), any(), any())).thenReturn(true);

        refresh("999998", "Metric A", "Metric B");

        assertPublished(2);
        verify(outcomes).sendProviderIndicatorData(login, provider, metricA);
        verify(outcomes).sendProviderIndicatorData(login, provider, metricB);
    }

    @Test
    @DisplayName("ignores a method parameter")
    void shouldIgnoreMethodParameter_whenCallerStillSendsIt() throws Exception {
        when(outcomes.sendProviderIndicatorData(login, provider, metricA)).thenReturn(true);

        pages.post(ADDRESS, "method", "refreshIndicators", "data", queriesOf("999998", "Metric A"));

        assertPublished(1);
    }

    @Test
    @DisplayName("skips a requested metric no template matches without failing the refresh")
    void shouldSkipUnknownMetric_withoutReportingAnError() throws Exception {
        refresh("999998", "Not a shared metric");

        assertPublished(0);
        verifyNothingPublished();
    }

    @Test
    @DisplayName("answers 502 when the shared dashboard does not accept the metric set")
    void shouldReportBadGateway_whenDestinationRejectsTheMetricSet() throws Exception {
        when(outcomes.sendProviderIndicatorData(login, provider, metricB)).thenReturn(true);

        refresh("999998", "Metric A", "Metric B");

        assertRefused(502, "publish_failed");
        verify(outcomes).sendProviderIndicatorData(login, provider, metricB);
    }

    @Test
    @DisplayName("answers 502 without leaking the transport failure when publication throws")
    void shouldReportBadGateway_whenPublicationThrows() throws Exception {
        when(outcomes.sendProviderIndicatorData(login, provider, metricA))
                .thenThrow(new IOException("connect refused to https://internal.example/secret"));

        try (LogCapture log = LogCapture.forLogger(OutcomesDashboardController.class)) {
            refresh("999998", "Metric A");

            assertThat(log.messages()).singleElement().asString().contains("IOException").doesNotContain("internal.example");
        }
        assertRefused(502, "publish_failed");
        assertThat(pages.response().getContentAsString()).doesNotContain("internal.example");
    }

    @Test
    @DisplayName("answers 403 when the manager withholds the indicator library")
    void shouldAnswerForbidden_whenIndicatorLibraryIsWithheld() throws Exception {
        when(dashboards.getIndicatorLibrary(login, true)).thenReturn(null);

        refresh("999998", "Metric A");

        assertRefused(403, "forbidden");
        verifyNothingPublished();
    }

    @Test
    @DisplayName("refuses publishing another provider's metrics without _admin or _dashboardChgUser")
    void shouldRefuseSpoofedUsername_whenCallerLacksDelegatePrivilege() throws Exception {
        refresh("100001", "Metric A");

        assertRefused(403, "forbidden");
        verifyNoInteractions(dashboards, providers, outcomes);
    }

    @Test
    @DisplayName("refuses publishing an out-of-scope provider's metrics even with _dashboardChgUser under team privacy")
    void shouldRefuseDelegatedPublish_whenTargetProviderOutOfScope() throws Exception {
        when(security.hasPrivilege(login, "_dashboardChgUser", SecurityInfoManager.READ, null)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(login, "_team_access_privacy", SecurityInfoManager.READ, null)).thenReturn(true);
        when(providerDataDao.findByProviderTeam("999998")).thenReturn(List.of());

        refresh("100001", "Metric A");

        assertRefused(403, "forbidden");
        verifyNoInteractions(dashboards, providers, outcomes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_dashboardChgUser"})
    @DisplayName("permits publishing another opted-in provider's metrics when holding _admin or _dashboardChgUser")
    void shouldPublishAnotherProvider_whenCallerHoldsDelegatePrivilegeAndTargetOptedIn(String privilege) throws Exception {
        when(security.hasPrivilege(login, privilege, SecurityInfoManager.READ, null)).thenReturn(true);
        Provider target = new Provider();
        when(providers.getProvider(login, "100001")).thenReturn(target);
        when(outcomes.isDashboardSharingEnabled("100001")).thenReturn(true);
        when(outcomes.sendProviderIndicatorData(login, target, metricA)).thenReturn(true);

        refresh("100001", "Metric A");

        assertPublished(1);
    }

    @Test
    @DisplayName("refuses publication when the target provider has not opted into sharing")
    void shouldRefusePublication_whenTargetProviderHasNotOptedIn() throws Exception {
        when(outcomes.isDashboardSharingEnabled("999998")).thenReturn(false);

        refresh("999998", "Metric A");

        assertRefused(403, "sharing_not_enabled");
        verifyNoInteractions(dashboards, providers);
        verifyNothingPublished();
    }

    @Test
    @DisplayName("rejects queryList exceeding MAX_QUERY_LIST_SIZE before looking up metrics")
    void shouldRejectOversizedQueryList_whenExceedingBound() throws Exception {
        refresh("999998", Collections.nCopies(OutcomesDashboardController.MAX_QUERY_LIST_SIZE + 1, "Metric A")
                .toArray(String[]::new));

        assertRefused(400, "invalid_request");
        verifyNoInteractions(dashboards, providers, outcomes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unshared", "inactive"})
    @DisplayName("skips templates that are not both shared and active")
    void shouldSkipTemplate_whenUnsharedOrInactive(String state) throws Exception {
        if ("unshared".equals(state)) {
            metricA.setShared(false);
        } else {
            metricA.setActive(false);
        }

        refresh("999998", "Metric A");

        assertPublished(0);
        verifyNothingPublished();
    }

    @ParameterizedTest(name = "{0} is refused with 405 before any work")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("refuses every method but POST before consulting grants, reading, resolving or publishing anything")
    void shouldRefuseNonPostMethods_beforeAnyWork(String httpMethod) throws Exception {
        pages.send(httpMethod, ADDRESS, "data", queriesOf("999998", "Metric A"));

        assertThat(pages.response().getStatus()).isEqualTo(405);
        assertThat(pages.response().getHeader("Allow")).contains("POST").doesNotContain("GET");
        // The verb is refused before the privilege is even consulted, so the 405 never depends on the caller's grants.
        verifyNoInteractions(security, dashboards, providers, outcomes);
    }

    @Test
    @DisplayName("names the missing right, and publishes nothing")
    void shouldRefuse_whenDashboardRightIsMissing() throws Exception {
        when(security.hasPrivilege(login, "_dashboardDisplay", "r", null)).thenReturn(false);

        refresh("999998", "Metric A");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_dashboardDisplay)");
        verifyNoInteractions(dashboards, providers, outcomes);
    }

    @Test
    void shouldRejectRepeatedDataParameters_beforeLookingUpMetrics() throws Exception {
        String data = queriesOf("999998", "Metric A");

        pages.post(ADDRESS, "data", data, "data", data);

        assertRefused(400, "invalid_request");
        verifyNoInteractions(dashboards, providers, outcomes);
    }

    static Stream<String> malformedData() {
        String valid = "{\"username\":\"999998\",\"queryList\":[\"Metric A\"]}";
        return Stream.of(
                "!" + encode(valid),
                encode(valid + " {}"),
                encode("{\"username\":\"other\",\"username\":\"999998\",\"queryList\":[]}"),
                null,
                "",
                "   ",
                "!!! not base64 !!!",
                encode("not json"),
                encode("[]"),
                encode("\"text\""),
                encode("{\"queryList\":[\"Metric A\"]}"),
                encode("{\"username\":\"999998\"}"),
                encode("{\"username\":\"999998' OR 1=1\",\"queryList\":[\"Metric A\"]}"),
                encode("{\"username\":999998,\"queryList\":[\"Metric A\"]}"),
                encode("{\"username\":\"999998\",\"queryList\":\"Metric A\"}"),
                encode("{\"username\":\"999998\",\"queryList\":[\"Metric A\",17]}"),
                encode("{\"username\":\"999998\",\"queryList\":[\"Metric A\",null]}"),
                encode("{\"username\":\"999998\",\"queryList\":[\"Metric A\",{\"x\":1}]}"));
    }

    @ParameterizedTest
    @MethodSource("malformedData")
    @DisplayName("answers 400 for a data parameter that is not a username plus queryList")
    void shouldAnswerBadRequest_whenDataIsMalformed(String data) throws Exception {
        pages.post(ADDRESS, data == null ? new String[0] : new String[] {"data", data});

        assertRefused(400, "invalid_request");
        verifyNoInteractions(dashboards, providers, outcomes);
    }
}
