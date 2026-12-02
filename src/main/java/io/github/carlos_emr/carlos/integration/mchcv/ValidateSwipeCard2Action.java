/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.mchcv;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Struts 2 action for validating health card magnetic stripe data.
 * <p>
 * This action processes magnetic stripe data from a health card reader,
 * validates the health card number and version, and returns the validation
 * result. Used for verifying patient health card information via card swipe.
 * <p>
 * The magnetic stripe property is automatically populated by Struts 2 from
 * the request parameter.
 *
 * @since 2006-04-20
 */
public class ValidateSwipeCard2Action extends ActionSupport {
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    /**
     * Validates health card magnetic stripe data.
     * <p>
     * This method:
     * <ul>
     * <li>Parses the magnetic stripe data to extract health number and card version</li>
     * <li>Validates the health card information using the appropriate HC validator</li>
     * <li>Sets validation results and parsed data as request attributes</li>
     * </ul>
     * <p>
     * The magneticStripe property is populated automatically by Struts 2 from
     * the request parameter before this method is called.
     *
     * @return "success" for a parsed card, or "none" after rejecting non-POST or malformed input
     * @throws Exception if authorization, the response, or health-card validation fails
     */
    @Override
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // Struts merges query and body parameters; track data must only arrive in the body.
        if (hasInvalidOrTrackQueryString(request)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String magneticStripe = this.getMagneticStripe();
        HCMagneticStripe hcMagneticStripe;
        try {
            hcMagneticStripe = new HCMagneticStripe(magneticStripe);
        } catch (IllegalArgumentException invalidStripe) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        HCValidator validator = HCValidationFactory.getHCValidator();
        HCValidationResult validationResult = validator.validate(hcMagneticStripe.getHealthNumber(), hcMagneticStripe.getCardVersion());

        request.setAttribute("hcMagneticStripe", hcMagneticStripe);
        request.setAttribute("validationResult", validationResult);
        return SUCCESS;
    }

    // FindSecBugs SERVLET_QUERY_STRING: inspects the raw query string strictly as a fail-closed defensive guard to reject POST requests carrying magneticStripe (or malformed percent-encoding) in the URL; never echoed, logged, or trusted.
    @SuppressFBWarnings(value = "SERVLET_QUERY_STRING", justification = "inspects the raw query string strictly as a fail-closed defensive guard to reject POST requests carrying magneticStripe (or malformed percent-encoding) in the URL; never echoed, logged, or trusted")
    private static boolean hasInvalidOrTrackQueryString(HttpServletRequest request) {
        String query = request.getQueryString();
        if (query == null) {
            return false;
        }
        try {
            for (String parameter : query.split("&")) {
                String key = parameter.split("=", 2)[0];
                if ("magneticStripe".equals(java.net.URLDecoder.decode(key, java.nio.charset.StandardCharsets.UTF_8))) {
                    return true;
                }
            }
            return false;
        } catch (IllegalArgumentException invalidQueryEncoding) {
            return true;
        }
    }

    /**
     * Raw magnetic stripe data read from the health card.
     * <p>
     * This property is automatically set by Struts 2 from the magneticStripe
     * request parameter before the execute() method is called.
     */
    private String magneticStripe;

    /**
     * Gets the raw magnetic stripe data from the health card.
     *
     * @return String raw magnetic stripe data
     */
    public String getMagneticStripe() {
        return magneticStripe;
    }

    /**
     * Sets the raw magnetic stripe data from the health card.
     * <p>
     * This setter is called automatically by Struts 2 when the magneticStripe
     * parameter is present in the request.
     *
     * @param magneticStripe String raw magnetic stripe data
     */
    @StrutsParameter
    public void setMagneticStripe(String magneticStripe) {
        this.magneticStripe = magneticStripe;
    }
}