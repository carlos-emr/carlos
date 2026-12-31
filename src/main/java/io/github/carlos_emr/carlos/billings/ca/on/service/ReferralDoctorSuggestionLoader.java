/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Finds referral doctors while the user types: by last name, first name, referral number, address and phone.
 *
 * @since 2026-04-26
 */
@Service
public class ReferralDoctorSuggestionLoader {

    /**
     * One line under the field.
     *
     * @param value         what the field gets, the referral number
     * @param specialtyType the name of the specialty, or its code when no name is known
     */
    @JsonPropertyOrder({"value", "lastName", "firstName", "specialtyType", "streetAddress", "phoneNumber", "referralNo"})
    public record Suggestion(String value, String lastName, String firstName, String specialtyType, String streetAddress,
                             String phoneNumber, String referralNo) {
    }

    private static final int MAX_RESULTS = 20;

    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final ConsultationServiceDao consultationServiceDao;
    private volatile Map<String, String> specialties;

    public ReferralDoctorSuggestionLoader(ProfessionalSpecialistDao professionalSpecialistDao,
                                          ConsultationServiceDao consultationServiceDao) {
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.consultationServiceDao = consultationServiceDao;
    }

    /** @param term what the user has typed; fewer than two characters find nobody */
    public List<Suggestion> find(String term) {
        if (term.length() < 2) {
            return List.of();
        }
        Map<String, String> names = specialtyNames();
        return search(term).stream().limit(MAX_RESULTS).map(doctor -> suggestion(doctor, names)).toList();
    }

    /** A doctor who is found more than once stands where the first search found them. */
    private List<ProfessionalSpecialist> search(String term) {
        Map<String, ProfessionalSpecialist> found = new LinkedHashMap<>();
        addAll(found, professionalSpecialistDao.findByFullName(term, ""));
        addAll(found, professionalSpecialistDao.findByFullName("", term));
        addAll(found, professionalSpecialistDao.findByReferralNoPrefix(term));
        addAll(found, professionalSpecialistDao.findByFullNameAndSpecialtyAndAddress("", "", "", term, true));
        addAll(found, professionalSpecialistDao.findByPhoneContains(term, MAX_RESULTS));
        return List.copyOf(found.values());
    }

    private static void addAll(Map<String, ProfessionalSpecialist> found, List<ProfessionalSpecialist> doctors) {
        if (doctors != null) {
            doctors.forEach(doctor -> found.putIfAbsent(key(doctor), doctor));
        }
    }

    private static String key(ProfessionalSpecialist doctor) {
        String number = nullToEmpty(doctor.getReferralNo());
        return number.isEmpty() ? doctor.getLastName() + "|" + doctor.getFirstName() : number;
    }

    private Map<String, String> specialtyNames() {
        if (specialties == null) {
            Map<String, String> names = new HashMap<>();
            try {
                for (ConsultationServices specialty : consultationServiceDao.findAll()) {
                    if (specialty.getServiceId() != null && specialty.getServiceDesc() != null) {
                        names.put(String.valueOf(specialty.getServiceId()), specialty.getServiceDesc());
                    }
                }
            } catch (RuntimeException unavailable) {
                // The doctors are worth showing with the code of the specialty instead of its name.
                MiscUtils.getLogger().warn("The names of the specialties could not be read: {}",
                        LogSafe.exceptionTrace(unavailable));
                return names;
            }
            specialties = names;
        }
        return specialties;
    }

    private static Suggestion suggestion(ProfessionalSpecialist doctor, Map<String, String> names) {
        String number = nullToEmpty(doctor.getReferralNo());
        String specialty = nullToEmpty(doctor.getSpecialtyType());
        return new Suggestion(number, nullToEmpty(doctor.getLastName()), nullToEmpty(doctor.getFirstName()),
                names.getOrDefault(specialty, specialty), nullToEmpty(doctor.getStreetAddress()),
                nullToEmpty(doctor.getPhoneNumber()), number);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
