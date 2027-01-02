/**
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
package io.github.carlos_emr.carlos.report.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Resolves patient-record lockout and site/team access privacy for reporting cohorts.
 *
 * <p>Uses {@link SecurityInfoManager#readOnlySnapshot(LoggedInInfo, Collection)} so
 * cohort filtering evaluates every candidate patient against {@code _demographic$<id>}
 * and {@code _eChart$<id>} lockout rules without triggering account-lock session side
 * effects or N+1 privilege queries. When {@code _team_access_privacy} or multisite
 * {@code _site_access_privacy} applies, restricts cohorts to the caller's allowed
 * provider and active-site scope: a patient whose most responsible provider (MRP) is
 * outside that scope is left out. A patient with no MRP belongs to no provider outside
 * the scope and stays in, as on the chart and the schedule; waiting lists hold such
 * patients until one is assigned. A patient number with no demographic row is left out.</p>
 *
 * @since 2026-12-06
 */
public class ReportCohortAccessResolver {

    private static final int DEMOGRAPHIC_BATCH_SIZE = 400;

    private final SecurityInfoManager securityInfoManager;
    private final Supplier<ProviderDataDao> providerDataDaoSupplier;
    private final Supplier<DemographicDao> demographicDaoSupplier;
    private final Supplier<SiteDao> siteDaoSupplier;
    private final BooleanSupplier multisitesEnabled;

    /**
     * Creates a cohort access resolver with explicit dependencies.
     *
     * @param securityInfoManager SecurityInfoManager used for patient lockout and privacy checks
     * @param providerDataDao     ProviderDataDao used for team and site provider scope lookup
     * @param demographicDao      DemographicDao used to resolve patient MRPs when site/team scoped
     * @param siteDao             SiteDao used to resolve active site names when site-scoped
     * @param multisitesEnabled   BooleanSupplier indicating whether multisite mode is enabled
     */
    public ReportCohortAccessResolver(SecurityInfoManager securityInfoManager,
                                      ProviderDataDao providerDataDao,
                                      DemographicDao demographicDao,
                                      SiteDao siteDao,
                                      BooleanSupplier multisitesEnabled) {
        this(securityInfoManager, () -> providerDataDao, () -> demographicDao, () -> siteDao, multisitesEnabled);
    }

    private ReportCohortAccessResolver(SecurityInfoManager securityInfoManager,
                                       Supplier<ProviderDataDao> providerDataDaoSupplier,
                                       Supplier<DemographicDao> demographicDaoSupplier,
                                       Supplier<SiteDao> siteDaoSupplier,
                                       BooleanSupplier multisitesEnabled) {
        this.securityInfoManager = securityInfoManager;
        this.providerDataDaoSupplier = providerDataDaoSupplier;
        this.demographicDaoSupplier = demographicDaoSupplier;
        this.siteDaoSupplier = siteDaoSupplier;
        this.multisitesEnabled = multisitesEnabled;
    }

    /**
     * Creates a resolver wired from the current Spring application context.
     * Privacy-scope DAOs are resolved lazily only when team or multisite privacy is active.
     *
     * @return ReportCohortAccessResolver backed by Spring-managed beans
     */
    public static ReportCohortAccessResolver fromSpring() {
        return new ReportCohortAccessResolver(
                SpringUtils.getBean(SecurityInfoManager.class),
                () -> SpringUtils.getBean(ProviderDataDao.class),
                () -> SpringUtils.getBean(DemographicDao.class),
                () -> SpringUtils.getBean(SiteDao.class),
                IsPropertiesOn::isMultisitesEnable);
    }

    /**
     * Creates a resolver using an explicit {@link SecurityInfoManager} with lazy Spring DAOs.
     *
     * @param securityInfoManager SecurityInfoManager instance to evaluate privileges against
     * @return ReportCohortAccessResolver backed by the given security manager
     */
    public static ReportCohortAccessResolver withSecurityManager(SecurityInfoManager securityInfoManager) {
        return new ReportCohortAccessResolver(
                securityInfoManager,
                () -> SpringUtils.getBean(ProviderDataDao.class),
                () -> SpringUtils.getBean(DemographicDao.class),
                () -> SpringUtils.getBean(SiteDao.class),
                IsPropertiesOn::isMultisitesEnable);
    }

