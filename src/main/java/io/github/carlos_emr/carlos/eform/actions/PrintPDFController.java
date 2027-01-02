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
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.eform.util.EFormPrintPDFUtil;
import io.github.carlos_emr.carlos.eform.util.GrowthGraphUnavailableException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Properties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The growth charts of the OSCAR 19 "Rourke Baby Record" eForm (Rourke 2014, script {@code rbr2014.js}). Its three
 * buttons post the whole form here with {@code submit=graph} and a {@code __template}, {@code __cfgfile} and
 * {@code __cfgGraphicFile} that name files in the image directory of the eForms.
 *
 * <p>The values to plot are added as request attributes, and {@code /eform/createpdf} reads them together with the
 * posted fields. That is why it is a forward: a redirect would lose both. The chart shows what is on the screen of the
 * clinician and is stored nowhere, so the approval of an incomplete print of a stored form does not apply.</p>
 */
@Controller
public class PrintPDFController {

    private static final String GRAPH = "graph";

    private final SecurityInfoManager security;
    private final DemographicManager demographicManager;
    private final MeasurementDao measurementDao;
    private final FormGrowth0To36Dao formGrowth0To36Dao;

    public PrintPDFController(SecurityInfoManager security, DemographicManager demographicManager,
                              MeasurementDao measurementDao, FormGrowth0To36Dao formGrowth0To36Dao) {
        this.security = security;
        this.demographicManager = demographicManager;
        this.measurementDao = measurementDao;
        this.formGrowth0To36Dao = formGrowth0To36Dao;
    }

    @GetOrPostMapping({"/eform/efmPrintPDF", "/eform/efmPrintPDF.do"})
    @RequiresSignIn("checks _eform, _measurement and _form for the patient")
    public String graph(@RequestParam(required = false) String submit,
            @RequestParam(name = "demographic_no", required = false) String demographicNo, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) {
        if (!security.hasPrivilege(user, "_eform", SecurityInfoManager.READ, demographicNo)) {
            throw new SecurityException("missing required sec object (_eform)");
        }
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(demographicNo);
        if (!GRAPH.equalsIgnoreCase(submit) || patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // The values come from the stored measurements and from the Growth 0-36 form, which are read without a further check.
        PatientRecordAccess.require(security, user, patient, "_measurement", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, "_form", SecurityInfoManager.READ);

        Properties posted = new Properties();
        for (String name : Collections.list(request.getParameterNames())) {
            posted.setProperty(name, request.getParameter(name));
        }
        Properties plotted;
        try {
            plotted = EFormPrintPDFUtil.getFrmRourkeGraph(user, posted, demographicManager, measurementDao,
                    formGrowth0To36Dao);
        } catch (GrowthGraphUnavailableException unavailable) {
            EFormNotice.describe(request, response, unavailable.getStatus(), EFormPrintPDFUtil.NOTICE_TITLE_KEY,
                    unavailable.getMessageKey(), null, unavailable.getAdviceKey());
            return "eform/efmNotice";
        }
        for (String name : plotted.stringPropertyNames()) {
            request.setAttribute(name, plotted.getProperty(name));
        }
        return "forward:/eform/createpdf";
    }
}
