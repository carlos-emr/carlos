/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.commn;

import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Shared live site and team access-privacy resolver for managers, reports, and CDS transfer
 * services.
 *
 * <p>Resolves the set of provider numbers a logged-in user is restricted to whenever
 * {@code _team_access_privacy} or (in multisite deployments) {@code _site_access_privacy}
 * applies. When both restrictions apply simultaneously, the permitted set is the intersection
 * of the active-site peers and the team peers so neither boundary can bypass the other.
 * An empty {@link Optional} indicates clinic-wide visibility (neither restriction active);
 * a present empty set indicates a restricted user with no active-site or team peers.</p>
 *
 * @since 2026-12-06
 */
public final class ProviderScopeResolver {

    /** Security object that restricts a user to providers sharing an active clinic site. */
    public static final String SITE_ACCESS_PRIVACY = "_site_access_privacy";

    /** Security object that restricts a user to providers on the same care team. */
    public static final String TEAM_ACCESS_PRIVACY = "_team_access_privacy";

    private ProviderScopeResolver() {
    }

    /**
     * Resolves the restricted provider numbers for the given login using standard
     * {@link SecurityInfoManager#hasPrivilege} checks and live {@link IsPropertiesOn#isMultisitesEnable()}.
     *
     * @param securityInfoManager SecurityInfoManager the privilege service
     * @param providerDataDao     ProviderDataDao used to resolve active-site and team peers
     * @param loggedInInfo        LoggedInInfo the authenticated user context
     * @return Optional set of permitted provider numbers when restricted, or empty when unrestricted
     */
    public static Optional<Set<String>> resolveAllowedProviderNos(
            SecurityInfoManager securityInfoManager,
            ProviderDataDao providerDataDao,
            LoggedInInfo loggedInInfo) {
        return resolveAllowedProviderNos(
                securityInfoManager, providerDataDao, loggedInInfo, false, IsPropertiesOn::isMultisitesEnable);
    }

    /**
     * Resolves the restricted provider numbers using read-only privilege checks (no account-lock
     * side effects) suitable for CDS export/import authorization passes.
     *
     * @param securityInfoManager SecurityInfoManager the privilege service
     * @param providerDataDao     ProviderDataDao used to resolve active-site and team peers
     * @param loggedInInfo        LoggedInInfo the authenticated user context
     * @return Optional set of permitted provider numbers when restricted, or empty when unrestricted
     */
    public static Optional<Set<String>> resolveAllowedProviderNosReadOnly(
            SecurityInfoManager securityInfoManager,
            ProviderDataDao providerDataDao,
            LoggedInInfo loggedInInfo) {
        return resolveAllowedProviderNos(
                securityInfoManager, providerDataDao, loggedInInfo, true, IsPropertiesOn::isMultisitesEnable);
    }

