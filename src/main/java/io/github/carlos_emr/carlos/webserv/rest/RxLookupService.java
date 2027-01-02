/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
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
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.DrugLookUp;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.RestErrorDiagnostics;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugLookupResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

import java.util.ArrayList;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;


/**
 * Class that allows access to DrugRef, or other drug product
 * database.
 */
@Component("rxLookupService")
@RequestMapping(value = "/rxlookup", consumes = MediaType.APPLICATION_JSON_VALUE)
public class RxLookupService extends AbstractServiceImpl {

    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    protected SecurityInfoManager securityInfoManager;

    @Autowired
    protected DrugLookUp drugLookUpManager;

    /**
     * Performs a search in the drug product database for a drug that matches in input parameter.
     *
     * @param s a drug name to search in the drug product database.
     * @return response containing a list of DrugSearchTo1 objects representing the drugs that matched in the search.
     */
    @GetMapping(value = "/search", produces = MediaType.APPLICATION_JSON_VALUE)
    public DrugLookupResponse search(@RequestParam(value = "string", required = false) String s) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        DrugLookupResponse resp = new DrugLookupResponse();

        List<DrugSearchTo1> drugs;

        try {

            drugs = this.drugLookUpManager.search(s);

            if (drugs != null) {

                resp.setDrugs(drugs);
                resp.setSuccess(true);

            } else {

                resp.setMessage("Failed to find drugs that match: " + s);
                resp.setSuccess(false);

            }

        } catch (Exception e) {
            logger.error("Drug lookup search failed", RestErrorDiagnostics.redacted(e));
            resp.setSuccess(false);
            resp.setMessage("Failed to complete lookup!");
        }

        return resp;

    }

    /**
     * Gets details of a specific drug product
     *
     * @param s String the id of the drug product
     * @return DrugLookupResponse a response object with a single drug search object representing the details
     * @since 2017-11-01
     */
    @GetMapping(value = "/details", produces = MediaType.APPLICATION_JSON_VALUE)
    public DrugLookupResponse details(@RequestParam(value = "id", required = false) String s) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        boolean includeDetails = RxWebService.includeMedicationDetails();
        DrugLookupResponse resp = new DrugLookupResponse();

        DrugSearchTo1 drug;

        List<DrugSearchTo1> l = new ArrayList<DrugSearchTo1>();

        try {

            drug = this.drugLookUpManager.details(s);

            if (drug != null) {
                if (!includeDetails) {
                    drug.setComponentDataComplete(null);
                    for (var component : drug.getComponents()) component.setRawStrength(null);
                }
                l.add(drug);
                resp.setDrugs(l);
                resp.setSuccess(true);

            } else {

                resp.setMessage("Failed to find drugs that have an id: " + s);
                resp.setSuccess(false);

            }

        } catch (Exception e) {
            logger.error("Drug lookup details failed", RestErrorDiagnostics.redacted(e));
            resp.setSuccess(false);
            resp.setMessage("Failed to complete lookup!");
        }

        return resp;

    }

    /**
     * Extracts medication instruction details (frequency, dose, etc...) from an instruction string.
     * <p>
     * Uses the same parser as the old Rx2 interface did.
     *
     * @param instructions the string to parse
     * @return a partially populated drug object with the extracted fields populated.
     */
    @PostMapping("/parse")
    public DrugResponse parseInstructions(@RequestParam(value = "input", required = false) String instructions) {
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        // the providers no, demographic no, etc... for this drug do not matter.
        // all we care about are the instruction fields.

        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(0, getLoggedInInfo().getLoggedInProviderNo(), 0);

        if (instructions != null && instructions.length() > 8_000) {
            throw new RestBadRequestException("Prescription instructions exceed 8,000 characters");
        }
        rx.setSpecial(instructions);

        RxUtil.instrucParser(rx);

        DrugResponse resp = new DrugResponse();

        DrugTo1 d = new DrugTo1();

        d.setTakeMax(rx.getTakeMax());
        d.setTakeMin(rx.getTakeMin());
        d.setMethod(rx.getMethod());
        d.setFrequency(rx.getFrequencyCode());
        // Keep the integer wire format for whole courses (including 2.0). Never round a fractional course.
        d.setDuration(Drug.legacyDuration(DoseText.ofNumericText(rx.getDuration())));
        if (d.getDuration() == null) {
            d.setDurationText(rx.getDuration());
        }
        d.setDurationUnit(rx.getDurationUnit());
        d.setPrn(rx.isPrn());
        d.setRoute(rx.getRoute());

        resp.setDrug(d);

        return resp;

    }


}
