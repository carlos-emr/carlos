/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.base.Ascii;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots;
import io.github.carlos_emr.carlos.webserv.rest.to.MeasurementResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EmbeddedMeasurementTo1;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * RESTful web service for measurement data operations in CARLOS EMR.
 * This service provides authenticated access to measurement data through the UI
 * session or OAuth for external integrations, mobile applications, and API consumers.
 * 
 * <p>The service follows REST conventions and provides JSON-based endpoints for:</p>
 * <ul>
 *   <li><strong>Data retrieval</strong>: Getting measurements by type, patient, and date ranges</li>
 *   <li><strong>Data recording</strong>: Adding a new measurement without changing existing clinical history</li>
 *   <li><strong>Security enforcement</strong>: Session/OAuth authentication and patient-scoped authorization</li>
 *   <li><strong>Data transformation</strong>: Converting internal models to API-friendly formats</li>
 *   <li>Corrections archive an immutable reading and record a validated replacement</li>
 *   <li><strong>Type filtering</strong>: Selective measurement retrieval by clinical type</li>
 * </ul>
 * 
 * <p>Security model:</p>
 * <ul>
 *   <li>All endpoints require an authenticated UI session or OAuth 1.0a authentication</li>
 *   <li>Reads require "_measurement" read privileges</li>
 *   <li>Corrections additionally require delete privileges alongside the normal write checks</li>
 *   <li>New measurements require "_measurement" write privileges and patient-record access</li>
 *   <li>Patient demographic access is validated per request</li>
 *   <li>Audit logging tracks all API access</li>
 * </ul>
 * 
 * <p>Data formats:</p>
 * <ul>
 *   <li>Input: JSON with measurement type arrays for reads, or measurement data for writes</li>
 *   <li>Output: {@link MeasurementResponse} objects with measurement collections</li>
 *   <li>All responses include metadata and status information</li>
 * </ul>
 * 
 * <p>Example API usage:</p>
 * <pre>{@code
 * POST /ws/rs/measurements/{demographicNo}
 * Content-Type: application/json
 * 
 * {
 *   "types": ["BP", "WT", "HT"]
 * }
 * }</pre>
 * 
 * @since 2006
 * @see Measurement
 * @see MeasurementResponse
 * @see MeasurementManager
 * @see AbstractServiceImpl
 */
@Path("/measurements")
@Component("measurementService")
@Consumes(MediaType.APPLICATION_JSON)
public class MeasurementService extends AbstractServiceImpl {
    /** Security manager for measurement and patient-record authorization. */
    private SecurityInfoManager securityInfoManager;
    /** Business logic manager for measurement operations. */
    private MeasurementManager measurementManager;
    private DemographicDao demographicDao;
    private MeasurementTypeDao measurementTypeDao;
    private ValidationsDao validationsDao;
    private CdsLegacyProjectionService projections;
    private final EctValidation ectValidation = new EctValidation();

    private static final long MIN_DATETIME_MILLIS = -30610224000000L;
    private static final long MAX_DATETIME_MILLIS = 253402300799000L;
    /**
     * How far ahead of the server clock a dateObserved may be. Readers take the latest dateObserved as
     * the patient's current reading, so a future-dated row would stay "current" until that date passed.
     * The allowance absorbs clock skew between a client that stamps "now" and this server.
     */
    static final long MAX_FUTURE_SKEW_MILLIS = 5L * 60L * 1000L;
    /** The yyyy-MM-dd shape a date-only measurement validation rule accepts. */
    private static final java.util.regex.Pattern DATE_ONLY = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    /** A plain decimal number: optional sign, digits, optional fraction; no exponent, hex or suffix. */
    private static final java.util.regex.Pattern PLAIN_DECIMAL = java.util.regex.Pattern.compile("[-+]?(\\d+(\\.\\d*)?|\\.\\d+)");

