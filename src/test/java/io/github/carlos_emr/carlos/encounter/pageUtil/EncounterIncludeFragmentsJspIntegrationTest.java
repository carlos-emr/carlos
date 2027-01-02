/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the three retired classic-encounter fragments {@code encounter-head.jspf},
 * {@code encounter-header-bar.jspf} and {@code encounter-row-three.jspf} through wrapper pages
 * that declare no tag libraries, confirming each fragment declares the pure-view tag libraries it
 * uses ({@code carlos}, {@code fmt} and {@code c}), contains no {@code oscar:} or {@code security:}
 * tags, and fails closed when write/verify flags are absent.
 */
@Tag("integration")
@Tag("encounter")
class EncounterIncludeFragmentsJspIntegrationTest {
    private static final String WRAPPERS = "/WEB-INF/jsp/encounter-fragment-wrappers/";
    private static final String HEAD_PAGE = WRAPPERS + "encounter-head.jsp";
    private static final String HEADER_BAR_PAGE = WRAPPERS + "encounter-header-bar.jsp";
    private static final String ROW_THREE_PAGE = WRAPPERS + "encounter-row-three.jsp";
    private static final String PAGE_DIRECTIVE =
            "<%@ page contentType=\"text/html; charset=UTF-8\" pageEncoding=\"UTF-8\" %>";
    private static final String BODY_PAGE_START =
            "<!DOCTYPE html>\n<html><head><title>wrapper</title></head>\n<body>\n";

    /** The retired Index2.jsp around encounter-head.jspf: the fragment is the page's head. */
    private static final String HEAD_WRAPPER = PAGE_DIRECTIVE + "<!DOCTYPE html>\n<html>\n"
            + "<%@ include file=\"/WEB-INF/jsp/encounter/includes/encounter-head.jspf\" %>\n"
            + "<body></body>\n</html>\n";
    /** The retired Index2.jsp around encounter-header-bar.jspf: the bar opens the page body. */
    private static final String HEADER_BAR_WRAPPER = PAGE_DIRECTIVE + BODY_PAGE_START
            + "<%@ include file=\"/WEB-INF/jsp/encounter/includes/encounter-header-bar.jspf\" %>\n"
            + "</body>\n</html>\n";
    /** The retired Index2.jsp around encounter-row-three.jspf inside encForm. */
    private static final String ROW_THREE_WRAPPER = PAGE_DIRECTIVE + BODY_PAGE_START
            + "<form name=\"encForm\" action=\"/encounter/SaveEncounter2\" method=\"POST\">\n"
            + "<%@ include file=\"/WEB-INF/jsp/encounter/includes/encounter-row-three.jspf\" %>\n"
            + "</form>\n</body>\n</html>\n";

    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final String LAST_NAME = "FAKE-Lastname";
    private static final String FIRST_NAME = "FAKE-Firstname";
    private static final int BIRTH_YEAR = 1980;
    private static final int BIRTH_MONTH = 4;
    private static final int BIRTH_DAY = 7;
    private static final String NEXT_APPOINTMENT = "2026-12-01";
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        for (String wrapper : List.of(HEAD_WRAPPER, HEADER_BAR_WRAPPER, ROW_THREE_WRAPPER)) {
            // A wrapper that declared a library would supply the prefixes these renders are about.
            assertThat(wrapper).doesNotContain("taglib");
        }
        server = JspRenderServer.builder(directory)
                .file(HEAD_PAGE, HEAD_WRAPPER)
                .file(HEADER_BAR_PAGE, HEADER_BAR_WRAPPER)
                .file(ROW_THREE_PAGE, ROW_THREE_WRAPPER)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldTitleTheEncounterAndExposeConfigData_withoutInlineScriptsOrLegacyTags() throws Exception {
        JspRenderServer.RenderedPage page =
                server.render(HEAD_PAGE, EncounterIncludeFragmentsJspIntegrationTest::openEncounter).assertOk();

        int years = Period.between(LocalDate.of(BIRTH_YEAR, BIRTH_MONTH, BIRTH_DAY), LocalDate.now())
                .getYears();
        Document html = page.document();
        assertThat(html.title()).isEqualTo(BUNDLE.getString("encounter.Index.title") + " - "
                + LAST_NAME + ", " + FIRST_NAME + " F " + years + " " + BUNDLE.getString("global.years"));
        assertThat(page.body()).doesNotContain("<oscar:").doesNotContain("<security:");
        Element configuration = html.selectFirst("#encounterConfigData[data-start=encounter.config-init]");
        assertThat(configuration).isNotNull();
        assertThat(configuration.attr("data-settings")).contains("\"demographicNo\":\"" + PATIENT + "\"");
    }

