/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.PrivilegeChangeNotificationService;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordPersister;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjectNameDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProviderSite;
import io.github.carlos_emr.carlos.commn.model.ProviderSitePK;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Update a Provider Record from the rendered form through the real controller and services to the page that answers it. */
@Tag("integration")
@Tag("admin")
class ProviderUpdateJspIntegrationTest {
    private static final String FORM = "/WEB-INF/jsp/admin/providerupdateprovider.jsp";
    private static final String UPDATED = "Update a Provider Record Successfully";

    /** What the database holds for the one provider. */
    private static ProviderData stored;
    private static final List<Provider> updates = new ArrayList<>();
    private static boolean updateFails;
    private static final List<String> billCentres = new ArrayList<>();
    private static final SiteDao sites = mock(SiteDao.class);
    private static final ProviderSiteDao providerSites = mock(ProviderSiteDao.class);

    private static final List<OscarLog> audit = new CopyOnWriteArrayList<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousLogDao;
    private static Object previousLogExecutor;

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDataDao records = mock(ProviderDataDao.class);
        when(records.findByProviderNo("990001")).thenAnswer(call -> stored);

        ProviderDao providers = mock(ProviderDao.class);
        for (String number : List.of("Doctor", "810101", "810102", "007A")) {
            when(providers.getProvider(number)).thenAnswer(call -> new Provider(number));
        }
        when(providers.getProvider("007a")).thenAnswer(call -> new Provider("007A"));
        when(providers.getProvider("990001")).thenAnswer(call -> {
            Provider provider = new Provider();
            provider.setProviderNo("990001");
            provider.setStatus("1");
            provider.setDob(stored.getDob());
            return provider;
        });
        doAnswer(call -> {
            if (updateFails) {
                throw new IllegalStateException("FAKE database failure");
            }
            return updates.add(call.getArgument(0));
        }).when(providers).updateProvider(any());

