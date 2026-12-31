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
 * Modifications by CARLOS Contributors, 2026: rewritten from Demographic2Action.java.
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.demographic.service.AddressPhoneHistoryLoader;
import io.github.carlos_emr.carlos.demographic.service.CountryProvinceLoader;
import io.github.carlos_emr.carlos.demographic.service.PatientSearchLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The search for a patient, and what the scripts of the registration page and of the master record ask for. */
@Controller
public class DemographicLookupController {

    private final CountryProvinceLoader provinces;
    private final AddressPhoneHistoryLoader histories;
    private final DemographicDao patients;
    private final PatientSearchLoader search;
    private final SecurityInfoManager security;

    public DemographicLookupController(CountryProvinceLoader provinces, AddressPhoneHistoryLoader histories,
                                       DemographicDao patients, PatientSearchLoader search,
                                       SecurityInfoManager security) {
        this.provinces = provinces;
        this.histories = histories;
        this.patients = patients;
        this.search = search;
        this.security = security;
    }

    /** The search fields post, so that no name stands in an address. Patients whose record is closed to the user are left out. */
    @GetOrPostMapping("/demographic/SearchDemographic")
    @RequiresPrivilege("_demographic")
    public void search(@ModelAttribute PatientSearchForm form, LoggedInInfo user, HttpServletRequest request,
                       HttpServletResponse response) throws IOException {
        if (StringUtils.isBlank(form.words())) {
            JsonResponseWriter.write(response, List.of());
            return;
        }
        Set<Integer> closed = PatientReadAccess.deniedPatientsFromRequest(request, security, user, "_demographic",
                SecurityInfoManager.READ);
        List<Map<String, String>> found = search.search(form.search(), user.getLoggedInProviderNo(), closed, form.withChartNumber());
        JsonResponseWriter.write(response, form.bareList() ? found : Map.of("results", found));
    }

    /** @param country the country whose provinces are listed; without the parameter the countries are, and a blank one has none */
    @GetMapping("/demographic/CountryAndProvinceCodes")
    @RequiresPrivilege("_demographic")
    public void countriesOrProvinces(@RequestParam(required = false) String country, HttpServletResponse response)
            throws IOException {
        if (country == null) {
            JsonResponseWriter.write(response, provinces.countries());
        } else if (country.isEmpty()) {
            JsonResponseWriter.write(response, List.of());
        } else {
            JsonResponseWriter.write(response, provinces.provinces(country)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        }
    }

    @GetMapping("/demographic/PhoneAndAddressHistory")
    @RequiresSignIn("checks _demographic for the patient")
    public void history(@RequestParam int demographicNo, LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (demographicNo <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        PatientRecordAccess.require(security, user, String.valueOf(demographicNo), "_demographic", SecurityInfoManager.READ);
        JsonResponseWriter.write(response, histories.history(demographicNo));
    }

    /** POST only: the name of a person must not stand in an address. */
    @PostMapping("/demographic/CheckForDuplicates")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void checkForDuplicates(@RequestParam(required = false) String firstName,
                                   @RequestParam(required = false) String lastName, HttpServletResponse response) throws IOException {
        boolean found = StringUtils.isNoneBlank(firstName, lastName)
                && patients.existsByFirstAndLastName(firstName.trim(), lastName.trim());
        JsonResponseWriter.write(response, Map.of("hasDuplicates", found));
    }
}
