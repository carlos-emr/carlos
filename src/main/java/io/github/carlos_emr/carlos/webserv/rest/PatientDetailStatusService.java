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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidationFactory;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidator;
import io.github.carlos_emr.carlos.integration.mchcv.OnlineHCValidator;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.PatientDetailStatusTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ValidateHCRequestTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;


@RequestMapping(value = "/patientDetailStatusService",
        produces = MediaType.APPLICATION_JSON_VALUE,
        consumes = MediaType.APPLICATION_JSON_VALUE)
public class PatientDetailStatusService extends AbstractServiceImpl {
    @Autowired
    private DemographicManager demographicManager;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    private CarlosProperties oscarProperties = CarlosProperties.getInstance();
    private Logger logger = MiscUtils.getLogger();


    @GetMapping("/getStatus")
    public PatientDetailStatusTo1 getStatus(
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        PatientDetailStatusTo1 status = new PatientDetailStatusTo1();

        //from carlos.properties
        status.setConformanceFeaturesEnabled(oscarProperties.isPropertyActive("ENABLE_CONFORMANCE_ONLY_FEATURES"));
        status.setWorkflowEnhance(oscarProperties.isPropertyActive("workflow_enhance"));
        status.setBillregion(oscarProperties.getProperty("billregion", ""));
        status.setDefaultView(oscarProperties.getProperty("default_view", ""));
        status.setHospitalView(oscarProperties.getProperty("hospital_view", status.getDefaultView()));
        status.setShowPrimaryCarePhysicianCheck(oscarProperties.isPropertyActive("showPrimaryCarePhysicianCheck"));
        status.setShowEmploymentStatus(oscarProperties.isPropertyActive("showEmploymentStatus"));

        return status;
    }

    @PostMapping("/validateHC")
    public HCValidationResult validateHC(@RequestBody(required = false) ValidateHCRequestTo1 request) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (request == null || request.getHin() == null || request.getHin().trim().isEmpty()) {
            HCValidationResult error = new HCValidationResult();
            error.setResponseCode(HCValidator.NOT_VALID_RESPONSE_CODE);
            error.setResponseDescription("Invalid Health Card Number");
            return error;
        }
        String healthCardNo = request.getHin().trim();
        String versionCode = request.getVer() == null ? null : request.getVer().trim();
        HCValidator validator = HCValidationFactory.getHCValidator();
        HCValidationResult result = null;

        if (validator.getClass().equals(OnlineHCValidator.class)) {
            HCValidator simpleValidator = HCValidationFactory.getSimpleValidator();
            result = simpleValidator.validate(healthCardNo, versionCode);

            if (result.isValid()) result = null;
        }

        if (result == null) {
            try {
                result = validator.validate(healthCardNo, versionCode);
            } catch (Exception ex) {
                logger.error("Error doing HCValidation", ex);
            }
        }

        if (result == null) result = new HCValidationResult();
        if (result.getResponseDescription() == null) {
            if (!result.isChecked()) result.setResponseDescription("Health card could not be checked");
            else if (result.isValid()) result.setResponseDescription("Valid Health Card Number");
            else result.setResponseDescription("Invalid Health Card Number");
        }
        return result;
    }

    @GetMapping("/isUniqueHC")
    public RestResponse<String> isUniqueHC(
            @RequestParam(value = "hin", required = false) String healthCardNo,
            @RequestParam(value = "demographicNo", required = false) Integer demographicNo) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "r", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (healthCardNo != null && !healthCardNo.trim().isEmpty() && demographicNo != null) {
            List<Demographic> demos = demographicManager.searchByHealthCard(getLoggedInInfo(), healthCardNo);
            if (demos != null) {
                if (demos.size() > 1 || (demos.size() == 1 && !demos.get(0).getDemographicNo().equals(demographicNo))) {
                    return RestResponse.errorResponse("Health card number is not unique");
                }
            }
        }
        return RestResponse.successResponse(null);
    }
}
