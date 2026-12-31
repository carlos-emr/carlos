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
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferencePersister;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean;
import io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.jsoup.Connection;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** The Preferences page and its Save in an embedded Tomcat. The provider's settings are kept in memory. */
final class ProviderPreferencePages implements AutoCloseable {
    static final String PROVIDER = StoredPreferences.PROVIDER;
    private static final String PAGE = "/WEB-INF/jsp/provider/providerpreference.jsp";
    private static final String SAVE = "/WEB-INF/jsp/provider/providerupdatepreference.jsp";

    private final StoredPreferences stored = new StoredPreferences();
    /** The settings by name, as a page shows them. */
    final Map<String, String> settings = stored.values;
    /** The schedule and billing settings, which have a table of their own. */
    final ProviderPreference preference = new ProviderPreference();
    final CtlBillingServiceDao billingForms = mock(CtlBillingServiceDao.class);
    final EFormGroupDao eFormGroups = mock(EFormGroupDao.class);
    final ProviderDao providers = mock(ProviderDao.class);
    private final JspRenderServer server;

    /** @param morePages pages to open beside the Preferences page */
    ProviderPreferencePages(Path directory, String... morePages) throws Exception {
        preference.setProviderNo(PROVIDER);
        ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
        when(preferences.find(PROVIDER)).thenReturn(preference);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.providerChoice(PROVIDER)).thenReturn(Optional.empty());
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        SystemPreferencesDao system = mock(SystemPreferencesDao.class);

        server = JspRenderServer.builder(directory)
                .jsp(PAGE, SAVE)
                .jsp(morePages)
                // Their DAOs are static; the copies in this server must not reach other test classes.
                .isolateClass(ProviderPreferencesUIBean.class)
                .isolateClass(PrescriptionQrCodeUIBean.class)
                .grantRole("doctor", "x", security)
                .bean(ProviderPreferenceDao.class, preferences)
                .bean(UserPropertyDAO.class, stored.dao)
                .bean(ChartSpaceLayoutService.class, layouts)
                .bean(EchartDisplayPreferenceResolver.class, new EchartDisplayPreferenceResolver(stored.dao, system))
                .bean(EchartDisplayPreferencePersister.class, new EchartDisplayPreferencePersister(stored.dao))
                .bean(ScheduleWorkspacePreferenceResolver.class,
                        new ScheduleWorkspacePreferenceResolver(stored.dao, system))
                .bean(PlatformTransactionManager.class, transactions)
                .bean(CtlBillingServiceDao.class, billingForms)
                .bean(EFormDao.class, mock(EFormDao.class))
                .bean(EFormGroupDao.class, eFormGroups)
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(ClinicDAO.class, mock(ClinicDAO.class))
                .bean(ProviderDao.class, providers)
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(PrescriptionDao.class, mock(PrescriptionDao.class))
                .bean(DrugDao.class, mock(DrugDao.class))
                .start();
    }

    /** Opens the Preferences page. */
    Document open() throws Exception {
        return open(PAGE);
    }

    Document open(String page) throws Exception {
        return render(server.request(page).parameter("provider_no", PROVIDER)).document();
    }

    /** The control of a setting on the Preferences page. */
    static Element control(Document page, String setting) {
        return page.expectFirst("form[name=UPDATEPRE] [name=" + setting + "]");
    }

    /** Types a value or chooses it from the list. A check box is ticked unless the value is {@code no} or {@code false}. */
    static void enter(Document page, String setting, String value) {
        Element control = control(page, setting);
        if (control.is("select")) {
            Element choice = control.select("option").stream().filter(option -> option.val().equals(value)).findFirst()
                    .orElseThrow(() -> new AssertionError(setting + " does not offer '" + value + "'"));
            control.select("option[selected]").removeAttr("selected");
            choice.attr("selected", true);
        } else if (control.is("[type=checkbox]")) {
            control.attr("checked", !value.equals("no") && !value.equals("false"));
        } else {
            control.val(value);
        }
    }

    /** What the page would send for a setting; nothing for a box that is not ticked. */
    static String entered(Document page, String setting) {
        return ((FormElement) page.expectFirst("form[name=UPDATEPRE]")).formData().stream()
                .filter(field -> field.key().equals(setting)).map(Connection.KeyVal::value).findFirst().orElse("");
    }

    /** Presses Save on the page, and the window closes. */
    void save(Document page) throws Exception {
        assertThat(send(page).data()).contains("self.close()");
    }

    /** Presses Save on the page. */
    Document send(Document page) throws Exception {
        JspRenderServer.Request request = server.request(SAVE).post();
        for (Connection.KeyVal field : ((FormElement) page.expectFirst("form[name=UPDATEPRE]")).formData()) {
            request.parameter(field.key(), field.value());
        }
        return render(request).document();
    }

    private static JspRenderServer.RenderedPage render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "doctor");
            setup.getSession().setAttribute("user", PROVIDER);
            Provider provider = new Provider();
            provider.setProviderNo(PROVIDER);
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
        }).assertOk();
    }

    @Override
    public void close() throws Exception {
        server.close();
    }
}
