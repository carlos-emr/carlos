/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.OTHER;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.SELF;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.THIRD;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.TODAY;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.grant;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.loggedIn;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.provider;
import static io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspaceFixtures.settings;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.GroupOption;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver.ScheduleResource;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Which provider columns a Schedule Workspace view shows, and which groups and providers its
 * selector offers, follow the legacy day and month pages in their order (#7452), within what the
 * legacy month page lets the caller see; a provider the selector withholds can never be reached by
 * naming it in the address, nor through a saved group or provider.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleResourceResolver")
class ScheduleResourceResolverUnitTest {

    private static final String GROUP = "FAKE Group";
    private static final String HIDDEN_GROUP = "FAKE Hidden";
    private static final String INACTIVE = "999995";

    private SecurityInfoManager security;
    private SiteDao siteDao;
    private MyGroupDao myGroupDao;
    private MyGroupAccessRestrictionDao restrictionDao;
    private ProviderDao providerDao;
    private ScheduleResourceResolver resolver;
    private LoggedInInfo info;
    private final Map<String, Provider> providers = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        siteDao = mock(SiteDao.class);
        myGroupDao = mock(MyGroupDao.class);
        restrictionDao = mock(MyGroupAccessRestrictionDao.class);
        providerDao = mock(ProviderDao.class);
        resolver = new ScheduleResourceResolver(security, siteDao, myGroupDao, restrictionDao, providerDao);
        info = loggedIn(SELF);

        providers.put(SELF, provider(SELF, "FAKE-Self", "FAKE-Doctor", "1"));
        providers.put(OTHER, provider(OTHER, "FAKE-Other", "FAKE-Nurse", "1"));
        providers.put(THIRD, provider(THIRD, "FAKE-Third", "FAKE-Resident", "1"));
        providers.put(INACTIVE, provider(INACTIVE, "FAKE-Gone", "FAKE-Retired", "0"));
        when(providerDao.getProvider(anyString())).thenAnswer(call -> providers.get(call.<String>getArgument(0)));
        when(providerDao.getProviders(any(String[].class))).thenAnswer(call -> {
            if (call.<String[]>getArgument(0).length == 0) {
                // As ProviderDaoImpl does: JpqlQueryHelper refuses an empty IN list.
                throw new IllegalArgumentException("FAKE empty IN list");
            }
            List<Provider> found = new ArrayList<>();
            for (String number : call.<String[]>getArgument(0)) {
                if (providers.containsKey(number)) {
                    found.add(providers.get(number));
                }
            }
            return found;
        });
        // As ProviderDaoImpl does: active, and not the system provider or an imported one.
        when(providerDao.getActiveProviders()).thenAnswer(call -> providers.values().stream()
                .filter(provider -> "1".equals(provider.getStatus()) && !provider.getProviderNo().startsWith("-"))
                .toList());
    }

    private static MyGroup member(String group, String providerNo, String viewOrder) {
        return new MyGroup(new MyGroupPrimaryKey(group, providerNo), "FAKE-Last", "FAKE-First", viewOrder);
    }

    private void group(String name, MyGroup... members) {
        when(myGroupDao.getGroupByGroupNo(name)).thenReturn(new ArrayList<>(Arrays.asList(members)));
    }

    private void restrict(String... keys) {
        List<MyGroupAccessRestriction> rows = new ArrayList<>();
        for (String key : keys) {
            MyGroupAccessRestriction row = new MyGroupAccessRestriction();
            row.setProviderNo(SELF);
            row.setMyGroupNo(key);
            rows.add(row);
        }
        when(restrictionDao.findByProviderNo(SELF)).thenReturn(rows);
    }

    private ScheduleWorkspaceRequest day() {
        return ScheduleWorkspaceFixtures.range(info, ScheduleWorkspaceMode.DAY, TODAY, 1);
    }

    private ScheduleWorkspaceRequest zoom(ScheduleWorkspaceMode mode, String providerNo) {
        return new ScheduleWorkspaceRequest(info, mode, TODAY, TODAY.plusDays(mode.maxDays()), providerNo, null, true,
                false, Locale.ENGLISH);
    }

    private ScheduleWorkspaceRequest month(boolean allProviders) {
        return new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.MONTH, TODAY, TODAY.plusDays(42), null, null,
                true, allProviders, Locale.ENGLISH);
    }

    private static List<String> numbers(List<ScheduleResource> resources) {
        return resources.stream().map(ScheduleResource::providerNo).toList();
    }

    /**
     * Turns multisite scheduling on for the clinic, as {@code _site_access_privacy} counts only then
     * ({@code SiteChoice.isSiteAccessRestricted}). Close it after the test.
     */
    private static MockedStatic<IsPropertiesOn> multisites() {
        MockedStatic<IsPropertiesOn> properties = mockStatic(IsPropertiesOn.class);
        properties.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        return properties;
    }

    private static ScheduleSiteScope site(String selected, List<String> providerNos, List<String> groupNos) {
        return new ScheduleSiteScope(true, List.of("FAKE Clinic", "FAKE Annex"), selected, Map.of(), Map.of(),
                providerNos, groupNos);
    }

    @Nested
    @DisplayName("day and week columns")
    class Resolve {

        @Test
        @DisplayName("the week view shows its one provider, whatever the group")
        void shouldShowWeekProvider_forWeekView() {
            ScheduleWorkspaceRequest week = new ScheduleWorkspaceRequest(info, ScheduleWorkspaceMode.WEEK, TODAY,
                    TODAY.plusDays(7), null, OTHER, true, false, Locale.ENGLISH);

            List<ScheduleResource> resources = resolver.resolve(week, settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false);

            assertThat(resources).containsExactly(
                    new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 0, false));
            verifyNoInteractions(myGroupDao);
        }

        @Test
        @DisplayName("a group that is an active provider's number shows that provider, but a zoom the provider asked for")
        void shouldShowProvider_whenGroupIsActiveProvider() {
            ScheduleWorkspaceSettings saved = settings().group(OTHER).build();

            assertThat(numbers(resolver.resolve(day(), saved, ScheduleSiteScope.SINGLE_SITE, false)))
                    .containsExactly(OTHER);
            assertThat(numbers(resolver.resolve(zoom(ScheduleWorkspaceMode.DAY, THIRD), saved,
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(THIRD);
        }

        @Test
        @DisplayName("an inactive provider's number is read as a group name")
        void shouldReadAsGroup_whenGroupProviderInactive() {
            group(INACTIVE, member(INACTIVE, OTHER, "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group(INACTIVE).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(OTHER);
        }

        @Test
        @DisplayName("a zoomed day sheet shows the zoomed provider")
        void shouldShowZoomProvider_whenZoomed() {
            group(GROUP, member(GROUP, SELF, "1"), member(GROUP, OTHER, "2"));

            assertThat(numbers(resolver.resolve(zoom(ScheduleWorkspaceMode.DAY, THIRD),
                    settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(THIRD);
        }

        @Test
        @DisplayName("the mobile schedule shows the caller alone")
        void shouldShowSelf_whenMobile() {
            group(GROUP, member(GROUP, OTHER, "1"));

            List<ScheduleResource> resources = resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, true);

            assertThat(resources).containsExactly(
                    new ScheduleResource(SELF, "FAKE-Self FAKE-Doctor", "FAKE-Doctor,FAKE-Self", 0, true));
        }

        @Test
        @DisplayName("a caller under _team_schedule_only sees their own schedule alone")
        void shouldShowSelf_whenTeamScheduleOnly() {
            grant(security, "_team_schedule_only", "r");
            group(GROUP, member(GROUP, OTHER, "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("a _team_schedule_only that could not be read never opens the other providers' columns")
        void shouldThrow_whenTeamRestrictionCannotBeRead() {
            RuntimeException failure = new IllegalStateException("FAKE policy read failed");
            org.mockito.Mockito.doThrow(failure).when(security)
                    .hasPrivilegeOrThrow(any(), eq("_team_schedule_only"), eq("r"), isNull());
            group(GROUP, member(GROUP, OTHER, "1"));

            assertThatThrownBy(() -> resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false)).isSameAs(failure);
        }

        @Test
        @DisplayName("without a site the group's members are in view order, then provider number")
        void shouldSortMembers_byViewOrder() {
            group(GROUP, member(GROUP, THIRD, "2"), member(GROUP, SELF, "3"), member(GROUP, OTHER, "1"));

            List<ScheduleResource> resources = resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false);

            assertThat(resources).extracting(ScheduleResource::providerNo, ScheduleResource::order,
                    ScheduleResource::self).containsExactly(tuple(OTHER, 0, false), tuple(THIRD, 1, false),
                    tuple(SELF, 2, true));
        }

        @Test
        @DisplayName("with a site selected only members working there are shown, in the group's stored order")
        void shouldKeepSiteMembers_inStoredOrder() {
            group(GROUP, member(GROUP, SELF, "3"), member(GROUP, OTHER, "1"), member(GROUP, THIRD, "2"));

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    site("FAKE Clinic", List.of(THIRD, SELF), List.of(GROUP)), false))).containsExactly(SELF, THIRD);
        }

        @Test
        @DisplayName("a group with no member at the selected site falls back to the caller")
        void shouldShowSelf_whenNoMemberAtSite() {
            group(GROUP, member(GROUP, OTHER, "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    site("FAKE Clinic", List.of(THIRD), List.of(GROUP)), false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("a saved group the selected site does not list falls back to the caller")
        void shouldShowSelf_whenGroupNotAtSite() {
            group(GROUP, member(GROUP, OTHER, "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    site("FAKE Clinic", List.of(OTHER), List.of()), false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("under access privacy with no site selected only members at the caller's sites are shown")
        void shouldNarrowMembersToOwnSites_underAccessPrivacy() {
            group(GROUP, member(GROUP, OTHER, "1"), member(GROUP, THIRD, "2"));

            try (MockedStatic<IsPropertiesOn> properties = multisites()) {
                // Without access privacy and with no site selected, every member is shown.
                assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                        site(null, List.of(SELF, OTHER), List.of(GROUP)), false))).containsExactly(OTHER, THIRD);

                grant(security, "_site_access_privacy", "r");
                assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                        site(null, List.of(SELF, OTHER), List.of(GROUP)), false))).containsExactly(OTHER);
            }
        }

        @Test
        @DisplayName("a saved provider or group the caller is restricted from falls back to the caller")
        void shouldShowSelf_whenSavedChoiceRestricted() {
            restrict(OTHER, HIDDEN_GROUP);
            group(HIDDEN_GROUP, member(HIDDEN_GROUP, THIRD, "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group(OTHER).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
            assertThat(numbers(resolver.resolve(day(), settings().group(HIDDEN_GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("a restricted member is left out, directly or through a restricted group")
        void shouldLeaveOutRestrictedMembers_ofSavedGroup() {
            restrict(OTHER, HIDDEN_GROUP);
            group(HIDDEN_GROUP, member(HIDDEN_GROUP, INACTIVE, "1"));
            group(GROUP, member(GROUP, OTHER, "1"), member(GROUP, THIRD, "2"), member(GROUP, INACTIVE, "3"));

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(THIRD);
        }

        @Test
        @DisplayName("under _team_schedule_only a saved provider is shown only from the caller's team")
        void shouldShowSavedProvider_onlyFromTeam() {
            grant(security, "_team_schedule_only", "r");
            providers.get(SELF).setTeam("FAKE Team");
            when(providerDao.getProvidersInTeam("FAKE Team")).thenReturn(List.of(OTHER));

            assertThat(numbers(resolver.resolve(day(), settings().group(OTHER).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(OTHER);
            assertThat(numbers(resolver.resolve(day(), settings().group(THIRD).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("the mobile schedule ignores a saved provider")
        void shouldShowSelf_whenMobileWithSavedProvider() {
            assertThat(numbers(resolver.resolve(day(), settings().group(OTHER).build(),
                    ScheduleSiteScope.SINGLE_SITE, true))).containsExactly(SELF);
        }

        @Test
        @DisplayName("the system provider's number, which the provider search can save, shows the caller alone")
        void shouldShowSelf_whenSystemProviderSaved() {
            providers.put("-1", provider("-1", "system", "system", "1"));

            assertThat(numbers(resolver.resolve(day(), settings().group("-1").build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
        }

        @Test
        @DisplayName("an empty or unknown group shows the caller alone")
        void shouldShowSelf_whenGroupEmpty() {
            when(myGroupDao.getGroupByGroupNo(GROUP)).thenReturn(null);

            assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE, false))).containsExactly(SELF);
            assertThat(numbers(resolver.resolve(day(), settings().build(), ScheduleSiteScope.SINGLE_SITE, false)))
                    .containsExactly(SELF);
        }

        @Test
        @DisplayName("a member without a provider row is named by number; a repeated member is shown once")
        void shouldNameByNumber_whenProviderRowMissing() {
            group(GROUP, member(GROUP, "999990", "1"), member(GROUP, OTHER, "2"), member(GROUP, OTHER, "2"));

            assertThat(resolver.resolve(day(), settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false))
                    .containsExactly(new ScheduleResource("999990", "999990", "999990", 0, false),
                            new ScheduleResource(OTHER, "FAKE-Other FAKE-Nurse", "FAKE-Nurse,FAKE-Other", 1, false));
        }
    }

    @Nested
    @DisplayName("month rows")
    class ResolveMonth {

        @Test
        @DisplayName("All providers lists every active provider in the DAO's order")
        void shouldListActiveProviders_forAllProviders() {
            assertThat(numbers(resolver.resolveMonth(month(true), settings().build(), ScheduleSiteScope.SINGLE_SITE)))
                    .containsExactly(SELF, OTHER, THIRD);
        }

        @Test
        @DisplayName("a provider or group the caller is restricted from is hidden, the group's members too")
        void shouldHideRestricted_fromAllProviders() {
            restrict(OTHER, HIDDEN_GROUP);
            group(HIDDEN_GROUP, member(HIDDEN_GROUP, THIRD, "1"));

            assertThat(numbers(resolver.resolveMonth(month(true), settings().build(), ScheduleSiteScope.SINGLE_SITE)))
                    .containsExactly(SELF);
        }

        @Test
        @DisplayName("a zoomed month shows the zoomed provider unless it is hidden")
        void shouldShowZoomProvider_unlessRestricted() {
            assertThat(numbers(resolver.resolveMonth(zoom(ScheduleWorkspaceMode.MONTH, OTHER), settings().build(),
                    ScheduleSiteScope.SINGLE_SITE))).containsExactly(OTHER);

            restrict(OTHER);
            assertThat(resolver.resolveMonth(zoom(ScheduleWorkspaceMode.MONTH, OTHER), settings().build(),
                    ScheduleSiteScope.SINGLE_SITE)).isEmpty();
        }

        @Test
        @DisplayName("a saved view naming an active provider shows that provider; the default shows the caller")
        void shouldShowSavedProviderOrSelf_forSavedView() {
            assertThat(numbers(resolver.resolveMonth(month(false), settings().group(THIRD).build(),
                    ScheduleSiteScope.SINGLE_SITE))).containsExactly(THIRD);
            assertThat(numbers(resolver.resolveMonth(month(false), settings().build(),
                    ScheduleSiteScope.SINGLE_SITE))).containsExactly(SELF);
        }

        @Test
        @DisplayName("a saved view that is no provider and no group shows the caller, as the day does")
        void shouldShowSelf_whenSavedViewUnknown() {
            providers.put("-1", provider("-1", "system", "system", "1"));

            for (String saved : List.of("-1", INACTIVE, "FAKE Gone")) {
                assertThat(numbers(resolver.resolveMonth(month(false), settings().group(saved).build(),
                        ScheduleSiteScope.SINGLE_SITE))).as(saved).containsExactly(SELF);
            }
        }

        @Test
        @DisplayName("a group lists its members by view order with the month's Last,First names")
        void shouldListGroupMembers_byViewOrder() {
            group(GROUP, member(GROUP, THIRD, "2"), member(GROUP, OTHER, "1"));

            assertThat(resolver.resolveMonth(month(false), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE)).extracting(ScheduleResource::providerNo, ScheduleResource::listName)
                    .containsExactly(tuple(OTHER, "FAKE-Nurse,FAKE-Other"), tuple(THIRD, "FAKE-Resident,FAKE-Third"));
        }

        @Test
        @DisplayName("a provider missing from the cached active list sees an empty month, not an error")
        void shouldShowEmptyMonth_whenSelfIsNotInActiveList() {
            // ProviderDaoImpl.getActiveProviders() is cached for five minutes, so a provider added
            // since is not in it yet; the legacy month shows no row for them either.
            when(providerDao.getActiveProviders()).thenReturn(List.of(providers.get(OTHER)));

            assertThat(resolver.resolveMonth(month(false), settings().build(), ScheduleSiteScope.SINGLE_SITE))
                    .isEmpty();
            assertThat(resolver.resolveMonth(zoom(ScheduleWorkspaceMode.MONTH, SELF), settings().build(),
                    ScheduleSiteScope.SINGLE_SITE)).isEmpty();
            verify(providerDao, never()).getProviders(any(String[].class));
        }

        @Test
        @DisplayName("a group the caller is restricted from shows no row at all")
        void shouldShowNothing_whenGroupRestricted() {
            restrict(GROUP);
            group(GROUP, member(GROUP, OTHER, "1"));

            assertThat(resolver.resolveMonth(month(false), settings().group(GROUP).build(),
                    ScheduleSiteScope.SINGLE_SITE)).isEmpty();
        }

        @Test
        @DisplayName("under _team_schedule_only only the caller's team and the caller are listed")
        void shouldNarrowToTeam_whenTeamScheduleOnly() {
            grant(security, "_team_schedule_only", "r");
            providers.get(SELF).setTeam("FAKE Team");
            when(providerDao.getProvidersInTeam("FAKE Team")).thenReturn(List.of(OTHER));

            assertThat(numbers(resolver.resolveMonth(month(true), settings().build(), ScheduleSiteScope.SINGLE_SITE)))
                    .containsExactly(SELF, OTHER);
        }

        @Test
        @DisplayName("with a site selected only the site's providers and groups are listed")
        void shouldNarrowToSite_whenSiteSelected() {
            ScheduleSiteScope clinic = site("FAKE Clinic", List.of(SELF, THIRD), List.of(GROUP));
            group(GROUP, member(GROUP, OTHER, "1"), member(GROUP, THIRD, "2"));
            group("FAKE Elsewhere", member("FAKE Elsewhere", THIRD, "1"));

            assertThat(numbers(resolver.resolveMonth(month(true), settings().build(), clinic)))
                    .containsExactly(SELF, THIRD);
            assertThat(numbers(resolver.resolveMonth(month(false), settings().group(GROUP).build(), clinic)))
                    .containsExactly(THIRD);
            assertThat(resolver.resolveMonth(month(false), settings().group("FAKE Elsewhere").build(), clinic))
                    .isEmpty();
        }
    }

    @Nested
    @DisplayName("group selector")
    class GroupOptions {

        @Test
        @DisplayName("every group, then every active provider, less what the caller is restricted from")
        void shouldListGroupsThenProviders_lessRestricted() {
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, SELF, "1"),
                    member(HIDDEN_GROUP, OTHER, "1")));
            restrict(HIDDEN_GROUP, THIRD);

            assertThat(resolver.groupOptions(info, ScheduleSiteScope.SINGLE_SITE)).containsExactly(
                    new GroupOption("_grp_" + GROUP, GROUP, true),
                    new GroupOption(SELF, "FAKE-Doctor, FAKE-Self", false),
                    new GroupOption(OTHER, "FAKE-Nurse, FAKE-Other", false));
        }

        @Test
        @DisplayName("under _team_schedule_only only the caller's team is offered, no group, within the site")
        void shouldListTeamOnly_whenTeamScheduleOnly() {
            grant(security, "_team_schedule_only", "r");
            providers.get(SELF).setTeam("FAKE Team");
            when(providerDao.getProvidersInTeam("FAKE Team")).thenReturn(List.of(OTHER, THIRD));
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, SELF, "1")));

            assertThat(resolver.groupOptions(info, ScheduleSiteScope.SINGLE_SITE))
                    .extracting(GroupOption::value).containsExactly(SELF, OTHER, THIRD);
            assertThat(resolver.groupOptions(info, site("FAKE Clinic", List.of(SELF, THIRD), List.of(GROUP))))
                    .extracting(GroupOption::value).containsExactly(SELF, THIRD);
        }

        @Test
        @DisplayName("with a site selected a group the site does not list is not offered, even when it lists none")
        void shouldOfferNoGroup_whenSiteListsNone() {
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, SELF, "1")));

            assertThat(resolver.groupOptions(info, site("FAKE Clinic", List.of(SELF), List.of())))
                    .extracting(GroupOption::value).containsExactly(SELF);
        }

        @Test
        @DisplayName("under access privacy with no site of the caller's, no other group or provider is offered "
                + "and the day shows the caller alone, as the month page decides")
        void shouldOfferNothingElse_whenPrivacyCallerHasNoSites() {
            // The legacy day page's selector reads an empty site list as no filter at all, which under
            // _site_access_privacy would open every schedule to a login assigned to no site. The
            // workspace keeps the month page's rule, which the same answer applies to reads and moves.
            grant(security, "_site_access_privacy", "r");
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, OTHER, "1")));
            group(GROUP, member(GROUP, OTHER, "1"));

            try (MockedStatic<IsPropertiesOn> properties = multisites()) {
                ScheduleSiteScope none = site(null, List.of(), List.of());
                assertThat(resolver.groupOptions(info, none)).isEmpty();
                assertThat(numbers(resolver.resolve(day(), settings().group(GROUP).build(), none, false)))
                        .containsExactly(SELF);
                assertThat(resolver.mayView(info, settings().build(), none, false, OTHER)).isFalse();
            }
        }

        @Test
        @DisplayName("in a multisite clinic only the site filter's groups and providers are offered")
        void shouldFilterBySite_whenMultisite() {
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, SELF, "1"),
                    member("FAKE Elsewhere", OTHER, "1")));

            assertThat(resolver.groupOptions(info, site("FAKE Clinic", List.of(OTHER), List.of(GROUP))))
                    .extracting(GroupOption::value).containsExactly("_grp_" + GROUP, OTHER);
        }
    }

    @Nested
    @DisplayName("may view")
    class MayView {

        @Test
        @DisplayName("a provider works at a site only when assigned to it, the caller included")
        void shouldAskSiteAssignment_forWorksAt() {
            when(siteDao.getProviderNoBySiteLocation("FAKE Clinic")).thenReturn(List.of(OTHER));
            ScheduleSiteScope sites = site("FAKE Clinic", List.of(OTHER), List.of());

            assertThat(resolver.worksAt(sites, OTHER, "FAKE Clinic ")).isTrue();
            assertThat(resolver.worksAt(sites, SELF, "FAKE Clinic")).isFalse();
            assertThat(resolver.worksAt(sites, SELF, null)).isTrue();
            assertThat(resolver.worksAt(sites, SELF, " ")).isTrue();
        }

        @Test
        @DisplayName("without multisite scheduling every provider works everywhere, and no site is read")
        void shouldNotReadSites_forWorksAtInSingleSiteClinic() {
            assertThat(resolver.worksAt(ScheduleSiteScope.SINGLE_SITE, OTHER, "FAKE Clinic")).isTrue();
            verifyNoInteractions(siteDao);
        }

        @Test
        @DisplayName("no provider is never shown")
        void shouldRefuse_whenProviderBlank() {
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, null))
                    .isFalse();
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, " "))
                    .isFalse();
        }

        @Test
        @DisplayName("the caller's own schedule is always shown, without reading groups")
        void shouldAllow_forOwnSchedule() {
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, SELF))
                    .isTrue();
            verifyNoInteractions(myGroupDao, providerDao, restrictionDao);
        }

        @Test
        @DisplayName("a member of the caller's saved group is shown even when the selector would not list them")
        void shouldAllow_forSavedGroupMember() {
            group(GROUP, member(GROUP, INACTIVE, "1"));

            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    INACTIVE)).isTrue();
        }

        @Test
        @DisplayName("a provider the selector offers is shown")
        void shouldAllow_forOfferedProvider() {
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, THIRD))
                    .isTrue();
        }

        @Test
        @DisplayName("a restricted, inactive or other-site provider outside the saved group is refused")
        void shouldRefuse_whenProviderNotOffered() {
            restrict(OTHER);

            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, OTHER))
                    .isFalse();
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, INACTIVE))
                    .isFalse();
            grant(security, "_site_access_privacy", "r");
            try (MockedStatic<IsPropertiesOn> properties = multisites()) {
                assertThat(resolver.mayView(info, settings().build(), site(null, List.of(SELF), List.of()), false,
                        THIRD)).isFalse();
            }
            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false, "999990"))
                    .isFalse();
        }

        @Test
        @DisplayName("a restricted member of the caller's saved group is refused, as a move's target too")
        void shouldRefuse_whenSavedGroupMemberRestricted() {
            restrict(OTHER);
            group(GROUP, member(GROUP, OTHER, "1"), member(GROUP, THIRD, "2"));

            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    OTHER)).isFalse();
            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    THIRD)).isTrue();
        }

        @Test
        @DisplayName("a group name is not a provider: naming an offered group's value is refused")
        void shouldRefuse_whenGroupValueNamed() {
            when(myGroupDao.searchmygroupno()).thenReturn(List.of(member(GROUP, SELF, "1")));

            assertThat(resolver.mayView(info, settings().build(), ScheduleSiteScope.SINGLE_SITE, false,
                    "_grp_" + GROUP)).isFalse();
        }

        @Test
        @DisplayName("mayView reads restrictions once and never scans every group or formats provider names")
        void shouldAvoidDuplicateReachAndGroupListQueries_forMayView() {
            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    THIRD)).isTrue();
            verify(restrictionDao, org.mockito.Mockito.times(1)).findByProviderNo(SELF);
            verify(myGroupDao, never()).searchmygroupno();
            verify(providerDao, never()).getProviders(any(String[].class));
        }

        @Test
        @DisplayName("mobile sessions and restricted or provider-bound saved views do not fall back to inactive members")
        void shouldHandleMobileAndSavedProviderFallbacks_forMayView() {
            group(GROUP, member(GROUP, INACTIVE, "1"));

            // Mobile ignores saved group membership for an inactive provider outside the active selector.
            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, true,
                    INACTIVE)).isFalse();
            verify(myGroupDao, never()).getGroupByGroupNo(GROUP);

            // Saved view naming an active provider allows that provider even if absent from a stale active cache,
            // and refuses another inactive provider without reading groups.
            when(providerDao.getActiveProviders()).thenReturn(List.of(providers.get(SELF)));
            assertThat(resolver.mayView(info, settings().group(OTHER).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    OTHER)).isTrue();
            assertThat(resolver.mayView(info, settings().group(OTHER).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    INACTIVE)).isFalse();

            // A group that does not contain the inactive provider returns false after checking its members.
            group(GROUP, member(GROUP, OTHER, "1"));
            assertThat(resolver.mayView(info, settings().group(GROUP).build(), ScheduleSiteScope.SINGLE_SITE, false,
                    INACTIVE)).isFalse();

            // A saved group excluded by the selected site never exposes an inactive member who is in reach.
            group(GROUP, member(GROUP, INACTIVE, "1"));
            assertThat(resolver.mayView(info, settings().group(GROUP).build(),
                    site("FAKE Clinic", List.of(SELF, INACTIVE), List.of()), false, INACTIVE)).isFalse();
        }
    }

    @Nested
    @DisplayName("site scope")
    class SiteScope {

        @Test
        @DisplayName("without multisite scheduling the scope is the single-site scope and no site is read")
        void shouldReturnSingleSite_whenMultisitesOff() {
            assertThat(resolver.siteScope(info, "FAKE Clinic", false)).isSameAs(ScheduleSiteScope.SINGLE_SITE);
            verifyNoInteractions(siteDao, security);
        }

        @Test
        @DisplayName("a remembered site the caller is offered is selected, with its providers and groups")
        void shouldSelectRememberedSite_whenOffered() {
            when(siteDao.getAllActiveSites()).thenReturn(List.of(new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1),
                    new Site("FAKE Annex", null, "url(javascript:x)", (byte) 1)));
            when(siteDao.getProviderNoBySiteLocation("FAKE Clinic")).thenReturn(List.of(SELF));
            when(siteDao.getGroupBySiteLocation("FAKE Clinic")).thenReturn(List.of(GROUP));

            ScheduleSiteScope scope = resolver.siteScope(info, "FAKE Clinic", true);

            assertThat(scope.multisites()).isTrue();
            assertThat(scope.offered()).containsExactly("FAKE Clinic", "FAKE Annex");
            assertThat(scope.selected()).isEqualTo("FAKE Clinic");
            assertThat(scope.colours()).containsExactly(Map.entry("FAKE Clinic", "#00ff00"));
            assertThat(scope.shortNames()).containsEntry("FAKE Clinic", "FC").containsEntry("FAKE Annex", "");
            assertThat(scope.providerNos()).containsExactly(SELF);
            assertThat(scope.groupNos()).containsExactly(GROUP);
        }

        @Test
        @DisplayName("a remembered site the caller is not offered is dropped; access privacy narrows to own sites")
        void shouldDropRememberedSite_whenNotOffered() {
            grant(security, "_team_access_privacy", "r");
            when(siteDao.getActiveSitesByProviderNo(SELF)).thenReturn(List.of(
                    new Site("FAKE Annex", "FA", "#123", (byte) 1)));
            when(siteDao.getProviderNoBySiteManagerProviderNo(SELF)).thenReturn(List.of(SELF, OTHER));
            when(siteDao.getGroupBySiteManagerProviderNo(SELF)).thenReturn(List.of(GROUP));

            ScheduleSiteScope scope = resolver.siteScope(info, "FAKE Clinic", true);

            assertThat(scope.offered()).containsExactly("FAKE Annex");
            assertThat(scope.selected()).isNull();
            assertThat(scope.providerNos()).containsExactly(SELF, OTHER);
            assertThat(scope.groupNos()).containsExactly(GROUP);
        }
    }

    @Nested
    @DisplayName("legacy day-sheet zoom resolution (P3-177)")
    class LegacyZoom {

        @Test
        @DisplayName("should resolve an authorized provider even when a different single provider is saved")
        void shouldResolveAuthorizedProvider_whenSingleProviderSaved() {
            var resolved = resolver.resolveLegacyZoom(info, THIRD, null, false, false, OTHER, null);

            assertThat(resolved).isPresent();
            assertThat(resolved.get().providerNo()).isEqualTo(OTHER);
            assertThat(resolved.get().name()).isEqualTo("FAKE-Other FAKE-Nurse");
        }

        @Test
        @DisplayName("the selected week wins over the previous day zoom and the saved provider")
        void shouldUseWeekProvider_whenDayZoomIsStillPresent() {
            assertThat(resolver.resolveLegacyZoom(info, SELF, null, false, false, OTHER, THIRD))
                    .get().extracting(ScheduleResource::providerNo).isEqualTo(THIRD);
            // The next week's link carries provider_no alone.
            assertThat(resolver.resolveLegacyZoom(info, SELF, null, false, false, null, THIRD))
                    .get().extracting(ScheduleResource::providerNo).isEqualTo(THIRD);
        }

        @Test
        @DisplayName("a refused week never falls through to an allowed day zoom")
        void shouldRejectWeek_whenOnlyTheDayProviderIsAllowed() {
            restrict(THIRD);

            assertThat(resolver.resolveLegacyZoom(info, SELF, null, false, false, OTHER, THIRD)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, SELF, null, false, false, THIRD, OTHER))
                    .get().extracting(ScheduleResource::providerNo).isEqualTo(OTHER);
        }

        @Test
        @DisplayName("a login without a saved group can open an authorized day or week")
        void shouldUseDefaultGroup_whenSavedGroupIsMissing() {
            assertThat(resolver.resolveLegacyZoom(info, null, null, false, false, OTHER, null)).isPresent();
            assertThat(resolver.resolveLegacyZoom(info, " ", null, false, false, null, OTHER)).isPresent();
        }

        @Test
        @DisplayName("should refuse a provider restricted directly or through a restricted group")
        void shouldReturnEmpty_whenProviderRestricted() {
            restrict(OTHER);
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, OTHER, null)).isEmpty();

            restrict(HIDDEN_GROUP);
            group(HIDDEN_GROUP, member(HIDDEN_GROUP, OTHER, "1"));
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, OTHER, null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, THIRD, null)).isPresent();
        }

        @Test
        @DisplayName("should refuse an out-of-team provider and allow a same-team colleague under _team_schedule_only")
        void shouldReturnEmpty_whenOutsideTeamUnderTeamScheduleOnly() {
            grant(security, "_team_schedule_only", "r");
            providers.get(SELF).setTeam("FAKE Team");
            when(providerDao.getProvidersInTeam("FAKE Team")).thenReturn(List.of(THIRD));

            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, OTHER, null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, THIRD, null))
                    .get().extracting(ScheduleResource::providerNo).isEqualTo(THIRD);
        }

        @Test
        @DisplayName("should refuse a provider outside the selected site and allow a colleague assigned to it")
        void shouldReturnEmpty_whenProviderNotAtSelectedSite() {
            when(siteDao.getAllActiveSites()).thenReturn(List.of(new Site("FAKE Clinic", "FC", "#00ff00", (byte) 1)));
            when(siteDao.getProviderNoBySiteLocation("FAKE Clinic")).thenReturn(List.of(SELF, THIRD));
            when(siteDao.getGroupBySiteLocation("FAKE Clinic")).thenReturn(List.of());

            assertThat(resolver.resolveLegacyZoom(info, THIRD, "FAKE Clinic", true, false, OTHER, null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, "FAKE Clinic", true, false, THIRD, null))
                    .get().extracting(ScheduleResource::providerNo).isEqualTo(THIRD);
        }

        @Test
        @DisplayName("mobile sessions still allow active providers but do not fall back to inactive saved-group members")
        void shouldAllowActiveAndRefuseInactiveSavedGroup_whenMobileSession() {
            group(GROUP, member(GROUP, INACTIVE, "1"));

            assertThat(resolver.resolveLegacyZoom(info, GROUP, null, false, true, OTHER, null)).isPresent();
            assertThat(resolver.resolveLegacyZoom(info, GROUP, null, false, true, INACTIVE, null)).isEmpty();
        }

        @Test
        @DisplayName("should return empty for null, blank, unknown, or missing logged-in provider numbers")
        void shouldReturnEmpty_whenProviderBlankOrUnknown() {
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, null, null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, "   ", null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, OTHER, "   ")).isEmpty();
            assertThat(resolver.resolveLegacyZoom(info, THIRD, null, false, false, "FAKE-unknown", null)).isEmpty();
            assertThat(resolver.resolveLegacyZoom(null, THIRD, null, false, false, OTHER, null)).isEmpty();
            LoggedInInfo withoutProviderNo = mock(LoggedInInfo.class);
            assertThat(resolver.resolveLegacyZoom(withoutProviderNo, THIRD, null, false, false, OTHER, null)).isEmpty();
        }
    }

    @Test
    @DisplayName("a provider's name is the column header's, and a number without a provider stays a number")
    void shouldNameProvider_byNumber() {
        providers.forEach((number, provider) ->
                assertThat(resolver.providerName(number)).isEqualTo(provider.getFullName()));
        assertThat(resolver.providerName("FAKE-none")).isEqualTo("FAKE-none");
    }
}
