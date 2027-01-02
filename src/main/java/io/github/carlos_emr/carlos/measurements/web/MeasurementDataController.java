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
package io.github.carlos_emr.carlos.measurements.web;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementPersister;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** The measurement window of a form: the patient's readings of one type, and a new one for the chart. */
@Controller
public class MeasurementDataController {
    /** What the administration accepts as the name of a type. */
    private static final Pattern TYPE = Pattern.compile("[A-Za-z0-9_.,? -]{1,50}");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final SecurityInfoManager securityInfoManager;
    private final MeasurementDao measurementDao;
    private final MeasurementTypeDao measurementTypeDao;
    private final HealthTrackerMeasurementPersister entries;
    private final MeasurementPersister readings;

    public MeasurementDataController(SecurityInfoManager securityInfoManager, MeasurementDao measurementDao,
                                     MeasurementTypeDao measurementTypeDao,
                                     HealthTrackerMeasurementPersister entries, MeasurementPersister readings) {
        this.securityInfoManager = securityInfoManager;
        this.measurementDao = measurementDao;
        this.measurementTypeDao = measurementTypeDao;
        this.entries = entries;
        this.readings = readings;
    }

    /**
     * Answers each reading under its number, with its day in the time zone of the server as {@code dateObservedLocal}.
     * {@link #save} files a day in that zone; a browser in another one would make a different day of the time (#4421).
     */
    @PostMapping("/encounter/MeasurementDataByType")
    @RequiresSignIn("checks _demographic and _measurement for the patient")
    public void listByType(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                           @RequestParam String measurementType) throws IOException {
        int patient = patient(request, user, SecurityInfoManager.READ);

        ObjectNode found = JSON.createObjectNode();
        for (Measurement measurement : measurementDao.findByType(patient, measurementType)) {
            Date observed = measurement.getDateObserved();
            ObjectNode reading = JSON.valueToTree(measurement);
            reading.put("dateObservedLocal", observed == null ? null : ConversionUtils.toDateString(observed));
            found.set(measurement.getId().toString(), reading);
        }
        if (found.isEmpty()) {
            found.put("-1", "No Results Found");
        }
        JsonResponseWriter.write(response, found);
    }

    /** Files the reading, or answers why the rule of its type does not allow it. */
    @PostMapping("/encounter/MeasurementDataSave")
    @RequiresSignIn("checks _demographic and _measurement for the patient")
    public void save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                     PageMessages messages, @ModelAttribute MeasurementDataForm form) throws IOException {
        int patient = patient(request, user, SecurityInfoManager.WRITE);
        if (form.type() == null || !TYPE.matcher(form.type()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Date observed = startOfDay(form.dateObserved());
        if (observed == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            refuse(response, List.of(messages.text("errors.invalidDate", form.type())));
            return;
        }
        if (StringUtils.isNullOrEmpty(form.value())) {
            refuse(response, List.of());
            return;
        }
        List<String> reasons = reasonsAgainst(form, messages);
        if (!reasons.isEmpty()) {
            refuse(response, reasons);
            return;
        }

        Measurement reading = new Measurement();
        reading.setDemographicId(patient);
        reading.setProviderNo(user.getLoggedInProviderNo());
        reading.setAppointmentNo(form.appointmentNo() == null ? 0 : form.appointmentNo());
        reading.setType(form.type());
        reading.setDataField(form.value());
        reading.setMeasuringInstruction(form.instruction());
        reading.setDateObserved(observed);
        readings.add(user, List.of(reading));
        JsonResponseWriter.write(response, Map.of("success", true));
    }

    private static void refuse(HttpServletResponse response, List<String> reasons) throws IOException {
        JsonResponseWriter.write(response, Map.of("success", false, "errors", reasons));
    }

    /** The patient of the request, whose measurements the user may read or write. */
    private int patient(HttpServletRequest request, LoggedInInfo user, String right) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_demographic", right);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_measurement", right);
        return Integer.parseInt(patient);
    }

    /** Midnight in the time zone of the server, or null for a text that is no day there. */
    private static Date startOfDay(String text) {
        if (text == null) {
            return null;
        }
        try {
            LocalDate day = LocalDate.parse(text);
            var start = day.atStartOfDay(ZoneId.systemDefault());
            // The column holds the years 1000 to 9999, and a zone that crossed the date line has skipped a day.
            boolean storable = day.getYear() >= 1000 && day.getYear() <= 9999 && start.toLocalDate().equals(day);
            return storable ? Date.from(start.toInstant()) : null;
        } catch (DateTimeParseException noDay) {
            return null;
        }
    }

    /**
     * What the rule of the type says against the reading, in the user's language. The window words the unit itself
     * ("in BPMB", or nothing for a blood pressure): the catalogue may not have that instruction, and then the rule of
     * the type decides.
     */
    private List<String> reasonsAgainst(MeasurementDataForm form, PageMessages messages) {
        List<MeasurementType> types =
                measurementTypeDao.findByTypeAndMeasuringInstruction(form.type(), form.instruction());
        if (types.isEmpty()) {
            types = measurementTypeDao.findByType(form.type());
        }
        String label = types.isEmpty() ? form.type()
                : Objects.toString(types.getFirst().getTypeDisplayName(), form.type());
        var entry = new HealthTrackerEntry(form.type(), form.type(), label, Objects.toString(form.instruction(), ""),
                form.value(), "", form.dateObserved(), false);
        return entries.validate(entry, new EctValidation().rulesOf(types)).stream()
                .map(failure -> messages.text(failure.messageKey(), failure.arguments().toArray()))
                .toList();
    }
}
