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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeSearchAjaxViewModel;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * AJAX endpoint for jQuery-UI Autocomplete on ICD-9 diagnostic codes.
 * Replaces the former {@code billingDigSearchAjax.jsp} controller-in-a-JSP.
 *
 * <p>Reads the {@code term} request parameter, builds a
 * {@link BillingDiagCodeSearchAjaxViewModel} via
 * {@link BillingDiagCodeViewModelAssembler#assembleAjax}, and writes the JSON
 * array body directly using a Jackson {@link ArrayNode}. Each suggestion
 * is rendered as
 * {@code {"value": "...", "label": "...", "code": "...", "description": "..."}}.</p>
 *
 * @since 2026-04-26
 */
@PageController
public class ViewBillingDiagSearchAjaxController extends PageSupport {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();

    private final BillingDiagCodeViewModelAssembler assembler;

    public ViewBillingDiagSearchAjaxController(BillingDiagCodeViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @GetOrPostMapping("/billing/CA/ON/ViewBillingDigSearchAjax")
    @RequiresPrivilege("_billing")
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        BillingDiagCodeSearchAjaxViewModel model = assembler.assembleAjax(request.getParameter("term"));

        ArrayNode array = JSON_MAPPER.createArrayNode();
        for (BillingDiagCodeSearchAjaxViewModel.Suggestion s : model.getSuggestions()) {
            ObjectNode node = JSON_MAPPER.createObjectNode();
            node.put("value", s.value());
            node.put("label", s.label());
            node.put("code", s.code());
            node.put("description", s.description());
            array.add(node);
        }

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().print(array.toString());
        } catch (IOException e) {
            MiscUtils.getLogger().warn("Failed to write dx code search response", e);
        }
        return NONE;
    }
}
