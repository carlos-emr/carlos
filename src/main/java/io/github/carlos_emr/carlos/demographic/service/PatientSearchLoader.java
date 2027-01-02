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
 * Modifications by CARLOS Contributors, 2026: rewritten from SearchDemographicAutoComplete2Action.java.
 */
package io.github.carlos_emr.carlos.demographic.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.AppointmentUtil;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The patients whom a search field lists while the user types: name, birth date, how to reach them, their provider, the
 * alert of the chart and, where the clinic works with it, the team and the next appointment. A search runs at every key
 * press, so everything about the found patients is read for all of them at once.
 */
@Service
public class PatientSearchLoader {
    /** A kind of search, and the number in the answer. */
    private static final String PHONE = "phone";

    private static final int MOST_NAMES = 100;
    private static final int MOST_OTHERS = 20;

    /**
     * @param words what the user typed
     * @param type {@code name}, {@code hin}, {@code phone}, {@code hinOrPhone} or {@code address}; any other one is a name.
     *             Eight digits are a birth date, unless a phone number is searched
     * @param activeOnly leaves out patients whose status counts as inactive in the clinic
     * @param outOfDomain also finds patients outside the programs of the provider
     */
    public record Search(String words, String type, boolean activeOnly, boolean outOfDomain) { }

    private final DemographicDao patients;
    private final DemographicCustDao charts;
    private final ProviderDao providers;
    private final OscarAppointmentDao appointmentDao;

    public PatientSearchLoader(DemographicDao patients, DemographicCustDao charts, ProviderDao providers,
                               OscarAppointmentDao appointmentDao) {
        this.patients = patients;
        this.charts = charts;
        this.providers = providers;
        this.appointmentDao = appointmentDao;
    }

    /**
     * @param closed the patients whose record is closed to the provider. They are left out before anything else is read
     *               about them, so a list can be shorter than its limit
     * @param withChartNumber adds {@code chartNo}
     */
    public List<Map<String, String>> search(Search search, String providerNo, Set<Integer> closed, boolean withChartNumber) {
        List<Demographic> found = find(search, providerNo).stream()
                .filter(patient -> patient.getDemographicNo() == null || !closed.contains(patient.getDemographicNo())).toList();
        List<Integer> numbers = found.stream().map(Demographic::getDemographicNo).toList();
        Map<Integer, DemographicCust> notes = Objects.requireNonNullElse(charts.findByDemographicNos(new ArrayList<>(numbers)), Map.of());
        boolean withTeam = CarlosProperties.getInstance().isPropertyActive("workflow_enhance");
        Map<String, ProviderSummaryDTO> names = names(found, withTeam ? notes.values() : List.of());
        Map<Integer, String> appointments = withTeam
                ? AppointmentUtil.getNextAppointments(new ArrayList<>(numbers), appointmentDao)
                : Map.of();

        List<Map<String, String>> rows = new ArrayList<>();
        for (Demographic patient : found) {
            Map<String, String> row = row(patient, names);
            if (withChartNumber) {
                row.put("chartNo", StringUtils.trimToEmpty(patient.getChartNo()));
            }
            DemographicCust chart = notes.get(patient.getDemographicNo());
            row.put("alert", chart == null ? "" : Objects.toString(chart.getAlert(), ""));
            if (withTeam) {
                row.put("nextAppointment", appointments.getOrDefault(patient.getDemographicNo(), ""));
                if (chart != null) {
                    putMember(row, "cust1", chart.getNurse(), names);
                    putMember(row, "cust2", chart.getResident(), names);
                    putMember(row, "cust4", chart.getMidwife(), names);
                }
            }
            // The scripts read these two under a second name.
            row.put("provider", row.getOrDefault("providerName", ""));
            row.put("nextAppt", row.getOrDefault("nextAppointment", ""));
            rows.add(row);
        }
        return rows;
    }

    private List<Demographic> find(Search search, String providerNo) {
        boolean everywhere = search.outOfDomain() || !CarlosProperties.getInstance().isProgramsEnabled();
        String words = search.words();
        String type = Objects.toString(search.type(), "name");
        if (!PHONE.equals(type) && words.matches("[0-9]{8}")) {
            String birthday = words.substring(0, 4) + "-" + words.substring(4, 6) + "-" + words.substring(6);
            return patients.searchDemographicByDOB(birthday, MOST_NAMES, 0, providerNo, everywhere);
        }
        List<String> without = search.activeOnly() ? inactive() : null;
        return switch (type) {
            case "hin" -> byHealthNumber(words, without, providerNo, everywhere);
            case PHONE -> byPhone(words, without, providerNo, everywhere);
            case "hinOrPhone" -> byHealthNumberOrPhone(words, without, providerNo, everywhere);
            case "address" -> without == null
                    ? patients.searchDemographicByAddress(words, MOST_OTHERS, 0, providerNo, everywhere)
                    : patients.searchDemographicByAddressAndNotStatus(words, without, MOST_OTHERS, 0, providerNo, everywhere);
            default -> byName(words, without, providerNo, everywhere);
        };
    }

