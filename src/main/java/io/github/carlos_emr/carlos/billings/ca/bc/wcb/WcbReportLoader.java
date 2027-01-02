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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewWCBController.java.
 * Modifications by CARLOS Contributors, 2027: assemble WcbReportPageViewModel for formwcb.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.PersistenceException;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.WCBCodes;
import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;
import io.github.carlos_emr.carlos.billings.ca.bc.data.InjuryLocation;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportPageViewModel.ClaimOption;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportPageViewModel.EmployerOption;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportPageViewModel.InjuryLocationOption;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * What the page of a report to WorkSafeBC shows: a new one with what the chart knows, or a saved one.
 *
 * @since 2026-12-31
 */
@Component
public class WcbReportLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final DemographicManager patients;
    private final ProviderDao providers;
    private final WcbDao wcbDao;
    private final BillingBCDao billingBcDao;

    /**
     * Constructs the loader with demographic, provider, WCB history, and injury-location DAOs.
     *
     * @param patients     DemographicManager patient manager
     * @param providers    ProviderDao provider DAO
     * @param wcbDao       WcbDao prior WCB reports DAO
     * @param billingBcDao BillingBCDao BC billing lookup DAO
     */
    public WcbReportLoader(DemographicManager patients, ProviderDao providers,
                           WcbDao wcbDao, BillingBCDao billingBcDao) {
        this.patients = patients;
        this.providers = providers;
        this.wcbDao = wcbDao;
        this.billingBcDao = billingBcDao;
    }

    /** @param physician who bills the visit */
    WCBForm blank(int demographicNo, String physician, LoggedInInfo user) {
        WCBForm form = new WCBForm();
        form.setWcbFormId("0");
        form.setFormNeeded("1");
        Demographic patient = patients.getDemographic(user, Integer.toString(demographicNo));
        if (patient != null) {
            fillPatient(form, patient);
            fillPhysician(form, physician);
            form.setW_servicedate(new SimpleDateFormat("yyyy-MM-dd").format(new Date()));
        }
        return form;
    }

    WCBForm saved(WCB report) {
        WCBForm form = new WCBForm();
        form.setWcbFormId(Integer.toString(report.getId()));
        form.setWCBForms(report);
        return form;
    }

    /**
     * Builds the immutable display view model for {@code formwcb.jsp}.
     *
     * @param form        WCBForm populated blank or saved report bean
     * @param readonly    boolean whether the report is opened read-only
     * @param hideToBill  boolean whether the "Save and Bill" action should be hidden
     * @param billingCode String optional billing code that may require the WCB form
     * @return WcbReportPageViewModel page view model
     */
    public WcbReportPageViewModel page(WCBForm form, boolean readonly, boolean hideToBill, String billingCode) {
        WCBForm bound = form != null ? form : new WCBForm();
        if (billingCode != null && WCBCodes.getInstance().isFormNeeded(billingCode)) {
            bound.setFormNeeded("1");
        }
        String formNeeded = StringUtils.defaultString(bound.getFormNeeded());
        boolean formNeededChecked = "1".equals(formNeeded) || "true".equals(formNeeded);

        String demographicNo = StringUtils.defaultString(bound.getDemographic());
        List<ClaimOption> claims = new ArrayList<>();
        List<EmployerOption> employers = new ArrayList<>();
        if (form != null && !demographicNo.isEmpty()) {
            List<Wcb> priorReports = wcbDao.findByDemographic(ConversionUtils.fromIntString(demographicNo));
            if (priorReports != null) {
                for (Wcb report : priorReports) {
                    EmployerOption employer = new EmployerOption(
                            StringUtils.defaultString(report.getEmpName()),
                            StringUtils.defaultString(report.getOpAddress()),
                            StringUtils.defaultString(report.getOpCity()),
                            StringUtils.defaultString(report.getEmpArea()),
                            StringUtils.defaultString(report.getEmpPhone()));
                    employers.add(employer);
                    String claimNumber = report.getWcbNo();
                    if (claimNumber == null || !claimNumber.trim().isEmpty()) {
                        claims.add(new ClaimOption(
                                StringUtils.defaultString(claimNumber),
                                employer.empName(),
                                employer.opAddress(),
                                employer.opCity(),
                                employer.empArea(),
                                employer.empPhone(),
                                StringUtils.defaultString(report.getIcd9()),
                                StringUtils.defaultString(report.getBp()),
                                StringUtils.defaultString(report.getSide()),
                                StringUtils.defaultString(report.getNoi()),
                                StringUtils.defaultString(ConversionUtils.toDateString(report.getDoi()))));
                    }
                }
            }
        }

        String selectedSide = StringUtils.defaultString(bound.getW_side());
        List<InjuryLocationOption> injuryLocations = new ArrayList<>();
        List<Object[]> locationRows = billingBcDao.findInjuryLocations();
        if (locationRows != null) {
            for (Object[] row : locationRows) {
                InjuryLocation location = new InjuryLocation(row);
                String sideType = StringUtils.defaultString(location.getSidetype());
                injuryLocations.add(new InjuryLocationOption(
                        sideType,
                        StringUtils.defaultString(location.getSidedesc()),
                        sideType.equals(selectedSide)));
            }
        }

        return new WcbReportPageViewModel(
                readonly,
                hideToBill,
                formNeededChecked,
                demographicNo,
                StringUtils.defaultString(bound.getProviderNo()),
                StringUtils.defaultString(bound.getWcbFormId()),
                StringUtils.defaultString(bound.getW_pracname()),
                extractFields(bound),
                List.copyOf(claims),
                List.copyOf(employers),
                List.copyOf(injuryLocations));
    }

    private static Map<String, String> extractFields(WCBForm bound) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("w_servicelocation", StringUtils.defaultString(bound.getW_servicelocation()));
        fields.put("w_reporttype", StringUtils.defaultString(bound.getW_reporttype()));
        fields.put("w_wcbno", StringUtils.defaultString(bound.getW_wcbno()));
        fields.put("w_empname", StringUtils.defaultString(bound.getW_empname()));
        fields.put("w_opaddress", StringUtils.defaultString(bound.getW_opaddress()));
        fields.put("w_opcity", StringUtils.defaultString(bound.getW_opcity()));
        fields.put("w_emparea", StringUtils.defaultString(bound.getW_emparea()));
        fields.put("w_empphone", StringUtils.defaultString(bound.getW_empphone()));
        fields.put("w_lname", StringUtils.defaultString(bound.getW_lname()));
        fields.put("w_fname", StringUtils.defaultString(bound.getW_fname()));
        fields.put("w_mname", StringUtils.defaultString(bound.getW_mname()));
        fields.put("w_dob", StringUtils.defaultString(bound.getW_dob()));
        fields.put("w_gender", StringUtils.defaultString(bound.getW_gender()));
        fields.put("w_phn", StringUtils.defaultString(bound.getW_phn()));
        fields.put("w_area", StringUtils.defaultString(bound.getW_area()));
        fields.put("w_phone", StringUtils.defaultString(bound.getW_phone()));
        fields.put("w_address", StringUtils.defaultString(bound.getW_address()));
        fields.put("w_city", StringUtils.defaultString(bound.getW_city()));
        fields.put("w_postal", StringUtils.defaultString(bound.getW_postal()));
        fields.put("w_rphysician", StringUtils.defaultString(bound.getW_rphysician()));
        fields.put("w_duration", StringUtils.defaultString(bound.getW_duration()));
        fields.put("w_ftreatment", StringUtils.defaultString(bound.getW_ftreatment()));
        fields.put("w_problem", StringUtils.defaultString(bound.getW_problem()));
        fields.put("w_servicedate", StringUtils.defaultString(bound.getW_servicedate()));
        fields.put("w_doi", StringUtils.defaultString(bound.getW_doi()));
        fields.put("w_diagnosis", StringUtils.defaultString(bound.getW_diagnosis()));
        fields.put("w_feeitem", StringUtils.defaultString(bound.getW_feeitem()));
        fields.put("w_extrafeeitem", StringUtils.defaultString(bound.getW_extrafeeitem()));
        fields.put("w_icd9", StringUtils.defaultString(bound.getW_icd9()));
        fields.put("w_bp", StringUtils.defaultString(bound.getW_bp()));
        fields.put("w_side", StringUtils.defaultString(bound.getW_side()));
        fields.put("w_noi", StringUtils.defaultString(bound.getW_noi()));
        fields.put("w_work", StringUtils.defaultString(bound.getW_work()));
        fields.put("w_workdate", StringUtils.defaultString(bound.getW_workdate()));
        fields.put("w_clinicinfo", StringUtils.defaultString(bound.getW_clinicinfo()));
        fields.put("w_capability", StringUtils.defaultString(bound.getW_capability()));
        fields.put("w_capreason", StringUtils.defaultString(bound.getW_capreason()));
        fields.put("w_estimate", StringUtils.defaultString(bound.getW_estimate()));
        fields.put("w_rehab", StringUtils.defaultString(bound.getW_rehab()));
        fields.put("w_rehabtype", StringUtils.defaultString(bound.getW_rehabtype()));
        fields.put("w_wcbadvisor", StringUtils.defaultString(bound.getW_wcbadvisor()));
        fields.put("w_estimatedate", StringUtils.defaultString(bound.getW_estimatedate()));
        fields.put("w_tofollow", StringUtils.defaultString(bound.getW_tofollow()));
        fields.put("w_payeeno", StringUtils.defaultString(bound.getW_payeeno()));
        fields.put("w_pracno", StringUtils.defaultString(bound.getW_pracno()));
        return Map.copyOf(fields);
    }

    private static void fillPatient(WCBForm form, Demographic patient) {
        form.setDemographic_no(patient.getDemographicNo().toString());
        form.setW_fname(patient.getFirstName());
        form.setW_lname(patient.getLastName());
        form.setW_gender(patient.getSex());
        if (StringUtils.isNotEmpty(patient.getPhone())) {
            var phone = WcbContactPhone.home(patient.getPhone());
            form.setW_phone(phone.number());
            form.setW_area(phone.area());
        }
        // Stored without blanks.
        form.setW_postal(StringUtils.defaultString(patient.getPostal()).replace(" ", ""));
        form.setW_phn(patient.getHin());
        form.setW_dob(patient.getYearOfBirth() + "-" + patient.getMonthOfBirth() + "-" + patient.getDateOfBirth());
        form.setW_address(patient.getAddress());
        form.setW_opcity(patient.getCity());
        form.setW_city(patient.getCity());
    }

    /** The report can be written without the numbers of the physician. */
    private void fillPhysician(WCBForm form, String number) {
        form.setProviderNo(number);
        try {
            Provider physician = providers.getProvider(number);
            if (physician != null) {
                form.setW_pracno(physician.getOhipNo());
                form.setW_payeeno(physician.getBillingNo());
            }
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            LOGGER.error("Unable to retrieve WCB provider billing details {}", LogSafe.exceptionTrace(failure));
        }
    }
}
