/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.json;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.GroupOption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpSession;

/**
 * {@code POST /schedule/workspace/context} (#7452) accepts only a schedule view and site the caller's
 * selectors offer. With {@code _pref w} the view is saved as the provider's preference and the
 * session copy refreshed; without it the view applies to this session only and the answer says so.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleWorkspaceContextController")
class ScheduleWorkspaceContextControllerUnitTest {

    private static final String GROUP = "FAKE Group";
    private static final String SITE_SELECTED = "site_selected";

    private SecurityInfoManager security;
    private ScheduleWorkspaceSettingsLoader settingsLoader;
    private ScheduleResourceResolver resourceResolver;
    private ScheduleContextPersister persister;
    private SiteDao siteDao;
    private ScheduleWorkspaceContextController action;
    private LoggedInInfo info;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        settingsLoader = mock(ScheduleWorkspaceSettingsLoader.class);
        resourceResolver = mock(ScheduleResourceResolver.class);
        persister = mock(ScheduleContextPersister.class);
        siteDao = mock(SiteDao.class);
        action = new ScheduleWorkspaceContextController(security, settingsLoader, resourceResolver, persister, siteDao);
        info = loggedIn(SELF);
        response = new MockHttpServletResponse();
        when(settingsLoader.load(SELF)).thenReturn(settings().build());
        when(settingsLoader.savedGroup(SELF)).thenReturn(settings().build().myGroupNo());
        when(resourceResolver.siteScope(any(), any(), anyBoolean())).thenReturn(ScheduleSiteScope.SINGLE_SITE);
        when(resourceResolver.groupOptions(any(), any())).thenReturn(List.of(
                new GroupOption("_grp_" + GROUP, GROUP, true),
                new GroupOption(OTHER, "FAKE-Nurse, FAKE-Other", false)));
        when(siteDao.getAllActiveSites()).thenReturn(List.of(new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1),
                new Site("FAKE Annex", "FA", "#0000ff", (byte) 1)));
        use(ScheduleWorkspaceFixtures.request("POST", info));
    }

    private void use(MockHttpServletRequest next) {
        request = next;
    }

    private HttpSession session() {
        return request.getSession();
    }

    private void multisites() {
        when(settingsLoader.load(SELF)).thenReturn(settings().multisites().build());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("any method but POST is 405 with Allow: POST before any collaborator is touched")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        MockHttpServletRequest other = ScheduleWorkspaceFixtures.request(method, info);
        other.setParameter("group", "_grp_" + GROUP);
        use(other);

        DeclaredMethods.refuse(action, "execute", request, response);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(security, settingsLoader, resourceResolver, persister, siteDao);
    }

    @Test
    @DisplayName("a session that ended after the login was read is a security failure, and none is started")
    void shouldThrow_whenSessionEndsMeanwhile() {
        AtomicBoolean ended = new AtomicBoolean();
        MockHttpServletRequest ending = new MockHttpServletRequest("POST", "/carlos/schedule/workspace/context") {
            @Override
            public HttpSession getSession(boolean create) {
                return ended.get() ? null : super.getSession(create);
            }

            @Override
            public String getParameter(String name) {
                // By now the login has been read, and the session has not been used.
                ended.set(true);
                return super.getParameter(name);
            }
        };
        LoggedInInfo.setLoggedInInfoIntoSession(ending.getSession(), info);
        use(ending);
        request.setParameter("group", ScheduleWorkspaceSettings.DEFAULT_GROUP);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class).hasMessage("missing session");
        assertThat(ended).isTrue();
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a POST without a session is a security failure")
    void shouldThrow_whenNoSession() {
        use(ScheduleWorkspaceFixtures.request("POST", null));

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_appointment)");
    }

    @Test
    @DisplayName("an ER clerk, who has no schedule view, chooses none here")
    void shouldRefuse_forErClerk() {
        grant(security, "_appointment", "r");
        ScheduleWorkspaceFixtures.erClerk(security);
        request.setParameter("group", "_grp_" + GROUP);

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class).hasMessageContaining("er_clerk");
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a POST without _appointment read names the object in the paren form")
    void shouldThrow_whenAppointmentReadMissing() {
        request.setParameter("group", "_grp_" + GROUP);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a request with neither a group nor a site is 400")
    void shouldAnswerBadRequest_whenNothingChosen() throws Exception {
        grant(security, "_appointment", "r");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json(response)).isEqualTo(Map.of("error", "badRequest"));
        verifyNoInteractions(persister, settingsLoader);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"group", "site"})
    @DisplayName("a value over 255 characters is 400")
    void shouldAnswerBadRequest_whenValueTooLong(String name) throws Exception {
        grant(security, "_appointment", "r");
        request.setParameter(name, "x".repeat(256));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a group the selector does not offer is 422 and nothing is saved")
    void shouldRefuseGroup_whenNotOffered() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        request.setParameter("group", "_grp_FAKE Secret");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "groupNotOffered"));
        verifyNoInteractions(persister);
        assertThat(session().getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)).isNull();
        assertThat(session().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE)).isNull();
    }

    @Test
    @DisplayName("a group's selector value is refused when sent without its prefix")
    void shouldRefuseGroup_whenPrefixMissing() throws Exception {
        grant(security, "_appointment", "r");
        request.setParameter("group", GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
    }

    @Test
    @DisplayName("with _pref write the group is saved, the session preference refreshed and the session-only view dropped")
    void shouldPersistGroup_whenPreferenceWritable() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        ProviderPreference saved = new ProviderPreference();
        saved.setMyGroupNo(GROUP);
        when(persister.saveGroup(SELF, GROUP)).thenReturn(saved);
        session().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, "FAKE Old");
        request.setParameter("group", "_grp_" + GROUP);

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "none", "persisted", true));
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(persister).saveGroup(SELF, GROUP);
        assertThat(session().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE)).isSameAs(saved);
        assertThat(session().getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)).isNull();
    }

    @Test
    @DisplayName("without _pref write the group applies to this session only and the answer says so")
    void shouldKeepGroupInSession_whenPreferenceNotWritable() throws Exception {
        grant(security, "_appointment", "r");
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "none", "persisted", false));
        assertThat(session().getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)).isEqualTo(GROUP);
        assertThat(session().getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE)).isNull();
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("an offered provider is stored as the provider number")
    void shouldStoreProviderNumber_forProviderChoice() throws Exception {
        grant(security, "_appointment", "r");
        request.setParameter("group", OTHER);

        action.execute(request, response);

        assertThat(json(response)).containsEntry("group", OTHER);
        assertThat(session().getAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP)).isEqualTo(OTHER);
    }

    @Test
    @DisplayName("the provider's own schedule (.default) is always offered")
    void shouldAcceptDefault_withoutSelectorLookup() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        when(persister.saveGroup(SELF, ScheduleWorkspaceSettings.DEFAULT_GROUP)).thenReturn(new ProviderPreference());
        request.setParameter("group", ScheduleWorkspaceSettings.DEFAULT_GROUP);

        action.execute(request, response);

        assertThat(json(response)).isEqualTo(Map.of("group", ".default", "site", "none", "persisted", true));
        verify(resourceResolver, never()).groupOptions(any(), any());
    }

    @Test
    @DisplayName("a site the caller is not offered is 422 and the remembered site is kept")
    void shouldRefuseSite_whenNotOffered() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        request.setParameter("site", "FAKE Elsewhere");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "siteNotOffered"));
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Clinic");
    }

    @Test
    @DisplayName("an offered site is remembered for the session and the group check uses it")
    void shouldRememberSite_whenOffered() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        request.setParameter("site", "FAKE Annex");
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).containsEntry("site", "FAKE Annex");
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Annex");
        verify(resourceResolver).siteScope(info, "FAKE Annex", true);
    }

    @Test
    @DisplayName("a site chosen again, or a group checked against it, counts as a choice, so that an older page load leaves it")
    void shouldCountSiteChoice_whenSiteOrGroupChosen() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Annex");
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Annex");
        assertThat(ScheduleViewContextLoader.siteChoices(session())).isEqualTo(1);
        request.setParameter("site", "FAKE Annex");

        action.execute(request, response);

        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Annex");
        assertThat(ScheduleViewContextLoader.siteChoices(session())).isEqualTo(2);
    }

    @Test
    @DisplayName("a group that is refused settles no site, so that a page load under way still stores its own")
    void shouldNotCountChoice_whenGroupRefused() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Annex");
        request.setParameter("group", "_grp_FAKE Unknown");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(ScheduleViewContextLoader.siteChoices(session())).isZero();
    }

    @Test
    @DisplayName("under _site_access_privacy only the login's own sites are offered: a clinic site it is not assigned to is 422")
    void shouldRefuseUnassignedSite_whenSiteAccessPrivacy() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_site_access_privacy", "r");
        multisites();
        when(siteDao.getActiveSitesByProviderNo(SELF)).thenReturn(List.of(
                new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1)));
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        request.setParameter("site", "FAKE Annex");

        try (MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class)) {
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            action.execute(request, response);
        }

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "siteNotOffered"));
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Clinic");
        verify(siteDao).getActiveSitesByProviderNo(SELF);
        verify(siteDao, never()).getAllActiveSites();
    }

    @Test
    @DisplayName("under _site_access_privacy a site the login is assigned to is remembered")
    void shouldRememberAssignedSite_whenSiteAccessPrivacy() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_site_access_privacy", "r");
        multisites();
        when(siteDao.getActiveSitesByProviderNo(SELF)).thenReturn(List.of(
                new Site("FAKE Annex", "FA", "#0000ff", (byte) 1)));
        request.setParameter("site", "FAKE Annex");

        try (MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class)) {
            properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
            action.execute(request, response);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).containsEntry("site", "FAKE Annex");
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Annex");
        verify(siteDao, never()).getAllActiveSites();
    }

    @Test
    @DisplayName("a site and a group the new site does not offer are refused together: the old site is kept")
    void shouldKeepSite_whenGroupRefusedForNewSite() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        request.setParameter("site", "FAKE Annex");
        request.setParameter("group", "_grp_FAKE-Elsewhere");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "groupNotOffered"));
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Clinic");
        verify(resourceResolver).siteScope(info, "FAKE Annex", true);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a group save that fails leaves the remembered site as it was")
    void shouldKeepSite_whenGroupSaveFails() {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        request.setParameter("site", "FAKE Annex");
        request.setParameter("group", "_grp_" + GROUP);
        when(persister.saveGroup(SELF, GROUP)).thenThrow(new IllegalStateException("FAKE database failure"));

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(IllegalStateException.class);
        assertThat(session().getAttribute(SITE_SELECTED)).isEqualTo("FAKE Clinic");
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"none", ""})
    @DisplayName("none or an empty site is All clinics")
    void shouldClearSite_forAllClinics(String value) throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        request.setParameter("site", value);

        action.execute(request, response);

        assertThat(json(response)).isEqualTo(Map.of("group", ".default", "site", "none", "persisted", true));
        assertThat(session().getAttribute(SITE_SELECTED)).isNull();
    }

    @Test
    @DisplayName("without multisite scheduling a site parameter is ignored")
    void shouldIgnoreSite_whenSingleSite() throws Exception {
        grant(security, "_appointment", "r");
        request.setParameter("site", "FAKE Elsewhere");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(session().getAttribute(SITE_SELECTED)).isNull();
        verifyNoInteractions(siteDao);
    }

    @Test
    @DisplayName("a site change keeps a session-only group and reports it as not persisted")
    void shouldReportSessionGroup_whenOnlySiteChanges() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        session().setAttribute(ScheduleRangeComposer.ViewContext.SESSION_GROUP, GROUP);
        request.setParameter("site", "FAKE Clinic");

        action.execute(request, response);

        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "FAKE Clinic", "persisted", false));
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a site change names the group saved meanwhile, read under the context lock and without the session mutex")
    void shouldReportSavedGroup_whenSavedDuringSiteChange() throws Exception {
        grant(security, "_appointment", "r");
        multisites();
        Object mutex = org.springframework.web.util.WebUtils.getSessionMutex(session());
        java.util.concurrent.locks.ReentrantReadWriteLock contextLock = ScheduleViewContextLoader.contextLock(session());
        AtomicBoolean held = new AtomicBoolean(true);
        AtomicBoolean locked = new AtomicBoolean(false);
        // The settings read before the lock still have the group from before.
        when(settingsLoader.savedGroup(SELF)).thenAnswer(call -> {
            held.set(Thread.holdsLock(mutex));
            locked.set(contextLock.isWriteLockedByCurrentThread());
            return GROUP;
        });
        request.setParameter("site", "FAKE Clinic");

        action.execute(request, response);

        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "FAKE Clinic", "persisted", true));
        assertThat(held).isFalse();
        assertThat(locked).isTrue();
    }

    @Test
    @DisplayName("validation DB reads run outside both sessionMutex and context writeLock; saveGroup holds writeLock without sessionMutex")
    void shouldNotHoldSessionMutex_duringDatabaseCalls() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        multisites();
        Object mutex = org.springframework.web.util.WebUtils.getSessionMutex(session());
        java.util.concurrent.locks.ReentrantReadWriteLock contextLock = ScheduleViewContextLoader.contextLock(session());
        AtomicBoolean loadMutex = new AtomicBoolean(true);
        AtomicBoolean loadWriteLock = new AtomicBoolean(true);
        AtomicBoolean siteMutex = new AtomicBoolean(true);
        AtomicBoolean groupWriteLock = new AtomicBoolean(true);
        AtomicBoolean saveMutex = new AtomicBoolean(true);
        AtomicBoolean saveWriteLock = new AtomicBoolean(false);

        when(settingsLoader.load(SELF)).thenAnswer(call -> {
            loadMutex.set(Thread.holdsLock(mutex));
            loadWriteLock.set(contextLock.isWriteLockedByCurrentThread());
            return settings().multisites().build();
        });
        when(siteDao.getAllActiveSites()).thenAnswer(call -> {
            siteMutex.set(Thread.holdsLock(mutex));
            return List.of(new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1));
        });
        when(resourceResolver.groupOptions(any(), any())).thenAnswer(call -> {
            groupWriteLock.set(contextLock.isWriteLockedByCurrentThread());
            return List.of(new GroupOption("_grp_" + GROUP, GROUP, true));
        });
        when(persister.saveGroup(SELF, GROUP)).thenAnswer(call -> {
            saveMutex.set(Thread.holdsLock(mutex));
            saveWriteLock.set(contextLock.isWriteLockedByCurrentThread());
            ProviderPreference saved = new ProviderPreference();
            saved.setMyGroupNo(GROUP);
            return saved;
        });
        request.setParameter("site", "FAKE Clinic");
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(loadMutex).isFalse();
        assertThat(loadWriteLock).isFalse();
        assertThat(siteMutex).isFalse();
        assertThat(groupWriteLock).isFalse();
        assertThat(saveMutex).isFalse();
        assertThat(saveWriteLock).isTrue();
    }

    @Test
    @DisplayName("a concurrent site change during unlocked group validation re-checks the group against the live site")
    void shouldRevalidateGroup_whenSiteChangesConcurrentlyBeforeCommit() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        ScheduleSiteScope clinicScope = new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"),
                "FAKE Clinic", Map.of(), Map.of(), List.of(), List.of(GROUP));
        ScheduleSiteScope annexScope = new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"),
                "FAKE Annex", Map.of(), Map.of(), List.of(), List.of());
        when(resourceResolver.siteScope(info, "FAKE Clinic", true)).thenReturn(clinicScope);
        when(resourceResolver.siteScope(info, "FAKE Annex", true)).thenReturn(annexScope);
        when(resourceResolver.groupOptions(info, clinicScope)).thenAnswer(call -> {
            // Simulate another concurrent context change switching sites before we take writeLock.
            session().setAttribute(SITE_SELECTED, "FAKE Annex");
            return List.of(new GroupOption("_grp_" + GROUP, GROUP, true));
        });
        when(resourceResolver.groupOptions(info, annexScope)).thenReturn(List.of());
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(json(response)).isEqualTo(Map.of("error", "groupNotOffered"));
        verify(resourceResolver).siteScope(info, "FAKE Annex", true);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("a multisite group-only change commits directly when the remembered site stays unchanged")
    void shouldCommitGroup_whenMultisiteSiteUnchanged() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        ScheduleSiteScope clinicScope = new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"),
                "FAKE Clinic", Map.of(), Map.of(), List.of(), List.of(GROUP));
        when(resourceResolver.siteScope(info, "FAKE Clinic", true)).thenReturn(clinicScope);
        when(resourceResolver.groupOptions(info, clinicScope))
                .thenReturn(List.of(new GroupOption("_grp_" + GROUP, GROUP, true)));
        ProviderPreference saved = new ProviderPreference();
        saved.setMyGroupNo(GROUP);
        when(persister.saveGroup(SELF, GROUP)).thenReturn(saved);
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "FAKE Clinic", "persisted", true));
        verify(persister).saveGroup(SELF, GROUP);
    }

    @Test
    @DisplayName("a concurrent site change during unlocked group validation commits when the new live site also offers the group")
    void shouldCommitGroup_whenSiteChangesConcurrentlyAndStillOffersGroup() throws Exception {
        grant(security, "_appointment", "r");
        grant(security, "_pref", "w");
        multisites();
        session().setAttribute(SITE_SELECTED, "FAKE Clinic");
        ScheduleSiteScope clinicScope = new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"),
                "FAKE Clinic", Map.of(), Map.of(), List.of(), List.of(GROUP));
        ScheduleSiteScope annexScope = new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"),
                "FAKE Annex", Map.of(), Map.of(), List.of(), List.of(GROUP));
        when(resourceResolver.siteScope(info, "FAKE Clinic", true)).thenReturn(clinicScope);
        when(resourceResolver.siteScope(info, "FAKE Annex", true)).thenReturn(annexScope);
        when(resourceResolver.groupOptions(info, clinicScope)).thenAnswer(call -> {
            session().setAttribute(SITE_SELECTED, "FAKE Annex");
            return List.of(new GroupOption("_grp_" + GROUP, GROUP, true));
        });
        when(resourceResolver.groupOptions(info, annexScope))
                .thenReturn(List.of(new GroupOption("_grp_" + GROUP, GROUP, true)));
        ProviderPreference saved = new ProviderPreference();
        saved.setMyGroupNo(GROUP);
        when(persister.saveGroup(SELF, GROUP)).thenReturn(saved);
        request.setParameter("group", "_grp_" + GROUP);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(json(response)).isEqualTo(Map.of("group", GROUP, "site", "FAKE Annex", "persisted", true));
        verify(resourceResolver).siteScope(info, "FAKE Annex", true);
        verify(persister).saveGroup(SELF, GROUP);
    }
}
