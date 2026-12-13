/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.utility.DtoFormatUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

/** Resolve the exact login directly on every operation. No provider-level token or liveness cache. */
@Component
class MobileIdentity {
    private final SecurityDao logins;
    private final ProviderDao providers;
    private final FacilityDao facilities;
    private final SecurityInfoManager policy;

    MobileIdentity(SecurityDao logins, ProviderDao providers, FacilityDao facilities, SecurityInfoManager policy) {
        this.logins = logins;
        this.providers = providers;
        this.facilities = facilities;
        this.policy = policy;
    }

    LoggedInInfo resolve(MobileDao.Device device, String ip) {
        var login = logins.find(device.login());
        if (!AccountLivenessResolver.isSecurityLive(login) || !device.provider().equals(login.getProviderNo())
                || !MfaManager.isOscarMfaEnabled() || !login.isUsingMfa() || login.isMfaRegistrationNeeded()) {
            throw new MobileError(401, "invalid_token");
        }
        var provider = providers.getProvider(device.provider());
        var facility = facilities.find(device.facility());
        if (provider == null || !"1".equals(provider.getStatus()) || facility == null || facility.isDisabled()
                || !providers.getFacilityIds(device.provider()).contains(device.facility())) {
            throw new MobileError(401, "invalid_token");
        }
        var info = new LoggedInInfo();
        info.setLoggedInSecurity(login);
        info.setLoggedInProvider(provider);
        info.setCurrentFacility(facility);
        info.setIp(ip);
        return info;
    }

    static boolean matches(MobileDao.Device device, LoggedInInfo staff) {
        return staff != null && staff.getLoggedInSecurity() != null && staff.getCurrentFacility() != null
                && staff.getLoggedInSecurity().getId().equals(device.login())
                && staff.getCurrentFacility().getId().equals(device.facility())
                && device.provider().equals(staff.getLoggedInProviderNo());
    }

    Set<String> allowed(LoggedInInfo actor, Set<String> requested) {
        var granted = new LinkedHashSet<String>();
        if (requested.contains("profile.read")) granted.add("profile.read");
        if (requested.contains("schedule.read") && policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)) {
            granted.add("schedule.read");
            if (requested.contains("patient.basic.read") && policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null)) {
                granted.add("patient.basic.read");
                if (requested.contains("appointment.history.read")) granted.add("appointment.history.read");
            }
        }
        return Set.copyOf(granted);
    }

    void admin(LoggedInInfo actor, String right) {
        if (actor == null || actor.getLoggedInSecurity() == null
                || !policy.hasPrivilegeOrThrow(actor, "_admin", right, null)) {
            throw new MobileError(403, "forbidden");
        }
    }

    boolean canAdminWrite(LoggedInInfo actor) {
        return actor != null && actor.getLoggedInSecurity() != null
                && policy.hasPrivilegeOrThrow(actor, "_admin", "w", null);
    }

    /** A partial name is usable for confirmation. Blank components cannot identify a clinician. */
    static String displayName(LoggedInInfo staff) {
        var provider = staff == null ? null : staff.getLoggedInProvider();
        return provider == null ? null : DtoFormatUtils.formatName(provider.getLastName(), provider.getFirstName(), null);
    }

    /** Returns a trimmed non-blank facility label, or {@code null} when misconfigured. */
    static String facilityLabel(LoggedInInfo staff) {
        var facility = staff == null ? null : staff.getCurrentFacility();
        String name = facility == null ? null : facility.getName();
        return name == null || name.isBlank() ? null : name.strip();
    }
}
