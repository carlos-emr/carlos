/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.BillingSettingsService;
import io.github.carlos_emr.carlos.admin.service.HelpLinkService;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutValidator;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;

/** The pages on which an administrator sets something for the whole clinic, with their controllers and services. */
@Tag("integration")
@Tag("admin")
@DisplayName("Settings of the clinic")
class ClinicSettingsJspIntegrationTest {
    private static final StoredClinicSettings STORED = new StoredClinicSettings();
    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        ChartSpaceStoredLayoutDao layouts = mock(ChartSpaceStoredLayoutDao.class);
        BillingBCDao visits = mock(BillingBCDao.class);
        when(visits.findBillingVisits("BC")).thenReturn(List.of(new Object[] {"A", "FAKE in the office"},
                new Object[] {"I", "FAKE in the hospital"}, new Object[] {"V", "FAKE by video"}));
        CtlBillingServiceDao billingForms = mock(CtlBillingServiceDao.class);
        when(billingForms.getAllServiceTypes()).thenReturn(List.of(new Object[] {"FAKE general practice", "GP"},
                new Object[] {"FAKE internal medicine", "INT"}));
        ClinicDAO clinics = mock(ClinicDAO.class);
        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Clinic");
        when(clinics.getClinic()).thenReturn(clinic);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/echartDisplaySettings.jsp", "/WEB-INF/jsp/admin/labDisplaySettings.jsp",
                        "/WEB-INF/jsp/admin/billingSettings.jsp", "/WEB-INF/jsp/admin/helpLink.jsp")
                .bean(SecurityInfoManager.class, RIGHTS)
                .bean(BillingBCDao.class, visits)
                .bean(CtlBillingServiceDao.class, billingForms)
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(ClinicDAO.class, clinics)
                .controller(EchartDisplaySettingsController.class, () -> new EchartDisplaySettingsController(
                        STORED.preferences,
                        new ChartSpaceLayoutService(STORED.userProperties, STORED.preferences, layouts,
                                mock(ChartSpaceLayoutValidator.class)),
                        new EchartCalculatorResolver(STORED.preferences),
                        new EchartClinicSettingsPersister(STORED.ocean, STORED.preferences, layouts)))
                .controller(LabDisplaySettingsController.class, () -> new LabDisplaySettingsController(
                        new LabPdfPreviewSettingsService(STORED.preferences, transactions)))
                .controller(BillingSettingsController.class, () -> new BillingSettingsController(
                        new BillingSettingsService(STORED.properties, STORED.preferences), RIGHTS))
                .controller(HelpLinkController.class, () -> new HelpLinkController(
                        new HelpLinkService(STORED.userProperties, transactions)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetSettings() {
        STORED.values.clear();
        when(RIGHTS.hasPrivilege(any(), eq("_admin"), anyString(), any())).thenReturn(true);
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(_ -> { }).assertOk().document();
    }

    private static Document press(Element button) throws Exception {
        return server.press(button).render(_ -> { }).assertOk().document();
    }

    private static Element saveButton(Document page) {
        return page.expectFirst("[type=submit]");
    }

    private static void tick(Document page, String id, boolean ticked) {
        page.getElementById(id).attr("checked", ticked);
    }

    private static void choose(Document page, String list, String value) {
        page.getElementById(list).select("option").removeAttr("selected")
                .select("[value=" + value + "]").attr("selected", "selected");
    }

    private static String chosen(Document page, String list) {
        return page.getElementById(list).select("option[selected]").val();
    }

    private static boolean ticked(Document page, String id) {
        return page.getElementById(id).hasAttr("checked");
    }

    @Nested
    @DisplayName("The chart")
    class Chart {
        private static final String PAGE = "/admin/EchartDisplaySettings";

        @Test
        void shouldOfferEverything_whenNothingIsStored() throws Exception {
            Document page = open(PAGE);

            assertThat(ticked(page, "echart_show_ocean")).isTrue();
            assertThat(chosen(page, "chartspace_default_layout")).isEqualTo("familyPractice");
            assertThat(page.select("[name=calculator]")).hasSize(7).allMatch(box -> box.hasAttr("checked"));
        }

        @Test
        void shouldStoreAllSettings_andShowThemNextTime() throws Exception {
            Document page = open(PAGE);
            tick(page, "echart_show_ocean", false);
            choose(page, "chartspace_default_layout", "eyeCare");
            tick(page, "calculator_PREGNANCY", false);

            Document answer = press(saveButton(page));

            assertThat(answer.text()).contains("Settings Saved");
            assertThat(STORED.values).containsEntry("echart_show_ocean", "false")
                    .containsEntry("chartspace_default_layout", "eyeCare")
                    .containsEntry("echart_calculator_pregnancy", "false")
                    .containsEntry("echart_calculator_bmi", "true");
            Document again = open(PAGE);
            assertThat(ticked(again, "echart_show_ocean")).isFalse();
            assertThat(chosen(again, "chartspace_default_layout")).isEqualTo("eyeCare");
            assertThat(again.select("[name=calculator]:not([checked])").eachAttr("value")).containsExactly("PREGNANCY");
        }

        @Test
        void shouldSwitchEveryCalculatorOff_whenNoneIsTicked() throws Exception {
            Document page = open(PAGE);
            page.select("[name=calculator]").removeAttr("checked");

            Document answer = press(saveButton(page));

            assertThat(answer.select("[name=calculator][checked]")).isEmpty();
            assertThat(STORED.values).containsEntry("echart_calculator_bmi", "false")
                    .containsEntry("echart_calculator_simple", "false");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "notALayout", "<b>x</b>"})
        void shouldStoreNothing_whenTheLayoutIsUnknown(String layout) throws Exception {
            STORED.values.put("echart_show_ocean", "false");
            Document page = open(PAGE);
            tick(page, "echart_show_ocean", true);
            page.expectFirst("option[selected]").val(layout);

            Document answer = press(saveButton(page));

            assertThat(answer.select("[role=alert]").text()).isEqualTo("That layout is not available. Nothing was saved.");
            assertThat(answer.text()).doesNotContain("Settings Saved");
            assertThat(ticked(answer, "echart_show_ocean")).as("what is stored").isFalse();
            assertThat(STORED.values).isEqualTo(Map.of("echart_show_ocean", "false"));
        }

        @Test
        void shouldStoreNothing_whenACalculatorIsUnknown() throws Exception {
            Document page = open(PAGE);
            page.getElementById("calculator_SIMPLE").val("echart_show_ocean");

            assertThat(server.press(saveButton(page)).render(_ -> { }).status()).isEqualTo(400);

            assertThat(STORED.values).isEmpty();
        }

        @Test
        void shouldSayWhichLayoutIsUsed_whenTheStoredOneIsUnknown() throws Exception {
            STORED.values.put("chartspace_default_layout", "goneLayout");

            Document page = open(PAGE);

            assertThat(chosen(page, "chartspace_default_layout")).isEqualTo("familyPractice");
            assertThat(page.text()).contains("The saved default layout is not recognized");
        }
    }

    @Nested
    @DisplayName("Lab results")
    class Labs {
        private static final String PAGE = "/admin/LabDisplaySettings";

        @Test
        void shouldShowThePdfUpToTenMegabytes_whenNothingIsStored() throws Exception {
            Document page = open(PAGE);

            assertThat(ticked(page, "lab_pdf_inline_preview")).isTrue();
            assertThat(page.getElementById("lab_pdf_max_size_mb").val()).isEqualTo("10");
        }

        @Test
        void shouldStoreTheLimitInBytes_andShowItInMegabytes() throws Exception {
            Document page = open(PAGE);
            tick(page, "lab_pdf_inline_preview", false);
            page.getElementById("lab_pdf_max_size_mb").val(" 25 ");

            Document answer = press(saveButton(page));

            assertThat(answer.getElementById("labDisplaySettingsSaved")).isNotNull();
            assertThat(STORED.values).isEqualTo(
                    Map.of("lab_pdf_inline_preview", "false", "lab_pdf_max_size", "26214400"));
            Document again = open(PAGE);
            assertThat(ticked(again, "lab_pdf_inline_preview")).isFalse();
            assertThat(again.getElementById("lab_pdf_max_size_mb").val()).isEqualTo("25");
        }

        @ParameterizedTest
        @ValueSource(strings = {"0", "101", "-1", "abc", "2.5", "", "99999999999999999999"})
        void shouldKeepWhatWasTyped_whenTheLimitIsNotAllowed(String limit) throws Exception {
            Document page = open(PAGE);
            tick(page, "lab_pdf_inline_preview", false);
            page.getElementById("lab_pdf_max_size_mb").val(limit);

            Document answer = press(saveButton(page));

            assertThat(answer.getElementById("labDisplaySettingsInvalid").text())
                    .isEqualTo("Not saved: enter a whole number of MB between 1 and 100.");
            assertThat(answer.getElementById("lab_pdf_max_size_mb").val()).isEqualTo(limit);
            assertThat(ticked(answer, "lab_pdf_inline_preview")).isFalse();
            assertThat(STORED.values).isEmpty();
        }
    }

    @Nested
    @DisplayName("Bills")
    class Bills {
        private static final String PAGE = "/admin/BillingSettings";
        private static final CarlosProperties CONFIGURATION = CarlosProperties.getInstance();
        private final Map<String, String> before = new HashMap<>();

        @BeforeEach
        void configure() {
            configure("billregion", "BC");
            configure("visittype", "I|FAKE in the hospital");
            configure("default_view", "INT ");
        }

        @AfterEach
        void restore() {
            before.forEach((name, value) -> {
                if (value == null) {
                    CONFIGURATION.remove(name);
                } else {
                    CONFIGURATION.setProperty(name, value);
                }
            });
        }

        private void configure(String name, String value) {
            before.putIfAbsent(name, CONFIGURATION.getProperty(name));
            CONFIGURATION.setProperty(name, value);
        }

        @Test
        void shouldStartWithTheConfiguredLocationAndForm_whenNothingIsStored() throws Exception {
            Document page = open(PAGE);

            assertThat(page.select("[name=auto_populate_refer][checked]").val()).isEqualTo("false");
            assertThat(chosen(page, "bc_default_service_location")).isEqualTo("I");
            assertThat(chosen(page, "default_billing_form")).isEqualTo("INT");
            assertThat(page.getElementById("invoice_custom_clinic_info").text()).contains("FAKE Clinic");
        }

        @Test
        void shouldStoreAllSettings_andShowThemNextTime() throws Exception {
            Document page = open(PAGE);
            Elements referrer = page.select("[name=auto_populate_refer]").removeAttr("checked");
            referrer.select("[value=true]").attr("checked", "checked");
            choose(page, "bc_default_service_location", "V");
            choose(page, "default_billing_form", "GP");
            tick(page, "invoice_use_custom_clinic_info", true);
            page.getElementById("invoice_custom_clinic_info").removeAttr("disabled").val("FAKE <Clinic>\n1 FAKE Street");

            Document answer = press(saveButton(page));

            assertThat(answer.text()).contains("Settings Saved");
            assertThat(STORED.values).isEqualTo(Map.of("auto_populate_refer", "true",
                    "bc_default_service_location", "V", "default_billing_form", "GP",
                    "invoice_use_custom_clinic_info", "on",
                    "invoice_custom_clinic_info", "FAKE <Clinic>\n1 FAKE Street"));
            Document again = open(PAGE);
            assertThat(again.select("[name=auto_populate_refer][checked]").val()).isEqualTo("true");
            assertThat(chosen(again, "bc_default_service_location")).isEqualTo("V");
            assertThat(chosen(again, "default_billing_form")).isEqualTo("GP");
            assertThat(again.getElementById("invoice_custom_clinic_info").wholeText())
                    .isEqualTo("FAKE <Clinic>\n1 FAKE Street");
        }

        @Test
        void shouldKeepTheClinicsOwnText_whileInvoicesShowTheAddress() throws Exception {
            STORED.values.put("invoice_use_custom_clinic_info", "on");
            STORED.values.put("invoice_custom_clinic_info", "FAKE own text");
            Document page = open(PAGE);
            tick(page, "invoice_use_custom_clinic_info", false);
            page.getElementById("invoice_custom_clinic_info").attr("disabled", true);

            Document answer = press(saveButton(page));

            assertThat(STORED.values).containsEntry("invoice_use_custom_clinic_info", "off")
                    .containsEntry("invoice_custom_clinic_info", "FAKE own text");
            assertThat(answer.getElementById("invoice_custom_clinic_info").text()).contains("FAKE Clinic")
                    .doesNotContain("FAKE own text");
        }

        @Test
        void shouldOnlyShowTheSettings_toWhoMayNotSaveThem() throws Exception {
            when(RIGHTS.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(false);

            Document page = open(PAGE);

            assertThat(page.select("fieldset[disabled]")).hasSize(1);
            assertThat(page.select("[type=submit]")).isEmpty();
        }

        @Test
        void shouldHaveNothingToSet_forOntario() throws Exception {
            Document formOfBritishColumbia = open(PAGE);
            configure("billregion", "ON");

            Document answer = press(saveButton(formOfBritishColumbia));

            assertThat(answer.text()).contains("Ontario billing has no settings on this page.")
                    .doesNotContain("Settings Saved");
            assertThat(answer.select("form")).isEmpty();
            assertThat(STORED.values).isEmpty();
        }
    }

    @Nested
    @DisplayName("Help")
    class Help {
        private static final String PAGE = "/admin/ResourceBaseUrl";

        @Test
        void shouldReplaceTheOwnText_whenAWebSiteIsSaved() throws Exception {
            STORED.values.put("resource_helpHtml", "<p>FAKE text</p>");
            Document page = open(PAGE);
            assertThat(page.select(".helpOption[checked]").val()).isEqualTo("details");

            page.expectFirst("[name=resource_baseurl]").val("https://help.example/?a=1&b=\"2\"");
            Document answer = press(page.getElementById("websiteSave"));

            assertThat(answer.select(".alert-success").text()).contains("Help link has been saved.");
            assertThat(answer.select(".helpOption[checked]").val()).isEqualTo("website");
            assertThat(answer.select("[name=resource_baseurl]").val()).isEqualTo("https://help.example/?a=1&b=\"2\"");
            assertThat(STORED.values).isEqualTo(Map.of("resource_baseurl", "https://help.example/?a=1&b=\"2\""));
        }

        @Test
        void shouldReplaceTheWebSite_whenAnOwnTextIsSaved() throws Exception {
            STORED.values.put("resource_baseurl", "https://help.example/");

            Document answer = press(detailsButton("<p>FAKE <b>text</b></p><script>alert(1)</script>"));

            assertThat(answer.select(".alert-success").text()).contains("Your new help details has been saved.");
            assertThat(answer.select(".helpOption[checked]").val()).isEqualTo("details");
            assertThat(STORED.values).isEqualTo(Map.of("resource_helpHtml", "<p>FAKE <b>text</b></p>"));
        }

        @Test
        void shouldKeepTheText_whenItIsTooLong() throws Exception {
            STORED.values.put("resource_baseurl", "https://help.example/");
            String text = "FAKE ".repeat(400);

            JspRenderServer.RenderedPage answer = server.press(detailsButton("<p>" + text + "</p>")).render(_ -> { });

            assertThat(answer.status()).isEqualTo(400);
            assertThat(answer.document().select(".alert-danger").text()).contains("Character Limit = 2000");
            assertThat(answer.body().replace("\\x20", " ")).as("the editor").contains(text.trim());
            assertThat(STORED.values).isEqualTo(Map.of("resource_baseurl", "https://help.example/"));
        }

        @Test
        void shouldNotRunStoredMarkup_whenThePageIsOpened() throws Exception {
            STORED.values.put("resource_helpHtml", "<p>FAKE</p><img src=x onerror=alert(1)></script><script>alert(2)</script>'");

            String page = server.open(PAGE).render(_ -> { }).assertOk().body();

            assertThat(page).doesNotContain("onerror").doesNotContain("alert(2)");
        }

        private Element detailsButton(String html) throws Exception {
            Document page = open(PAGE);
            page.getElementById("resource_helpHtml_hidden").val(html);
            return page.getElementById("detailsSave");
        }
    }
}
