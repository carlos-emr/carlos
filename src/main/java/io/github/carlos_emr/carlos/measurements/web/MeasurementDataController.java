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
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.util.StringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action controller for measurement data operations in OpenO EMR.
 * This 2Action class follows the modern Struts2 migration pattern and provides
 * AJAX endpoints for measurement data retrieval, saving, and manipulation.
 * 
 * <p>This controller serves as the primary web interface for measurement operations including:</p>
 * <ul>
 *   <li><strong>Data retrieval</strong>: Getting latest values, historical data by type</li>
 *   <li><strong>Data persistence</strong>: Saving individual measurements and batch updates</li>
 *   <li><strong>AJAX support</strong>: JSON responses for dynamic user interfaces</li>
 *   <li><strong>Security integration</strong>: Proper authorization and audit logging</li>
 * </ul>
 * 
 * <p>The action supports multiple operation modes via the 'action' parameter:</p>
 * <ul>
 *   <li><code>getLatestValues</code>: Retrieve most recent measurements for a patient</li>
 *   <li><code>saveMeasurement</code>: Save a single new measurement</li>
 *   <li><code>saveValues</code>: Batch save multiple measurements</li>
 *   <li><code>getDataByType</code>: Get measurement data filtered by type</li>
 *   <li><code>getMeasurementsByType</code>: Retrieve measurements of specific types</li>
 * </ul>
 * 
 * <p>Security considerations:</p>
 * <ul>
 *   <li>All operations require proper user authentication via {@link LoggedInInfo}</li>
 *   <li>Patient data access is validated through {@link SecurityInfoManager}: read access for the reads, write
 *       access for the saves, each judged on the parsed patient number the request then reads or stores</li>
 *   <li>Input validation and escaping prevents XSS and injection attacks</li>
 * </ul>
 * 
 * @since 2006
 * @see Measurement
 * @see MeasurementDao
 * @see io.github.carlos_emr.carlos.managers.MeasurementManager
 */
@PageController
public class MeasurementDataController extends PageSupport {
    private static final String SUCCESS_KEY = "success";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";
    /**
     * Strict allowlist for measurement type identifiers, aligned with the characters
     * accepted by {@code EctAddMeasurementTypeController} (alphanumeric, underscore, space,
     * dot, comma, question mark, and hyphen) while rejecting quotes, brackets, backslashes,
     * and control characters.
     */
    private static final Pattern VALID_MEASUREMENT_TYPE_PATTERN = Pattern.compile("^[A-Za-z0-9_.,? -]{1,50}$");
    private final MeasurementTypeDao measurementTypeDao;

    public MeasurementDataController(MeasurementDao measurementDao, OscarAppointmentDao appointmentDao,
            SecurityInfoManager securityInfoManager, MeasurementTypeDao measurementTypeDao) {
        this.measurementDao = measurementDao;
        this.appointmentDao = appointmentDao;
        this.securityInfoManager = securityInfoManager;
        this.measurementTypeDao = measurementTypeDao;
    }

    /**
     * Validates that a measurement type code conforms to the strict identifier allowlist.
     *
     * @param type String candidate measurement type code (may be {@code null})
     * @return boolean {@code true} if safe and well-formed, {@code false} otherwise
     */
    public static boolean isValidMeasurementType(String type) {
        return type != null && !type.isBlank() && VALID_MEASUREMENT_TYPE_PATTERN.matcher(type).matches();
    }

    /** DAO for measurement database operations. */
    private final MeasurementDao measurementDao;
    
    /** DAO for appointment-related operations. */
    private final OscarAppointmentDao appointmentDao;
    
    /** Security manager for authorization and audit logging. */
    private final SecurityInfoManager securityInfoManager;

