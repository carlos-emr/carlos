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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class BillingEditCodeController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private static final ObjectMapper objectMapper = new ObjectMapper();
    private final BillingServiceDao billingServiceDao;

    public BillingEditCodeController(SecurityInfoManager securityInfoManager, BillingServiceDao billingServiceDao) {
        this.securityInfoManager = securityInfoManager;
        this.billingServiceDao = billingServiceDao;
    }

    public String ajaxCodeUpdate(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        String id = request.getParameter("id");
        String val = StringUtils.trimToEmpty(request.getParameter("val"));
        String billingServiceDate = request.getParameter("billService");
        String termDate = request.getParameter("termDate");
        String codeId = request.getParameter("codeId");
        if (!BillingCodeData.isPrice(val)) {
            return refusePrice(response, messages);
        }

        BillingService itemCode = billingServiceDao.find(Integer.parseInt(codeId));

        itemCode.setValue(val);
        itemCode.setBillingserviceDate(UtilDateUtilities.StringToDate(billingServiceDate));
        itemCode.setTerminationDate(UtilDateUtilities.StringToDate(termDate));
        billingServiceDao.merge(itemCode);

        Map map = new HashMap();
        map.put("id", id);
        map.put("val", val);
        map.put("billService", billingServiceDate);
        map.put("termDate", termDate);
        ObjectNode jsonObject = objectMapper.valueToTree(itemCode);
        jsonObject.put("id", id);
        MiscUtils.getLogger().debug(jsonObject.toString());
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(jsonObject.toString().getBytes(StandardCharsets.UTF_8)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type
        return NONE;
    }

    /** Answers that nothing was saved, with the reason for the page to show. */
    private String refusePrice(HttpServletResponse response, PageMessages messages) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json;charset=UTF-8");
        ObjectNode refusal = objectMapper.createObjectNode().put("error", messages.text("billing.bc.fee.invalidPrice"));
        response.getOutputStream().write(refusal.toString().getBytes(StandardCharsets.UTF_8)); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON API response with application/json content-type
        return NONE;
    }

    public String returnToSearch(HttpServletRequest request) {
        String whereTo = request.getParameter("whereTo");
        String retval;
        if (whereTo == null || whereTo.equals("") || whereTo.equals("null")) {
            retval = SUCCESS;
        } else {
            retval = "private";
        }
        return retval;
    }


    @RequestMapping(path = "/billing/CA/BC/billingEditCode", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingCodeAdjust.jsp")
    @Outcome(name = "private", view = "/WEB-INF/jsp/billing/CA/BC/billingPrivateCodeAdjust.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws IOException, ServletException {
        // Every form and request on the code edit page posts.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (request.getSession().getAttribute("user") == null) {
            return "Logout";
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // Each branch runs only after the checks above.
        String method = request.getParameter("method");
        if ("ajaxCodeUpdate".equals(method)) {
            return ajaxCodeUpdate(request, response, messages);
        } else if ("returnToSearch".equals(method)) {
            return returnToSearch(request);
        }

        MiscUtils.getLogger().debug(submitButton);
        if ("Edit".equals(submitButton)) {
            MiscUtils.getLogger().debug("here with codeid " + codeId);
            value = StringUtils.trimToEmpty(value);
            if (!BillingCodeData.isPrice(value)) {
                return refusePrice(response, messages);
            }
            BillingCodeData bcd = new BillingCodeData();
            bcd.editBillingCode(code, desc, value, codeId);
        }

        String retval;
        if (whereTo == null || whereTo.equals("")) {
            retval = SUCCESS;
        } else {
            retval = "private";
        }

        return retval;
    }

    @FormField
    String codeId;
    @FormField
    String code;
    @FormField
    String desc;
    @FormField
    String value;
    @FormField
    String whereTo;
    @FormField
    String submitButton;

    /**
     * Getter for property codeId.
     *
     * @return Value of property codeId.
     */
    public String getCodeId() {
        return codeId;
    }

    /**
     * Setter for property codeId.
     *
     * @param codeId New value of property codeId.
     */
    public void setCodeId(String codeId) {
        this.codeId = codeId;
    }

    /**
     * Getter for property code.
     *
     * @return Value of property code.
     */
    public String getCode() {
        return code;
    }

    /**
     * Setter for property code.
     *
     * @param code New value of property code.
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Getter for property desc.
     *
     * @return Value of property desc.
     */
    public String getDesc() {
        return desc;
    }

    /**
     * Setter for property desc.
     *
     * @param desc New value of property desc.
     */
    public void setDesc(String desc) {
        this.desc = desc;
    }

    /**
     * Getter for property value.
     *
     * @return Value of property value.
     */
    public String getValue() {
        return value;
    }

    /**
     * Setter for property value.
     *
     * @param value New value of property value.
     */
    public void setValue(String value) {
        this.value = value;
    }

    /**
     * Getter for property whereTo.
     *
     * @return Value of property whereTo.
     */
    public String getWhereTo() {
        return whereTo;
    }

    /**
     * Setter for property whereTo.
     *
     * @param whereTo New value of property whereTo.
     */
    public void setWhereTo(String whereTo) {
        this.whereTo = whereTo;
    }

    /**
     * Getter for property submitButton.
     *
     * @return Value of property submitButton.
     */
    public String getSubmitButton() {
        return submitButton;
    }

    /**
     * Setter for property submitButton.
     *
     * @param submitButton New value of property submitButton.
     */
    public void setSubmitButton(String submitButton) {
        this.submitButton = submitButton;
    }
}