    /** Common request fields plus the original id required only for a correction. */
    private static final String FIELD_ID = "id";
    private static final String FIELD_TYPE = "type";
    private static final String FIELD_DATA = "dataField";
    private static final String FIELD_COMMENTS = "comments";
    private static final String FIELD_INSTRUCTION = "measuringInstruction";
    private static final String FIELD_DATE_OBSERVED = "dateObserved";
    private static final Set<String> ACCEPTED_FIELDS =
            Set.of(FIELD_TYPE, FIELD_DATA, FIELD_COMMENTS, FIELD_INSTRUCTION, FIELD_DATE_OBSERVED);
    private static final int TYPE_MAX_LENGTH = 50;
    // Live and archived readings use MEDIUMTEXT. Keep the native-entry limit unchanged.
    static final int API_DATA_FIELD_MAX_LENGTH = 4_000;
    /** Width of the comments and measuringInstruction columns. */
    private static final int TEXT_COLUMN_MAX_LENGTH = 255;
    private static final String INVALID_DATE_OBSERVED = "INVALID_DATE_OBSERVED";

    /**
     * The REST and SOAP endpoints that carry the CDS projection guard keep a public no-argument
     * constructor (CdsEndpointProjectionInjectionUnitTest pins it), so collaborators arrive through
     * the required setters below rather than through a constructor.
     */
    public MeasurementService() {
        // Collaborators are set by Spring through the @Autowired setters.
    }

