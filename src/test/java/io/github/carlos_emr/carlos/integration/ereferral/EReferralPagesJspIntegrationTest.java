/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the Ontario eReferral pages as Tomcat's Jasper compiles them, with the request
 * attributes their actions set.
 *
 * @since 2026-12-24
 */
@DisplayName("eReferral pages")
@Tag("integration")
@Tag("ereferral")
class EReferralPagesJspIntegrationTest {

    private static final String QUEUE = "/WEB-INF/jsp/integration/ereferral/workqueue.jsp";
    private static final String DETAIL = "/WEB-INF/jsp/integration/ereferral/detail.jsp";
    private static final String SETTINGS = "/WEB-INF/jsp/integration/ereferral/adminSettings.jsp";
    private static final Path CONSULTATION_LIST = Path.of("src/main/webapp/WEB-INF/jsp/encounter/"
            + "oscarConsultationRequest/ViewConsultationRequests.jsp");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(QUEUE, DETAIL, SETTINGS).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should say that more referrals exist and lead to them, keeping the selection")
    void shouldLinkNextPage_whenMoreReferralsExist() throws Exception {
        Document html = queue(Locale.ENGLISH, request -> {
            request.setAttribute("ereferralRequests", List.of(referral("active")));
            request.setAttribute("ereferralDemographicNo", 1001);
            request.setAttribute("ereferralIncludeClosed", true);
            request.setAttribute("ereferralContinued", true);
            request.setAttribute("ereferralNextAfter", "open_2026-12-01T09:00:30.125_57");
        });

        assertThat(html.text()).contains(text(Locale.ENGLISH, "ereferral.workqueue.more"));
        assertThat(URLDecoder.decode(html.selectFirst("#ereferralNextPage").attr("href"), StandardCharsets.UTF_8))
                .isEqualTo("/carlos/ereferral/viewWorkqueue"
                        + "?demographicNo=1001&includeClosed=true&after=open_2026-12-01T09:00:30.125_57");
        assertThat(html.selectFirst("#ereferralFirstPage").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?demographicNo=1001&includeClosed=true");
        assertThat(html.selectFirst("#ereferralOtherSelection").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?demographicNo=1001");
    }

    @Test
    @DisplayName("should offer the closed referrals and no paging when the open ones fit on the page")
    void shouldOfferClosedReferrals_whenOnlyOpenOnesAreListed() throws Exception {
        Document html = queue(Locale.ENGLISH, request -> {
            request.setAttribute("ereferralRequests", List.of());
            request.setAttribute("ereferralIncludeClosed", false);
            request.setAttribute("ereferralContinued", false);
        });

        assertThat(html.text()).contains(text(Locale.ENGLISH, "ereferral.workqueue.emptyOpen"));
        assertThat(html.selectFirst("#ereferralOtherSelection").attr("href"))
                .isEqualTo("/carlos/ereferral/viewWorkqueue?includeClosed=true");
        assertThat(html.select("#ereferralNextPage, #ereferralFirstPage")).isEmpty();
        assertThat(html.text()).doesNotContain(text(Locale.ENGLISH, "ereferral.workqueue.more"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should say on the settings page where new eReferrals and eConsults are made")
    void shouldSayWhereReferralsAreCreated_onSettingsPage(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = settings(locale);

        assertThat(html.selectFirst("#ereferralHowCreated").text())
                .isEqualTo(text(locale, "ereferral.admin.note.howCreated"))
                .contains("Ocean", "cme_js=ocean", "carlos.properties", "OTNhub", "eChart");
    }

    @Test
    @DisplayName("should say in the guide where they are made and which settings OTNhub needs")
    void shouldSayWhereReferralsAreCreated_inTheGuide() throws Exception {
        String guide = Files.readString(Path.of("docs/ereferral-workqueue.md")).replaceAll("\\s+", " ");

        assertThat(guide.substring(guide.indexOf("## Where referrals are created"),
                        guide.indexOf("## What the workqueue shows")))
                .contains("cme_js=ocean", "**eConsult** box in the patient's eChart", "ONE ID")
                .contains(settingNames("ereferral.admin.flag.enabled", "ereferral.admin.flag.contextualLaunchEnabled",
                        "ereferral.admin.label.otnhubLaunchUrl", "ereferral.admin.label.allowedOrigins",
                        "chartspace.header.legacyChart"));
    }

    @Test
    @DisplayName("should lead from the consultation list to the queue on an Ontario install")
    void shouldLinkQueue_fromConsultationList() throws Exception {
        String page = Files.readString(CONSULTATION_LIST);

        int ontario = page.indexOf("<% if (CarlosProperties.getInstance().isOntarioBillingRegion()) { %>");
        int link = page.indexOf("/ereferral/viewWorkqueue\"");
        assertThat(ontario).isPositive();
        assertThat(link).isGreaterThan(ontario);
        assertThat(page.substring(ontario, link)).doesNotContain("<% } %>");
    }

    private static Document queue(Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return render(QUEUE, locale, setup);
    }

    private static Document settings(Locale locale) throws Exception {
        return render(SETTINGS, locale, request -> {
            request.setAttribute("ereferralConfig", new SmartPlatformConfig());
            request.setAttribute("deadLetterMessages", List.of());
        });
    }

    private static Document render(String jsp, Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return server.render(jsp, (HttpServletRequest request) -> {
            request.setAttribute("ereferralLocale", locale);
            setup.prepare(request);
        }).assertOk().document();
    }

    private static EReferralRequest referral(String status) {
        EReferralRequest referral = new EReferralRequest();
        referral.setFhirServiceRequestId("FAKE-sr-1");
        referral.setDemographicNo(1001);
        referral.setStatus(status);
        referral.setTaskStatus("received");
        return referral;
    }

    /** The names as the English pages show them, in the bold type the guide gives to settings and links. */
    private static String[] settingNames(String... keys) {
        return Arrays.stream(keys).map(key -> "**" + text(Locale.ENGLISH, key) + "**").toArray(String[]::new);
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }
}
