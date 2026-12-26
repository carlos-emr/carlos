/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.AbstractInterceptor;

/**
 * Tells ONE ID and SMART-on-FHIR that a provider's record or roles changed once the page that
 * writes the change has run.
 *
 * <p>{@code admin/ProviderUpdate} and {@code admin/ProviderRole} are gates: their actions check the
 * request, and their result pages ({@code providerupdate.jsp}, {@code providerRole.jsp}) write the
 * provider and role rows. When the actions revoked ONE ID grants themselves, the revocation ran
 * before that write, so a ONE ID sign-in that finished in between kept a grant issued against the
 * record as it stood before the edit. The actions now only {@linkplain #schedule schedule} the
 * notice, and this interceptor sends it after {@link ActionInvocation#invoke()} returns: Struts runs
 * the result inside that call, so the page has written by then.</p>
 *
 * <p>The notice is sent even when the page failed part way, because a write may already have
 * committed; revoking grants for an edit that did not finish only asks the provider to sign in
 * again. A page that refuses the change before writing anything {@linkplain #withdraw withdraws}
 * it instead, so a refused edit does not end the provider's sign-ins. A failure to send it cannot
 * change a page that has already been written, so it is logged by exception class name (never the
 * message, which may carry the provider number) and the request goes on, as
 * {@code providerupdate.jsp} does for its own access revocation.</p>
 *
 * <p>The interceptor must sit innermost on the action, after {@code carlosDefaultStack}, so that
 * the stack's refusals (method, CSRF, fetch metadata) never reach the action and nothing is ever
 * scheduled for them. {@code OneIdProviderChangeInterceptorUnitTest} pins the mapping.</p>
 *
 * @since 2026-12-10
 */
public final class OneIdProviderChangeInterceptor extends AbstractInterceptor {

    private static final long serialVersionUID = 1L;

    private static final Logger LOG = MiscUtils.getLogger();

    /** Request attribute holding the change an action scheduled; it lives only for this request. */
    static final String PENDING_ATTRIBUTE = OneIdProviderChangeInterceptor.class.getName() + ".pending";

    /** The Spring bean name of the ONE ID lifecycle service, present only where ONE ID is wired. */
    static final String LIFECYCLE_BEAN = "oneIdLifecycleInvalidationService";

    /** The Spring bean name of the province-independent SMART grant revocation collaborator. */
    static final String SMART_REVOCATION_BEAN = "smartGrantRevocationCollaborator";

    /**
     * A provider change waiting for its page to run. The actor and address are taken when the
     * action schedules it, because the page may end the administrator's own session.
     */
    record PendingChange(String providerNo, String actorProviderNo, String remoteIp) {
    }

    private final transient Supplier<OneIdLifecycleInvalidationService> lifecycleLookup;
    private final transient Supplier<SmartGrantRevocationCollaborator> smartRevocationLookup;

    /**
     * Creates the interceptor Struts builds from {@code struts-admin.xml}; the lifecycle services
     * are looked up when a change is sent, so deployments without them wired send nothing.
     */
    public OneIdProviderChangeInterceptor() {
        this(OneIdProviderChangeInterceptor::lookupLifecycleService,
                OneIdProviderChangeInterceptor::lookupSmartRevocationCollaborator);
    }

    /**
     * Creates the interceptor with an explicit ONE ID lifecycle lookup, for tests.
     *
     * @param lifecycleLookup Supplier the ONE ID lifecycle service, or {@code null} when ONE ID is off
     */
    OneIdProviderChangeInterceptor(Supplier<OneIdLifecycleInvalidationService> lifecycleLookup) {
        this(lifecycleLookup, OneIdProviderChangeInterceptor::lookupSmartRevocationCollaborator);
    }

    /**
     * Creates the interceptor with explicit ONE ID and SMART revocation lookups, for tests.
     *
     * @param lifecycleLookup       Supplier the ONE ID lifecycle service, or {@code null} when ONE ID is off
     * @param smartRevocationLookup Supplier the SMART revocation collaborator, or {@code null} when absent
     */
    OneIdProviderChangeInterceptor(
            Supplier<OneIdLifecycleInvalidationService> lifecycleLookup,
            Supplier<SmartGrantRevocationCollaborator> smartRevocationLookup) {
        this.lifecycleLookup = lifecycleLookup;
        this.smartRevocationLookup = smartRevocationLookup;
    }