    @Autowired
    public void setSecurityInfoManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
    }

    @Autowired
    public void setMeasurementManager(MeasurementManager measurementManager) {
        this.measurementManager = Objects.requireNonNull(measurementManager);
    }

    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = Objects.requireNonNull(demographicDao);
    }

    @Autowired
    public void setMeasurementTypeDao(MeasurementTypeDao measurementTypeDao) {
        this.measurementTypeDao = Objects.requireNonNull(measurementTypeDao);
    }

    @Autowired
    public void setValidationsDao(ValidationsDao validationsDao) {
        this.validationsDao = Objects.requireNonNull(validationsDao);
    }

    /** Required: every patient-scoped read and write passes the CDS projection guard. */
    @Autowired
    public void setCdsLegacyProjectionService(CdsLegacyProjectionService projections) {
        this.projections = Objects.requireNonNull(projections);
    }

    /**
     * Retrieves measurements of specified types for a patient via REST API.
     * This endpoint accepts a JSON payload containing measurement type codes and returns
     * matching measurement data for the specified patient.
     * 
     * <p>Request format:</p>
     * <pre>{@code
     * {
     *   "types": ["BP", "WT", "HT", "GLU"]
     * }
     * }</pre>
     * 
     * <p>Security requirements:</p>
     * <ul>
     *   <li>Authenticated UI session or valid OAuth 1.0a authentication token</li>
     *   <li>"_measurement" read privilege</li>
     *   <li>Access to the specified patient's demographic data</li>
     * </ul>
     * 
     * <p>Response includes all measurements of the requested types for the patient,
     * transformed into API-friendly format with metadata.</p>
     * 
     * @param json ObjectNode containing array of measurement type codes to retrieve
     * @param demoId Integer the patient's demographic ID from the URL path
     * @return MeasurementResponse containing matching measurements and metadata
     * @throws BadRequestException (HTTP 400) if the patient identifier is missing or nonpositive
     * @throws ForbiddenException if measurement or patient-record access is denied
     * 
     * @see MeasurementResponse
     * @see MeasurementManager#getMeasurementByType(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, List)
     */
    @POST
    @Path("/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public MeasurementResponse getMeasurements(ObjectNode json, @PathParam("demographicNo") Integer demoId) {
        if (demoId == null || demoId <= 0) {
            throw new BadRequestException("Invalid demographic identifier");
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        // The URL is client-controlled. Enforce patient-specific measurement rights
        // and demographic/eChart record restrictions before accessing any data.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", demoId.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoId)) {
            throw new ForbiddenException("Access Denied: measurement or patient-record access is restricted");
        }
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        MeasurementResponse response = new MeasurementResponse();
        ArrayNode jsonArray = (ArrayNode) json.get("types");
        List<String> typesList = new ArrayList<>();
        for (int i = 0; i < jsonArray.size(); i++) {
            typesList.add(jsonArray.get(i).asText());
        }
        String[] types = typesList.toArray(new String[0]);
        if (types.length < 1) {
            return response;
        }

        List<Measurement> measurements = measurementManager.getMeasurementByType(loggedInInfo, demoId, new ArrayList<String>(Arrays.asList(types)));
        response.addMeasurements(measurements);
        return response;
    }

    /**
     * Records a new measurement for a patient without changing any existing measurement.
     *
     * <p>{@code dataField} may be up to {@value #API_DATA_FIELD_MAX_LENGTH} characters, further
     * limited by the type's configured validation rule; {@code comments} and
     * {@code measuringInstruction} are limited to 255, the width of their columns.</p>
     *
     * <p>The type is resolved against the configured measurement types. With a
     * {@code measuringInstruction}, the type and instruction must name one configured type. Without
     * one, the type alone must: a type configured with several instructions (the seeded FEET, for one) is refused
     * with {@code INSTRUCTION_REQUIRED}. The reading is stored under the configured spelling of the
     * type and instruction, not the caller's.</p>
     *
     * <p>{@code dateObserved} defaults to now, so a new reading becomes the patient's current one.
     * A value more than five minutes ahead of the server clock is refused with
     * {@code DATE_OBSERVED_IN_FUTURE}, since it would rank as the current reading until that time.
     * It is stored to the whole second, the precision of its column. A request that repeats a
     * reading with the same patient, provider, type, instruction, value, comments and
     * {@code dateObserved} returns the active reading. A match found only in the archive
     * returns HTTP 409 with the JSON code {@code MEASUREMENT_ARCHIVED}.</p>
     *
     * <p>An optional field sent as JSON {@code null} is treated as left out. {@code type} and
     * {@code dataField} are required and are refused when {@code null}.</p>
     *
     * <p>A 400 refusal or archived retry has a JSON body {@code {"code": ..., "message": ...}}.
     * HTTP 403 (privilege, patient access or provider identity), 404 (patient) and 500
     * (invalid validation configuration) use the server's standard error response.
     * A structured care projection conflict returns HTTP 409 with a plain-text explanation.</p>
     *
     * @param json measurement fields: required {@code type} and {@code dataField}, and optional
     *             {@code comments}, {@code measuringInstruction}, and epoch-millisecond
     *             {@code dateObserved}
     * @param demoId patient identifier
     * @return a detached snapshot of the recorded (or already stored) measurement
     * @throws BadRequestException if identifiers or measurement fields are invalid
     * @throws ForbiddenException if the caller lacks measurement write or patient access
     */
    @POST
    @Path("/{demographicNo}/new")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public EmbeddedMeasurementTo1 addMeasurement(JsonNode json, @PathParam("demographicNo") Integer demoId) {
        // Order matters: the request shape is refused before any privilege check or lookup, and the
        // caller's rights are checked before the patient's existence is revealed.
        ObjectNode fields = requireWellFormedRequest(json, demoId, false);
        String comments = optionalText(fields, FIELD_COMMENTS, TEXT_COLUMN_MAX_LENGTH);
        String instruction = optionalText(fields, FIELD_INSTRUCTION, TEXT_COLUMN_MAX_LENGTH);
        Long observedAt = optionalDateObserved(fields);
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        String providerNo = requireWriteAccess(loggedInInfo, demoId);
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        Measurement measurement = buildReading(demoId, providerNo, fields.get(FIELD_TYPE).textValue(),
                fields.get(FIELD_DATA).textValue(), instruction, comments == null ? "" : comments,
                new Date(truncateToSecond(observedAt == null ? System.currentTimeMillis() : observedAt)));
        // A retry of a request whose response was lost repeats its dateObserved, so only a dated
        // request can be a repeat. The manager checks and inserts under the patient's row lock, so two
        // overlapping identical requests still store one reading.
        Measurement saved;
        try {
            saved = observedAt == null
                    ? measurementManager.addMeasurement(loggedInInfo, measurement)
                    : measurementManager.addMeasurementUnlessStored(loggedInInfo, measurement);
        } catch (MeasurementManager.ArchivedReadingConflict conflict) {
            throw new WebApplicationException(Response.status(Response.Status.CONFLICT)
                    .type(MediaType.APPLICATION_JSON).entity(java.util.Map.of("code", "MEASUREMENT_ARCHIVED",
                            "message", "This reading has been archived. Reload the measurement history.")).build());
        }
        return EmbeddedRecordSnapshots.measurement(loggedInInfo, saved);
    }

    /** The archived id is the original measurement id, not the archive table's surrogate key. */
    public record CorrectionResponse(int archivedId, EmbeddedMeasurementTo1 measurement) { }

    /** Correct a reading by replacing it atomically. The original type and patient cannot change. */
    @PUT
    @Path("/{demographicNo}")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public CorrectionResponse correctMeasurement(JsonNode json, @PathParam("demographicNo") Integer demoId) {
        ObjectNode fields = requireWellFormedRequest(json, demoId, true);
        JsonNode id = fields.path(FIELD_ID);
        if (!id.isIntegralNumber() || !id.canConvertToInt() || id.intValue() <= 0) {
            throw badRequest("INVALID_ID", "A positive measurement id is required");
        }
        String comments = optionalText(fields, FIELD_COMMENTS, TEXT_COLUMN_MAX_LENGTH);
        String instruction = optionalText(fields, FIELD_INSTRUCTION, TEXT_COLUMN_MAX_LENGTH);
        Long observed = optionalDateObserved(fields);
        LoggedInInfo caller = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(caller, "_measurement", "d", null)
                || !securityInfoManager.hasPrivilege(caller, "_measurement", "d", demoId.toString())) {
            throw new ForbiddenException("Measurement correction requires delete access");
        }
        String provider = requireWriteAccess(caller, demoId);
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        Measurement saved;
        try {
            saved = measurementManager.correctMeasurement(caller, demoId, id.intValue(), original -> {
                if (fields.has(FIELD_TYPE) && !original.getType().equals(fields.get(FIELD_TYPE).textValue())) {
                    throw badRequest("TYPE_MISMATCH", "A correction cannot change measurement type");
                }
                return buildReading(demoId, provider, original.getType(), fields.get(FIELD_DATA).textValue(),
                        instruction == null ? original.getMeasuringInstruction() : instruction,
                        comments == null ? original.getComments() : comments,
                        observed == null ? original.getDateObserved() : new Date(truncateToSecond(observed)));
            });
        } catch (MeasurementManager.CorrectionConflict conflict) {
            throw new WebApplicationException(Response.status(Response.Status.CONFLICT)
                    .type(MediaType.APPLICATION_JSON).entity(java.util.Map.of("code", "CORRECTION_CONFLICT",
                            "message", "Measurement already archived or requires correction at its source")).build());
        }
        if (saved == null) throw new NotFoundException("Measurement not found");
        return new CorrectionResponse(id.intValue(), EmbeddedRecordSnapshots.measurement(caller, saved));
    }

    /** The id-in-path spelling uses the same correction transaction and permissions as PUT. */
    @POST
    @Path("/{demographicNo}/{measurementId}/correct")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    public Correction correctMeasurement(JsonNode body, @PathParam("demographicNo") Integer demoId,
                                         @PathParam("measurementId") int originalId) {
        ObjectNode fields = requireWellFormedRequest(body, demoId, false);
        CorrectionResponse result = correctMeasurement(fields.deepCopy().put(FIELD_ID, originalId), demoId);
        return new Correction(result.archivedId(), result.measurement());
    }

    public record Correction(int archivedMeasurementId, EmbeddedMeasurementTo1 measurement) { }

    private Measurement buildReading(int demoId, String providerNo, String type, String value,
                                     String instruction, String comments, Date observed) {
        MeasurementType configured = resolveType(type, instruction);
        validateMeasurementValue(configured, value);
        Measurement measurement = new Measurement();
        measurement.setType(configured.getType());
        measurement.setDemographicId(demoId);
        measurement.setProviderNo(providerNo);
        measurement.setDataField(value);
        measurement.setComments(comments);
        measurement.setMeasuringInstruction(Objects.toString(configured.getMeasuringInstruction(), ""));
        measurement.setDateObserved(observed);
        return measurement;
    }

    /** Both writes require a value. Only corrections can inherit the original type or supply an id. */
    private static ObjectNode requireWellFormedRequest(JsonNode body, Integer demoId, boolean correction) {
        if (demoId == null || demoId <= 0) {
            throw badRequest("INVALID_PATIENT", "Invalid demographic identifier");
        }
        if (!(body instanceof ObjectNode json)) {
            throw badRequest("INVALID_REQUEST", "Measurement data is required");
        }
        for (var field = json.fieldNames(); field.hasNext();) {
            String name = field.next();
            if (!ACCEPTED_FIELDS.contains(name) && !(correction && FIELD_ID.equals(name))) {
                throw badRequest("UNSUPPORTED_FIELD", "Unsupported measurement field");
            }
        }
        if ((!correction || json.has(FIELD_TYPE)) && !isNonBlankText(json, FIELD_TYPE, TYPE_MAX_LENGTH)) {
            throw badRequest("INVALID_TYPE", "A valid measurement type is required");
        }
        if (!isNonBlankText(json, FIELD_DATA, API_DATA_FIELD_MAX_LENGTH)) {
            throw badRequest("INVALID_VALUE", "A valid measurement dataField is required");
        }
        return json;
    }

    private static int characterCount(String text) {
        return text.codePointCount(0, text.length());
    }

    private static boolean isNonBlankText(ObjectNode json, String field, int maxLength) {
        if (!json.has(field) || !json.get(field).isTextual()) return false;
        String value = json.get(field).textValue();
        // Legacy validation treats trim-empty input as optional and skips its rule.
        return !value.trim().isBlank() && characterCount(value) <= maxLength;
    }

    /** The caller's dateObserved in epoch milliseconds, or {@code null} when it was left out. */
    private static Long optionalDateObserved(ObjectNode json) {
        if (!json.hasNonNull(FIELD_DATE_OBSERVED)) {
            return null;
        }
        if (!json.get(FIELD_DATE_OBSERVED).isIntegralNumber() || !json.get(FIELD_DATE_OBSERVED).canConvertToLong()) {
            throw badRequest(INVALID_DATE_OBSERVED, "dateObserved must be epoch milliseconds");
        }
        long timestamp = json.get(FIELD_DATE_OBSERVED).longValue();
        if (timestamp < MIN_DATETIME_MILLIS || timestamp > MAX_DATETIME_MILLIS) {
            throw badRequest(INVALID_DATE_OBSERVED, "dateObserved is outside the supported database DATETIME range");
        }
        if (timestamp > System.currentTimeMillis() + MAX_FUTURE_SKEW_MILLIS) {
            throw badRequest("DATE_OBSERVED_IN_FUTURE", "dateObserved is in the future");
        }
        return timestamp;
    }

    /**
     * Checks measurement write and patient-record access, then that the patient exists and the caller
     * has a provider identity to file the reading under.
     *
     * @return the caller's provider number
     */
    private String requireWriteAccess(LoggedInInfo loggedInInfo, Integer demoId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", demoId.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoId)) {
            throw new ForbiddenException("Access Denied: measurement or patient-record access is restricted");
        }
        if (demographicDao.getDemographicById(demoId) == null) {
            throw new NotFoundException("Patient not found");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            throw new ForbiddenException("A provider identity is required to record a measurement");
        }
        return providerNo;
    }

    private static long truncateToSecond(long millis) {
        return millis - Math.floorMod(millis, 1000L);
    }

    /** A 400 whose JSON body names the refusal, so a client can tell its causes apart. */
    private static BadRequestException badRequest(String code, String message) {
        return new BadRequestException(jakarta.ws.rs.core.Response.status(jakarta.ws.rs.core.Response.Status.BAD_REQUEST)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(java.util.Map.of("code", code, "message", message))
                .build());
    }

    private static String optionalText(ObjectNode json, String field, int maxLength) {
        // JSON null is "not sent", as many client serializers write an unset optional field.
        if (!json.hasNonNull(field)) {
            return null;
        }
        if (!json.get(field).isTextual() || characterCount(json.get(field).textValue()) > maxLength) {
            throw badRequest("INVALID_" + Ascii.toUpperCase(field), "Invalid measurement " + field);
        }
        return json.get(field).textValue();
    }

    /**
     * Finds the one configured type a request names. Rows that agree on instruction and validation
     * rule are the same type configured twice (the seeds carry LMP twice) and count as one.
     */
    // FindSecBugs IMPROPER_UNICODE: clinic-authored measuring instructions are display text used to group configured rows.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Locale-independent grouping of clinical instructions, not an access decision")
    private MeasurementType resolveType(String type, String instruction) {
        List<MeasurementType> rows = instruction == null
                ? measurementTypeDao.findByType(type)
                : measurementTypeDao.findByTypeAndMeasuringInstruction(type, instruction);
        if (rows == null || rows.isEmpty()) {
            throw badRequest("UNKNOWN_TYPE", "Unknown measurement type or measuringInstruction");
        }
        java.util.Map<List<String>, MeasurementType> distinct = new java.util.LinkedHashMap<>();
        for (MeasurementType row : rows) {
            distinct.putIfAbsent(Arrays.asList(
                    row.getMeasuringInstruction() == null ? "" : row.getMeasuringInstruction().toLowerCase(java.util.Locale.ROOT),
                    row.getValidation() == null ? "" : row.getValidation().trim()), row);
        }
        if (distinct.size() != 1) {
            throw instruction == null
                    ? badRequest("INSTRUCTION_REQUIRED", "measuringInstruction is required for this type")
                    : badRequest("AMBIGUOUS_TYPE", "The type and measuringInstruction match more than one configured type");
        }
        return distinct.values().iterator().next();
    }

    private void validateMeasurementValue(MeasurementType configured, String value) {
        String validationId = configured.getValidation();

        // A configured type without a validation rule is permitted.
        if (validationId == null || validationId.isBlank()) {
            return;
        }

        final int id;
        try {
            id = Integer.parseInt(validationId.trim());
        } catch (NumberFormatException _) {
            throw new InternalServerErrorException("Invalid measurement validation configuration");
        }

        Validations rule = validationsDao.find(id);
        if (rule == null) {
            throw new InternalServerErrorException("Measurement validation rule not found");
        }

        int length = characterCount(value);
        int maxLength = rule.getMaxLength() == null ? 0 : rule.getMaxLength();
        int minLength = rule.getMinLength() == null ? 0 : rule.getMinLength();
        String regex = rule.getRegularExp();
        boolean dateOnly = Boolean.TRUE.equals(rule.isDate());

        try {
            if (!meetsNumericRule(rule, value)
                    || (maxLength != 0 && length > maxLength)
                    || (minLength != 0 && length < minLength)
                    || !ectValidation.matchRegExp(regex, value)
                    || (isBloodPressureRule(configured, rule) && !ectValidation.isValidBloodPressure(regex, value))
                    // SimpleDateFormat.parse stops at the first unparsed character, so the shape is
                    // checked too: "2026-01-01x" must not pass as a date.
                    || (dateOnly && !(DATE_ONLY.matcher(value).matches() && ectValidation.isDate(value)))) {
                throw badRequest("VALUE_REJECTED", "Measurement value violates its configured validation rules");
            }
        } catch (java.util.regex.PatternSyntaxException _) {
            throw new InternalServerErrorException("Invalid measurement validation configuration");
        }
    }

    /**
     * Whether the configured type is validated as a blood pressure: the BP type (as the form save
     * path decides it) or any type using the seeded "Blood Pressure" rule.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive match of a configured type code and rule name; not a security or authorization decision. See docs/static-analysis-workflows.md
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive match of a configured type code and rule name; not a security or authorization decision")
    private static boolean isBloodPressureRule(MeasurementType configured, Validations rule) {
        return "BP".equalsIgnoreCase(configured.getType())
                || (rule.getName() != null && "Blood Pressure".equalsIgnoreCase(rule.getName().strip()));
    }

    private static boolean meetsNumericRule(Validations rule, String value) {
        double min = rule.getMinValue() == null ? 0.0 : rule.getMinValue();
        double max = rule.getMaxValue() == null ? 0.0 : rule.getMaxValue();
        // A 0/0 pair disables the legacy range check. Some bounded rules omit the numeric flag.
        boolean bounded = min != 0.0 || max != 0.0;
        if (!bounded && !Boolean.TRUE.equals(rule.isNumeric())) return true;

        String trimmed = value.strip();
        if (!PLAIN_DECIMAL.matcher(trimmed).matches() || !Double.isFinite(Double.parseDouble(trimmed))) {
            return false;
        }
        // Compare the submitted decimal itself. A double can round an out-of-range
        // value to a boundary, including a tiny negative value to negative zero.
        BigDecimal decimal = new BigDecimal(trimmed);
        if ("Numeric Value greater than or equal to 0".equals(rule.getName()) && decimal.signum() < 0) {
            return false;
        }
        return !bounded || (decimal.compareTo(BigDecimal.valueOf(min)) >= 0
                && decimal.compareTo(BigDecimal.valueOf(max)) <= 0);
    }
}
