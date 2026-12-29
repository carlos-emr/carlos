/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.managers.BillingONManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@PageController
public class BillingInvoiceListPrintController extends BillingInvoiceController {

    public BillingInvoiceListPrintController(SecurityInfoManager securityInfoManager, BillingONManager billingManager) {
        super(securityInfoManager, billingManager);
    }

    @RequestMapping(path = "/BillingInvoiceListPrint", method = {RequestMethod.GET, RequestMethod.POST})
    @BarePage
    @Override
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        // Dedicated direct-response route: PDF downloads must not share JSP result dispatch.
        return getListPrintPDF(request, response);
    }
}
