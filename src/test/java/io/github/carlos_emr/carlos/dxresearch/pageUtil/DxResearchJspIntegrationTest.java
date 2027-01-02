/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.DiagnosisRow;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders a patient's Disease Registry using {@link DxResearchViewModel} and checks headings,
 * quick-list dialog markup, error rendering, and DEF-041 string {@code data-provider-no} handling.
 */
@Tag("integration")
@Tag("dxresearch")
class DxResearchJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        QuickListDao quickLists = mock(QuickListDao.class);
        DxresearchDAO dxresearchDao = mock(DxresearchDAO.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        DxResearchViewModelAssembler assembler = new DxResearchViewModelAssembler(
                dxresearchDao, quickLists, demographicManager, security);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .controller(DxResearchController.class,
                        () -> new DxResearchController(security, mock(DxRegistryService.class),
                                mock(DxQuickListService.class), quickLists, assembler))
                .grantRole("doctor", "x", security)
                .bean(DxresearchDAO.class, dxresearchDao)
                .bean(QuickListDao.class, quickLists)
                .bean(DemographicManager.class, demographicManager)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should show each value under its heading for active and resolved diagnoses")
    void shouldShowEachValueUnderItsHeading_forActiveAndResolvedDiagnoses() throws Exception {
        Elements rows = render("en", "999998", false, true,
                diagnosis("A", "icd9", "250", "FAKE diabetes", "2011", "2026-12-23"),
                diagnosis("C", "ichppccode", "K86", "FAKE hypertension", "2015-01-01", "2026-12-23"))
                .select("#displayDxCodeTable tr");

        assertThat(cells(rows.get(0))).containsExactly("System", "Code", "Diagnosis", "First Visit", "Last Visit",
                "Action");
        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(cells(rows.get(1))).hasSize(6)
                    .startsWith("icd9", "250", "FAKE diabetes", "2011", "2026-12-23");
            softly.assertThat(cells(rows.get(2))).hasSize(6)
                    .startsWith("ichppccode", "K86", "FAKE hypertension", "2015-01-01", "2026-12-23");
        });
    }

    @ParameterizedTest
    @CsvSource({
            "en, Add/Edit, Close, Customize Disease Registry Quick List",
            "pl, Dodaj/Edytuj, Zamknij, Dostosuj list\u0119 szybkiego Rejestru Chor\u00f3b"
    })
    @DisplayName("should offer the quick list customization page on demand in a labelled dialog")
    void shouldOfferQuickListDialog_whenWriteAllowed(String locale, String open, String close, String title)
            throws Exception {
        Document page = render(locale, "999998", false, true);
        Element trigger = page.expectFirst("#dxCodeQuicklist button[type=button][aria-haspopup=dialog]");
        assertThat(trigger.text()).isEqualTo(open);
        assertThat(trigger.attr("data-url")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/oscarResearch/oscarDxResearch/ViewDxResearchCustomization");

        Element dialog = page.expectFirst("dialog#" + trigger.attr("aria-controls"));
        assertThat(dialog.hasAttr("open")).isFalse();
        assertThat(dialog.attr("aria-label")).isEqualTo(title);
        Element frame = dialog.expectFirst("iframe");
        assertThat(frame.attr("title")).isEqualTo(dialog.attr("aria-label"));
        assertThat(frame.hasAttr("src")).isFalse();
        assertThat(dialog.expectFirst("button[type=button]").text()).isEqualTo(close);
    }

    @Test
    @DisplayName("should omit the quick list trigger and dialog for a read-only user")
    void shouldOmitQuickListDialog_whenReadOnly() throws Exception {
        Document page = render("en", "999998", true, false);
        assertThat(page.select("#displayDxCodeTable")).isNotEmpty();
        assertThat(page.select("#dxCodeQuicklist, #dxQuickListOpen, #dxQuickListDialog")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"000123", "DOC123"})
    @DisplayName("DEF-041: should preserve providerNo as an HTML data attribute string on row actions")
    void shouldPreserveProviderNoAsDataAttribute_forLeadingZeroAndAlphanumericProviders(String providerNo)
            throws Exception {
        Document page = render("en", providerNo, false, true,
                diagnosis("A", "icd9", "250", "FAKE diabetes", "2020-01-01", "2026-12-23"));

        Element updateLink = page.expectFirst("a[data-on-click=dx-research.update-date]");
        Element resolveLink = page.expectFirst("a[data-on-click=dx-research.resolve]");
        Element deleteLink = page.expectFirst("a[data-on-click=dx-research.delete]");
        assertThat(updateLink.attr("data-provider-no")).isEqualTo(providerNo);
        assertThat(resolveLink.attr("data-provider-no")).isEqualTo(providerNo);
        assertThat(deleteLink.attr("data-provider-no")).isEqualTo(providerNo);
        assertThat(page.select("[onclick]")).isEmpty();
        assertThat(page.select("script:not([src])")).isEmpty();
    }

    @Test
    @DisplayName("should name a code that does not exist on the registry page of the same patient")
    void shouldNameTheCodeOnThePatientsPage_whenItDoesNotExist() throws Exception {
        Document page = server.open("/oscarResearch/oscarDxResearch/dxResearch").post()
                .parameter("demographicNo", "12345").parameter("selectedCodingSystem", "icd9")
                .parameter("forward", "").parameter("xml_research1", "NO-SUCH-CODE")
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                }).assertOk().document();

        assertThat(page.select(".action-errors").text()).isEqualTo("NO-SUCH-CODE is an invalid icd9 code");
        assertThat(page.select("input[name=demographicNo]").eachAttr("value")).startsWith("12345");
    }

    private static Document render(String locale, String providerNo, boolean disable, boolean showQuicklist,
            DiagnosisRow... diagnoses) throws Exception {
        DxResearchViewModel model = new DxResearchViewModel(
                12345, providerNo, "FAKE, Patient F 40 years", disable, showQuicklist,
                List.of("icd9", "ichppccode"), List.of(diagnoses), List.of(), List.of(), "");
        return server.request(PAGE).header("Accept-Language", locale).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("page", model);
        }).assertOk().document();
    }

    private static List<String> cells(Element row) {
        return row.children().stream().map(Element::text).toList();
    }

    private static DiagnosisRow diagnosis(String status, String system, String code, String description,
            String firstVisit, String lastChanged) {
        String confirm = "A".equals(status)
                ? "Are you sure you would like to delete: " + description + " ?"
                : "Are you sure you would like to delete this?";
        return new DiagnosisRow("4711", system, code, description, firstVisit, lastChanged, status, confirm);
    }
}