    /**
     * Asks for ONE ID and SMART-on-FHIR to be told about a change to {@code providerNo} after this
     * request's page runs. Call it only once the request has passed every check; a blank provider
     * number schedules nothing.
     *
     * @param request      HttpServletRequest the current request
     * @param loggedInInfo LoggedInInfo the administrator making the change, or {@code null}
     * @param providerNo   String the provider whose record or roles the page will change
     */
    public static void schedule(HttpServletRequest request, LoggedInInfo loggedInInfo, String providerNo) {
        if (request == null || providerNo == null || providerNo.isBlank()) {
            return;
        }
        request.setAttribute(PENDING_ATTRIBUTE, new PendingChange(
                providerNo,
                loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null,
                request.getRemoteAddr()));
    }

    /**
     * Withdraws the change this request scheduled, so ONE ID and SMART are not told about it. A
     * result page calls this when it refuses the change and has written nothing, such as
     * {@code providerRole.jsp} refusing a role for an inactive provider. A page that has written
     * anything must leave the notice in place.
     *
     * @param request HttpServletRequest the current request
     */
    public static void withdraw(HttpServletRequest request) {
        if (request != null) {
            request.removeAttribute(PENDING_ATTRIBUTE);
        }
    }

    @Override
    public String intercept(ActionInvocation invocation) throws Exception {
        try {
            return invocation.invoke();
        } finally {
            sendPending(ServletActionContext.getRequest());
        }
    }

    /**
     * Sends the change this request scheduled, if any, and clears it so it is sent once.
     *
     * @param request HttpServletRequest the request that ran the action and its page
     */
    void sendPending(HttpServletRequest request) {
        if (request == null) {
            return;
        }
        Object pending = request.getAttribute(PENDING_ATTRIBUTE);
        request.removeAttribute(PENDING_ATTRIBUTE);
        if (!(pending instanceof PendingChange change)) {
            return;
        }
        try {
            SmartGrantRevocationCollaborator smartRevocation =
                    smartRevocationLookup != null ? smartRevocationLookup.get() : null;
            if (smartRevocation != null) {
                smartRevocation.revokeByProviderNo(change.providerNo(), "PROVIDER_OR_ROLE_CHANGED");
            }
        } catch (RuntimeException failure) {
            LOG.error("Provider change saved, but SMART grant revocation failed: {}", failure.getClass().getName());
        }
        try {
            OneIdLifecycleInvalidationService lifecycle =
                    lifecycleLookup != null ? lifecycleLookup.get() : null;
            if (lifecycle != null) {
                lifecycle.onProviderOrRoleChanged(change.providerNo(), change.actorProviderNo(), change.remoteIp());
            }
        } catch (RuntimeException failure) {
            LOG.error("Provider change saved, but ONE ID grant revocation failed: {}", failure.getClass().getName());
        }
    }

    /**
     * Looks up ONE ID's lifecycle service where ONE ID can run: an Ontario billing region with the
     * service wired. {@code ProviderPrivilege2Action} uses the same lookup.
     *
     * @return OneIdLifecycleInvalidationService the service, or {@code null} where ONE ID is off
     */
    static OneIdLifecycleInvalidationService lookupLifecycleService() {
        if (!new OneIdFeatureAvailability().isOntarioBillingRegion()
                || SpringUtils.getBeanFactory() == null
                || !SpringUtils.getBeanFactory().containsBean(LIFECYCLE_BEAN)) {
            return null;
        }
        return SpringUtils.getBean(OneIdLifecycleInvalidationService.class);
    }

    /**
     * Looks up the province-independent SMART grant revocation collaborator across all deployments.
     * {@code ProviderPrivilege2Action} uses the same lookup.
     *
     * @return SmartGrantRevocationCollaborator the collaborator, or {@code null} when absent
     */
    static SmartGrantRevocationCollaborator lookupSmartRevocationCollaborator() {
        if (SpringUtils.getBeanFactory() == null
                || !SpringUtils.getBeanFactory().containsBean(SMART_REVOCATION_BEAN)) {
            return null;
        }
        return SpringUtils.getBean(SmartGrantRevocationCollaborator.class);
    }
}
