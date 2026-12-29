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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for managing British Columbia supplementary service code associations.
 * <p>
 * This action handles the association between primary and secondary billing service codes
 * in the BC MSP (Medical Services Plan) billing system. Service code associations define
 * which supplementary codes can be billed together with primary service codes.
 * <p>
 * Operations supported:
 * <ul>
 * <li>View - Display list of service code associations</li>
 * <li>Edit - Create or update service code associations</li>
 * <li>Delete - Remove service code associations</li>
 * </ul>
 * <p>
 * All properties are automatically populated by Struts 2 property injection.
 *
 * @since 2006-04-20
 */
@PageController
public class SupServiceCodeAssocController extends PageSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Main execution method that handles service code association operations.
     * <p>
     * Based on the actionMode property, this method:
     * <ul>
     * <li>MODE_VIEW - Lists all service code associations (default)</li>
     * <li>MODE_EDIT - Validates and saves/updates a service code association</li>
     * <li>MODE_DELETE - Deletes a service code association</li>
     * </ul>
     * <p>
     * For edit and delete operations, redirects back to the association list page
     * after processing. Validation errors are displayed via action errors.
     *
     * Expected request parameters (via Struts 2 property injection):
     * <ul>
     * <li>actionMode - String operation mode ("view", "edit", or "delete")</li>
     * <li>primaryCode - String primary service code (for edit)</li>
     * <li>secondaryCode - String secondary/supplementary service code (for edit)</li>
     * <li>id - String association ID (for delete)</li>
     * </ul>
     *
     * @return String "success" to forward to list view, or NONE after redirect
     * @throws RuntimeException if redirect fails
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/billing/CA/BC/supServiceCodeAssocAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingSVCTrayAssoc.jsp")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        boolean mutation = MODE_EDIT.equals(actionMode) || MODE_DELETE.equals(actionMode);
        if (!mutation && !MODE_VIEW.equals(actionMode)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Associations are shared billing configuration, so mutating them needs the same
        // billing-admin rights billingSVCTrayAssoc.jsp enforces with its <security:oscarSec>
        // tag. A successful mutation redirects instead of rendering that JSP, so the check has
        // to be repeated here: without it a plain "_billing" writer could POST the action
        // directly and change the configuration the page refuses to show them.
        if (mutation && !securityInfoManager.hasPrivilege(loggedInInfo, ADMIN_OBJECTS, "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing or _admin)");
        }
        if (mutation && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        SupServiceCodeAssocDAO dao = SpringUtils.getBean(SupServiceCodeAssocDAO.class);
        if (mutation && validateForm()) {
            if (MODE_DELETE.equals(actionMode)) {
                if (id == null || !id.matches("[1-9][0-9]*")) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                dao.deleteServiceCodeAssociation(id);
            } else {
                dao.saveOrUpdateServiceCodeAssociation(primaryCode, secondaryCode);
            }
            try {
                response.sendRedirect(request.getContextPath() + "/billing/CA/BC/supServiceCodeAssocAction");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return NONE;
        }

        // The JSP renders errors from this request attribute; getActionErrors() is not visible
        // to it once Struts forwards, so copy the collection across like the other 2Actions do.
        List<String> renderedErrors = new ArrayList<>();
        for (String error : getActionErrors()) {
            renderedErrors.add(stripBreakTags(error));
        }
        request.setAttribute("actionErrors", renderedErrors);
        int requestedPage;
        try { requestedPage = io.github.carlos_emr.carlos.utility.ServerTablePage.requested(request); }
        catch (IllegalArgumentException invalidPage) {
            response.setStatus(400);
            return NONE;
        }
        var page = dao.getServiceCodeAssociationsPage(requestedPage);
        request.setAttribute("list", page.getRows());
        io.github.carlos_emr.carlos.utility.ServerTablePage.publish(request, page,
                "/billing/CA/BC/supServiceCodeAssocAction", "get", java.util.Map.of("actionMode", new String[]{"view"}));
        return SUCCESS;
    }

    /**
     * Strips legacy {@code <br>} markup from a validation message.
     * <p>
     * Every locale ends these messages with a trailing {@code <br/>}, left over from when BC
     * billing errors were concatenated into raw HTML. This page renders each message through
     * {@code <carlos:encode>} in its own {@code <li>}, which already breaks the line and would
     * otherwise print the tag as literal text. The strip happens here rather than in the resource
     * bundles because {@code SaveAssocController} and {@code BillingCreateBillingController} share these
     * keys and still render them as markup.
     * <p>
     * Note the order: break tags go first and nothing is unescaped, so a message that legitimately
     * contains the escaped text {@code &lt;br/&gt;} keeps it, and the JSP's encoder remains the
     * only thing deciding how the result reaches the browser.
     *
     * @param message a resolved action error, possibly null
     * @return the message without break tags, never null
     */
    private static String stripBreakTags(String message) {
        if (message == null) {
            return "";
        }
        return BREAK_TAG.matcher(message).replaceAll(" ").trim();
    }

    /** Matches {@code <br>}, {@code <br/>} and {@code <br />} in any case. */
    private static final Pattern BREAK_TAG = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);

    /**
     * Validates the service code association form data.
     * <p>
     * For MODE_EDIT operations, validates that:
     * <ul>
     * <li>Primary code is not null or empty</li>
     * <li>Primary code exists in the billing service code table</li>
     * <li>Secondary code is not null or empty</li>
     * <li>Secondary code exists in the billing service code table</li>
     * </ul>
     * <p>
     * Validation errors are added to action errors for display to the user.
     *
     * @return boolean true if validation passes, false if any validation fails
     */
    public boolean validateForm() {
        boolean test = true;
        BillingAssociationPersistence per = new BillingAssociationPersistence();
        if (MODE_EDIT.equals(this.actionMode)) {
            if (primaryCode == null || "".equals(primaryCode)) {
                test = false;
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.nullservicecode"));
            } else if (!per.serviceCodeExists(primaryCode)) {
                test = false;
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.invalidsvccode", new String[]{primaryCode}));
            }
            if (secondaryCode == null || "".equals(secondaryCode)) {
                test = false;
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.nullservicecode"));
            } else if (!per.serviceCodeExists(secondaryCode)) {
                test = false;
                addActionError(getText("oscar.billing.CA.BC.billingBC.error.invalidsvccode", new String[]{secondaryCode}));
            }
        }
        return test;
    }

    /**
     * Security objects that grant the right to change associations, matching the
     * {@code objectName} the JSP gate uses. {@code SecurityInfoManager} treats the
     * comma-separated list as "any of these", not "all of these".
     */
    private static final String ADMIN_OBJECTS = "_admin.billing,_admin";

    /** Action mode constant for edit/create operation */
    public static final String MODE_EDIT = "edit";

    /** Action mode constant for delete operation */
    public static final String MODE_DELETE = "delete";

    /** Action mode constant for view/list operation (default) */
    public static final String MODE_VIEW = "view";

    /** Current operation mode, defaults to view */
    @FormField
    private String actionMode = MODE_VIEW;

    /** Primary billing service code for the association */
    @FormField
    private String primaryCode;

    /** Secondary/supplementary billing service code for the association */
    @FormField
    private String secondaryCode;

    /** Association ID for delete operations */
    @FormField
    private String id;

    public String getActionMode() {
        return actionMode;
    }

    public void setActionMode(String actionMode) {
        this.actionMode = actionMode;
    }

    public void setSecondaryCode(String secondaryCode) {
        this.secondaryCode = secondaryCode;
    }

    public void setPrimaryCode(String primaryCode) {
        this.primaryCode = primaryCode;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPrimaryCode() {
        return primaryCode;
    }

    public String getSecondaryCode() {
        return secondaryCode;
    }

    public String getId() {
        return id;
    }

}
