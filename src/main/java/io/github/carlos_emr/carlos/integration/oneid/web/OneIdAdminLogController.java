/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdGatewayTransactionLogDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The two logs of ONE ID, which only show: the security audit with the counters of what waits, and the calls through
 * the ONE Access gateway. Newest first; neither holds a secret.
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
@RequiresPrivilege(OneIdPrivileges.ADMIN_AUDIT)
public class OneIdAdminLogController {

    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdSecurityAuditDao> events;
    private final ObjectProvider<OneIdGatewayTransactionLogDao> calls;
    private final ObjectProvider<OneIdTokenCleanupQueueDao> revocations;
    private final ObjectProvider<OneIdNotificationOutboxDao> notices;
    private final ObjectProvider<OneIdFederatedDenyLatch> denyLatch;
    private final ObjectProvider<OneIdAccountNameResolver> accountNames;

    public OneIdAdminLogController(ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdSecurityAuditDao> events, ObjectProvider<OneIdGatewayTransactionLogDao> calls,
            ObjectProvider<OneIdTokenCleanupQueueDao> revocations, ObjectProvider<OneIdNotificationOutboxDao> notices,
            ObjectProvider<OneIdFederatedDenyLatch> denyLatch, ObjectProvider<OneIdAccountNameResolver> accountNames) {
        this.profiles = profiles;
        this.events = events;
        this.calls = calls;
        this.revocations = revocations;
        this.notices = notices;
        this.denyLatch = denyLatch;
        this.accountNames = accountNames;
    }

    /** @param securityNo the login name or the number of an account */
    @GetMapping("/admin/oneId/audit")
    public String audit(@RequestParam(required = false) String securityNo,
            @RequestParam(required = false) String eventType, @RequestParam(required = false) String supportRef,
            @RequestParam(required = false) String page, Model model, HttpServletResponse response) {
        OneIdWebReplies.applySensitiveHeaders(response);
        byte[] deployment = deployment();
        OneIdAccountNameResolver names = accountNames.getObject();
        String account = StringUtils.trimToNull(securityNo);
        Integer accountNo = account == null ? null : names.findSecurityNo(account).orElse(null);
        int pageNumber = OneIdLogPaging.pageNumber(page);
        List<OneIdSecurityAudit> rows = List.of();
        long total = 0;
        if (account != null && accountNo == null) {
            // Searching without the filter would show the events of every account instead.
            model.addAttribute("oneIdAuditAccountUnknown", true);
        } else {
            String type = StringUtils.trimToNull(eventType);
            String ref = StringUtils.trimToNull(supportRef);
            rows = events.getObject().findFiltered(deployment, accountNo, type, ref,
                    OneIdLogPaging.offset(pageNumber), OneIdLogPaging.PAGE_SIZE);
            total = events.getObject().countFiltered(deployment, accountNo, type, ref);
        }
        model.addAttribute("oneIdAuditRows", rows);
        model.addAttribute("oneIdAccountNames", names.describe(
                rows.stream().flatMap(row -> Stream.of(row.getSecurityNo(), row.getActorSecurityNo())).toList()));
        model.addAttribute("oneIdAuditTotal", total);
        model.addAttribute("oneIdAuditPage", pageNumber);
        model.addAttribute("oneIdAuditTotalPages", OneIdLogPaging.pages(total));
        model.addAttribute("oneIdPendingRevocations", revocations.getObject().countPendingRevocations(deployment));
        model.addAttribute("oneIdExhaustedNotifications", notices.getObject()
                .countByDeploymentAndStatus(deployment, OneIdNotificationOutboxService.STATUS_EXHAUSTED));
        model.addAttribute("oneIdPendingLatchCount", denyLatch.getObject().pendingReconciliationCount());
        return "admin/oneid/audit";
    }

    /** Searches nothing when a filter cannot be read: see {@link OneIdGatewayLogSearch}. */
    @GetMapping("/admin/oneId/gatewayLog")
    public String gatewayLog(@ModelAttribute OneIdGatewayLogFilterForm typed, Model model,
            HttpServletResponse response) {
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdGatewayLogSearch search = OneIdGatewayLogSearch.of(typed, LocalDate.now(ZoneOffset.UTC));
        List<OneIdGatewayTransactionLog> rows = List.of();
        long total = 0;
        if (!search.refused()) {
            byte[] deployment = deployment();
            rows = calls.getObject().findFiltered(deployment, search.providerNo(), search.demographicNo(),
                    search.serviceCode(), search.outcomeCategory(), search.ref(), search.start(), search.end(),
                    OneIdLogPaging.offset(search.page()), OneIdLogPaging.PAGE_SIZE);
            total = calls.getObject().countFiltered(deployment, search.providerNo(), search.demographicNo(),
                    search.serviceCode(), search.outcomeCategory(), search.ref(), search.start(), search.end());
            model.addAttribute("oneIdFromDate", Objects.toString(search.from(), ""));
            model.addAttribute("oneIdToDate", Objects.toString(search.to(), ""));
        }
        model.addAttribute("oneIdGatewayFilterErrors", search.errors());
        model.addAttribute("oneIdGatewayRows", rows);
        model.addAttribute("oneIdGatewayTotal", total);
        model.addAttribute("oneIdGatewayPage", search.refused() ? 1 : search.page());
        model.addAttribute("oneIdGatewayTotalPages", OneIdLogPaging.pages(total));
        return "admin/oneid/gatewayLog";
    }

    private byte[] deployment() {
        return OneIdExactBytes.toUtf8Bytes(profiles.getObject().getTrustRoots().getDeploymentId());
    }
}
