/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;



/**
 * <p>Title: AssociateCodesController</p>
 *
 * <p>Description:This Action is responsible for associating a service code with up to three use specified Diagnostic codes</p>
 *
 * <p>Copyright: Copyright (c) 2005</p>
 *
 * <p>Company: </p>
 *
 * @author not attributable
 * @version 1.0
 */
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Compatibility writer for typed legacy clients and the supported association editor. */
@PageController
public class AssociateCodesController extends SaveAssocController {
    @FormField
    private transient ServiceCodeAssociation svcAssoc;
    private final SecurityInfoManager securityInfoManager;

    public AssociateCodesController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/billing/CA/BC/associateCodesAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(redirect = "/billing/CA/BC/showServiceCodeAssocs")
    @Outcome(name = "input", view = "/WEB-INF/jsp/billing/CA/BC/dxcode_svccode_assoc.jsp")
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "Redirect uses only the deployment context path and a fixed same-origin route; no request parameter enters the destination")
    @Override
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) {
        // Typed clients repeat this field for each diagnosis. Without it the association would look empty
        // below, and nothing would be saved.
        String[] diagnoses = request.getParameterValues("svcAssoc.dxCodes");
        if (diagnoses != null) {
            getSvcAssoc().setDxCodes(new ArrayList<>(List.of(diagnoses)));
        }
        // Preserve the old no-diagnosis no-op, after checking the same privilege and verb as the live writer.
        if (svcAssoc != null && !svcAssoc.hasDXCodes()) {
            var login = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (!securityInfoManager.hasPrivilege(login, "_billing", "w", null)) {
                throw new SecurityException("missing required sec object (_billing)");
            }
            if (!BillingRequestGuards.requirePost(request, response)) return NONE;
            try { response.sendRedirect(request.getContextPath() + "/billing/CA/BC/showServiceCodeAssocs"); }
            catch (java.io.IOException failure) { throw new IllegalStateException("Association response failed", failure); }
            return NONE;
        }
        return super.execute(request, response, messages);
    }

    @Override
    public ServiceCodeAssociation getSvcAssoc() {
        // The posted svcAssoc.* values are stored through this getter. Keep that same
        // instance until execute(), rather than discarding the fields it was given.
        if (svcAssoc == null) svcAssoc = super.getSvcAssoc();
        return svcAssoc;
    }

    public void setSvcAssoc(ServiceCodeAssociation association) { svcAssoc = association; }
}