    /**
     * Resolves the set of provider numbers the caller is restricted to under
     * {@code _team_access_privacy} or multisite {@code _site_access_privacy}.
     *
     * @param loggedInInfo LoggedInInfo the current login context
     * @return Optional containing the allowed provider numbers when restricted,
     *         or empty when neither privacy restriction applies
     */
    public Optional<Set<String>> resolveAllowedProviderNos(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            return Optional.of(Set.of());
        }
        boolean restrictToTeam = securityInfoManager.hasPrivilegeReadOnly(
                loggedInInfo, "_team_access_privacy", SecurityInfoManager.READ, null);
        boolean restrictToSite = multisitesEnabled.getAsBoolean()
                && securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, "_site_access_privacy", SecurityInfoManager.READ, null);
        if (!restrictToTeam && !restrictToSite) {
            return Optional.empty();
        }
        String actor = loggedInInfo.getLoggedInProviderNo();
        Set<String> allowed = null;
        if (restrictToTeam) {
            Set<String> teamAllowed = new LinkedHashSet<>();
            teamAllowed.add(actor);
            List<ProviderData> teamMembers = providerDataDaoSupplier.get().findByProviderTeam(actor);
            if (teamMembers != null) {
                for (ProviderData provider : teamMembers) {
                    if (provider != null && provider.getId() != null) {
                        teamAllowed.add(provider.getId());
                    }
                }
            }
            allowed = teamAllowed;
        }
        if (restrictToSite) {
            Set<String> siteAllowed = resolveActiveSiteProviderNos(actor);
            if (allowed == null) {
                allowed = siteAllowed;
            } else {
                allowed.retainAll(siteAllowed);
            }
        }
        return Optional.of(Collections.unmodifiableSet(allowed));
    }

    private Set<String> resolveActiveSiteProviderNos(String actor) {
        Set<String> siteAllowed = new LinkedHashSet<>();
        siteAllowed.add(actor);
        SiteDao siteDao = siteDaoSupplier.get();
        List<Site> activeSites = siteDao.getActiveSitesByProviderNo(actor);
        if (activeSites != null) {
            for (Site site : activeSites) {
                if (site == null || site.getName() == null || site.getName().isBlank()) {
                    continue;
                }
                List<String> siteProviders = siteDao.getProviderNoBySiteLocation(site.getName());
                if (siteProviders != null) {
                    for (String providerNo : siteProviders) {
                        if (providerNo != null && !providerNo.isBlank()) {
                            siteAllowed.add(providerNo);
                        }
                    }
                }
            }
        }
        return siteAllowed;
    }

    /**
     * Resolves the active site names the caller is restricted to when multisite
     * {@code _site_access_privacy} applies (and team privacy does not supersede it).
     *
     * @param loggedInInfo LoggedInInfo the current login context
     * @return Optional containing allowed active site names when site-restricted, or empty otherwise
     */
    public Optional<Set<String>> resolveAllowedSiteNames(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            return Optional.of(Set.of());
        }
        if (!multisitesEnabled.getAsBoolean()
                || !securityInfoManager.hasPrivilegeReadOnly(
                        loggedInInfo, "_site_access_privacy", SecurityInfoManager.READ, null)) {
            return Optional.empty();
        }
        List<Site> activeSites = siteDaoSupplier.get().getActiveSitesByProviderNo(loggedInInfo.getLoggedInProviderNo());
        Set<String> names = new LinkedHashSet<>();
        if (activeSites != null) {
            for (Site site : activeSites) {
                if (site != null && site.getName() != null && !site.getName().isBlank()) {
                    names.add(site.getName());
                }
            }
        }
        return Optional.of(Collections.unmodifiableSet(names));
    }

    /**
     * Checks whether a target provider falls inside the caller's team/site privacy scope.
     *
     * @param loggedInInfo     LoggedInInfo the current login context
     * @param targetProviderNo String the target provider identifier
     * @return boolean true when unrestricted or when targetProviderNo is in scope
     */
    public boolean isProviderInScope(LoggedInInfo loggedInInfo, String targetProviderNo) {
        Optional<Set<String>> allowed = resolveAllowedProviderNos(loggedInInfo);
        if (allowed.isEmpty()) {
            return true;
        }
        return targetProviderNo != null && allowed.get().contains(targetProviderNo);
    }

    /**
     * Filters candidate patient demographic IDs to those the caller may access with
     * {@code _demographic} read privilege, respecting patient lockouts and site/team privacy.
     *
     * @param loggedInInfo   LoggedInInfo the current login context
     * @param demographicNos Collection of candidate demographic IDs
     * @return Set of permitted demographic IDs preserving encounter order
     */
    public Set<Integer> filterAllowedDemographics(LoggedInInfo loggedInInfo, Collection<Integer> demographicNos) {
        return filterAllowedDemographics(loggedInInfo, demographicNos, "_demographic", SecurityInfoManager.READ);
    }

    /**
     * Filters candidate patient demographic IDs against patient lockouts, the specified
     * patient-level security object/privilege, and site/team access privacy.
     *
     * @param loggedInInfo   LoggedInInfo the current login context
     * @param demographicNos Collection of candidate demographic IDs
     * @param securityObject String security object code (e.g. {@code "_demographic"}, {@code "_dxresearch"})
     * @param privilege      String required privilege ({@code "r"}, {@code "w"}, etc.)
     * @return Set of permitted demographic IDs preserving encounter order
     */
    public Set<Integer> filterAllowedDemographics(LoggedInInfo loggedInInfo,
                                                  Collection<Integer> demographicNos,
                                                  String securityObject,
                                                  String privilege) {
        return filterDemographics(loggedInInfo, demographicNos, securityObject, privilege, true);
    }

    /**
     * Filters candidate patients to those the caller may read ({@code _demographic} read, no
     * patient lockout) without the most-responsible-provider scope, for rows that something other
     * than the patient already limits to the caller's providers and sites.
     *
     * <p>A day sheet lists appointments, already kept to the caller's providers and active sites by
     * the appointment's own provider and location. A patient booked there is on the caller's
     * schedule whoever their MRP is, so leaving them off the printed day sheet would hide an
     * arriving patient and protect nothing.</p>
     *
     * @param loggedInInfo   LoggedInInfo the current login context
     * @param demographicNos Collection of candidate demographic IDs
     * @return Set of readable demographic IDs preserving encounter order
     */
    public Set<Integer> filterReadableDemographics(LoggedInInfo loggedInInfo, Collection<Integer> demographicNos) {
        return filterDemographics(loggedInInfo, demographicNos, "_demographic", SecurityInfoManager.READ, false);
    }

    private Set<Integer> filterDemographics(LoggedInInfo loggedInInfo,
                                            Collection<Integer> demographicNos,
                                            String securityObject,
                                            String privilege,
                                            boolean applyProviderScope) {
        if (loggedInInfo == null || demographicNos == null || demographicNos.isEmpty()) {
            return Set.of();
        }
        Set<Integer> distinctIds = new LinkedHashSet<>();
        for (Integer id : demographicNos) {
            if (id != null && id > 0) {
                distinctIds.add(id);
            }
        }
        if (distinctIds.isEmpty()) {
            return Set.of();
        }

        List<String> objects = new ArrayList<>(distinctIds.size() * 3 + 1);
        objects.add(securityObject);
        for (Integer id : distinctIds) {
            objects.add("_demographic$" + id);
            objects.add("_eChart$" + id);
            if (!"_demographic".equals(securityObject)) {
                objects.add(securityObject + "$" + id);
            }
        }
        SecurityInfoManager.PrivilegeSnapshot snapshot = securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
        if (snapshot == null) {
            return Set.of();
        }
        Optional<Set<String>> allowedProviders = applyProviderScope
                ? resolveAllowedProviderNos(loggedInInfo)
                : Optional.empty();
        Map<Integer, String> mrpByDemographic = allowedProviders.isPresent()
                ? loadMrpByDemographic(distinctIds)
                : Map.of();

        Set<Integer> permitted = new LinkedHashSet<>();
        for (Integer id : distinctIds) {
            if (!snapshot.isAllowedAccessToPatientRecord(id)) {
                continue;
            }
            if (!snapshot.hasPrivilege(securityObject, privilege, String.valueOf(id))) {
                continue;
            }
            if (allowedProviders.isPresent()) {
                // Only an MRP outside the scope leaves a patient out: an unassigned patient (no MRP)
                // belongs to no other provider, and site and team privacy never hid one from the
                // chart or the schedule. A number with no demographic row is not known to be
                // unassigned, so a scoped caller does not get it.
                if (!mrpByDemographic.containsKey(id)) {
                    continue;
                }
                String mrp = mrpByDemographic.get(id);
                String assigned = mrp == null ? null : mrp.trim();
                if (assigned != null && !assigned.isEmpty() && !allowedProviders.get().contains(assigned)) {
                    continue;
                }
            }
            permitted.add(id);
        }
        return Collections.unmodifiableSet(permitted);
    }

    private Map<Integer, String> loadMrpByDemographic(Set<Integer> ids) {
        Map<Integer, String> mrps = new HashMap<>();
        List<Integer> list = new ArrayList<>(ids);
        for (int start = 0; start < list.size(); start += DEMOGRAPHIC_BATCH_SIZE) {
            List<Integer> batch = list.subList(start, Math.min(list.size(), start + DEMOGRAPHIC_BATCH_SIZE));
            List<Demographic> demographics = demographicDaoSupplier.get().getDemographics(batch);
            if (demographics != null) {
                for (Demographic d : demographics) {
                    if (d != null && d.getDemographicNo() != null) {
                        mrps.put(d.getDemographicNo(), d.getProviderNo());
                    }
                }
            }
        }
        return mrps;
    }

    /** Check the booking provider and site, falling back to the patient's MRP only for siteless rows.
     * Keep the two patient sets separate, since a chart may have appointments of both kinds. */
    public <T> List<T> filterAppointments(LoggedInInfo login, List<T> rows, Function<T, Integer> patient,
            Function<T, String> provider, Function<T, String> location) {
        if (login == null || rows == null || rows.isEmpty()) return List.of();
        var providers = resolveAllowedProviderNos(login);
        var sites = resolveAllowedSiteNames(login);
        List<T> candidates = new ArrayList<>();
        Set<Integer> located = new LinkedHashSet<>();
        Set<Integer> siteless = new LinkedHashSet<>();
        for (T row : rows) {
            if (row == null) continue;
            String bookingProvider = provider.apply(row);
            if (providers.isPresent() && (bookingProvider == null || !providers.get().contains(bookingProvider))) continue;
            String site = location.apply(row);
            boolean fallback = sites.isPresent() && (site == null || site.isBlank());
            if (sites.isPresent() && !fallback && !sites.get().contains(site)) continue;
            candidates.add(row);
            Integer id = patient.apply(row);
            if (id != null && id > 0) (fallback ? siteless : located).add(id);
        }
        Set<Integer> readable = located.isEmpty() ? Set.of() : filterReadableDemographics(login, located);
        Set<Integer> inScope = siteless.isEmpty() ? Set.of() : filterAllowedDemographics(login, siteless);
        return candidates.stream().filter(row -> {
            Integer id = patient.apply(row);
            if (id == null || id <= 0) return true;
            String site = location.apply(row);
            return sites.isPresent() && (site == null || site.isBlank()) ? inScope.contains(id) : readable.contains(id);
        }).toList();
    }
}
