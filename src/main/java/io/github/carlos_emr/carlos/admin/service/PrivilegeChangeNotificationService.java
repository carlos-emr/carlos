/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import java.util.LinkedHashSet;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Tells ONE ID that the privileges of a provider or of a role were changed, so that the ONE ID grants of these people are
 * checked again. Only an Ontario billing region that has the lifecycle service takes part.
 */
@Service
public class PrivilegeChangeNotificationService {

    private static final Logger LOG = MiscUtils.getLogger();

    private final OneIdFeatureAvailability oneId;
    private final ObjectProvider<OneIdLifecycleInvalidationService> lifecycle;
    private final SecUserRoleDao roles;

    /** @param lifecycle asked for only when a change was made where ONE ID is in use */
    public PrivilegeChangeNotificationService(OneIdFeatureAvailability oneId,
            ObjectProvider<OneIdLifecycleInvalidationService> lifecycle, SecUserRoleDao roles) {
        this.oneId = oneId;
        this.lifecycle = lifecycle;
        this.roles = roles;
    }

    /**
     * To be called after the change is stored. A failure here must not turn a stored change into an error page, and one
     * failure must not keep the notice from the other providers.
     *
     * @param roleUserGroup the owner of the privilege row: the number of a provider or the name of a role. Both readings are
     *                      sent; a value that names no linked provider changes nothing in ONE ID
     */
    public void privilegesChanged(String roleUserGroup, LoggedInInfo actor, String ip) {
        String owner = StringUtils.trimToNull(roleUserGroup);
        if (owner == null || com.google.common.base.Ascii.equalsIgnoreCase(OscarRoleObjectPrivilege.EVERYONE, owner)) {
            return;
        }
        OneIdLifecycleInvalidationService service;
        try {
            service = oneId.isOntarioBillingRegion() ? lifecycle.getIfAvailable() : null;
        } catch (RuntimeException failure) {
            LOG.error("Privilege change saved, but the ONE ID lifecycle service could not be found: {}",
                    LogSafe.exceptionTrace(failure));
            return;
        }
        if (service == null) {
            return;
        }
        for (String providerNo : affectedProviders(owner)) {
            try {
                service.onProviderOrRoleChanged(providerNo, actor.getLoggedInProviderNo(), ip);
            } catch (RuntimeException failure) {
                LOG.error("Privilege change saved, but ONE ID grant revocation failed for one provider: {}",
                        LogSafe.exceptionTrace(failure));
            }
        }
    }

    private Set<String> affectedProviders(String owner) {
        Set<String> providers = new LinkedHashSet<>();
        providers.add(owner);
        try {
            for (SecUserRole holder : roles.getSecUserRolesByRoleName(owner)) {
                String providerNo = holder != null && holder.getActive()
                        ? StringUtils.trimToNull(holder.getProviderNo()) : null;
                if (providerNo != null) {
                    providers.add(providerNo);
                }
            }
        } catch (RuntimeException failure) {
            // The owner itself is still told.
            LOG.error("Privilege change saved, but the providers holding its role could not be read for ONE ID: {}",
                    LogSafe.exceptionTrace(failure));
        }
        return providers;
    }
}
