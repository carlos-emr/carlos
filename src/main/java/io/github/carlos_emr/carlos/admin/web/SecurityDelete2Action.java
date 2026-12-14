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
package io.github.carlos_emr.carlos.admin.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Admin action for permanently deleting a security (user account) record.
 *
 * <p>Requires either {@code _admin w} or {@code _admin.userAdmin w} privilege, POST method,
 * and target-provider authorization via {@link UserAdminTargetValidator}. Performs a hard delete through {@link AccountAccessRevocationService#deleteLoginAndRevoke}, which
 * removes the login and its persisted grants in one transaction, and logs the action for the audit
 * trail.</p>
 *
 * @since 2026-04-05
 */
@Component(SecurityDelete2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class SecurityDelete2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME =
        "securityDelete2Action";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityDao securityDao;
    private final transient CarlosMethodSecurity methodSecurity;
    private final transient UserAdminTargetValidator targetValidator;
    private final transient AccountAccessRevocationService accountAccessRevocationService;

    /**
     * Creates the Spring-managed action.
     *
     * <p>This action uses constructor injection instead of the older
     * {@code SpringUtils} service-locator style. That keeps security and DAO
     * wiring explicit and easier to verify in tests.</p>
     *
     * @param securityDao SecurityDao DAO used to lock the login before its target scope is checked
     * @param methodSecurity CarlosMethodSecurity helper evaluating the shared admin write policy
     * @param targetValidator UserAdminTargetValidator target-scope and privilege-ceiling validator
     * @param accountAccessRevocationService AccountAccessRevocationService deletes the login with its
     *        persisted grants and ends its sessions after commit
     */
    @Autowired
    public SecurityDelete2Action(SecurityDao securityDao,
                                 CarlosMethodSecurity methodSecurity,
                                 UserAdminTargetValidator targetValidator,
                                 AccountAccessRevocationService accountAccessRevocationService) {
        this.securityDao = securityDao;
        this.methodSecurity = methodSecurity;
        this.targetValidator = targetValidator;
        this.accountAccessRevocationService = accountAccessRevocationService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            logger.warn("Rejected security delete request with method {} from {}",
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!methodSecurity.hasAdminWrite()) {
            throw new SecurityException("missing required sec object (_admin or _admin.userAdmin)");
        }

        String securityNoStr = request.getParameter("keyword");
        if (securityNoStr != null && !securityNoStr.isEmpty()) {
            executeDelete(request, loggedInInfo, securityNoStr);
        } else {
            request.setAttribute("msg", "No security identifier was provided.");
        }

        return SUCCESS;
    }

    /**
     * Parses the security ID, verifies target scope, deletes the login together with its persisted
     * grants, and sets a feedback message.
     *
     * <p>The row and its SOAP/OAuth grants are removed in one transaction
     * ({@link AccountAccessRevocationService#deleteLoginAndRevoke}), so a failed grant deletion
     * leaves the row in place and the administrator can retry the same delete. Browser sessions
     * end after that transaction commits.</p>
     *
     * @param loggedInInfo the current session context
     * @param securityNoStr the raw security-number parameter value
     */
    private void executeDelete(HttpServletRequest request, LoggedInInfo loggedInInfo, String securityNoStr) {
        final int securityNo;
        try {
            securityNo = Integer.parseInt(securityNoStr);
        } catch (NumberFormatException e) {
            request.setAttribute("msg", "Invalid security identifier.");
            return;
        }
        Security deleted;
        try {
            // The staff-administration lock, the target check and the delete share one transaction,
            // so the login cannot be re-pointed to another provider between the check and the delete.
            deleted = targetValidator.changeStaffLogin(loggedInInfo, () -> {
                Security entity = securityDao.findForUpdate(securityNo);
                if (entity == null) {
                    return null;
                }
                if (!targetValidator.mayAdministerProvider(loggedInInfo, entity.getProviderNo())) {
                    throw new SecurityException(UserAdminTargetValidator.OUT_OF_SCOPE);
                }
                // Archive ONE ID link history and revoke its grants BEFORE removing the security row,
                // so ON DELETE CASCADE cannot erase oneid_account_link prior to archival. Only a login
                // this administrator may delete reaches here, and the archival shares the delete's
                // transaction: if it fails, nothing is removed.
                archiveOneIdLink(request, loggedInInfo, securityNo);
                return accountAccessRevocationService.deleteLoginAndRevoke(
                        loggedInInfo, securityNo, request.getSession(false));
            });
        } catch (SecurityException denied) {
            throw denied;
        } catch (OneIdCleanupFailedException oneIdErr) {
            denyFederatedLogin(securityNo);
            logger.error("ONE ID lifecycle cleanup failed prior to security deletion; aborting deletion: {}",
                    oneIdErr.getCause().getClass().getSimpleName());
            request.setAttribute("msg", "Failed to delete security entry: ONE ID lifecycle cleanup did not complete.");
            return;
        } catch (RuntimeException e) {
            logger.error("Failed to delete security entry and revoke its access", e);
            request.setAttribute("msg", "Failed to delete security entry. Nothing was changed; try again.");
            return;
        }
        if (deleted == null) {
            request.setAttribute("msg", "Security entry not found.");
            return;
        }
        boolean auditFailed = false;
        try {
            LogAction.addLog(
                loggedInInfo.getLoggedInProviderNo(),
                LogConst.DELETE,
                LogConst.CON_SECURITY,
                securityNoStr,
                request.getRemoteAddr()
            );
        } catch (RuntimeException e) {
            auditFailed = true;
            logger.error("Audit log failed after security entry deletion", e);
        }
        if (auditFailed) {
            request.setAttribute("msg", "Security entry was deleted, but audit logging failed. Escalate for review.");
        } else {
            request.setAttribute("msg", "Security entry deleted for user: ".concat(deleted.getUserName()));
        }
    }

    /**
     * Severs the login's ONE ID account link and revokes its federated grants on Ontario
     * deployments where the lifecycle service is wired.
     *
     * @throws OneIdCleanupFailedException when the ONE ID cleanup fails; the deletion must not go ahead
     */
    private static void archiveOneIdLink(HttpServletRequest request, LoggedInInfo loggedInInfo, int securityNo) {
        try {
            if (new io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability().isOntarioBillingRegion()
                    && io.github.carlos_emr.carlos.utility.SpringUtils.getBeanFactory() != null
                    && io.github.carlos_emr.carlos.utility.SpringUtils.getBeanFactory().containsBean("oneIdLifecycleInvalidationService")) {
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                        io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.class)
                        .onSecurityDeleted(securityNo, loggedInInfo.getLoggedInProviderNo(), request.getRemoteAddr());
            }
        } catch (RuntimeException oneIdErr) {
            throw new OneIdCleanupFailedException(oneIdErr);
        }
    }

    /** Latches the login's federated grants on this node when ONE ID cleanup could not finish. */
    private static void denyFederatedLogin(int securityNo) {
        if (io.github.carlos_emr.carlos.utility.SpringUtils.getBeanFactory() != null
                && io.github.carlos_emr.carlos.utility.SpringUtils.getBeanFactory().containsBean("oneIdFederatedDenyLatch")) {
            io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch.class)
                    .denySecurityNo(securityNo, true);
        }
    }

    /** Marks a ONE ID cleanup failure so the delete transaction rolls back with its own message. */
    private static final class OneIdCleanupFailedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        OneIdCleanupFailedException(RuntimeException cause) {
            super(cause);
        }
    }
}
