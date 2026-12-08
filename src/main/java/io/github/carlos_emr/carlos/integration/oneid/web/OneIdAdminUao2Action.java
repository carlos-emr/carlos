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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.time.Instant;
import java.util.Optional;

/**
 * Struts 2 action for managing local Under Authority Of (UAO) assignments
 * ({@code GET|POST /admin/oneId/uao}) gated by {@code _admin.oneid.config} ({@code r} for GET,
 * {@code w} for POST) (§6.4 / §8.1).
 *
 * @since 2026-12-05
 */
public class OneIdAdminUao2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdUaoAuthorityDao uaoAuthorityDao;
    private final transient OneIdSecurityAuditService auditService;
    private final transient OneIdBrowserGrantDao browserGrantDao;
    private final transient OneIdTokenCleanupQueueDao cleanupQueueDao;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminUao2Action() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminUao2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService) {
        this(availability, securityInfoManager, runtimeLoader, uaoAuthorityDao, auditService, null, null);
    }

    /** Full constructor including grant &amp; cleanup DAOs for deactivation revocation testing. */
    public OneIdAdminUao2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdSecurityAuditService auditService,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.uaoAuthorityDao = uaoAuthorityDao;
        this.auditService = auditService;
        this.browserGrantDao = browserGrantDao;
        this.cleanupQueueDao = cleanupQueueDao;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();
        boolean isGet = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        boolean isPost = "POST".equalsIgnoreCase(method);

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo info = requirePrivilege(sim, req, OneIdPrivileges.ADMIN_CONFIG, isPost ? "w" : "r");

        applySensitiveHeaders(resp);

        if (!isGet && !isPost) {
            resp.setHeader("Allow", "GET, HEAD, POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (isGet && (req.getParameter("operation") != null || req.getParameter("uaoUpi") != null)) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdUaoAuthorityDao dao = resolveBean(uaoAuthorityDao, OneIdUaoAuthorityDao.class);
        OneIdProfileRuntimeLoader loader = resolveBean(runtimeLoader, OneIdProfileRuntimeLoader.class);
        String deploymentId = loader.getTrustRoots().getDeploymentId();
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(deploymentId);
        Integer actorSecNo = info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null;

        if (isPost) {
            String op = req.getParameter("operation");
            String providerNo = trimToNull(req.getParameter("providerNo"));
            String uaoUpi = trimToNull(req.getParameter("uaoUpi"));
            String friendlyName = trimToNull(req.getParameter("friendlyName"));
            boolean defaultAuth = "true".equalsIgnoreCase(req.getParameter("defaultAuthority"));
            boolean active = !"false".equalsIgnoreCase(req.getParameter("active"));

            if (providerNo == null || uaoUpi == null || ("save".equals(op) && friendlyName == null)) {
                req.setAttribute("oneIdUaoError", "Provider number, UAO UPI, and friendly name are required.");
            } else {
                byte[] upiBytes = OneIdExactBytes.toUtf8Bytes(uaoUpi);
                Optional<OneIdUaoAuthority> existingOpt = dao.findByProviderNoAndUaoUpi(providerNo, upiBytes);
                Instant now = Instant.now();
                boolean deactivated = false;
                if ("deactivate".equals(op) && existingOpt.isPresent()) {
                    OneIdUaoAuthority row = existingOpt.get();
                    row.setActive(false);
                    row.setUpdatedBySecurityNo(actorSecNo);
                    row.setUpdatedAt(now);
                    dao.merge(row);
                    deactivated = true;
                } else if (existingOpt.isPresent()) {
                    OneIdUaoAuthority row = existingOpt.get();
                    boolean wasActive = row.isActive();
                    row.setFriendlyName(friendlyName);
                    row.setDefaultAuthority(defaultAuth);
                    row.setActive(active);
                    row.setUpdatedBySecurityNo(actorSecNo);
                    row.setUpdatedAt(now);
                    dao.merge(row);
                    deactivated = wasActive && !active;
                } else {
                    OneIdUaoAuthority row = new OneIdUaoAuthority();
                    row.setProviderNo(providerNo);
                    row.setUaoUpiExact(upiBytes);
                    row.setFriendlyName(friendlyName);
                    row.setDefaultAuthority(defaultAuth);
                    row.setActive(active);
                    row.setUpdatedBySecurityNo(actorSecNo);
                    row.setUpdatedAt(now);
                    dao.persist(row);
                }
                if (deactivated) {
                    OneIdBrowserGrantDao gDao = resolveOptionalBean(browserGrantDao, OneIdBrowserGrantDao.class);
                    if (gDao != null) {
                        gDao.revokeByDeploymentAndUao(deployBytes, uaoUpi, now);
                    }
                    OneIdTokenCleanupQueueDao qDao =
                            resolveOptionalBean(cleanupQueueDao, OneIdTokenCleanupQueueDao.class);
                    if (qDao != null) {
                        qDao.transitionHeldToPendingByDeployment(deployBytes, now);
                    }
                }
                OneIdSecurityAuditService aud = resolveBean(auditService, OneIdSecurityAuditService.class);
                String ref = aud.record(deploymentId, "ONEID_UAO_UPDATED", "SUCCESS",
                        op != null ? op : "save", actorSecNo, null, null, req.getRemoteAddr(), null,
                        "updated local UAO authority");
                req.setAttribute("oneIdUaoSuccess", Boolean.TRUE);
                req.setAttribute("oneIdSupportRef", ref);
            }
        }

        req.setAttribute("oneIdUaoList", dao.findAllOrdered());
        return SUCCESS;
    }

    private static <T> T resolveOptionalBean(T explicit, Class<T> type) {
        if (explicit != null) {
            return explicit;
        }
        if (SpringUtils.getBeanFactory() == null) {
            return null;
        }
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String trimToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}
