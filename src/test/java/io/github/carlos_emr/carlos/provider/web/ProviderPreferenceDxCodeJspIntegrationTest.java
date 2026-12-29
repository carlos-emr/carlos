/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;
import io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean;
import java.nio.file.Path;
import java.util.Optional;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the default diagnostic code of the Preferences page, which only an Ontario bill reads. */
@Tag("integration")
@Tag("provider")
@DisplayName("Default diagnostic code on the Preferences page")
class ProviderPreferenceDxCodeJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/provider/providerpreference.jsp";
    private static final String SINGLE_SETTING_PAGE = "/WEB-INF/jsp/provider/providerDefaultDxCode.jsp";
    private static final String VIEWER = "999997";
    private static final String BILL_REGION = "billregion";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** The raw billregion value before this class, null when the key was absent. */
    private static Object billRegionBefore;

    @BeforeAll
    static void startServer() throws Exception {
        billRegionBefore = CarlosProperties.getInstance().get(BILL_REGION);
        ProviderPreference preference = new ProviderPreference();
        preference.setProviderNo(VIEWER);
        preference.setDefaultDxCode("401");
        ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
        when(preferences.find(VIEWER)).thenReturn(preference);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.providerChoice(VIEWER)).thenReturn(Optional.empty());
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        UserPropertyDAO properties = mock(UserPropertyDAO.class);
        SystemPreferencesDao system = mock(SystemPreferencesDao.class);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE, SINGLE_SETTING_PAGE)
                // Their DAOs are static; the copies in this server must not reach other test classes.
                .isolateClass(ProviderPreferencesUIBean.class)
                .isolateClass(PrescriptionQrCodeUIBean.class)
                .grantRole("doctor", "x", security)
                .bean(ProviderPreferenceDao.class, preferences)
                .bean(UserPropertyDAO.class, properties)
                .bean(ChartSpaceLayoutService.class, layouts)
                .bean(EchartDisplayPreferenceResolver.class, new EchartDisplayPreferenceResolver(properties, system))
                .bean(ScheduleWorkspacePreferenceResolver.class,
                        new ScheduleWorkspacePreferenceResolver(properties, system))
                .bean(CtlBillingServiceDao.class, mock(CtlBillingServiceDao.class))
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(EFormGroupDao.class, mock(EFormGroupDao.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(ClinicDAO.class, mock(ClinicDAO.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(PrescriptionDao.class, mock(PrescriptionDao.class))
                .bean(DrugDao.class, mock(DrugDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        try {
            if (server != null) {
                server.close();
            }
        } finally {
            if (billRegionBefore == null) {
                CarlosProperties.getInstance().remove(BILL_REGION);
            } else {
                CarlosProperties.getInstance().put(BILL_REGION, billRegionBefore);
            }
        }
    }

    @Test
    @DisplayName("neither page takes more characters than the column holds")
    void shouldTakeNoMoreThanTheColumnHolds_inOntario() throws Exception {
        String longest = String.valueOf(ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH);

        Document page = render(PAGE, "ON");

        assertThat(page.select("form[name=UPDATEPRE] input[name=dxCode]").eachAttr("maxlength"))
                .containsExactly(longest);
        assertThat(page.select("#dxCode").val()).isEqualTo("401");
        assertThat(page.select("[data-bs-target=#dxSearchModal]")).hasSize(1);
        assertThat(render(SINGLE_SETTING_PAGE, "ON").select("input[name=dxCode]").eachAttr("maxlength"))
                .containsExactly(longest);
    }

    @Test
    @DisplayName("BC does not offer a default that no BC bill uses")
    void shouldNotOfferTheCode_inBritishColumbia() throws Exception {
        Document page = render(PAGE, "BC");

        // Not posted either, so that a save leaves a stored code alone.
        assertThat(page.select("[name=dxCode], [data-bs-target=#dxSearchModal]")).isEmpty();
        assertThat(page.select("form[name=UPDATEPRE] input[name=cpp_single_line]")).as("the next setting").hasSize(1);
        assertThat(page.select("#dxSearchModal")).as("providerPreferences.js looks it up on load").hasSize(1);
    }

    @Test
    @DisplayName("the boxes for a new quick link have a name")
    void shouldNameTheQuickLinkBoxes_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(render(PAGE, "ON"), "input[name=quickLinkName], input[name=quickLinkUrl]"))
                .containsExactly("Name", "URL");
    }

    private static Document render(String route, String region) throws Exception {
        CarlosProperties.getInstance().setProperty(BILL_REGION, region);
        return server.request(route).parameter("provider_no", VIEWER).render(setup -> {
            setup.getSession().setAttribute("userrole", "doctor");
            setup.getSession().setAttribute("user", VIEWER);
            Provider provider = new Provider();
            provider.setProviderNo(VIEWER);
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
        }).assertOk().document();
    }
}
