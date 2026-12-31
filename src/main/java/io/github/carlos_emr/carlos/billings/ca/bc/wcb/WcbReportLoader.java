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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.text.SimpleDateFormat;
import java.util.Date;

import jakarta.persistence.PersistenceException;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.WcbContactPhone;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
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

    public WcbReportLoader(DemographicManager patients, ProviderDao providers) {
        this.patients = patients;
        this.providers = providers;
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