        ProviderBillCenterDao centres = mock(ProviderBillCenterDao.class);
        doAnswer(call -> billCentres.add(call.<ProviderBillCenter>getArgument(0).getBillCenterCode()))
                .when(centres).persist(any(ProviderBillCenter.class));

        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findAllNames()).thenReturn(List.of("doctor", "810101"));
        SecObjectNameDao objects = mock(SecObjectNameDao.class);
        when(objects.findDistinctObjectNames()).thenReturn(List.of("810102"));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
        when(targets.mayAdministerProvider(any(), any())).thenReturn(true);
        when(targets.mayAssignSites(any(), any())).thenReturn(true);

        previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        OscarLogDao log = mock(OscarLogDao.class);
        doAnswer(call -> audit.add(call.getArgument(0))).when(log).persist(any(OscarLog.class));
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", log);
        // Audit rows are written behind the page's back; here they are written before it answers.
        ExecutorService atOnce = mock(ExecutorService.class);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            return null;
        }).when(atOnce).execute(any());
        previousLogExecutor = ReflectionTestUtils.getField(LogAction.class, "executorService");
        ReflectionTestUtils.setField(LogAction.class, "executorService", atOnce);

        server = JspRenderServer.builder(directory)
                .jsp(FORM, "/WEB-INF/jsp/admin/providerupdate.jsp", "/WEB-INF/jsp/common/phoneFormError.jsp")
                .controller(ProviderRecordController.class, () -> newController(ProviderRecordController.class,
                        new RecordingTransactionManager().around(newController(ProviderRecordPersister.class))))
                .grantRole("admin", "x", security)
                .bean(ProviderDataDao.class, records)
                .bean(ProviderDao.class, providers)
                .bean(ProviderNumberValidator.class, new ProviderNumberValidator(roles, objects))
                .bean(ProviderSiteDao.class, providerSites)
                .bean(SiteDao.class, sites)
                .bean(ProviderArchiveDao.class, mock(ProviderArchiveDao.class))
                .bean(ProviderBillCenterDao.class, centres)
                .bean(BillCenterDao.class, mock(BillCenterDao.class))
                .bean(SecurityDao.class, mock(SecurityDao.class))
                .bean("UserPropertyDAO", mock(UserPropertyDAO.class))
                .bean(ClinicNbrDao.class, mock(ClinicNbrDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(PhoneOriginalDao.class, mock(PhoneOriginalDao.class))
                .bean(AccountAccessRevocationService.class, mock(AccountAccessRevocationService.class))
                .bean(UserAdminTargetValidator.class, targets)
                .bean(PrivilegeChangeNotificationService.class, mock(PrivilegeChangeNotificationService.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        ReflectionTestUtils.setField(LogAction.class, "executorService", previousLogExecutor);
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void startWithOneProvider() {
        stored = new ProviderData();
        stored.set("990001");
        stored.setLastName("FAKE-Last");
        stored.setFirstName("FAKE-First");
        stored.setProviderType("doctor");
        stored.setStatus("1");
        updates.clear();
        updateFails = false;
        audit.clear();
        billCentres.clear();
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        });
    }

    private static Document openForm() throws Exception {
        return send(server.open("/admin/ViewProviderUpdateProvider").parameter("keyword", "990001"))
                .assertOk().document();
    }

    /** What a browser posts for the form, untouched. */
    private static Map<String, String> fields(Document page) {
        Map<String, String> fields = new LinkedHashMap<>();
        page.select("form[name=updatearecord] input[name]:not([type=radio]):not([type=submit])")
                .forEach(input -> fields.put(input.attr("name"), input.val()));
        page.select("form[name=updatearecord] input[type=radio][checked]")
                .forEach(input -> fields.put(input.attr("name"), input.val()));
        page.select("form[name=updatearecord] select[name]").forEach(select -> {
            var chosen = select.select("option[selected]");
            var option = chosen.isEmpty() ? select.selectFirst("option") : chosen.last();
            if (option != null) {
                fields.put(select.attr("name"), option.val());
            }
        });
        return fields;
    }

    private static JspRenderServer.RenderedPage post(Map<String, String> fields) throws Exception {
        JspRenderServer.Request request = server.open("/admin/ProviderUpdate").post();
        fields.forEach(request::parameter);
        return send(request);
    }

    @Test
    void shouldRefuseInvalidReservedOrMismatchedNumbers_beforeWritingEvenTheBillingCentre() throws Exception {
        Map<String, String> form = fields(openForm());
        form.put("billcenter", "FC");
        audit.clear();
        for (String number : List.of("-new-", "Doctor", "810101", "810102", "007a", "999999")) {
            form.put("provider_no", number);

            JspRenderServer.RenderedPage answer = post(form);

            assertThat(answer.status()).as(number).isEqualTo(400);
            assertThat(answer.document().select("[role=alert]").text()).contains("provider number", "Nothing was saved");
            assertThat(updates).isEmpty();
            assertThat(billCentres).isEmpty();
            assertThat(audit).isEmpty();
        }
    }

    @Test
    void shouldKeepTheBillingCentre_whenTheNumberIsOutsideTheConfiguredRange() throws Exception {
        Map<String, String> form = fields(openForm());
        form.put("provider_type", "doctor");
        form.put("billcenter", "FC");
        CarlosProperties settings = CarlosProperties.getInstance();
        String maximum = "multioffice.formalize.doctor.maximum.provider.id";
        Map<String, Object> before = new LinkedHashMap<>();
        try {
            Map.of("multioffice.formalize.provider.id", "on",
                    "multioffice.formalize.doctor.minimum.provider.id", "100000", maximum, "200000")
                    .forEach((key, value) -> before.put(key, settings.setProperty(key, value)));

            assertThat(post(form).assertOk().document().select("h1").text()).contains("out of range");
            assertThat(updates).isEmpty();
            assertThat(billCentres).isEmpty();

            settings.setProperty(maximum, "999999");
            post(form).assertOk();
            assertThat(billCentres).containsExactly("FC");
        } finally {
            before.forEach((key, value) -> {
                if (value == null) {
                    settings.remove(key);
                } else {
                    settings.put(key, value);
                }
            });
        }
    }

    @Test
    void shouldAllowAnUnchangedLegacyNumber_whenItIsNotReserved() throws Exception {
        Map<String, String> form = fields(openForm());
        form.put("provider_no", "007A");

        assertThat(post(form).assertOk().document().select("h2").text()).contains(UPDATED);
        assertThat(updates).extracting(Provider::getProviderNo).containsExactly("007A");
    }

    @Test
    void shouldShowTheStoredBirthDate_inADateField() throws Exception {
        stored.setDob(MyDateFormat.getSysDate("1981-07-08"));

        var field = openForm().select("input[name=dob]");

        assertThat(field.attr("type")).isEqualTo("date");
        assertThat(field.val()).isEqualTo("1981-07-08");
    }

    @Test
    void shouldWriteNothing_whenTheBirthDateIsNotOnTheCalendar() throws Exception {
        for (String unreadable : List.of("03/02/1980", "1980-13-40", "1981-02-30", "81-07-08", "Feb 3 1980")) {
            Map<String, String> form = fields(openForm());
            form.put("dob", unreadable);
            form.put("billcenter", "FC");

            JspRenderServer.RenderedPage answer = post(form);

            assertThat(answer.status()).as(unreadable).isEqualTo(400);
            assertThat(answer.document().select("[role=alert]").text()).as(unreadable)
                    .contains("date of birth").contains("Nothing was saved");
            assertThat(updates).as(unreadable).isEmpty();
            assertThat(billCentres).as(unreadable).isEmpty();
        }
    }

    /** A new installation holds 0001-01-01 for its first login, and that is no date anybody entered. */
    @Test
    void shouldKeepAnOldStoredBirthDate_whenSomethingElseIsSaved() throws Exception {
        for (String old : List.of("0001-01-01", "0008-07-03", "0081-07-08", "1582-10-04", "1899-12-31")) {
            updates.clear();
            stored.setDob(java.sql.Date.valueOf(old));

            Map<String, String> form = fields(openForm());
            form.put("address", "1 FAKE Street");
            post(form).assertOk();

            assertThat(updates).as(old).singleElement().extracting(Provider::getDob).isEqualTo(stored.getDob());
        }
    }

    /** A date field turns a year typed with two digits into a year of the first century. */
    @Test
    void shouldWriteNothing_whenAnEnteredYearIsBefore1900() throws Exception {
        for (String before : new String[]{null, "0001-01-01", "1981-07-08"}) {
            stored.setDob(before == null ? null : java.sql.Date.valueOf(before));
            for (String entered : List.of("0081-07-08", "0198-07-08", "1899-12-31")) {
                Map<String, String> form = fields(openForm());
                form.put("dob", entered);

                JspRenderServer.RenderedPage answer = post(form);

                assertThat(answer.status()).as(before + " to " + entered).isEqualTo(400);
                assertThat(answer.document().select("[role=alert]").text()).contains("before 1900", "Nothing was saved");
                assertThat(updates).isEmpty();
            }
        }
    }

    @Test
    void shouldStoreTheCorrectedBirthDate_whenAnOldOneWasWrong() throws Exception {
        stored.setDob(java.sql.Date.valueOf("0081-07-08"));

        Map<String, String> form = fields(openForm());
        form.put("dob", "1900-01-01");
        post(form).assertOk();
        form.put("dob", "1981-07-08");
        post(form).assertOk();

        assertThat(updates).extracting(provider -> MyDateFormat.getMyStandardDate(provider.getDob()))
                .containsExactly("1900-01-01", "1981-07-08");
    }

    @Test
    void shouldStoreTheBirthDate_asEntered() throws Exception {
        Map<String, String> form = fields(openForm());
        form.put("dob", "1981-07-08");
        assertThat(post(form).assertOk().document().select("h2").text()).contains(UPDATED);
        form.put("dob", "");
        assertThat(post(form).assertOk().document().select("h2").text()).contains(UPDATED);

        assertThat(updates).extracting(provider -> MyDateFormat.getMyStandardDate(provider.getDob()))
                .containsExactly("1981-07-08", "");
    }

    @Test
    void shouldAuditAnUpdate_onlyWhenOneWasSaved() throws Exception {
        Map<String, String> form = fields(openForm());

        assertThat(audit).extracting(OscarLog::getProviderNo, OscarLog::getAction, OscarLog::getContent, OscarLog::getContentId)
                .containsExactly(tuple("999998", "read", "adminUpdateUser", "990001"));

        audit.clear();
        assertThat(post(form).assertOk().document().select("h2").text()).contains(UPDATED);
        assertThat(audit).extracting(OscarLog::getProviderNo, OscarLog::getAction, OscarLog::getContent, OscarLog::getContentId)
                .containsExactly(tuple("999998", "update", "adminUpdateUser", "990001"));

        audit.clear();
        updateFails = true;
        assertThat(post(form).status()).isEqualTo(500);
        assertThat(audit).isEmpty();
    }

    /** A browser sends nothing for a box without a tick. The page sends an empty value, so that this is no form without sites. */
    @Test
    void shouldTakeTheLastSiteAway_whenItsBoxIsCleared() throws Exception {
        Site site = new Site();
        site.setSiteId(1);
        site.setName("FAKE-Site");
        ProviderSite assigned = new ProviderSite();
        assigned.setId(new ProviderSitePK("990001", 1));
        when(sites.getAllActiveSites()).thenReturn(List.of(site));
        when(sites.getActiveSitesByProviderNo("990001")).thenReturn(List.of(site));
        when(providerSites.findByProviderNo("990001")).thenReturn(List.of(assigned));
        CarlosProperties settings = CarlosProperties.getInstance();
        String before = settings.getProperty("multisites", "");
        settings.setProperty("multisites", "on");
        try {
            Document page = openForm();
            assertThat(page.select("input[type=checkbox][name=sites][checked]").eachAttr("value")).containsExactly("1");
            assertThat(page.select("input[type=hidden][name=sites]").eachAttr("value")).containsExactly("");
            Map<String, String> form = fields(page);

            form.remove("sites");
            assertThat(post(form).status()).isEqualTo(400);
            assertThat(updates).isEmpty();

            form.put("sites", "");
            assertThat(post(form).assertOk().document().select("h2").text()).contains(UPDATED);
            verify(providerSites).remove(assigned.getId());
        } finally {
            settings.setProperty("multisites", before);
        }
    }

    /** Migrated records and the system account hold types that the page does not offer. */
    @Test
    void shouldKeepAnUnlistedType_whenSomethingElseIsSaved() throws Exception {
        for (String type : List.of("nurse_practitio", "system", "a\"><i>b")) {
            updates.clear();
            stored.setProviderType(type);

            Map<String, String> form = fields(openForm());
            form.put("address", "1 FAKE Street");
            post(form).assertOk();

            assertThat(updates).as(type).singleElement().extracting(Provider::getProviderType).isEqualTo(type);
        }
    }

    /** The page requires a type, so a record without one must be given one deliberately. */
    @Test
    void shouldSelectNoType_whenNoneIsStored() throws Exception {
        stored.setProviderType(null);

        assertThat(fields(openForm())).containsEntry("provider_type", "");
    }

    @Test
    void shouldOfferTheSixTypesOnly_whenTheStoredTypeIsOneOfThem() throws Exception {
        for (String type : List.of("receptionist", "doctor", "nurse", "resident", "midwife", "admin")) {
            stored.setProviderType(type);

            Document page = openForm();

            assertThat(page.select("#provider_type option").eachAttr("value")).as(type)
                    .containsExactly("receptionist", "doctor", "nurse", "resident", "midwife", "admin");
            assertThat(fields(page)).containsEntry("provider_type", type);
        }
    }
}
