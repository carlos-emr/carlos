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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosClinicKeyAdminService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Administration &gt; myCarlos clinic key ({@code /admin/mycarlosClinicKey}).
 *
 * <p>GET shows the clinic's myCarlos signing key and its key inventory ({@code _admin} read). POST with
 * {@code method=addFirstKey} gives a clinic with no inventory its first key, the current PDF-signing key
 * ({@code _admin} write), then redirects back to the page with the outcome, so a reload never posts again. Any other
 * method, or {@code method=addFirstKey} without POST, is refused before anything is read.
 *
 * <p>The privilege checks are in {@link PortalMyCarlosClinicKeyAdminService}, which every branch calls before it reads
 * or writes anything.
 */
public class PortalMyCarlosClinicKey2Action extends ActionSupport {
    static final String ADD_FIRST_KEY = "addFirstKey";
    static final String ROUTE = "/admin/mycarlosClinicKey";

    /** Outcomes the page may be redirected back with; anything else in {@code result} is ignored. */
    private static final Set<String> RESULTS = Set.of("added", "already_listed", "changed", "statement_required",
            "no_clinic_id", "no_signing_key");

    private final Supplier<PortalMyCarlosClinicKeyAdminService> service;

    public PortalMyCarlosClinicKey2Action() {
        this(() -> SpringUtils.getBean(PortalMyCarlosClinicKeyAdminService.class));
    }

    PortalMyCarlosClinicKey2Action(Supplier<PortalMyCarlosClinicKeyAdminService> service) {
        this.service = Objects.requireNonNull(service);
    }

    // UNVALIDATED_REDIRECT: the redirect goes to this action's own fixed route with an outcome enum name, never to a
    // URL from the request. IMPROPER_UNICODE: the Locale.ROOT lowercase is of that ASCII enum name, not a trust decision.
    @SuppressFBWarnings(value = {"UNVALIDATED_REDIRECT", "IMPROPER_UNICODE"}, justification = "redirect to this action's own fixed route with an ASCII outcome enum name, lowercased with Locale.ROOT; nothing from the request")
    @Override
    public String execute() throws IOException {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        String operation = request.getParameter("method");
        if (operation != null && !ADD_FIRST_KEY.equals(operation)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String allowed = operation == null ? "GET" : "POST";
        if (!allowed.equals(request.getMethod())) {
            response.setHeader("Allow", allowed);
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        var info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (operation != null) {
            var outcome = service.get().addFirstKey(info, generation(request.getParameter("expectedGeneration")),
                    "true".equals(request.getParameter("declaredComplete")));
            response.sendRedirect(request.getContextPath() + ROUTE + "?result="
                    + outcome.name().toLowerCase(Locale.ROOT));
            return NONE;
        }
        request.setAttribute("clinicKey", service.get().view(info));
        String result = request.getParameter("result");
        if (result != null && RESULTS.contains(result)) request.setAttribute("clinicKeyResult", result);
        return SUCCESS;
    }

    /** The generation the page showed; a missing or malformed value can never match a real one. */
    private static long generation(String value) {
        try {
            return value == null ? -1 : Long.parseLong(value);
        } catch (NumberFormatException malformed) {
            return -1;
        }
    }
}
