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

import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;

import java.text.SimpleDateFormat;
import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
/**
 * <p>Title:ViewWCBController </p>
 *
 * <p>Description: Coordinates data retrieval and configuration parameters for rendering either</p>
 * <p>a new or existing WCB form
 *
 * @author Joel Legris
 * @version 1.0
 */
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class ViewWCBController extends PageSupport {

    private final DemographicManager demographicManager;
    private final SecurityInfoManager securityInfoManager;
    private final ProviderDao providerDao;
    private final BillingmasterDAO billingmasterDAO;

    public ViewWCBController(DemographicManager demographicManager, SecurityInfoManager securityInfoManager,
            ProviderDao providerDao, @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDAO) {
        this.demographicManager = demographicManager;
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
        this.billingmasterDAO = billingmasterDAO;
    }

    @RequestMapping(path = "/billing/CA/BC/viewformwcb", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/formwcb.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        String demoNo = request.getParameter("demographic_no");
        String providerNo = request.getParameter("provNo");
        BillingFormData data = new BillingFormData();
        String formId = request.getParameter("formId");
        final int patient;
        try {
            patient = Integer.parseInt(demoNo);
            int source = Integer.parseInt(formId);
            if (!Integer.toString(patient).equals(demoNo) || !Integer.toString(source).equals(formId)) {
                throw new IllegalArgumentException("Expected canonical WCB identifiers");
            }
        } catch (RuntimeException failed) {
            LegacyFormRefusal.reject(request, response, failed);
            return NONE;
        }
        // formwcb.jsp reads its fields from this bean (request attribute "WCBForm"); nothing set it since the
        // page left Struts 1, so every open of the page failed on a null bean (#4864).
        WCBForm form = new WCBForm();
        form.setWcbFormId(formId);
        //if the formId is zero, this is a new form

        if ("0".equals(formId)) {
            form.setFormNeeded("1");
            Demographic demographic = demographicManager.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demoNo);

            if (demographic != null) {
                // getDemographic() reads demographic_no; setDemographic() sets a field nothing reads.
                form.setDemographic_no(demographic.getDemographicNo().toString());
                form.setW_fname(demographic.getFirstName());
                form.setW_lname(demographic.getLastName());
                form.setW_gender(demographic.getSex());
                String homePhone = demographic.getPhone();
                if (homePhone != null && !homePhone.isEmpty()) {
                    var phone = WcbContactPhone.home(homePhone);
                    form.setW_phone(phone.number());
                    form.setW_area(phone.area());
                }

                // The WCB postal code is stored without spaces; a patient may have none.
                String postal = demographic.getPostal() == null ? "" : demographic.getPostal().replace(" ", "");
                form.setW_postal(postal);

                form.setW_phn(demographic.getHin());
                String seperator = "-";
                String dob = demographic.getYearOfBirth() + seperator +
                        demographic.getMonthOfBirth() + seperator + demographic.getDateOfBirth();
                form.setW_dob(dob);
                form.setW_address(demographic.getAddress());
                form.setW_opcity(demographic.getCity());
                form.setW_city(demographic.getCity());
                form.setInjuryLocations(data.getInjuryLocationList());

                //Retrieve provider ohip number and payee number
                try {
                    var provider = providerDao.getProvider(providerNo);
                    if (provider != null) {
                        form.setW_pracno(provider.getOhipNo());
                        form.setW_payeeno(provider.getBillingNo());
                    }
                } catch (DataAccessException | jakarta.persistence.PersistenceException | org.springframework.transaction.TransactionException failure) {
                    // Preserve the form fallback without logging query parameters or patient details.
                    io.github.carlos_emr.carlos.utility.MiscUtils.getLogger()
                            .error("Unable to retrieve WCB provider billing details");
                }

                form.setProviderNo(providerNo);

                SimpleDateFormat fm = new SimpleDateFormat("yyyy-MM-dd");
                String fmtStrDate = fm.format(new Date());
                form.setW_servicedate(fmtStrDate);
            }
        }
        //If the incoming request is for an existing form, retrieve the WCB form data
        //for readonly viewing on the WCB Form Screen
        else {
            request.setAttribute("readonly", "true");
            var saved = BillingCreateBillingController.patientsWcbForm(billingmasterDAO, formId, patient);
            if (saved == null) throw new SecurityException("WCB report unavailable for this patient");
            form.setWCBForms(saved);
        }
        request.setAttribute("WCBForm", form);
        return SUCCESS;
    }
}
