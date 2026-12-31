/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.admin.service.BillingSettingsService;
import io.github.carlos_emr.carlos.admin.service.HelpLinkService;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartClinicSettingsPersister;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings;
import io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Who may open and who may save the settings of the clinic, and by which method. */
@Tag("unit")
@Tag("admin")
@DisplayName("Controllers of the clinic's settings")
class ClinicSettingsControllersUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingSettingsService billing = mock(BillingSettingsService.class);
    private final EchartClinicSettingsPersister chart = mock(EchartClinicSettingsPersister.class);
    private final LabPdfPreviewSettingsService labs = mock(LabPdfPreviewSettingsService.class);
    private final HelpLinkService help = mock(HelpLinkService.class);
    private List<PageServletFixture> servlets;

    @BeforeEach
    void startServlets() {
        SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        when(labs.load()).thenReturn(LabPdfPreviewSettings.DEFAULTS);
        servlets = List.of(
                PageServletFixture.with(rights, BillingSettingsController.class,
                        () -> new BillingSettingsController(billing, rights)),
                PageServletFixture.with(rights, EchartDisplaySettingsController.class,
                        () -> new EchartDisplaySettingsController(preferences, layouts,
                                new EchartCalculatorResolver(preferences), chart)),
                PageServletFixture.with(rights, LabDisplaySettingsController.class,
                        () -> new LabDisplaySettingsController(labs)),
                PageServletFixture.with(rights, HelpLinkController.class, () -> new HelpLinkController(help)));
    }

    @AfterEach
    void stopServlets() {
        servlets.forEach(PageServletFixture::close);
    }

    private PageServletFixture servlet(String page) {
        return servlets.get(List.of("BillingSettings", "EchartDisplaySettings", "LabDisplaySettings", "ResourceBaseUrl")
                .indexOf(page));
    }

    private void grant(String level) {
        when(rights.hasPrivilege(any(), eq("_admin"), eq(level), isNull())).thenReturn(true);
    }

    private MockHttpServletRequest signedIn(String page, String method, String address) {
        MockHttpServletRequest request = servlet(page).signedIn(method, "/admin/" + address);
        request.setParameter("chartspace_default_layout", "eyeCare");
        request.setParameter("lab_pdf_max_size_mb", "25");
        request.setParameter("resource_baseurl", "https://help.example/");
        request.setParameter("resource_helpHtml", "FAKE");
        return request;
    }

    private void assertNothingSaved() {
        verifyNoInteractions(billing, chart, help);
        verify(labs, never()).save(any());
    }

    @ParameterizedTest
    @CsvSource({"BillingSettings, r, w", "EchartDisplaySettings, r, w", "LabDisplaySettings, r, w", "ResourceBaseUrl, w, r"})
    void shouldOpenThePage_onlyWithTheRightForIt(String page, String needed, String other) throws Exception {
        grant(other);
        MockHttpServletRequest refused = signedIn(page, "GET", page);
        assertThat(servlet(page).send(refused).getStatus()).isEqualTo(403);

        grant(needed);
        assertThat(servlet(page).send(signedIn(page, "GET", page)).getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @CsvSource({"BillingSettings, BillingSettingsSave", "EchartDisplaySettings, EchartDisplaySettingsSave",
            "LabDisplaySettings, LabDisplaySettingsSave", "ResourceBaseUrl, ResourceBaseUrlWebsiteSave",
            "ResourceBaseUrl, ResourceBaseUrlDetailsSave"})
    void shouldSaveNothing_byGetOrWithTheRightToReadOnly(String page, String save) throws Exception {
        grant("r");
        MockHttpServletRequest post = signedIn(page, "POST", save);
        assertThat(servlet(page).send(post).getStatus()).isEqualTo(403);

        grant("w");
        MockHttpServletResponse get = servlet(page).send(signedIn(page, "GET", save));
        assertThat(get.getStatus()).isEqualTo(405);
        assertThat(get.getHeader("Allow")).isEqualTo("POST");
        assertNothingSaved();
    }

    @ParameterizedTest
    @CsvSource({"BillingSettings, dboperation", "EchartDisplaySettings, dboperation", "LabDisplaySettings, dboperation",
            "ResourceBaseUrl, websiteSave", "ResourceBaseUrl, detailsSave"})
    void shouldRefuseASave_atTheAddressOfThePage(String page, String parameter) throws Exception {
        grant("r");
        grant("w");
        for (String method : List.of("GET", "POST")) {
            MockHttpServletRequest request = signedIn(page, method, page);
            request.setParameter(parameter, "Save");
            assertThat(servlet(page).send(request).getStatus()).as(method).isIn(400, 405);
        }
        assertNothingSaved();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTellWhetherTheLabSettingsWereSaved_whenSomebodyElseHeldThem(boolean saved) throws Exception {
        grant("w");
        when(labs.save(new LabPdfPreviewSettings(false, 25L * 1024 * 1024))).thenReturn(saved);
        MockHttpServletRequest request = signedIn("LabDisplaySettings", "POST", "LabDisplaySettingsSave");

        assertThat(servlet("LabDisplaySettings").send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("saved")).isEqualTo(saved ? true : null);
        assertThat(request.getAttribute("saveFailed")).isEqualTo(saved ? null : true);
        assertThat(request.getAttribute("maxMegabytes")).isEqualTo("25");
    }

    @Test
    void shouldRefuseTheForm_withoutTheLayoutOrTheLimit() throws Exception {
        grant("w");
        MockHttpServletRequest noLayout = signedIn("EchartDisplaySettings", "POST", "EchartDisplaySettingsSave");
        noLayout.removeParameter("chartspace_default_layout");
        MockHttpServletRequest noLimit = signedIn("LabDisplaySettings", "POST", "LabDisplaySettingsSave");
        noLimit.removeParameter("lab_pdf_max_size_mb");

        assertThat(servlet("EchartDisplaySettings").send(noLayout).getStatus()).isEqualTo(400);
        assertThat(servlet("LabDisplaySettings").send(noLimit).getStatus()).isEqualTo(400);
        assertNothingSaved();
    }
}
