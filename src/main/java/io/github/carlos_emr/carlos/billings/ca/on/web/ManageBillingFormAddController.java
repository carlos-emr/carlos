/**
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.web.BillingFormAddInput;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.commn.model.CtlBillingType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.List;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Adds a new Ontario billing form service type.
 *
 * <p>Replaces {@code dbManageBillingform_add.jsp}. Validates that required fields are
 * non-empty, checks for duplicate service type IDs, then persists three
 * {@link CtlBillingService} entries (one per group), a {@link CtlDiagCode} seed entry,
 * and optionally a {@link CtlBillingType}. On validation failure the browser is
 * redirected back to {@code manageBillingform.jsp} with error parameters in the URL.
 *
 * @since 2026-04-05
 */
@PageController
public class ManageBillingFormAddController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient CtlBillingServiceDao ctlBillingServiceDao;
    private final transient BillingFormConfigurationService billingFormConfigurationService;

    public ManageBillingFormAddController(CtlBillingServiceDao ctlBillingServiceDao,
            BillingFormConfigurationService billingFormConfigurationService) {
        this.ctlBillingServiceDao = ctlBillingServiceDao;
        this.billingFormConfigurationService = billingFormConfigurationService;
    }

    /**
     * Creates a new Ontario billing service type with three groups, a diagnostic code
     * seed, and optionally a bill type entry.
     *
     * @return {@link #NONE} after sending a redirect or an error
     * @throws SecurityException if the user lacks {@code _admin.billing} write privilege
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @PostMapping("/billing/CA/ON/DbManageBillingformAdd")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        BillingFormAddInput input = BillingFormAddInput.read(request);
        String error = input.validationError();
        if (error != null) {
            response.sendRedirect(input.errorRedirect(request.getContextPath(), error));
            return NONE;
        }

        // Check for duplicate service type ID
        if (!ctlBillingServiceDao.findByServiceTypeId(input.typeId()).isEmpty()) {
            String errMessage = "Error: Service Type ID '" + input.typeId() + "' already exists.";
            response.sendRedirect(input.errorRedirect(request.getContextPath(), errMessage));
            return NONE;
        }

        List<CtlBillingService> services = new ArrayList<>();
        String[] groupNames = { input.group1(), input.group2(), input.group3() };
        for (int i = 0; i < groupNames.length; i++) {
            CtlBillingService cbs = new CtlBillingService();
            cbs.setServiceTypeName(input.type());
            cbs.setServiceType(input.typeId());
            cbs.setServiceCode("A007A");
            cbs.setServiceGroupName(groupNames[i]);
            cbs.setServiceGroup("Group" + (i + 1));
            cbs.setStatus("A");
            cbs.setServiceOrder(1);
            services.add(cbs);
        }

        CtlDiagCode seedDiagCode = new CtlDiagCode();
        seedDiagCode.setServiceType(input.typeId());
        seedDiagCode.setDiagnosticCode("000");
        seedDiagCode.setStatus("A");

        CtlBillingType optionalBillingType = null;
        if (!input.billType().equals("no")) {
            optionalBillingType = new CtlBillingType();
            optionalBillingType.setId(input.typeId());
            optionalBillingType.setBillType(input.billType());
        }

        try {
            billingFormConfigurationService.addBillingForm(services, seedDiagCode, optionalBillingType);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to add billing form for typeid={}", LogSafe.sanitize(input.typeId()), e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Failed to add billing form");
            return NONE;
        }

        response.sendRedirect(request.getContextPath() + "/billing/CA/ON/ManageBillingform");
        return NONE;
    }
}
