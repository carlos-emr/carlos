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
package io.github.carlos_emr.carlos.integration.mchcv;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Validates health card magnetic stripe data.
 * <p>
 * This action processes magnetic stripe data from a health card reader,
 * validates the health card number and version, and returns the validation
 * result. Used for verifying patient health card information via card swipe.
 *
 * @since 2006-04-20
 */
@PageController
public class ValidateSwipeCardController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public ValidateSwipeCardController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates health card magnetic stripe data.
     * <p>
     * This method:
     * <ul>
     * <li>Parses the magnetic stripe data to extract health number and card version</li>
     * <li>Validates the health card information using the appropriate HC validator</li>
     * <li>Sets validation results and parsed data as request attributes</li>
     * </ul>
     *
     * @return "success" for a parsed card, or "none" after rejecting non-POST or malformed input
     * @throws Exception if authorization, the response, or health-card validation fails
     */
    @RequestMapping(path = "/demographic/ValidateSwipeCard", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicswipe.jsp")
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

        // A form field may come from the address as well as from the body; track data must only arrive in the body.
        if (SwipeCardQueryGuard.hasInvalidOrTrackQueryString(request)) {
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
        request.setAttribute("localCardCheck", validator instanceof SimpleHCValidator);
        request.setAttribute("validationResult", validationResult);
        return SUCCESS;
    }

    /**
     * Raw magnetic stripe data read from the health card.
     */
    @FormField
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
     *
     * @param magneticStripe String raw magnetic stripe data
     */
    public void setMagneticStripe(String magneticStripe) {
        this.magneticStripe = magneticStripe;
    }
}
