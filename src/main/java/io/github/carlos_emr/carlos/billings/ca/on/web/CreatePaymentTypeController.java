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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Creates a new {@link BillingPaymentType} from the {@code paymentType} request
 * parameter. Returns an {@code application/json} response with
 * {@code {ret: 0}} on success or {@code {ret: 1, reason: ...}} on conflict /
 * persistence failure. Returns {@code null} from execute() so Struts skips
 * result rendering — the JSON body is already on the wire.
 *
 * <p>Split out of the legacy {@code PaymentTypeController#createType} multi-method
 * dispatcher so each URL has a single responsibility.</p>
 *
 * @since 2026-04-27
 */
@PageController
public class CreatePaymentTypeController extends PageSupport {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final SecurityInfoManager securityInfoManager;
    private final BillingPaymentTypeDao billingPaymentTypeDao;

    public CreatePaymentTypeController(SecurityInfoManager securityInfoManager,
                                    BillingPaymentTypeDao billingPaymentTypeDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingPaymentTypeDao = billingPaymentTypeDao;
    }

    @RequestMapping(path = "/billing/CA/ON/createPaymentType", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String paymentType = request.getParameter("paymentType");
        if (paymentType == null || paymentType.isEmpty()) {
            return null;
        }

        Map<String, String> ret = new HashMap<>();
        try {
            BillingPaymentType existing = billingPaymentTypeDao.getPaymentTypeByName(paymentType);
            if (existing != null) {
                ret.put("ret", "1");
                ret.put("reason", "Payment type: " + paymentType + " already exists!");
            } else {
                BillingPaymentType created = new BillingPaymentType();
                created.setPaymentType(paymentType);
                billingPaymentTypeDao.persist(created);
                ret.put("ret", "0");
            }
        } catch (Exception e) {
            // Log the full failure with stack trace for ops; the JSON
            // response keeps a generic message so we don't echo PHI or
            // raw exception internals back to the JS client.
            MiscUtils.getLogger().error("Failed to create payment type {}",
                    LogSafe.sanitize(paymentType), e);
            ret.put("ret", "1");
            ret.put("reason", "Failed to create payment type; see server logs.");
        }

        writeJsonResponse(response, ret);
        return null;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private static void writeJsonResponse(HttpServletResponse response, Map<String, String> body) {
        try {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss, java.servlets.security.servletresponse-writer-xss-deepsemgrep.servletresponse-writer-xss-deepsemgrep -- JSON API response with application/json content-type
            response.getWriter().write(objectMapper.valueToTree(body).toString());
        } catch (IOException e) {
            MiscUtils.getLogger().error("Failed to write JSON response", e);
        }
    }
}