    /** ObjectMapper for JSON operations. */
    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Main action execution method that routes requests based on the 'action' parameter.
     * This method implements the method-based 2Action pattern for handling multiple
     * related operations within a single action class.
     * 
     * <p>Supported action parameter values:</p>
     * <ul>
     *   <li><code>getLatestValues</code> - Default operation, gets latest measurement values</li>
     *   <li><code>saveMeasurement</code> - Saves a single measurement</li>
     *   <li><code>saveValues</code> - Batch saves multiple measurements</li>
     *   <li><code>getDataByType</code> - Gets measurement data filtered by type</li>
     *   <li><code>getMeasurementsByType</code> - Gets measurements of specific types</li>
     * </ul>
     * 
     * @return String Struts2 result string for response handling
     * @throws Exception if there's an error during request processing
     */
    @GetOrPostMapping("/encounter/MeasurementData")
    @RequiresSignIn("checks _demographic and _measurement for the patient")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws Exception {
        String method = request.getParameter("action");
        // The saves come only as the measurement form's POST; the reads stay open to GET.
        if (("saveMeasurement".equals(method) || "saveValues".equals(method)) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if ("getLatestValues".equals(method)) {
            return getLatestValues(request, response);
        } else if ("saveMeasurement".equals(method)) {
            return saveMeasurement(request, response, messages);
        } else if ("saveValues".equals(method)) {
            return saveValues(request, response);
        } else if ("getDataByType".equals(method)) {
            return getDataByType(request, response);
        } else if ("getMeasurementsByType".equals(method)) {
            return getMeasurementsByType(request, response);
        }
        return getLatestValues(request, response);
    }



    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = {"XSS_SERVLET", "IMPROPER_UNICODE"}, justification = "XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink. case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getLatestValues(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // The patient is judged, and then read, by its parsed number before anything else in the request is used.
        int demographicNo = requirePatientAccess(request,
                request.getParameter("demographicNo"), SecurityInfoManager.READ);
        String typeStr = request.getParameter("types");
        String appointmentNo = request.getParameter("appointmentNo");
        int apptNo = 0;
        if (appointmentNo != null && appointmentNo.length() > 0 && !appointmentNo.equalsIgnoreCase("null")) {
            apptNo = Integer.parseInt(appointmentNo);
        }

        int prevApptNo = 0;
        if (apptNo > 0) {
            List<Appointment> appts = appointmentDao.getAppointmentHistory(demographicNo);
            if (appts.size() > 1) {
                for (int x = 0; x < appts.size(); x++) {
                    Appointment appt = appts.get(x);
                    if (appt.getId().intValue() == apptNo && x < appts.size() - 1) {
                        prevApptNo = appts.get(x + 1).getId();
                    }
                }
            }
        }


        String fresh = request.getParameter("fresh");
        HashMap<String, Boolean> freshMap = new HashMap<String, Boolean>();
        if (fresh != null) {
            String tmp[] = fresh.split(",");
            for (int x = 0; x < tmp.length; x++) {
                freshMap.put(tmp[x], true);
            }
        }
        if (typeStr == null || typeStr.isEmpty()) {
            response.setContentType("application/javascript; charset=UTF-8");
            return null;
        }
        String[] types = typeStr.split(",");

        Map<String, Measurement> measurementMap = measurementDao.getMeasurements(demographicNo, types);

        Date nctTs = null;
        Date applanationTs = null;

        StringBuilder script = new StringBuilder();
        for (String key : measurementMap.keySet()) {
            if (!isValidMeasurementType(key)) {
                continue;
            }
            Measurement value = measurementMap.get(key);
            if ((freshMap.get(key) == null) || (freshMap.get(key) != null && value.getAppointmentNo() == apptNo)) {
                String safeKey = SafeEncode.forJavaScriptSource(key);
                String safeDataField = SafeEncode.forJavaScriptSource(value.getDataField());
                script.append("jQuery(\"[measurement='").append(safeKey).append("']\").val(\"")
                        .append(safeDataField).append("\").attr({itemtime: \"").append(value.getCreateDate().getTime())
                        .append("\", appointment_no: \"").append(value.getAppointmentNo()).append("\"});\n");
                if (apptNo > 0 && apptNo == value.getAppointmentNo()) {
                    script.append("jQuery(\"[measurement='").append(safeKey).append("']\").addClass('examfieldwhite');\n");
                }
                if (prevApptNo > 0 && value.getAppointmentNo() == prevApptNo) {
                    script.append("jQuery(\"[measurement='").append(safeKey).append("']\").attr('prev_appt','true');\n");
                }
                if (apptNo > 0 && value.getAppointmentNo() == apptNo) {
                    script.append("jQuery(\"[measurement='").append(safeKey).append("']\").attr('current_appt','true');\n");
                }
                if (key.equals("os_iop_applanation") || key.equals("od_iop_applanation")) {
                    if (applanationTs == null) {
                        applanationTs = value.getDateObserved();
                    } else if (value.getDateObserved().after(applanationTs)) {
                        applanationTs = value.getDateObserved();
                    }
                }
                if (key.equals("os_iop_nct") || key.equals("od_iop_nct")) {
                    if (nctTs == null) {
                        nctTs = value.getDateObserved();
                    } else if (value.getDateObserved().after(nctTs)) {
                        nctTs = value.getDateObserved();
                    }
                }

                if (key.equals("iop_ra") || key.equals("iop_la")) {
                    if (applanationTs == null) {
                        applanationTs = value.getDateObserved();
                    } else if (value.getDateObserved().after(applanationTs)) {
                        applanationTs = value.getDateObserved();
                    }
                }
                if (key.equals("iop_rn") || key.equals("iop_ln")) {
                    if (nctTs == null) {
                        nctTs = value.getDateObserved();
                    } else if (value.getDateObserved().after(nctTs)) {
                        nctTs = value.getDateObserved();
                    }
                }
            }
        }

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        if (applanationTs != null)
            script.append("jQuery(\"#applanation_ts\").html('" + sdf.format(applanationTs) + "');\n");
        if (nctTs != null)
            script.append("jQuery(\"#nct_ts\").html('" + sdf.format(nctTs) + "');\n");

        response.setContentType("application/javascript; charset=UTF-8");
        response.getWriter().print(script);
        return null;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getMeasurementsGroupByDate(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        int demographicNo = requirePatientAccess(request,
                request.getParameter("demographicNo"), SecurityInfoManager.READ);
        String[] types = (request.getParameter("types") != null ? request.getParameter("types") : "").split(",");

        List<Date> measurementDates = measurementDao.getDatesForMeasurements(demographicNo, types);
        HashMap<String, HashMap<String, Measurement>> measurementsMap = new HashMap<String, HashMap<String, Measurement>>();

        for (Date d : measurementDates) {
            Calendar c = Calendar.getInstance();
            c.setTime(d);

            Date outDate = c.getTime();

            if (!measurementsMap.keySet().contains(outDate.getTime() + ""))
                measurementsMap.put(outDate.getTime() + "", measurementDao.getMeasurementsPriorToDate(demographicNo, d));
        }

        boolean isJsonRequest = request.getParameter("json") != null && request.getParameter("json").equalsIgnoreCase("true");

        if (isJsonRequest) {
            String json = objectMapper.writeValueAsString(measurementsMap);
            writeJson(response, json);
        }
        return null;
    }

    /**
     * Both measurement dialogs submit a single ISO calendar day. Preserve the server's local
     * day even across daylight-saving transitions. A malformed or skipped day must never roll
     * into a different date or silently become the current time.
     */
    private static Date observationDate(String[] submitted) {
        if (submitted == null || submitted.length != 1 || submitted[0] == null || submitted[0].length() != 10) {
            return null;
        }
        try {
            var day = LocalDate.parse(submitted[0]);
            if (day.getYear() < 1000) return null; // Minimum year for the native DATETIME column.
            var start = day.atStartOfDay(ZoneId.systemDefault());
            return start.toLocalDate().equals(day) ? Date.from(start.toInstant()) : null;
        } catch (DateTimeParseException _) {
            return null;
        }
    }

    /**
     * Saves a new measurement object to the database.
     * Request object contains the demographic number, appointment number, measurement type, value and instruction.
     * A request that names no valid patient, or a caller without write access to that patient, is refused before
     * anything is stored; the measurement is stored against the patient number the rights check judged.
     *
     * <p>The reading must meet the rule of its measurement type and carry a readable observation date that is not in
     * the future. A refused one is not stored, and the answer lists the reasons.</p>
     *
     * @return JSON object with the boolean {@code success}, and the messages {@code errors} when it is false
     * @throws SecurityException when there is no session, no valid patient number, or no write access to it
     */
    public String saveMeasurement(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws NumberFormatException, IOException {
        int demographicNo = requirePatientAccess(request,
                request.getParameter("demographicNo"), SecurityInfoManager.WRITE);
        // execute() has already refused a non-POST save (strict method invocation routes only execute()).
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String appointmentNoString = request.getParameter("appointmentNo");
        String measurementType = request.getParameter("type");
        String measurementValue = request.getParameter("value");
        String measurementInstruction = request.getParameter("instruction");
        String[] dates = request.getParameterValues("dateObserved");
        Date dateObserved = observationDate(dates);
        if (dateObserved == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            List<String> errors = isValidMeasurementType(measurementType)
                    ? List.of(MessageFormat.format(LocaleUtils.getMessage(request, "errors.invalidDate"), measurementType))
                    : List.of();
            writeJson(response,
                    objectMapper.writeValueAsString(Map.of(SUCCESS_KEY, false, "invalidKeys", List.of("dateObserved"),
                    "errors", errors)));
            return NONE;
        }
        HashMap<String, Object> hashMap = new HashMap<String, Object>();
        int appointmentNo = 0;
        try {
            appointmentNo = Integer.parseInt(appointmentNoString);
        } catch (NumberFormatException e) {
            MiscUtils.getLogger().error("Failed to save measurement - invalid appointment ID", e);
        }
        boolean complete = isValidMeasurementType(measurementType) && !StringUtils.isNullOrEmpty(measurementValue);
        List<String> refusals = complete
                ? refusals(messages, measurementType, measurementInstruction, measurementValue, dates[0]) : List.of();

        if (complete && refusals.isEmpty()) {
            Measurement measurement = new Measurement();
            measurement.setDataField(measurementValue);
            measurement.setType(measurementType);
            measurement.setDateObserved(dateObserved);
            measurement.setDemographicId(demographicNo);
            measurement.setMeasuringInstruction(measurementInstruction);
            measurement.setProviderNo(providerNo);
            measurement.setAppointmentNo(appointmentNo);
            measurementDao.persist(measurement);

            hashMap.put(SUCCESS_KEY, true);
            String json = objectMapper.writeValueAsString(hashMap);
            writeJson(response, json);
        } else {
            hashMap.put(SUCCESS_KEY, false);
            hashMap.put("errors", refusals);
            String json = objectMapper.writeValueAsString(hashMap);
            writeJson(response, json);
        }

        return NONE;
    }

    /**
     * Why a reading typed into the measurement dialog may not be stored, by the rule its type has in the measurement
     * type catalogue: the check of the Health Tracker, so the entry pages agree. The dialog words the unit itself
     * ("in BPMB", or nothing for a blood pressure), and an instruction the catalogue does not have finds no rule;
     * the type then decides.
     *
     * @return the reasons in the user's language as plain text, empty when the reading may be stored
     */
    private List<String> refusals(PageMessages messages,
            String type, String instruction, String value, String dateObserved) {
        List<MeasurementType> rows = measurementTypeDao.findByTypeAndMeasuringInstruction(type, instruction);
        if (rows.isEmpty()) {
            rows = measurementTypeDao.findByType(type);
        }
        String label = rows.isEmpty() ? type : Objects.toString(rows.getFirst().getTypeDisplayName(), type);
        HealthTrackerEntry entry = new HealthTrackerEntry(type, type, label, Objects.toString(instruction, ""), value,
                "", Objects.toString(dateObserved, ""), false);
        EctValidation validation = new EctValidation();
        return new HealthTrackerMeasurementPersister(measurementDao, validation)
                .validate(entry, validation.rulesOf(rows)).stream()
                .map(failure -> messages.text(failure.messageKey(), failure.arguments().toArray()))
                .toList();
    }


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String saveValues(HttpServletRequest request, HttpServletResponse response) throws Exception {
        // Every value is stored against the patient number the write check judged, never the parameter's spelling.
        int demographicNo = requirePatientAccess(request,
                request.getParameter("demographicNo"), SecurityInfoManager.WRITE);
        // execute() has already refused a non-POST save (strict method invocation routes only execute()).
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String strAppointmentNo = request.getParameter("appointmentNo");
        int appointmentNo = Integer.parseInt(strAppointmentNo);

        boolean isJsonRequest = request.getParameter("json") != null && request.getParameter("json").equalsIgnoreCase("true");

        try {

            Enumeration<String> names = request.getParameterNames();
            Map<String, String> measurements = new LinkedHashMap<>();
            List<String> invalidKeys = new ArrayList<>();

            while (names.hasMoreElements()) {
                String key = names.nextElement();
                if (key.equals("action") || key.equals("demographicNo") || key.equals("appointmentNo")
                        || key.equals("json") || key.equals("CSRF-TOKEN"))
                    continue;
                if (!isValidMeasurementType(key)) {
                    invalidKeys.add(key);
                    continue;
                }
                String value = request.getParameter(key);
                if (value != null) {
                    measurements.put(key, value);
                }
            }
            if (!invalidKeys.isEmpty()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                writeJson(response,
                        objectMapper.writeValueAsString(Map.of(SUCCESS_KEY, false, "invalidKeys", invalidKeys)));
                return NONE;
            }
            List<Measurement> batch = new ArrayList<>(measurements.size());
            for (Map.Entry<String, String> entry : measurements.entrySet()) {
                Measurement m = new Measurement();
                m.setComments("");
                m.setDataField(entry.getValue());
                m.setDateObserved(new Date());
                m.setDemographicId(demographicNo);
                m.setMeasuringInstruction("");
                m.setProviderNo(providerNo);
                m.setType(entry.getKey());
                m.setAppointmentNo(appointmentNo);
                batch.add(m);
            }
            // One transaction for the whole batch: a failure part-way through must not leave the
            // earlier rows committed, or the caller's retry of a reported failure would save them twice.
            if (!batch.isEmpty()) {
                measurementDao.batchPersistAtomically(batch);
            }

            if (isJsonRequest) {
                HashMap<String, Object> hashMap = new HashMap<String, Object>();
                hashMap.put(SUCCESS_KEY, true);
                String json = objectMapper.writeValueAsString(hashMap);
                writeJson(response, json);
            }

        } catch (Exception e) {
            HashMap<String, Object> hashMap = new HashMap<String, Object>();
            hashMap.put(SUCCESS_KEY, false);
            MiscUtils.getLogger().error("Couldn't save measurements", e);
            String json = objectMapper.writeValueAsString(hashMap);
            writeJson(response, json);
        }

        return null;
    }

    public String getDataByType(HttpServletRequest request, HttpServletResponse response) throws Exception {
        // The values are the patient's own measurements: the same patient read check as the other reads, before any
        // lookup (an anonymous request reaches no measurement even if LoginFilter were bypassed).
        int demographicNo = requirePatientAccess(request, request.getParameter("demoNo"), SecurityInfoManager.READ);
        String typeList = request.getParameter("typeList");
        String searchDate = request.getParameter("searchDate");
        String[] type_list = typeList.split(",");
        ObjectNode json = objectMapper.createObjectNode();
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        SimpleDateFormat sdf2 = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss");
        Date start = null;
        Date end = null;
        if (null != searchDate && searchDate.length() > 0) {
            if (searchDate.indexOf("-") > -1) {
                start = sdf.parse(searchDate + " 00:00:00");
                end = sdf.parse(searchDate + " 23:59:59");
            }
            if (searchDate.indexOf("/") > -1) {
                start = sdf2.parse(searchDate + " 00:00:00");
                end = sdf2.parse(searchDate + " 23:59:59");
            }
        }
        for (int i = 0; i < type_list.length; i++) {
            List<Measurement> m = measurementDao.findMeasurementByTypeAndDate(demographicNo, type_list[i], start, end);
            if (m.size() > 0) {
                json.put(type_list[i], m.get(0).getDataField());
            } else {
                json.put(type_list[i], "");
            }
        }

        response.setContentType(JSON_CONTENT_TYPE);

        objectMapper.writeValue(response.getWriter(), json);
        return null;
    }

    /**
     * Retrieves all measurement data of a specific type for a demographic.
     * Request object contains the demographic number and measurement type to be searched.
     *
     * <p>Each measurement also carries {@code dateObservedLocal} (yyyy-MM-dd), the observation
     * date in the server's time zone. {@link #saveMeasurement} parses the date-only value the
     * modal posts in that same zone, so the client must not re-derive the calendar day from the
     * epoch-millisecond {@code dateObserved} using its own zone (issue #4421).
     *
     * @return JSON object containing measurement data
     */
    public String getMeasurementsByType(HttpServletRequest request, HttpServletResponse response)
            throws NumberFormatException, IOException {
        int demographicNo = requirePatientAccess(request,
                request.getParameter("demographicNo"), SecurityInfoManager.READ);
        String measurementType = request.getParameter("measurementType");

        ObjectNode json = objectMapper.createObjectNode();
        List<Measurement> measurements = measurementDao.findByType(demographicNo, measurementType);
        if (measurements.isEmpty()) {
            json.put("-1", "No Results Found");
        } else {
            SimpleDateFormat dateOnly = new SimpleDateFormat("yyyy-MM-dd");
            for (Measurement measurement : measurements) {
                ObjectNode measurementJson = objectMapper.valueToTree(measurement);
                Date dateObserved = measurement.getDateObserved();
                if (dateObserved == null) {
                    measurementJson.putNull("dateObservedLocal");
                } else {
                    measurementJson.put("dateObservedLocal", dateOnly.format(dateObserved));
                }
                json.set(String.valueOf(measurement.getId()), measurementJson);
            }
        }

        writeJson(response, json.toString());
        return null;
    }

    /**
     * The patient a read or save names, as the number it then reads or stores, once the caller has the given access
     * to that patient and to that patient's measurements. Three checks, all before any measurement or appointment is
     * read or stored:
     * <ul>
     *   <li>{@code _demographic} for the patient, as this route has always required;</li>
     *   <li>the patient-scoped {@code _measurement} privilege, which governs the patient's measurements across the
     *       module (the REST measurement read and the Health Tracker save check the same);</li>
     *   <li>{@link SecurityInfoManager#isAllowedAccessToPatientRecord}: a patient-specific chart restriction can close
     *       a chart to a provider who otherwise has demographic access, and the measurements are part of that
     *       chart.</li>
     * </ul>
     * Each check judges the parsed number, never the raw parameter: {@code 0123} or {@code +123} reaches patient 123
     * but has no patient-specific privilege row of its own, so checking its spelling would fall back to the general
     * privilege of a caller whom {@code _demographic$123} refuses. A request without a session, or whose parameter is
     * not a positive patient number, is refused before any rights lookup. Callers use the returned number for every
     * lookup and for what they store, never the parameter again.
     *
     * @param rawDemographicNo the request parameter naming the patient
     * @param privilege the access needed to the patient: {@link SecurityInfoManager#READ} for a read,
     *                  {@link SecurityInfoManager#WRITE} for a save
     * @return the patient number to read or store
     * @throws SecurityException when there is no session, no valid patient number, or no such access to the patient,
     *                           its measurements or its chart
     */
    private int requirePatientAccess(HttpServletRequest request, String rawDemographicNo, String privilege) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        int demographicNo;
        try {
            demographicNo = Integer.parseInt(rawDemographicNo);
        } catch (NumberFormatException malformed) {
            demographicNo = 0;
        }
        String patient = Integer.toString(demographicNo);
        if (loggedInInfo == null || demographicNo <= 0
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", privilege, patient)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", privilege, patient)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_measurement)");
        }
        return demographicNo;
    }

    private void writeJson(HttpServletResponse response, String json) throws IOException {
        response.setContentType(JSON_CONTENT_TYPE);
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
    }
}
