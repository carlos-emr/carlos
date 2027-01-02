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
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderBillCenter;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.ProviderNumberValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Add a Provider Record from the rendered form through the real controller and services to the pages that answer it. */
@Tag("integration")
@Tag("admin")
class ProviderAddARecordJspIntegrationTest {
    private static final String FORM = "/WEB-INF/jsp/admin/provideraddarecordhtm.jsp";
    private static final String ADDED = "Successful Addition of a Provider Record.";

    private static final List<Provider> saved = new ArrayList<>();
    private static final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private static boolean billCentreFails;

    private static final List<OscarLog> audit = new CopyOnWriteArrayList<>();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Object previousLogDao;
    private static Object previousLogExecutor;
    private String cookie;

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.providerExists(any())).thenAnswer(call -> saved.stream()
                .anyMatch(provider -> provider.getProviderNo().equals(call.getArgument(0))));
        // As in a table, a provider stays only if the transaction is committed.
        doAnswer(call -> {
            Provider provider = call.getArgument(0);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    saved.add(provider);
                }
            });
            return null;
        }).when(providers).saveProvider(any());

        ProviderBillCenterDao billCentres = mock(ProviderBillCenterDao.class);
        doAnswer(call -> {
            if (billCentreFails) {
                throw new IllegalStateException("FAKE bill centre failure");
            }
            return null;
        }).when(billCentres).persist(any(ProviderBillCenter.class));

        SecRoleDao roles = mock(SecRoleDao.class);
        when(roles.findAllNames()).thenReturn(List.of("doctor", "810101"));
        SecObjectNameDao objects = mock(SecObjectNameDao.class);
        when(objects.findDistinctObjectNames()).thenReturn(List.of("810102"));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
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
                .jsp(FORM, "/WEB-INF/jsp/admin/provideraddarecord.jsp", "/WEB-INF/jsp/admin/providerAddRecordSaved.jsp",
                        "/WEB-INF/jsp/common/phoneFormError.jsp", "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
                .controller(ProviderRecordController.class, () -> newController(ProviderRecordController.class,
                        transactions.around(newController(ProviderRecordPersister.class))))
                .grantRole("admin", "x", security)
                .bean(ProviderDao.class, providers)
                .bean(ProviderNumberValidator.class, new ProviderNumberValidator(roles, objects))
                .bean(ProviderSiteDao.class, mock(ProviderSiteDao.class))
                .bean(SiteDao.class, mock(SiteDao.class))
                .bean(ProviderArchiveDao.class, mock(ProviderArchiveDao.class))
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(ProviderBillCenterDao.class, billCentres)
                .bean(BillCenterDao.class, mock(BillCenterDao.class))
                .bean(ClinicNbrDao.class, mock(ClinicNbrDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(PhoneOriginalDao.class, mock(PhoneOriginalDao.class))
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
    void startWithNothing() {
        saved.clear();
        audit.clear();
        billCentreFails = false;
        transactions.failCommit = false;
    }

    /** Sends a request in this test's own browser session. */
    private JspRenderServer.RenderedPage send(JspRenderServer.Request request) throws Exception {
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
            cookie = "JSESSIONID=" + setup.getSession().getId();
        });
    }

    private Map<String, String> openForm() throws Exception {
        Map<String, String> fields = fields(send(server.open("/admin/ViewProviderAddARecordHtm")).assertOk().document(),
                "form[name=searchprovider]");
        fields.put("provider_no", "990001");
        fields.put("last_name", "FAKE-Last");
        fields.put("first_name", "FAKE-First");
        fields.put("provider_type", "doctor");
        return fields;
    }

    private static Map<String, String> fields(Document page, String form) {
        Map<String, String> fields = new LinkedHashMap<>();
        page.select(form + " input[name]:not([type=radio]):not([type=submit])")
                .forEach(input -> fields.put(input.attr("name"), input.val()));
        // The fixture has no CSRFGuard, so the token field of the phone page has no name.
        fields.remove("");
        return fields;
    }

    private JspRenderServer.RenderedPage post(Map<String, String> fields) throws Exception {
        JspRenderServer.Request request = server.open("/admin/ProviderAddARecord").post();
        fields.forEach(request::parameter);
        return send(request);
    }

    @Test
    void shouldRefuseInvalidAndReservedNumbers_beforeAddingAProvider() throws Exception {
        Map<String, String> form = openForm();
        for (String number : List.of("", "-new-", "doctor", "007", "1234567", "810101", "810102")) {
            form.put("provider_no", number);

            JspRenderServer.RenderedPage answer = post(form);

            assertThat(answer.status()).as(number).isEqualTo(400);
            assertThat(answer.document().select("[role=alert]").text()).contains("provider number", "Nothing was saved");
            assertThat(saved).isEmpty();
            assertThat(audit).isEmpty();
        }
        form.put("provider_no", "990001");
        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
    }

    @Test
    void shouldAddOneProvider_whenTheSameFormArrivesTwice() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String before = properties.getProperty("AUTO_GENERATE_PROVIDER_NO", "");
        properties.setProperty("AUTO_GENERATE_PROVIDER_NO", "true");
        try {
            Map<String, String> form = openForm();
            form.put("provider_no", "-new-");

            assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
            assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);

            assertThat(saved).singleElement().satisfies(provider ->
                    assertThat(provider.getProviderNo()).matches("[1-9][0-9]{5}"));
        } finally {
            properties.setProperty("AUTO_GENERATE_PROVIDER_NO", before);
        }
    }

    @Test
    void shouldConfirmTheRepeat_whenTheNumberWasChosenByHand() throws Exception {
        Map<String, String> form = openForm();

        post(form).assertOk();

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001");
    }

    @Test
    void shouldAddAnotherProvider_fromANewForm() throws Exception {
        post(openForm()).assertOk();
        Map<String, String> next = openForm();
        next.put("provider_no", "990002");

        assertThat(post(next).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001", "990002");
    }

    @Test
    void shouldAcceptTheSameFormAgain_whenItsNumberWasInUse() throws Exception {
        post(openForm()).assertOk();
        Map<String, String> form = openForm();

        assertThat(post(form).assertOk().document().select("h2").text()).isEqualTo("Provider No already in use.");
        form.put("provider_no", "990002");

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001", "990002");
    }

    @Test
    void shouldAddOneProvider_whenTheCorrectedPhoneFormArrivesTwice() throws Exception {
        Map<String, String> form = openForm();
        form.put("phone", "604-555-0123 (desk)");
        JspRenderServer.RenderedPage refused = post(form);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(saved).isEmpty();

        Map<String, String> corrected = fields(refused.document(), "form");
        assertThat(corrected).containsEntry(FormSubmissionGuard.PARAMETER, form.get(FormSubmissionGuard.PARAMETER));
        corrected.put("phone", "604-555-0123");

        assertThat(post(corrected).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(post(corrected).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).hasSize(1);
    }

    /** Going back and entering the next provider in the saved form must not be reported as saved. */
    @Test
    void shouldSayNothingWasSaved_whenASavedFormReturnsWithOtherEntries() throws Exception {
        Map<String, String> form = openForm();
        post(form).assertOk();
        form.put("provider_no", "990002");
        form.put("last_name", "FAKE-Other");

        JspRenderServer.RenderedPage answer = post(form);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.document().select("#formSubmissionRefused").text()).contains("Nothing was saved.");
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001");
    }

    /** Nothing of a save that failed is stored, so the same form can be sent again. */
    @Test
    void shouldAddTheProvider_whenTheFormIsSentAgainAfterAFailedSave() throws Exception {
        Map<String, String> form = openForm();
        form.put("billcenter", "FC");
        billCentreFails = true;
        assertThat(post(form).status()).isEqualTo(500);
        assertThat(saved).isEmpty();
        assertThat(audit).isEmpty();
        billCentreFails = false;

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).extracting(Provider::getProviderNo).containsExactly("990001");
    }

    /** The database may have stored the provider although its answer was lost. */
    @Test
    void shouldAskToCheckTheRecord_whenNobodyKnowsWhetherItWasStored() throws Exception {
        Map<String, String> form = openForm();
        transactions.failCommit = true;
        assertThat(post(form).status()).isEqualTo(500);
        transactions.failCommit = false;

        JspRenderServer.RenderedPage answer = post(form);

        assertThat(answer.status()).isEqualTo(409);
        assertThat(answer.document().select("#formSubmissionRefused").text()).contains("could not be confirmed");
        assertThat(saved).isEmpty();
    }

    @Test
    void shouldAskForTheBirthDate_withADateField() throws Exception {
        assertThat(send(server.open("/admin/ViewProviderAddARecordHtm")).assertOk().document().select("input[name=dob]")
                .attr("type")).isEqualTo("date");
    }

    @Test
    void shouldAddNothing_whenTheBirthDateIsNotOnTheCalendar() throws Exception {
        for (String unreadable : List.of("03/02/1980", "1980-13-40", "1981-02-30", "81-07-08", "Feb 3 1980")) {
            Map<String, String> form = openForm();
            form.put("dob", unreadable);
            // The phone page would hand the unreadable date on in a hidden field.
            form.put("phone", "604-555-0123 (desk)");

            JspRenderServer.RenderedPage answer = post(form);

            assertThat(answer.status()).as(unreadable).isEqualTo(400);
            assertThat(answer.document().select("[role=alert]").text()).as(unreadable)
                    .contains("date of birth").contains("Nothing was saved").doesNotContain("phone");
            assertThat(answer.document().select("form")).as(unreadable).isEmpty();
            assertThat(saved).as(unreadable).isEmpty();
        }
    }

    /** A date field turns a year typed with two digits into a year of the first century. */
    @Test
    void shouldAddNothing_whenTheYearOfBirthIsBefore1900() throws Exception {
        for (String entered : List.of("0081-07-08", "0001-01-01", "1899-12-31")) {
            Map<String, String> form = openForm();
            form.put("dob", entered);

            JspRenderServer.RenderedPage answer = post(form);

            assertThat(answer.status()).as(entered).isEqualTo(400);
            assertThat(answer.document().select("[role=alert]").text()).as(entered)
                    .contains("before 1900", "Nothing was saved");
            assertThat(saved).as(entered).isEmpty();
        }
    }

    @Test
    void shouldStoreTheBirthDate_asEntered() throws Exception {
        Map<String, String> form = openForm();
        form.put("dob", "1981-07-08");
        post(form).assertOk();
        Map<String, String> blank = openForm();
        blank.put("provider_no", "990002");
        blank.put("dob", " ");
        post(blank).assertOk();

        assertThat(saved).extracting(provider -> MyDateFormat.getMyStandardDate(provider.getDob()))
                .containsExactly("1981-07-08", "");
    }

    @Test
    void shouldAuditTheNewProviderNumber_withOrWithoutALicence() throws Exception {
        Map<String, String> licensed = openForm();
        licensed.put("practitionerNo", "55501");
        post(licensed).assertOk();
        Map<String, String> unlicensed = openForm();
        unlicensed.put("provider_no", "990002");
        post(unlicensed).assertOk();
        // A number that is in use adds nobody.
        post(openForm()).assertOk();

        assertThat(audit).extracting(OscarLog::getProviderNo, OscarLog::getAction, OscarLog::getContent, OscarLog::getContentId)
                .containsExactly(tuple("999998", "add", "adminAddUser", "990001"),
                        tuple("999998", "add", "adminAddUser", "990002"));
    }

    @Test
    void shouldAddTheProvider_whenAnOlderPageSendsNoToken() throws Exception {
        Map<String, String> form = openForm();
        form.remove(FormSubmissionGuard.PARAMETER);

        assertThat(post(form).assertOk().document().select("h1").text()).isEqualTo(ADDED);
        assertThat(saved).hasSize(1);
    }
}
