/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billing.CA;

import java.util.Objects;

import io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.Names;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Service;

/**
 * Reads the name of the patient of a bill from the record of the patient. A name that comes with the request is not used: it
 * could belong to somebody else.
 *
 * @since 2026-12-31
 */
@Service
public class BillingPatientNameLoader {

    private static final String CACHE = BillingPatientNameLoader.class.getName();

    private final DemographicManager patients;

    public BillingPatientNameLoader(DemographicManager patients) {
        this.patients = patients;
    }

    /**
     * @return "Last, First" of the patient in {@code demographic_no}; empty without a number or without such a patient
     * @throws BillingPatientException if the number cannot be read
     */
    public String name(HttpServletRequest request) {
        String id = request.getParameter("demographic_no");
        if (id == null || id.isBlank()) {
            return "";
        }
        Names names = read(request, id);
        return names == null ? "" : names.formatted();
    }

    /**
     * @return "Last, First" of the patient in {@code demographic_no}
     * @throws BillingPatientException if the number is missing, cannot be read or belongs to nobody
     */
    public String requiredName(HttpServletRequest request) {
        return names(request, request.getParameter("demographic_no")).formatted();
    }

    /** @throws BillingPatientException if the number is missing, cannot be read or belongs to nobody */
    public Names names(HttpServletRequest request, String id) {
        Names names = read(request, id);
        if (names == null) {
            throw new BillingPatientException("The selected patient is unavailable");
        }
        return names;
    }

    /** Reads each patient once for a request. */
    private Names read(HttpServletRequest request, String id) {
        int demographicNo = number(id);
        if (request.getAttribute(CACHE) instanceof Names known && known.demographicNo() == demographicNo) {
            return known;
        }
        Demographic patient = patients.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);
        if (patient == null) {
            return null;
        }
        Names names = new Names(demographicNo, Objects.toString(patient.getLastName(), ""),
                Objects.toString(patient.getFirstName(), ""));
        request.setAttribute(CACHE, names);
        return names;
    }

    private static int number(String id) {
        try {
            int demographicNo = Integer.parseInt(id);
            if (demographicNo > 0) {
                return demographicNo;
            }
        } catch (NumberFormatException _) {
            // Refused below, like a number that no patient can have.
        }
        throw new BillingPatientException("A valid patient identifier is required");
    }
}
