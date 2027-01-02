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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Validates health card magnetic stripe data.
 * <p>
 * This page processes magnetic stripe data from a health card reader,
 * validates the health card number and version, and shows the validation
 * result. Used for verifying patient health card information via card swipe.
 *
 * @since 2006-04-20
 */
@Controller
public class ValidateSwipeCardController {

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
     * @param magneticStripe raw data of the magnetic stripe of a health card
     * @throws ResponseStatusException with 400 if the data came in the address or is not that of a health card
     */
    @PostMapping("/demographic/ValidateSwipeCard")
    @RequiresPrivilege("_demographic")
    public String validate(@RequestParam(required = false) String magneticStripe, HttpServletRequest request, Model model) {
        // A form field may come from the address as well as from the body; track data must only arrive in the body.
        if (SwipeCardQueryGuard.hasInvalidOrTrackQueryString(request)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        HCMagneticStripe hcMagneticStripe;
        try {
            hcMagneticStripe = new HCMagneticStripe(magneticStripe);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        HCValidator validator = HCValidationFactory.getHCValidator();
        HCValidationResult validationResult = validator.validate(hcMagneticStripe.getHealthNumber(), hcMagneticStripe.getCardVersion());

        boolean localCardCheck = validator instanceof SimpleHCValidator;
        model.addAttribute("hcMagneticStripe", hcMagneticStripe);
        model.addAttribute("localCardCheck", localCardCheck);
        model.addAttribute("validationResult", validationResult);
        model.addAttribute("card", SwipeCardViewModel.of(hcMagneticStripe, validationResult, localCardCheck));
        return "demographic/demographicswipe";
    }
}