    @Test
    void shouldShowTheNextAppointment_fromPreparedElAttribute() throws Exception {
        JspRenderServer.RenderedPage page =
                server.render(HEADER_BAR_PAGE, EncounterIncludeFragmentsJspIntegrationTest::openEncounter).assertOk();

        Element nextAppointment = page.document().selectFirst("a[title='Click to see appointment history'] > span");
        assertThat(nextAppointment).isNotNull();
        assertThat(nextAppointment.text())
                .isEqualTo(BUNDLE.getString("encounter.headerBar.nextAppt") + " " + NEXT_APPOINTMENT);
        assertThat(page.body()).doesNotContain("<oscar:");
    }

    @Test
    void shouldOfferSaveSignAndBill_whenWriteAndVerifyAreGrantedInBc() throws Exception {
        List<String> buttons = rowThreeButtons(true, true, true);

        assertThat(buttons).containsExactly(text("global.btnPrint"), text("encounter.Index.btnSave"),
                text("encounter.Index.btnSignSave"), text("encounter.Index.btnSignSaveBill"),
                text("encounter.Index.btnSign"), text("global.btnExit"));
    }

    @Test
    void shouldOfferSaveAndSignWithoutBilling_whenTheRegionIsOntario() throws Exception {
        List<String> buttons = rowThreeButtons(true, true, false);

        assertThat(buttons).containsExactly(text("global.btnPrint"), text("encounter.Index.btnSave"),
                text("encounter.Index.btnSignSave"), text("encounter.Index.btnSign"), text("global.btnExit"));
    }

    @Test
    void shouldOfferOnlyPrintAndExit_whenWriteIsDenied() throws Exception {
        List<String> buttons = rowThreeButtons(false, false, true);

        assertThat(buttons).containsExactly(text("global.btnPrint"), text("global.btnExit"));
    }

    @Test
    void shouldHideChartWriteControls_whenWriteFlagIsAbsent() throws Exception {
        JspRenderServer.RenderedPage page = server.render(ROW_THREE_PAGE,
                EncounterIncludeFragmentsJspIntegrationTest::openEncounter).assertOk();
        assertThat(page.document().select("input[type=button]").eachAttr("value"))
                .containsExactly(text("global.btnPrint"), text("global.btnExit"));
    }

    private static List<String> rowThreeButtons(boolean canWrite, boolean canVerify, boolean isBcRegion) throws Exception {
        JspRenderServer.RenderedPage page = server.render(ROW_THREE_PAGE, request -> {
            openEncounter(request);
            request.setAttribute("canWriteEChart", canWrite);
            request.setAttribute("canVerifyEChart", canVerify);
            request.setAttribute("isBcRegion", isBcRegion);
        }).assertOk();

        assertThat(page.body()).doesNotContain("<oscar:").doesNotContain("<security:");
        Element note = page.document().selectFirst("#rowThree textarea[name=enTextarea]");
        assertThat(note).isNotNull();
        assertThat(note.text()).isEqualTo("FAKE encounter text");
        return page.document().select("input[type=button]").eachAttr("value");
    }

    private static String text(String key) {
        return BUNDLE.getString(key);
    }

    private static void openEncounter(HttpServletRequest request) {
        int years = Period.between(LocalDate.of(BIRTH_YEAR, BIRTH_MONTH, BIRTH_DAY), LocalDate.now())
                .getYears();
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = PATIENT;
        bean.providerNo = PROVIDER;
        bean.appointmentNo = "2002";
        bean.eChartId = "3003";
        bean.reason = "FAKE reason";
        bean.patientLastName = LAST_NAME;
        bean.patientFirstName = FIRST_NAME;
        bean.patientSex = "F";
        bean.patientAge = String.valueOf(years);
        request.setAttribute("bean", bean);
        request.setAttribute("ctx", request.getContextPath());
        request.setAttribute("patientNameAge",
                LAST_NAME + ", " + FIRST_NAME + " F " + years + " " + BUNDLE.getString("global.years"));
        request.setAttribute("encounterBundleLocale", Locale.ENGLISH);
        request.setAttribute("nextApptText", NEXT_APPOINTMENT);
        request.setAttribute("encounterConfigJson", Map.of(
                "ctx", request.getContextPath(),
                "demographicNo", PATIENT,
                "appointmentNo", "2002"));

        request.setAttribute("pAge", String.valueOf(years));
        request.setAttribute("popUrl", "");
        request.setAttribute("templateNames", List.of());
        request.setAttribute("famDocName", "FAKE-Doctor");
        request.setAttribute("famDocSurname", "FAKE-Family");
        request.setAttribute("rowOneSize", "60");
        request.setAttribute("rowTwoSize", "60");
        request.setAttribute("rowThreeSize", "378");
        request.setAttribute("presBoxSize", "30");
        request.setAttribute("hasSplitChart", Boolean.FALSE);
        request.setAttribute("consumption", 1);
        request.setAttribute("consumptionColor", "green");
        request.setAttribute("bSplit", Boolean.FALSE);
        request.setAttribute("bPrincipalControl", Boolean.FALSE);
        request.setAttribute("bPrincipalDisplay", Boolean.FALSE);
        request.setAttribute("encounterText", "FAKE encounter text");
    }
}
