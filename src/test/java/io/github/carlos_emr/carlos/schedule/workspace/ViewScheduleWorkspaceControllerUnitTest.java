/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;
import jakarta.servlet.http.HttpSession;

/**
 * {@code GET /schedule/workspace} (#7452) answers under its own Content-Security-Policy with a fresh
 * per-response nonce that the CSRF and logout inline blocks read from the request, is never cached
 * or sniffed, and remembers a {@code site} parameter only when the login is offered that site.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ViewScheduleWorkspaceController")
class ViewScheduleWorkspaceControllerUnitTest {

    private ScheduleWorkspaceRequestValidator validator;
    private ScheduleWorkspaceViewModelAssembler assembler;
    private SecurityInfoManager security;
    private SiteDao siteDao;
    private ProviderDao providerDao;
    private LoggedInInfo info;
    private ScheduleWorkspaceRequest page;
    private ScheduleWorkspaceViewModel model;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() throws Exception {
        validator = mock(ScheduleWorkspaceRequestValidator.class);
        assembler = mock(ScheduleWorkspaceViewModelAssembler.class);
        security = mock(SecurityInfoManager.class);
        siteDao = mock(SiteDao.class);
        providerDao = mock(ProviderDao.class);
        Provider doctor = new Provider();
        doctor.setProviderNo(SELF);
        doctor.setLastName("FAKE-Doctor");
        doctor.setFirstName("FAKE-First");
        when(providerDao.getActiveProviders()).thenReturn(List.of(doctor));
        info = loggedIn(SELF);
        page = ScheduleWorkspaceFixtures.range(info, ScheduleWorkspaceMode.DAY, TODAY, 1);
        model = new ScheduleWorkspaceViewModel("0123456789", "", "{}", "/carlos/provider/providercontrol", "day",
                false, true, true, "", List.of(), ".default", false, false, List.of(), "", "", List.of(), false, Map.of());
        when(validator.validatePage(any(), any())).thenReturn(Optional.of(page));
        when(assembler.assemble(any(), any(), any())).thenReturn(model);
        when(siteDao.getAllActiveSites()).thenReturn(List.of(new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1)));
        use(ScheduleWorkspaceFixtures.request("GET", info));
    }

    private void use(MockHttpServletRequest next) {
        request = next;
        response = new MockHttpServletResponse();
    }

    private String show(ViewScheduleWorkspaceController controller) throws Exception {
        return PageRequests.call(controller, "show", request, response);
    }

    private ViewScheduleWorkspaceController action(boolean multisites) {
        return new ViewScheduleWorkspaceController(validator, assembler, security, siteDao,
                new ScheduleViewContextLoader(mock(ScheduleWorkspaceSettingsLoader.class)), providerDao) {
            @Override
            boolean multisites() {
                return multisites;
            }
        };
    }

    @Test
    @DisplayName("a refused page request writes nothing more and assembles nothing")
    void shouldStop_whenValidatorRefuses() throws Exception {
        when(validator.validatePage(any(), any())).thenReturn(Optional.empty());

        assertThat(show(action(false))).isNull();

        verifyNoInteractions(assembler);
        assertThat(response.getHeader("Content-Security-Policy")).isNull();
        assertThat(request.getAttribute(ViewScheduleWorkspaceController.NONCE_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("the page carries the model, a nonce and its own policy, never cached or sniffed")
    void shouldSetPolicyAndModel_forPage() throws Exception {
        assertThat(show(action(false))).isEqualTo("schedule/workspace");

        String nonce = (String) request.getAttribute("cspNonce");
        String policy = response.getHeader("Content-Security-Policy");
        assertThat(nonce).isNotBlank();
        assertThat(policy).contains("script-src 'self' 'nonce-" + nonce + "'")
                .contains("script-src-attr 'none'")
                .contains("connect-src 'self'")
                .contains("style-src-elem 'self'")
                .doesNotContain("unsafe-eval")
                .doesNotContain("script-src 'self' 'unsafe-inline'");
        assertThat(request.getAttribute("schedulePage")).isSameAs(model);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    @DisplayName("password expiry days are read from the session into the view model")
    void shouldCopyExpiredDaysFromSession_intoViewModel() throws Exception {
        request.getSession().setAttribute("expired_days", " 5 ");

        assertThat(show(action(false))).isEqualTo("schedule/workspace");

        ScheduleWorkspaceViewModel rendered = (ScheduleWorkspaceViewModel) request.getAttribute("schedulePage");
        assertThat(rendered.expiredDays()).isEqualTo("5");
    }

    @Test
    @DisplayName("each response gets a new URL-safe nonce of 144 random bits, without padding")
    void shouldIssueFreshNonce_forEachResponse() throws Exception {
        show(action(false));
        String first = (String) request.getAttribute("cspNonce");
        use(ScheduleWorkspaceFixtures.request("GET", info));
        show(action(false));
        String second = (String) request.getAttribute("cspNonce");

        assertThat(first).matches("[A-Za-z0-9_-]{24}");
        assertThat(second).matches("[A-Za-z0-9_-]{24}").isNotEqualTo(first);
        assertThat(ViewScheduleWorkspaceController.nonce()).doesNotContain("=").doesNotContain("+").doesNotContain("/");
    }

    @Test
    @DisplayName("the assembler gets the context path, the legacy address and the session's creation time")
    void shouldPassPageContext_toAssembler() throws Exception {
        request.setParameter("mode", "day");
        request.setParameter("year", "2026");

        show(action(false));

        ArgumentCaptor<ScheduleWorkspaceViewModelAssembler.PageContext> pageContext =
                ArgumentCaptor.forClass(ScheduleWorkspaceViewModelAssembler.PageContext.class);
        verify(assembler).assemble(eq(page), eq(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null)),
                pageContext.capture());
        assertThat(pageContext.getValue().contextPath()).isEqualTo("/carlos");
        assertThat(pageContext.getValue().legacyUrl())
                .isEqualTo(ScheduleViewRoute.legacyUrl("/carlos", request, page.start()));
        assertThat(pageContext.getValue().sessionCreated()).isEqualTo(request.getSession().getCreationTime());
    }

    @Test
    @DisplayName("an offered site is remembered and the page is drawn for it")
    void shouldRememberSite_whenOffered() throws Exception {
        request.setParameter("site", "FAKE Clinic");

        show(action(true));

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Clinic");
        verify(assembler).assemble(eq(page),
                eq(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", false, null)), any());
    }

    @Test
    @DisplayName("a site the login is not offered means all clinics, replacing the remembered one")
    void shouldClearSite_whenNotOffered() throws Exception {
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.setParameter("site", "FAKE Elsewhere");

        show(action(true));

        assertThat(request.getSession().getAttribute("site_selected")).isNull();
        verify(assembler).assemble(eq(page), eq(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null)),
                any());
    }

    @Test
    @DisplayName("under _site_access_privacy a clinic site the login is not assigned to means all its own clinics")
    void shouldClearUnassignedSite_whenSiteAccessPrivacy() throws Exception {
        grant(security, "_site_access_privacy", "r");
        when(siteDao.getActiveSitesByProviderNo(SELF)).thenReturn(List.of(new Site("FAKE Annex", "FA", "#0000ff",
                (byte) 1)));
        request.getSession().setAttribute("site_selected", "FAKE Annex");
        request.setParameter("site", "FAKE Clinic");

        try (MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class)) {
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            show(action(true));
        }

        assertThat(request.getSession().getAttribute("site_selected")).isNull();
        verify(assembler).assemble(eq(page), eq(new ScheduleRangeComposer.ViewContext("/carlos", null, false, null)),
                any());
        verify(siteDao).getActiveSitesByProviderNo(SELF);
        verify(siteDao, never()).getAllActiveSites();
    }

    @Test
    @DisplayName("under _site_access_privacy a site the login is assigned to is remembered")
    void shouldRememberAssignedSite_whenSiteAccessPrivacy() throws Exception {
        grant(security, "_site_access_privacy", "r");
        when(siteDao.getActiveSitesByProviderNo(SELF)).thenReturn(List.of(new Site("FAKE Annex", "FA", "#0000ff",
                (byte) 1)));
        request.setParameter("site", "FAKE Annex");

        try (MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class)) {
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            show(action(true));
        }

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Annex");
        verify(assembler).assemble(eq(page),
                eq(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Annex", false, null)), any());
        verify(siteDao, never()).getAllActiveSites();
    }

    @Test
    @DisplayName("the page sets the schedule program the legacy booking form parses, as the legacy day sheet does")
    void shouldSetScheduleProgram_forBookingForms() throws Exception {
        assertThat(request.getSession().getAttribute("programId_oscarView")).isNull();

        assertThat(show(action(false))).isEqualTo("schedule/workspace");

        // addappointment.jsp runs Integer.parseInt on it: a login that never drew the legacy day
        // sheet would get a 500 from the first booking it opened here.
        assertThat(request.getSession().getAttribute("programId_oscarView")).isEqualTo("0");
    }

    @Test
    @DisplayName("the page fills the provider names other pages read from the session, once, as the legacy day sheet does")
    void shouldFillProviderNames_whenMissingOrEmpty() throws Exception {
        for (Object before : new Object[] {null, new Properties()}) {
            request.getSession().setAttribute("providerBean", before);

            show(action(false));

            assertThat(request.getSession().getAttribute("providerBean"))
                    .isEqualTo(Map.of(SELF, "FAKE-Doctor, FAKE-First"));
        }
        show(action(false));
        verify(providerDao, times(2)).getActiveProviders();
    }

    @Test
    @DisplayName("opening the workspace ends the legacy schedule's stay in this session")
    void shouldEndLegacyChoice_whenOpened() throws Exception {
        request.getSession().setAttribute(ScheduleViewRoute.LEGACY_CHOICE, Boolean.TRUE);

        show(action(false));

        assertThat(request.getSession().getAttribute(ScheduleViewRoute.LEGACY_CHOICE)).isNull();
    }

    @Test
    @DisplayName("a refused page request leaves the session's schedule program alone")
    void shouldLeaveScheduleProgram_whenValidatorRefuses() throws Exception {
        when(validator.validatePage(any(), any())).thenReturn(Optional.empty());

        show(action(false));

        assertThat(request.getSession().getAttribute("programId_oscarView")).isNull();
    }

    @Test
    @DisplayName("a page refused for the chosen site leaves the remembered site as it was")
    void shouldKeepRememberedSite_whenAssemblyRefused() {
        request.getSession().setAttribute("site_selected", "FAKE Elsewhere");
        request.setParameter("site", "FAKE Clinic");
        when(assembler.assemble(any(), any(), any()))
                .thenThrow(new SecurityException("missing required sec object (_schedule)"));

        assertThatThrownBy(() -> show(action(true))).isInstanceOf(SecurityException.class);

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Elsewhere");
        verify(assembler).assemble(eq(page),
                eq(new ScheduleRangeComposer.ViewContext("/carlos", "FAKE Clinic", false, null)), any());
    }

    @Test
    @DisplayName("a session that ended after the login was read is a security failure, and none is started")
    void shouldThrow_whenSessionEndsMeanwhile() {
        MockHttpServletRequest sessionless = new MockHttpServletRequest("GET", "/carlos/schedule/workspace");
        use(sessionless);

        assertThatThrownBy(() -> show(action(false))).isInstanceOf(SecurityException.class)
                .hasMessage("missing session");
        assertThat(sessionless.getSession(false)).isNull();
        verifyNoInteractions(assembler);
    }

    @Test
    @DisplayName("a HEAD draws the page for the chosen site but changes nothing in the session")
    void shouldLeaveSessionAlone_forHead() throws Exception {
        use(ScheduleWorkspaceFixtures.request("HEAD", info));
        request.getSession().setAttribute("site_selected", "FAKE Elsewhere");
        request.setParameter("site", "FAKE Clinic");

        assertThat(show(action(true))).isEqualTo("schedule/workspace");

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Elsewhere");
        assertThat(request.getSession().getAttribute("programId_oscarView")).isNull();
        verifyNoInteractions(providerDao);
    }

    @Test
    @DisplayName("a site chosen elsewhere while the page was being built stands, with the group chosen with it")
    void shouldKeepNewerSite_whenChangedWhileAssembling() throws Exception {
        request.setParameter("site", "FAKE Clinic");
        when(assembler.assemble(any(), any(), any())).thenAnswer(call -> {
            // As the legacy month page stores it, without the workspace's count.
            request.getSession().setAttribute("site_selected", "FAKE Annex");
            return model;
        });

        show(action(true));

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Annex");
    }

    @Test
    @DisplayName("a site chosen again while the page was being built stands too, with the group chosen for it")
    void shouldKeepSite_whenSameSiteChosenAgainWhileAssembling() throws Exception {
        request.getSession().setAttribute("site_selected", "FAKE Annex");
        request.setParameter("site", "FAKE Clinic");
        when(assembler.assemble(any(), any(), any())).thenAnswer(call -> {
            // As ScheduleWorkspaceContextController stores a site and a group chosen together.
            ScheduleViewContextLoader.rememberSite(request.getSession(), "FAKE Annex");
            return model;
        });

        show(action(true));

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Annex");
    }

    @Test
    @DisplayName("a page's own site counts as a choice, so that an older page leaves it")
    void shouldCountChoice_whenPageRemembersSite() throws Exception {
        request.setParameter("site", "FAKE Clinic");

        show(action(true));

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Clinic");
        assertThat(ScheduleViewContextLoader.siteChoices(request.getSession())).isEqualTo(1);
    }

    @Test
    @DisplayName("a page's site waits for a context change in progress, which checked its group against the site it read")
    void shouldWaitForContextChange_whenPageRemembersSite() throws Exception {
        request.setParameter("site", "FAKE Clinic");
        HttpSession session = request.getSession();
        Lock lock = ScheduleViewContextLoader.contextLock(session).writeLock();
        Thread page = Thread.currentThread();
        CountDownLatch held = new CountDownLatch(1);
        AtomicBoolean waited = new AtomicBoolean();
        AtomicReference<Object> during = new AtomicReference<>("not looked at");
        Thread change = new Thread(() -> {
            lock.lock();
            try {
                held.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                while (page.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
                    Thread.onSpinWait();
                }
                waited.set(page.getState() == Thread.State.WAITING);
                during.set(session.getAttribute("site_selected"));
            } finally {
                lock.unlock();
            }
        });
        when(assembler.assemble(any(), any(), any())).thenAnswer(call -> {
            change.start();
            while (held.getCount() > 0) {
                Thread.onSpinWait();
            }
            return model;
        });

        show(action(true));
        change.join(TimeUnit.SECONDS.toMillis(10));

        assertThat(waited).as("the page waits for the change").isTrue();
        assertThat(during.get()).isNull();
        assertThat(session.getAttribute("site_selected")).isEqualTo("FAKE Clinic");
    }

    @Test
    @DisplayName("as Spring makes it, the action follows the clinic's multisite property")
    void shouldFollowMultisiteProperty_asSpringMakesIt() throws Exception {
        request.setParameter("site", "FAKE Clinic");
        for (boolean multisites : new boolean[] {false, true}) {
            try (MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class)) {
                properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(multisites);
                show(new ViewScheduleWorkspaceController(validator, assembler, security, siteDao,
                        new ScheduleViewContextLoader(mock(ScheduleWorkspaceSettingsLoader.class)), providerDao));
            }
            assertThat(request.getSession().getAttribute("site_selected")).isEqualTo(multisites ? "FAKE Clinic" : null);
        }
    }

    @Test
    @DisplayName("without multisite scheduling a site parameter changes nothing")
    void shouldIgnoreSite_whenSingleSite() throws Exception {
        request.getSession().setAttribute("site_selected", "FAKE Clinic");
        request.setParameter("site", "FAKE Elsewhere");

        show(action(false));

        assertThat(request.getSession().getAttribute("site_selected")).isEqualTo("FAKE Clinic");
        verifyNoInteractions(siteDao, security);
    }

    @Test
    @DisplayName("the policy admits style attributes for event positioning but no inline style elements")
    void shouldAllowStyleAttributesOnly_inPolicy() {
        assertThat(ViewScheduleWorkspaceController.policy("FAKEnonce")).isEqualTo(
                "script-src 'self' 'nonce-FAKEnonce'; script-src-attr 'none'; style-src-elem 'self'; "
                        + "style-src-attr 'unsafe-inline'; connect-src 'self'; img-src 'self' data:; font-src 'self'");
    }
}
