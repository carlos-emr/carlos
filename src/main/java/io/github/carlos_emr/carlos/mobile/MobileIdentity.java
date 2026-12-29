/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.utility.DtoFormatUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Resolve the exact login directly on every operation. No provider-level token or liveness cache. */
@Component
class MobileIdentity {
    private final SecurityDao logins;
    private final ProviderDao providers;
    private final MobileDao assignments;
    private final SecurityInfoManager policy;
    private final UserAdminTargetValidator siteScope;

    MobileIdentity(SecurityDao logins, ProviderDao providers, MobileDao assignments, SecurityInfoManager policy,
                   UserAdminTargetValidator siteScope) {
        this.logins = logins;
        this.providers = providers;
        this.assignments = assignments;
        this.policy = policy;
        this.siteScope = siteScope;
    }

    record Resolved(LoggedInInfo actor, String facilityLabel) {
        @Override
        public String toString() {
            return "Resolved[protected]";
        }
    }

    Resolved resolve(MobileDao.Device device, String ip) {
        var login = logins.find(device.login());
        if (!AccountLivenessResolver.isSecurityLive(login) || !device.provider().equals(login.getProviderNo())
                || !MfaManager.isOscarMfaEnabled() || !login.isUsingMfa() || login.isMfaRegistrationNeeded()) {
            throw new MobileError(401, "invalid_token");
        }
        var provider = providers.getProvider(device.provider());
        String facility = assignments.assignedFacility(device.provider(), device.facility());
        if (provider == null || !"1".equals(provider.getStatus()) || facility == null) {
            throw new MobileError(401, "invalid_token");
        }
        var info = new LoggedInInfo();
        info.setLoggedInSecurity(login);
        info.setLoggedInProvider(provider);
        info.setIp(ip);
        return new Resolved(info, facilityLabel(facility));
    }

    /** Compare the signed-in staff account. The device assignment is verified separately on each read. */
    static boolean matches(MobileDao.Device device, LoggedInInfo staff) {
        return staff != null && staff.getLoggedInSecurity() != null
                && staff.getLoggedInSecurity().getId().equals(device.login())
                && device.provider().equals(staff.getLoggedInProviderNo());
    }

    /**
     * Narrows the requested scopes to those the live account may hold. {@code profile.read}
     * needs no CARLOS privilege beyond the live login that {@link #resolve} has already checked;
     * a scope that depends on staff rights is decided here, against {@code actor}.
     */
    Set<String> allowed(LoggedInInfo actor, Set<String> requested) {
        return requested.contains("profile.read") ? Set.of("profile.read") : Set.of();
    }

    /**
     * Requires an unrestricted administrator. The mobile registration and its device list cover
     * the whole installation and carry no site, so an administrator whom multisite access privacy
     * confines to their own sites is refused here rather than shown, or allowed to change, the
     * logins and devices of every other site.
     */
    void admin(LoggedInInfo actor, String right) {
        if (actor == null || actor.getLoggedInSecurity() == null
                || !policy.hasPrivilegeOrThrow(actor, "_admin", right, null)
                || siteScope.isSiteScoped(actor)) {
            throw new MobileError(403, "forbidden");
        }
    }

    boolean canAdminWrite(LoggedInInfo actor) {
        return actor != null && actor.getLoggedInSecurity() != null
                && policy.hasPrivilegeOrThrow(actor, "_admin", "w", null)
                && !siteScope.isSiteScoped(actor);
    }

    /** A partial name is usable for confirmation. Blank components cannot identify a clinician. */
    static String displayName(LoggedInInfo staff) {
        var provider = staff == null ? null : staff.getLoggedInProvider();
        return provider == null ? null : DtoFormatUtils.formatName(provider.getLastName(), provider.getFirstName(), null);
    }

    /** Returns a trimmed non-blank facility label, or {@code null} when misconfigured. */
    static String facilityLabel(String name) {
        return name == null || name.isBlank() ? null : name.strip();
    }
}
