/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ScheduleWeekLink;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Decides which providers a Schedule Workspace view shows, and which groups and sites its selectors
 * offer (#7452). The columns follow the legacy day page ({@code appointmentprovideradminday.jsp}),
 * but a zoom always comes first here; that page ignores it when a single provider is saved:
 *
 * <ol>
 *   <li>a zoomed day sheet ({@code view=1&curProvider=}) shows that provider;</li>
 *   <li>a "group" that is an active provider's number shows that provider alone;</li>
 *   <li>otherwise the group's members: with a site selected, those working at the site in the
 *       group's stored order; without one, by the group's view order;</li>
 *   <li>an empty group, a caller under {@code _team_schedule_only}, or the mobile schedule shows the
 *       caller alone.</li>
 * </ol>
 *
 * <p>Every view, the day and week views included, keeps to what the legacy month page lets the
 * caller see ({@link Reach}): nothing hidden by the caller's {@code mygroup_access_restriction} rows,
 * only the caller's team under {@code _team_schedule_only}, and in a multisite clinic only the
 * selected site's, or under access privacy the caller's sites', providers and groups. The legacy day
 * page applies these rules to its selector but not to a saved group or provider, nor to a group's
 * members; the workspace applies them to all three, so neither a stale saved choice nor an address
 * reaches a column the selector withholds. A saved choice it no longer offers falls back to the
 * caller's own schedule, as the selector then shows the default.</p>
 *
 * <p>The week view always shows its one provider. Hiding providers who are not scheduled that day
 * ({@code viewall=0}) needs the day's schedule rows and is applied by
 * {@link ScheduleRangeComposer}.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleResourceResolver {

    /** Prefix the legacy group selector puts before a group name to tell it from a provider. */
    public static final String GROUP_PREFIX = "_grp_";

    private static final String SITE_SELECTED = "site_selected";

    private final SecurityInfoManager securityInfoManager;
    private final SiteDao siteDao;
    private final MyGroupDao myGroupDao;
    private final MyGroupAccessRestrictionDao restrictionDao;
    private final ProviderDao providerDao;

    /**
     * @param securityInfoManager the login's rights
     * @param siteDao             the sites, and the providers who work at them
     * @param myGroupDao          the providers of a group
     * @param restrictionDao      the groups a login may not open
     * @param providerDao         the providers themselves
     */
    @Autowired
    public ScheduleResourceResolver(SecurityInfoManager securityInfoManager, SiteDao siteDao, MyGroupDao myGroupDao,
                                    MyGroupAccessRestrictionDao restrictionDao, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.siteDao = siteDao;
        this.myGroupDao = myGroupDao;
        this.restrictionDao = restrictionDao;
        this.providerDao = providerDao;
    }

    /**
     * Resolves the sites of the caller's view.
     *
     * @param loggedInInfo   the caller
     * @param rememberedSite the session's {@code site_selected}, or {@code null}
     * @param multisites     whether multisite scheduling is enabled
     * @return the site scope, {@link ScheduleSiteScope#SINGLE_SITE} without multisite scheduling
     */
    public ScheduleSiteScope siteScope(LoggedInInfo loggedInInfo, String rememberedSite, boolean multisites) {
        if (!multisites) {
            return ScheduleSiteScope.SINGLE_SITE;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        boolean privacy = SiteChoice.hasAccessPrivacy(securityInfoManager, loggedInInfo);
        List<Site> offeredSites = SiteChoice.offeredSites(siteDao, providerNo, privacy);
        String selected = SiteChoice.offeredOrNull(rememberedSite, offeredSites);
        Map<String, String> colours = new LinkedHashMap<>();
        Map<String, String> shortNames = new LinkedHashMap<>();
        for (Site site : nonNull(siteDao.getAllActiveSites())) {
            if (site.getName() == null) {
                continue;
            }
            String colour = SiteChoice.cssColor(site.getBgColor(), null);
            if (colour != null) {
                colours.put(site.getName(), colour);
            }
            shortNames.put(site.getName(), site.getShortName() == null ? "" : site.getShortName());
        }
        List<String> providerNos = List.of();
        List<String> groupNos = List.of();
        if (selected != null) {
            providerNos = nonNull(siteDao.getProviderNoBySiteLocation(selected));
            groupNos = nonNull(siteDao.getGroupBySiteLocation(selected));
        } else if (privacy) {
            providerNos = nonNull(siteDao.getProviderNoBySiteManagerProviderNo(providerNo));
            groupNos = nonNull(siteDao.getGroupBySiteManagerProviderNo(providerNo));
        }
        List<String> offered = new ArrayList<>();
        for (Site site : nonNull(offeredSites)) {
            if (site != null && site.getName() != null) {
                offered.add(site.getName());
            }
        }
        return new ScheduleSiteScope(true, List.copyOf(offered), selected, Map.copyOf(colours),
                Map.copyOf(shortNames), List.copyOf(providerNos), List.copyOf(groupNos));
    }

    /**
     * The provider columns of a view, before unscheduled providers are hidden.
     *
     * @param request  the validated request
     * @param settings the caller's settings (their group)
     * @param sites    the view's sites
     * @param mobile   whether the session uses the mobile schedule
     * @return the columns in display order, never empty
     */
    public List<ScheduleResource> resolve(ScheduleWorkspaceRequest request, ScheduleWorkspaceSettings settings,
                                          ScheduleSiteScope sites, boolean mobile) {
        String self = request.providerNo();
        if (request.mode() == ScheduleWorkspaceMode.WEEK) {
            return named(List.of(request.weekProvider()), self);
        }
        Reach reach = reach(request.loggedInInfo(), sites);
        String group = settings.myGroupNo();
        if (request.zoomed()) {
            // The provider asked for, before the one the saved view names, as in the month (resolveMonth).
            // The legacy day sheet ignores the zoom there and shows the saved provider under an address that
            // names another. mayView has checked the zoom before it gets here.
            return named(List.of(request.zoomProvider()), self);
        }
        // The mobile schedule shows the caller alone, whatever was saved on another device.
        Provider groupProvider = mobile ? null : activeProvider(group);
        if (groupProvider != null && reach.provider(groupProvider.getProviderNo())) {
            return named(List.of(groupProvider.getProviderNo()), self);
        }
        if (mobile || groupProvider != null || !reach.group(group)) {
            // A saved provider or group the caller may no longer see falls back to their own
            // schedule, as the selector then shows the default.
            return named(List.of(self), self);
        }
        List<MyGroup> members = new ArrayList<>(nonNull(myGroupDao.getGroupByGroupNo(group)));
        if (sites.selected() == null) {
            members.sort(MyGroup.MyGroupNoViewOrderComparator);
        }
        List<String> providerNos = new ArrayList<>();
        for (MyGroup member : members) {
            if (reach.provider(member.getId().getProviderNo())) {
                providerNos.add(member.getId().getProviderNo());
            }
        }
        if (providerNos.isEmpty()) {
            return named(List.of(self), self);
        }
        return named(providerNos, self);
    }

    /**
     * The provider rows of the month view, as {@code appointmentprovideradminmonth.jsp} picks them:
     * the active providers, less those the caller's {@code mygroup_access_restriction} rows hide
     * (directly or through a restricted group), narrowed under {@code _team_schedule_only} to the
     * caller's team and in a multisite clinic to the site's providers; then the view's choice of
     * them: every one ("All providers"), the zoomed provider, the provider the caller's saved view
     * names, or the members of the caller's group.
     *
     * @param request  the validated month request
     * @param settings the caller's settings (their group)
     * @param sites    the view's sites
     * @return the providers in display order; possibly empty, as the legacy month shows no row for
     *         a group it hides
     */
    public List<ScheduleResource> resolveMonth(ScheduleWorkspaceRequest request, ScheduleWorkspaceSettings settings,
                                               ScheduleSiteScope sites) {
        LoggedInInfo loggedInInfo = request.loggedInInfo();
        String self = request.providerNo();
        Reach reach = reach(loggedInInfo, sites);
        List<String> visible = new ArrayList<>();
        for (Provider provider : nonNull(providerDao.getActiveProviders())) {
            if (reach.provider(provider.getProviderNo())) {
                visible.add(provider.getProviderNo());
            }
        }
        List<String> chosen = new ArrayList<>();
        String group = settings.myGroupNo();
        if (request.allProviders()) {
            chosen.addAll(visible);
        } else if (request.zoomed()) {
            chosen.add(request.zoomProvider());
        } else if (activeProvider(group) != null) {
            chosen.add(group);
        } else if (ScheduleWorkspaceSettings.DEFAULT_GROUP.equals(group)) {
            chosen.add(self);
        } else if (!reach.restrictedKeys().contains(group)
                && (!reach.scopeSite() || sites.groupNos().contains(group))) {
            List<MyGroup> members = new ArrayList<>(nonNull(myGroupDao.getGroupByGroupNo(group)));
            members.sort(MyGroup.MyGroupNoViewOrderComparator);
            for (MyGroup member : members) {
                chosen.add(member.getId().getProviderNo());
            }
            if (members.isEmpty()) {
                // The saved choice is no provider and no group with members. The day shows the caller
                // then (resolve) and the selector the default; the legacy month shows an empty table.
                chosen.add(self);
            }
        }
        chosen.retainAll(visible);
        return named(chosen, self);
    }

    /**
     * Whether the caller may open one provider's schedule in this workspace: their own, or a provider
     * within their {@link Reach} that their saved view lists or the group selector offers. A week
     * view, a zoomed day sheet, a move's target column and the column a moved appointment leaves are
     * all checked here, so an address cannot reach a schedule the selector withholds.
     *
     * @param loggedInInfo the caller
     * @param settings     the caller's settings
     * @param sites        the view's sites
     * @param mobile       whether the session uses the mobile schedule
     * @param providerNo   the provider asked for
     * @return {@code true} when the provider may be shown
     */
    public boolean mayView(LoggedInInfo loggedInInfo, ScheduleWorkspaceSettings settings, ScheduleSiteScope sites,
                           boolean mobile, String providerNo) {
        return mayViewForGroup(loggedInInfo, settings.myGroupNo(), sites, mobile, providerNo);
    }

    /**
     * Resolves a legacy day-sheet zoom request ({@code scheduleView=legacy&view=1&curProvider=...})
     * only when the caller is authorized to view the requested provider under the same rules as
     * the Schedule Workspace ({@code _team_schedule_only}, {@code mygroup_access_restriction}, and
     * multisite / access-privacy scope).
     *
     * @param loggedInInfo        the caller
     * @param myGroupNo           the caller's saved group or provider number (may be {@code null})
     * @param rememberedSite      the session's {@code site_selected}, or {@code null}
     * @param multisites          whether multisite scheduling is enabled
     * @param mobile              whether the session uses the mobile schedule
     * @param requestedProviderNo the {@code curProvider} query parameter
     * @return the authorized provider column (with server-resolved display name), or empty when
     *         blank, unknown, or outside the caller's permitted scope
     */
    public java.util.Optional<ScheduleResource> resolveLegacyZoom(LoggedInInfo loggedInInfo, String myGroupNo,
                                                                  String rememberedSite, boolean multisites,
                                                                  boolean mobile, String requestedProviderNo) {
        if (loggedInInfo == null || requestedProviderNo == null || requestedProviderNo.isBlank()) {
            return java.util.Optional.empty();
        }
        String group = (myGroupNo == null || myGroupNo.isBlank())
                ? ScheduleWorkspaceSettings.DEFAULT_GROUP : myGroupNo;
        ScheduleSiteScope sites = siteScope(loggedInInfo, rememberedSite, multisites);
        if (!mayViewForGroup(loggedInInfo, group, sites, mobile, requestedProviderNo)) {
            return java.util.Optional.empty();
        }
        List<ScheduleResource> resolved = named(List.of(requestedProviderNo), loggedInInfo.getLoggedInProviderNo());
        return resolved.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(resolved.get(0));
    }

    private boolean mayViewForGroup(LoggedInInfo loggedInInfo, String group, ScheduleSiteScope sites,
                                    boolean mobile, String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        if (providerNo.equals(loggedInInfo.getLoggedInProviderNo())) {
            return true;
        }
        Reach reach = reach(loggedInInfo, sites);
        if (!reach.provider(providerNo)) {
            return false;
        }
        for (Provider active : nonNull(providerDao.getActiveProviders())) {
            if (providerNo.equals(active.getProviderNo())) {
                return true;
            }
        }
        if (mobile) {
            return false;
        }
        Provider groupProvider = activeProvider(group);
        if (groupProvider != null) {
            return providerNo.equals(groupProvider.getProviderNo());
        }
        if (!reach.group(group)) {
            return false;
        }
        for (MyGroup member : nonNull(myGroupDao.getGroupByGroupNo(group))) {
            if (providerNo.equals(member.getId().getProviderNo())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a provider works at an appointment's site, asked before a move to another column. A
     * move keeps the appointment's site, so on the column of a provider who does not work there it
     * would leave that site's schedule while still taking the provider's time. This is asked for the
     * caller's own column too, which {@link #mayView} always allows.
     *
     * @param sites      the view's sites
     * @param providerNo the target provider
     * @param location   the appointment's site, one the view draws
     * @return {@code true} when the provider is assigned to it, or the clinic has no multisite
     *         scheduling
     */
    public boolean worksAt(ScheduleSiteScope sites, String providerNo, String location) {
        return !sites.multisites() || location == null || location.isBlank()
                || nonNull(siteDao.getProviderNoBySiteLocation(location.trim())).contains(providerNo);
    }

    /**
     * The choices of the group selector, in the legacy day page's order: every group the caller may
     * see, then every active provider they may see ({@link Reach}). Under {@code _team_schedule_only}
     * no group is offered, as the legacy page offers none, and only the caller's team is.
     *
     * @param loggedInInfo the caller
     * @param sites        the view's sites
     * @return the choices in display order
     */
    public List<GroupOption> groupOptions(LoggedInInfo loggedInInfo, ScheduleSiteScope sites) {
        Reach reach = reach(loggedInInfo, sites);
        List<GroupOption> options = new ArrayList<>();
        if (!reach.teamOnly()) {
            for (MyGroup group : nonNull(myGroupDao.searchmygroupno())) {
                String name = group.getId().getMyGroupNo();
                if (reach.group(name)) {
                    options.add(new GroupOption(GROUP_PREFIX + name, name, true));
                }
            }
        }
        for (Provider provider : nonNull(providerDao.getActiveProviders())) {
            if (reach.provider(provider.getProviderNo())) {
                options.add(new GroupOption(provider.getProviderNo(), provider.getFormattedName(), false));
            }
        }
        return options;
    }

    /**
     * This right is a restriction: a policy read that failed is thrown, because "no" would show the
     * caller providers outside the team.
     *
     * @param loggedInInfo the caller
     * @return whether the caller sees only their own schedule ({@code _team_schedule_only})
     */
    public boolean teamScheduleOnly(LoggedInInfo loggedInInfo) {
        return securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_team_schedule_only", SecurityInfoManager.READ, null);
    }

    private Set<String> restrictedKeys(LoggedInInfo loggedInInfo) {
        Set<String> restricted = new HashSet<>();
        for (MyGroupAccessRestriction restriction : nonNull(restrictionDao.findByProviderNo(
                loggedInInfo.getLoggedInProviderNo()))) {
            restricted.add(restriction.getMyGroupNo());
        }
        return restricted;
    }

    /**
     * What the caller may be shown, by the legacy month page's rules.
     *
     * @param loggedInInfo the caller
     * @param sites        the view's sites
     * @return the caller's reach
     */
    private Reach reach(LoggedInInfo loggedInInfo, ScheduleSiteScope sites) {
        Set<String> restrictedKeys = restrictedKeys(loggedInInfo);
        Set<String> restricted = ScheduleWeekLink.restrictedProviders(restrictedKeys,
                group -> nonNull(myGroupDao.getGroupByGroupNo(group)));
        boolean teamOnly = teamScheduleOnly(loggedInInfo);
        Set<String> team = new HashSet<>();
        if (teamOnly) {
            String self = loggedInInfo.getLoggedInProviderNo();
            Provider viewer = providerDao.getProvider(self);
            if (viewer != null && viewer.getTeam() != null && !viewer.getTeam().isBlank()) {
                team.addAll(nonNull(providerDao.getProvidersInTeam(viewer.getTeam())));
            }
            team.add(self);
        }
        boolean scopeSite = sites.multisites() && (sites.selected() != null
                || SiteChoice.hasAccessPrivacy(securityInfoManager, loggedInInfo));
        return new Reach(Set.copyOf(restrictedKeys), Set.copyOf(restricted), teamOnly, Set.copyOf(team), scopeSite,
                Set.copyOf(sites.providerNos()), Set.copyOf(sites.groupNos()));
    }

    /**
     * What a caller may be shown in any workspace view, as the legacy month page decides it
     * ({@code appointmentprovideradminmonth.jsp}).
     *
     * @param restrictedKeys the groups and providers the caller's {@code mygroup_access_restriction}
     *                       rows name
     * @param restricted     those providers and the members of those groups
     * @param teamOnly       whether the caller is under {@code _team_schedule_only}
     * @param team           the caller's team and the caller, when {@code teamOnly}
     * @param scopeSite      whether a site is selected, or access privacy limits the caller to their
     *                       sites, in a multisite clinic
     * @param siteProviders  the providers of that scope
     * @param siteGroups     the groups of that scope
     */
    record Reach(Set<String> restrictedKeys, Set<String> restricted, boolean teamOnly, Set<String> team,
                 boolean scopeSite, Set<String> siteProviders, Set<String> siteGroups) {

        /**
         * @param providerNo a provider
         * @return whether the provider's schedule may be shown
         */
        boolean provider(String providerNo) {
            return providerNo != null && !restricted.contains(providerNo)
                    && (!teamOnly || team.contains(providerNo))
                    && (!scopeSite || siteProviders.contains(providerNo));
        }

        /**
         * @param group a group name
         * @return whether the group may be offered and shown; never under {@code _team_schedule_only}
         */
        boolean group(String group) {
            return !teamOnly && group != null && !restrictedKeys.contains(group)
                    && (!scopeSite || siteGroups.contains(group));
        }
    }

    /**
     * @param providerNo a provider number
     * @return the provider's name as a column header shows it, or the number when there is no such
     *         provider
     */
    public String providerName(String providerNo) {
        return named(List.of(providerNo), null).get(0).name();
    }

    /**
     * The active provider a saved view names, or null when it names none. The system provider
     * ({@code -1}) and imported providers, whose numbers start with a minus sign, are none:
     * {@link ProviderDao#getActiveProviders()} leaves them out, so the legacy day sheet and the
     * selector do not know them. The sheet's provider search does offer {@code system} and saves
     * {@code -1} when it is chosen; read as a provider, that would be one column nobody is booked in,
     * without the caller's own appointments.
     */
    private Provider activeProvider(String providerNo) {
        if (providerNo == null || providerNo.isBlank() || providerNo.startsWith("-")
                || ScheduleWorkspaceSettings.DEFAULT_GROUP.equals(providerNo)) {
            return null;
        }
        Provider provider = providerDao.getProvider(providerNo);
        return provider != null && "1".equals(provider.getStatus()) ? provider : null;
    }

    private List<ScheduleResource> named(List<String> providerNos, String self) {
        List<String> numbers = providerNos.stream().filter(Objects::nonNull).distinct().toList();
        if (numbers.isEmpty()) {
            // Nothing left to show (a hidden group, or a provider the cached active list does not
            // hold yet): an empty view, as the legacy month answers with no rows. The batch lookup
            // refuses an empty IN list, so it is not asked.
            return List.of();
        }
        Map<String, Provider> byNumber = new HashMap<>();
        for (Provider provider : nonNull(providerDao.getProviders(numbers.toArray(new String[0])))) {
            byNumber.put(provider.getProviderNo(), provider);
        }
        List<ScheduleResource> resources = new ArrayList<>();
        for (String providerNo : numbers) {
            Provider provider = byNumber.get(providerNo);
            String name = provider == null ? providerNo : provider.getFullName();
            String listName = provider == null ? providerNo
                    : nullToEmpty(provider.getLastName()) + "," + nullToEmpty(provider.getFirstName());
            resources.add(new ScheduleResource(providerNo, name, listName, resources.size(), providerNo.equals(self)));
        }
        return resources;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static <T> List<T> nonNull(List<T> values) {
        return values == null ? List.of() : values;
    }

    /**
     * One provider column.
     *
     * @param providerNo the provider number
     * @param name       the name shown in the column header (first and last name, as the legacy
     *                   header)
     * @param listName   the name the legacy month view lists ({@code Last,First})
     * @param order      the column's position
     * @param self       whether the column is the caller's own
     */
    public record ScheduleResource(String providerNo, String name, String listName, int order, boolean self) {
    }

    /**
     * One group selector choice.
     *
     * @param value the value the legacy selector posts: {@code _grp_<group>} or a provider number
     * @param label the text shown
     * @param group whether the choice is a group (otherwise a single provider)
     */
    public record GroupOption(String value, String label, boolean group) {
    }
}
