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
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Tells ONE ID and SMART-on-FHIR that the record, the roles or the privileges of a provider were changed, so that the grants of
 * these people are checked again. ONE ID takes part only in an Ontario billing region that has the lifecycle service.
 *
 * <p>To be called after the change is stored: a sign-in that finished between the notice and the change would keep a grant made
 * for the record as it was before. A failure here must not turn a stored change into an error page, and one failure must not
 * keep the notice from the others.
 */
@Service
public class PrivilegeChangeNotificationService {

    private static final Logger LOG = MiscUtils.getLogger();

    private final OneIdFeatureAvailability oneId;
    private final ObjectProvider<OneIdLifecycleInvalidationService> lifecycle;
    private final ObjectProvider<SmartGrantRevocationCollaborator> smart;
    private final SecUserRoleDao roles;

    /** @param lifecycle asked for only when a change was made where ONE ID is in use */
    public PrivilegeChangeNotificationService(OneIdFeatureAvailability oneId,
            ObjectProvider<OneIdLifecycleInvalidationService> lifecycle, ObjectProvider<SmartGrantRevocationCollaborator> smart,
            SecUserRoleDao roles) {
        this.oneId = oneId;
        this.lifecycle = lifecycle;
        this.smart = smart;
        this.roles = roles;
    }

    /** The record or the roles of one provider were changed. */
    public void providerChanged(String providerNo, LoggedInInfo actor, String ip) {
        try {
            SmartGrantRevocationCollaborator grants = smart.getIfAvailable();
            if (grants != null) {
                grants.revokeByProviderNo(providerNo, "PROVIDER_OR_ROLE_CHANGED");
            }
        } catch (RuntimeException failure) {
            LOG.error("Provider change saved, but SMART grant revocation failed: {}", LogSafe.exceptionTrace(failure));
        }
        OneIdLifecycleInvalidationService service = lifecycleService();
        if (service != null) {
            tell(service, providerNo, actor, ip);
        }
    }

    /**
     * The privileges of a provider or of a role were changed.
     *
     * @param roleUserGroup the owner of the privilege row: the number of a provider or the name of a role. Both readings are
     *                      sent; a value that names no linked provider changes nothing in ONE ID
     */
    public void privilegesChanged(String roleUserGroup, LoggedInInfo actor, String ip) {
        String owner = StringUtils.trimToNull(roleUserGroup);
        if (owner == null || com.google.common.base.Ascii.equalsIgnoreCase(OscarRoleObjectPrivilege.EVERYONE, owner)) {
            return;
        }
        OneIdLifecycleInvalidationService service = lifecycleService();
        if (service != null) {
            affectedProviders(owner).forEach(providerNo -> tell(service, providerNo, actor, ip));
        }
    }

    /** ONE ID's own service, or {@code null} where ONE ID is not in use. */
    private OneIdLifecycleInvalidationService lifecycleService() {
        try {
            return oneId.isOntarioBillingRegion() ? lifecycle.getIfAvailable() : null;
        } catch (RuntimeException failure) {
            LOG.error("Change saved, but the ONE ID lifecycle service could not be found: {}", LogSafe.exceptionTrace(failure));
            return null;
        }
    }

    private static void tell(OneIdLifecycleInvalidationService service, String providerNo, LoggedInInfo actor, String ip) {
        try {
            service.onProviderOrRoleChanged(providerNo, actor.getLoggedInProviderNo(), ip);
        } catch (RuntimeException failure) {
            LOG.error("Change saved, but ONE ID grant revocation failed for one provider: {}", LogSafe.exceptionTrace(failure));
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
