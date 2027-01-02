/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from manageBillingform_service.jspf.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import jakarta.validation.constraints.NotEmpty;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.commn.model.CtlBillingService;

/**
 * The billing form whose service codes are replaced. {@link BillingFormServiceCodeInput} reads the codes.
 *
 * @param typeid the id of the form
 * @param type   its name
 * @since 2026-12-31
 */
public record BillingFormServicesForm(@NotEmpty String typeid, String type) {

    public BillingFormServicesForm {
        type = Objects.toString(type, "");
    }

    /**
     * Checks the order of every nonblank service before replacing the stored rows.
     * The editor sends empty fields too, so a missing grid must never clear the form.
     *
     * @param request the submitted service grid
     * @return the active rows in group and slot order
     */
    public List<CtlBillingService> rows(HttpServletRequest request) {
        if (request.getParameter("group1_service0") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing service codes");
        }
        List<CtlBillingService> services = new ArrayList<>();
        List<String> wrongOrders = new ArrayList<>();
        for (BillingFormServiceCodeInput input : BillingFormServiceCodeInput.read(request)) {
            String order = input.order();
            try {
                services.add(input.toRow(typeid, type, order == null || order.isEmpty() ? 0 : Integer.parseInt(order)));
            } catch (NumberFormatException _) {
                wrongOrders.add(input.parameterName() + "=" + order);
            }
        }
        if (!wrongOrders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid service order: " + String.join(", ", wrongOrders));
        }
        return services;
    }
}