    private static List<String> inactive() {
        String statuses = CarlosProperties.getInstance().getProperty("inactive_statuses", "IN, DE, IC, ID, MO, FI");
        return Arrays.asList(statuses.replaceAll("['\\s]", "").split(","));
    }

    private List<Demographic> byName(String words, List<String> without, String providerNo, boolean everywhere) {
        List<Demographic> found = without == null
                ? patients.searchDemographicByName(words, MOST_NAMES, 0, providerNo, everywhere)
                : patients.searchDemographicByNameAndNotStatus(words, without, MOST_NAMES, 0, providerNo, everywhere);
        if (found.size() == MOST_NAMES) {
            MiscUtils.getLogger().warn("More patients can match than the search returns");
        }
        return found;
    }

    private List<Demographic> byHealthNumber(String number, List<String> without, String providerNo, boolean everywhere) {
        return without == null
                ? patients.searchDemographicByHIN(number, MOST_OTHERS, 0, providerNo, everywhere)
                : patients.searchDemographicByHINAndNotStatus(number, without, MOST_OTHERS, 0, providerNo, everywhere);
    }

    private List<Demographic> byPhone(String number, List<String> without, String providerNo, boolean everywhere) {
        return without == null
                ? patients.searchDemographicByPhone(number, MOST_OTHERS, 0, providerNo, everywhere)
                : patients.searchDemographicByPhoneAndNotStatus(number, without, MOST_OTHERS, 0, providerNo, everywhere);
    }

    /**
     * Ten digits are a health number as well as a phone number. A health number is stored without the groups, the
     * province and the version code it may be typed with, so its digits are searched, and the entry as it was
     * typed for one that was stored so. A patient whom several of these find is listed once.
     */
    private List<Demographic> byHealthNumberOrPhone(String typed, List<String> without, String providerNo, boolean everywhere) {
        String digits = typed.replaceAll("\\D", "");
        Set<String> healthNumbers = new LinkedHashSet<>();
        if (digits.length() == 10) {
            healthNumbers.add(digits);
        }
        healthNumbers.add(typed);

        Map<Integer, Demographic> once = new LinkedHashMap<>();
        Stream.concat(healthNumbers.stream().flatMap(number -> byHealthNumber(number, without, providerNo, everywhere).stream()),
                byPhone(typed, without, providerNo, everywhere).stream())
                .forEach(patient -> once.putIfAbsent(patient.getDemographicNo(), patient));
        return new ArrayList<>(once.values());
    }

    private Map<String, ProviderSummaryDTO> names(List<Demographic> found, Collection<DemographicCust> teams) {
        Set<String> numbers = new LinkedHashSet<>();
        found.forEach(patient -> numbers.add(patient.getProviderNo()));
        teams.stream().filter(Objects::nonNull).forEach(team ->
                Stream.of(team.getNurse(), team.getResident(), team.getMidwife()).map(StringUtils::trimToNull).forEach(numbers::add));
        numbers.removeIf(StringUtils::isEmpty);
        return numbers.isEmpty() ? Map.of() : providers.getProviderSummariesByIds(numbers);
    }

    private static Map<String, String> row(Demographic patient, Map<String, ProviderSummaryDTO> names) {
        Map<String, String> row = new LinkedHashMap<>();
        String number = String.valueOf(patient.getDemographicNo());
        row.put("formattedDob", patient.getFormattedDob());
        row.put("fomattedDob", patient.getFormattedDob()); // several pages still read this spelling
        row.put("formattedName", patient.getFormattedName());
        row.put("demographicNo", number);
        row.put("status", Objects.toString(patient.getPatientStatus(), ""));
        row.put("rosterStatus", Objects.toString(patient.getRosterStatus(), ""));
        row.put("cellPhone", Objects.toString(patient.getCellPhone(), ""));
        row.put(PHONE, Objects.toString(patient.getPhone(), ""));
        row.put("email", Objects.toString(patient.getEmail(), ""));
        row.put("hin", Objects.toString(patient.getHin(), ""));
        row.put("address", Objects.toString(patient.getAddress(), ""));
        row.put("label", row.get("formattedName") + " " + row.get("formattedDob") + " (" + row.get("status") + ")");
        row.put("value", number);
        if (StringUtils.isNotEmpty(patient.getProviderNo())) {
            row.put("providerNo", patient.getProviderNo());
            putName(row, "providerName", patient.getProviderNo(), names);
        }
        return row;
    }

    private static void putMember(Map<String, String> row, String place, String member, Map<String, ProviderSummaryDTO> names) {
        String number = StringUtils.trimToNull(member);
        if (number != null) {
            row.put(place, number);
            putName(row, place + "Name", number, names);
        }
    }

    private static void putName(Map<String, String> row, String key, String provider, Map<String, ProviderSummaryDTO> names) {
        ProviderSummaryDTO known = names.get(provider);
        if (known != null) {
            row.put(key, known.getFormattedName());
        }
    }
}