    /**
     * Resolves the restricted provider numbers with a lazily supplied {@link ProviderDataDao},
     * avoiding bean lookup altogether when the caller has neither site nor team access privacy.
     *
     * @param securityInfoManager     SecurityInfoManager the privilege service
     * @param providerDataDaoSupplier Supplier providing ProviderDataDao only when restricted
     * @param loggedInInfo            LoggedInInfo the authenticated user context
     * @param readOnly                boolean whether to invoke {@code hasPrivilegeReadOnly}
     * @param multisitesEnabled       BooleanSupplier reporting whether multisite mode is enabled
     * @return Optional set of permitted provider numbers when restricted, or empty when unrestricted
     */
    public static Optional<Set<String>> resolveAllowedProviderNos(
            SecurityInfoManager securityInfoManager,
            java.util.function.Supplier<ProviderDataDao> providerDataDaoSupplier,
            LoggedInInfo loggedInInfo,
            boolean readOnly,
            BooleanSupplier multisitesEnabled) {
        if (loggedInInfo == null || securityInfoManager == null) {
            return Optional.of(Set.of());
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Predicate<String> hasRead = object -> readOnly
                ? securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, object, SecurityInfoManager.READ, null)
                : securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.READ, null);
        return resolveAllowedProviderNos(
                providerNo,
                hasRead,
                multisitesEnabled,
                p -> {
                    ProviderDataDao dao = providerDataDaoSupplier == null ? null : providerDataDaoSupplier.get();
                    return extractProviderIds(dao == null ? null : dao.findByProviderSite(p));
                },
                p -> {
                    ProviderDataDao dao = providerDataDaoSupplier == null ? null : providerDataDaoSupplier.get();
                    return extractProviderIds(dao == null ? null : dao.findByProviderTeam(p));
                });
    }

    /**
     * Resolves the restricted provider numbers with an explicit multisite predicate (for testing
     * and custom callers).
     *
     * @param securityInfoManager SecurityInfoManager the privilege service
     * @param providerDataDao     ProviderDataDao used to resolve active-site and team peers
     * @param loggedInInfo        LoggedInInfo the authenticated user context
     * @param readOnly            boolean whether to invoke {@code hasPrivilegeReadOnly}
     * @param multisitesEnabled   BooleanSupplier reporting whether multisite mode is enabled
     * @return Optional set of permitted provider numbers when restricted, or empty when unrestricted
     */
    public static Optional<Set<String>> resolveAllowedProviderNos(
            SecurityInfoManager securityInfoManager,
            ProviderDataDao providerDataDao,
            LoggedInInfo loggedInInfo,
            boolean readOnly,
            BooleanSupplier multisitesEnabled) {
        return resolveAllowedProviderNos(
                securityInfoManager, () -> providerDataDao, loggedInInfo, readOnly, multisitesEnabled);
    }

    /**
     * Core resolution algorithm accepting explicit privilege and peer-lookup functions so
     * lightweight contexts (such as CDS export/import CLI or unit tests) share the exact same
     * restriction and intersection rules.
     *
     * @param providerNo         String the acting provider number
     * @param hasReadPrivilege   Predicate testing whether the acting user holds read on a security object
     * @param multisitesEnabled  BooleanSupplier reporting whether multisite mode is enabled
     * @param activeSitePeers    Function resolving active-site peer provider numbers for a provider
     * @param teamPeers          Function resolving team peer provider numbers for a provider
     * @return Optional set of permitted provider numbers when restricted, or empty when unrestricted
     */
    public static Optional<Set<String>> resolveAllowedProviderNos(
            String providerNo,
            Predicate<String> hasReadPrivilege,
            BooleanSupplier multisitesEnabled,
            Function<String, Set<String>> activeSitePeers,
            Function<String, Set<String>> teamPeers) {
        if (hasReadPrivilege == null) {
            return Optional.of(Set.of());
        }
        boolean restrictToTeam = hasReadPrivilege.test(TEAM_ACCESS_PRIVACY);
        boolean restrictToSite = multisitesEnabled != null
                && multisitesEnabled.getAsBoolean()
                && hasReadPrivilege.test(SITE_ACCESS_PRIVACY);
        if (!restrictToTeam && !restrictToSite) {
            return Optional.empty();
        }
        if (providerNo == null || providerNo.isBlank()) {
            return Optional.of(Set.of());
        }

        Set<String> allowed = null;
        if (restrictToSite) {
            Set<String> siteProviders = activeSitePeers == null ? Set.of() : activeSitePeers.apply(providerNo);
            allowed = siteProviders == null ? new LinkedHashSet<>() : new LinkedHashSet<>(siteProviders);
        }
        if (restrictToTeam) {
            Set<String> teamProviders = teamPeers == null ? Set.of() : teamPeers.apply(providerNo);
            Set<String> normalizedTeam = teamProviders == null ? Set.of() : teamProviders;
            if (allowed == null) {
                allowed = new LinkedHashSet<>(normalizedTeam);
            } else {
                allowed.retainAll(normalizedTeam);
            }
        }
        return Optional.of(Collections.unmodifiableSet(allowed == null ? Set.of() : allowed));
    }

    /**
     * Returns whether a target provider number (such as a patient's MRP or an appointment's
     * provider) falls within the resolved provider scope.
     *
     * <p>When {@code allowedProviderNos} is empty, the caller is unrestricted and every provider
     * is in scope. When restricted, a null or blank target provider number is treated as out of
     * scope (fail-closed).</p>
     *
     * @param allowedProviderNos Optional set returned by {@link #resolveAllowedProviderNos}
     * @param targetProviderNo   String the provider number to check; may be null
     * @return boolean true when permitted, false when out of scope
     */
    public static boolean isProviderInScope(Optional<Set<String>> allowedProviderNos, String targetProviderNo) {
        if (allowedProviderNos == null || allowedProviderNos.isEmpty()) {
            return true;
        }
        if (targetProviderNo == null || targetProviderNo.isBlank()) {
            return false;
        }
        return allowedProviderNos.get().contains(targetProviderNo.trim());
    }

    private static Set<String> extractProviderIds(List<ProviderData> providers) {
        if (providers == null || providers.isEmpty()) {
            return Set.of();
        }
        Set<String> ids = new LinkedHashSet<>();
        for (ProviderData provider : providers) {
            if (provider != null && provider.getId() != null && !provider.getId().isBlank()) {
                ids.add(provider.getId().trim());
            }
        }
        return ids;
    }
}
