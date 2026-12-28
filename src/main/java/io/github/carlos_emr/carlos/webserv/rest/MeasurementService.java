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
 * Modifications made by CARLOS Contributors in 2026: enforce CDS maintenance and disclosure compatibility.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.base.Ascii;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.EmbeddedRecordSnapshots;
import io.github.carlos_emr.carlos.webserv.rest.to.MeasurementResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EmbeddedMeasurementTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestInternalServerErrorException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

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
 *   <li><strong>Corrections</strong>: Archiving an immutable reading and recording a validated replacement</li>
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
 *   <li>Output: {@link MeasurementResponse} objects with measurement collections for reads, or detached {@link EmbeddedMeasurementTo1} snapshots for writes</li>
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
 *
 * POST /ws/services/measurements/{demographicNo}/new
 * Content-Type: application/json
 *
 * {
 *   "type": "BP",
 *   "dataField": "122/80",
 *   "measuringInstruction": "sitting position",
 *   "comments": "Seated clinic reading",
 *   "dateObserved": 1770000000000
 * }
 * }</pre>
 *
 * @since 2006
 * @see Measurement
 * @see MeasurementResponse
 * @see EmbeddedMeasurementTo1
 * @see MeasurementManager
 * @see AbstractServiceImpl
 */
@Component("measurementService")
@RequestMapping(value = "/measurements", consumes = MediaType.APPLICATION_JSON_VALUE)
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
    java.util.function.LongSupplier currentTimeMillis = System::currentTimeMillis;
    private TransactionOperations entryTransaction;

    /** Begin after request checks, so validation time never becomes part of an entry timestamp. */
    @Autowired
    public void setTransactionManager(PlatformTransactionManager transactions) {
        var template = new TransactionTemplate(transactions);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        entryTransaction = template;
    }

    /** Maximum UTF-8 JSON payload size accepted on measurement write and correction endpoints. */
    private static final int MAX_REQUEST_BYTES = 524_288;
    private static final ObjectReader STRICT_JSON_READER =
            new ObjectMapper()
                    .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readerFor(JsonNode.class);
    /**
     * How far ahead of the server clock a dateObserved may be. Readers take the latest dateObserved as
     * the patient's current reading, so a future-dated row would stay "current" until that date passed.
     * The allowance absorbs clock skew between a client that stamps "now" and this server.
     */
    static final long MAX_FUTURE_SKEW_MILLIS = 5L * 60L * 1000L;
    /** The yyyy-MM-dd shape a date-only measurement validation rule accepts. */
    private static final java.util.regex.Pattern DATE_ONLY = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    /** A plain decimal number: optional sign, digits, optional fraction; no exponent, hex, suffix or dangling dot. */
    private static final java.util.regex.Pattern PLAIN_DECIMAL = java.util.regex.Pattern.compile("[-+]?(\\d+(\\.\\d+)?|\\.\\d+)");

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
    private static final int PROVIDER_NO_MAX_LENGTH = 6;
    private static final String INVALID_DATE_OBSERVED = "INVALID_DATE_OBSERVED";
    private static final String INVALID_REQUEST = "INVALID_REQUEST";
    private static final String MEASUREMENT_DATA_REQUIRED = "Measurement data is required";
    private static final String INVALID_DEMOGRAPHIC_ID = "Invalid demographic identifier";
    /** Widest lower DATETIME bound across all ZoneOffset timezones (1000-01-01 00:00:00 +18:00). */
    private static final long GLOBAL_MIN_DATETIME_MILLIS =
            MeasurementManagerImpl.GLOBAL_MIN_DATETIME_MILLIS;
    /** Upper pre-auth DATETIME envelope (9999-12-31T23:59:59Z); anything higher is rejected as INVALID_DATE_OBSERVED. */
    private static final long MAX_DATETIME_MILLIS = 253402300799000L;

    /**
     * The REST and SOAP endpoints that carry the CDS projection guard keep a public no-argument
     * constructor (CdsEndpointProjectionInjectionUnitTest pins it), so collaborators arrive through
     * the required setters below rather than through a constructor.
     *
     * @since 2026-11-28
     */
    public MeasurementService() {
        // Collaborators are set by Spring through the @Autowired setters.
    }

    /**
     * Sets the security manager used to authorize measurement reads, writes, and chart access.
     *
     * @param securityInfoManager SecurityInfoManager required security privilege service
     * @throws NullPointerException if {@code securityInfoManager} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setSecurityInfoManager(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
    }

    /**
     * Sets the business manager used to retrieve and persist clinical measurements.
     *
     * @param measurementManager MeasurementManager required measurement manager
     * @throws NullPointerException if {@code measurementManager} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setMeasurementManager(MeasurementManager measurementManager) {
        this.measurementManager = Objects.requireNonNull(measurementManager);
    }

    /**
     * Sets the demographic DAO used to verify patient existence on measurement writes.
     *
     * @param demographicDao DemographicDao required demographic repository
     * @throws NullPointerException if {@code demographicDao} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = Objects.requireNonNull(demographicDao);
    }

    /**
     * Sets the measurement type DAO used to resolve configured types and measuring instructions.
     *
     * @param measurementTypeDao MeasurementTypeDao required measurement-type repository
     * @throws NullPointerException if {@code measurementTypeDao} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setMeasurementTypeDao(MeasurementTypeDao measurementTypeDao) {
        this.measurementTypeDao = Objects.requireNonNull(measurementTypeDao);
    }

    /**
     * Sets the validations DAO used to load measurement validation rules.
     *
     * @param validationsDao ValidationsDao required validation-rule repository
     * @throws NullPointerException if {@code validationsDao} is {@code null}
     * @since 2026-11-28
     */
    @Autowired
    public void setValidationsDao(ValidationsDao validationsDao) {
        this.validationsDao = Objects.requireNonNull(validationsDao);
    }

    /**
     * Sets the CDS projection guard required on every patient-scoped read and write.
     *
     * @param projections CdsLegacyProjectionService required CDS projection compatibility service
     * @throws NullPointerException if {@code projections} is {@code null}
     * @since 2026-11-28
     */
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
     * @throws RestBadRequestException (HTTP 400) if the patient identifier or types payload is invalid
     * @throws RestForbiddenException if measurement or patient-record access is denied
     *
     * @see MeasurementResponse
     * @see MeasurementManager#getMeasurementByType(io.github.carlos_emr.carlos.utility.LoggedInInfo, Integer, List)
     */
    @PostMapping(value = "/{demographicNo}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public MeasurementResponse getMeasurements(@RequestBody(required = false) ObjectNode json,
            @PathVariable("demographicNo") Integer demoId) {
        if (demoId == null || demoId <= 0) {
            throw new RestBadRequestException(INVALID_DEMOGRAPHIC_ID);
        }
        if (json == null) {
            throw new RestBadRequestException("Invalid measurement types request");
        }
        JsonNode rawTypes = json.get("types");
        if (!(rawTypes instanceof ArrayNode jsonArray)) {
            throw new RestBadRequestException("Invalid measurement types array");
        }
        List<String> typesList = new ArrayList<>(jsonArray.size());
        for (int i = 0; i < jsonArray.size(); i++) {
            JsonNode entry = jsonArray.get(i);
            if (entry == null || !entry.isTextual()) {
                throw new RestBadRequestException("Measurement type entries must be strings");
            }
            typesList.add(entry.textValue());
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        // The URL is client-controlled. Enforce patient-specific measurement rights
        // and demographic/eChart record restrictions before accessing any data.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", demoId.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoId)) {
            throw new RestForbiddenException("Access Denied: measurement or patient-record access is restricted");
        }
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        MeasurementResponse response = new MeasurementResponse();
        if (typesList.isEmpty()) {
            return response;
        }

        List<Measurement> measurements = measurementManager.getMeasurementByType(
                loggedInInfo, demoId, new ArrayList<>(typesList));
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
     * It is stored to the whole-second database {@code DATETIME} representation. A request that
     * repeats a reading already stored with the same patient, provider, type, instruction,
     * case-sensitive value and comments, and whole-second {@code dateObserved} returns that active
     * reading. A match found only in the archive returns HTTP 409 with the JSON code
     * {@code MEASUREMENT_ARCHIVED}.</p>
     *
     * <p>An optional field sent as JSON {@code null} is treated as left out. {@code type} and
     * {@code dataField} are required and are refused when {@code null}.</p>
     *
     * <p>A 400 refusal or archived retry has a JSON body {@code {"code": ..., "message": ...}}.
     * HTTP 403 (privilege, patient access or provider identity), 404 (patient) and 500
     * (invalid validation configuration) use the server's standard error response.
     * A structured care projection conflict returns HTTP 409 with a plain-text explanation.</p>
     *
     * @param json JsonNode JSON object containing measurement fields: required {@code type} and
     *             {@code dataField}, and optional {@code comments}, {@code measuringInstruction},
     *             and epoch-millisecond {@code dateObserved}
     * @param demoId Integer the patient's demographic identifier
     * @return EmbeddedMeasurementTo1 a detached snapshot of the recorded (or already stored) measurement
     * @throws RestBadRequestException (HTTP 400) if identifiers, request fields, type, or value are invalid
     * @throws RestForbiddenException (HTTP 403) if the caller lacks measurement write privilege, patient access, or a valid provider identity
     * @throws RestNotFoundException (HTTP 404) if the patient does not exist
     * @throws RestHttpException (HTTP 409) if the patient's structured care cannot be projected or the reading is archived
     * @throws RestInternalServerErrorException (HTTP 500) if the type's validation configuration is invalid
     * @since 2026-11-28
     */
    public EmbeddedMeasurementTo1 addMeasurement(JsonNode json, Integer demoId) {
        // Order matters: the request shape is refused before any privilege check or lookup, and the
        // caller's rights and provider identity are checked before the patient's existence is revealed.
        ObjectNode fields = requireWellFormedRequest(json, demoId, false);
        String comments = optionalText(fields, FIELD_COMMENTS, TEXT_COLUMN_MAX_LENGTH, true);
        final long nowMillis = currentTimeMillis.getAsLong();
        String instruction = optionalText(fields, FIELD_INSTRUCTION, TEXT_COLUMN_MAX_LENGTH, false);
        Long observedEpochMillis = optionalDateObservedEpochMillis(fields, nowMillis);
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        String providerNo = requireWriteAccess(loggedInInfo, demoId);
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        String value = fields.get(FIELD_DATA).textValue();
        MeasurementType configured = resolveType(fields.get(FIELD_TYPE).textValue(), instruction);
        validateMeasurementValue(configured, value);

        Long canonicalObservedMillis = observedEpochMillis == null
                ? null
                : Long.valueOf(canonicalizeDateObserved(observedEpochMillis));

        Measurement measurement = new Measurement();
        measurement.setType(configured.getType());
        measurement.setDemographicId(demoId);
        measurement.setProviderNo(providerNo);
        measurement.setDataField(value);
        measurement.setComments(comments == null ? "" : comments);
        measurement.setMeasuringInstruction(Objects.toString(configured.getMeasuringInstruction(), ""));
        Measurement saved;
        try {
            saved = entryTransaction.execute(status -> {
                // Take the type lock before sampling time. SOAP cannot advance through this
                // second while this transaction is waiting for a patient lock or committing.
                measurementTypeDao.lockForMeasurementEntry(configured.getId());
                MeasurementManagerImpl.populateWriteTimestamps(
                        measurement, canonicalObservedMillis, currentTimeMillis.getAsLong(), measurementManager);
                return canonicalObservedMillis == null
                        ? measurementManager.addMeasurement(loggedInInfo, measurement)
                        : measurementManager.addMeasurementUnlessStored(loggedInInfo, measurement);
            });
        } catch (MeasurementManager.ArchivedReadingConflict conflict) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.APPLICATION_JSON).body(java.util.Map.of("code", "MEASUREMENT_ARCHIVED",
                            "message", "This reading has been archived. Reload the measurement history.")));
        } catch (IllegalArgumentException ex) {
            if (MeasurementManagerImpl.PATIENT_NOT_FOUND_MESSAGE.equals(ex.getMessage())) {
                throw new RestNotFoundException("Patient not found");
            }
            throw ex;
        }
        return EmbeddedRecordSnapshots.measurement(loggedInInfo, saved);
    }

    /**
     * Records a new clinical measurement for a patient via the HTTP stream.
     *
     * <p>Parses the JSON body strictly (rejecting malformed JSON, duplicate object keys, trailing
     * tokens, and oversized payloads with HTTP 400 {@code INVALID_REQUEST}) before delegating to
     * {@link #addMeasurement(JsonNode, Integer)}.</p>
     *
     * @param requestBody InputStream raw HTTP request entity stream
     * @param demoId Integer the patient's demographic identifier from the URL path
     * @return EmbeddedMeasurementTo1 a detached snapshot of the recorded (or already stored) measurement
     * @throws RestBadRequestException (HTTP 400) if JSON syntax, duplicate keys, identifiers, request fields, type, or value are invalid
     * @throws RestForbiddenException (HTTP 403) if the caller lacks measurement write privilege, patient access, or a valid provider identity
     * @throws RestNotFoundException (HTTP 404) if the patient does not exist
     * @throws RestHttpException (HTTP 409) if the patient's structured care cannot be projected or the reading is archived
     * @throws RestInternalServerErrorException (HTTP 500) if the type's validation configuration is invalid
     * @since 2026-11-28
     */
    @PostMapping(value = "/{demographicNo}/new",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public EmbeddedMeasurementTo1 addMeasurement(
            InputStream requestBody, @PathVariable("demographicNo") Integer demoId) {
        return addMeasurement(parseStrictJsonBody(requestBody, demoId), demoId);
    }

    /** The archived id is the original measurement id, not the archive table's surrogate key. */
    public record CorrectionResponse(int archivedId, EmbeddedMeasurementTo1 measurement) { }

    /** Correct a reading by replacing it atomically. The original type and patient cannot change. */
    public CorrectionResponse correctMeasurement(JsonNode json, Integer demoId) {
        ObjectNode fields = requireWellFormedRequest(json, demoId, true);
        JsonNode id = fields.path(FIELD_ID);
        if (!id.isIntegralNumber() || !id.canConvertToInt() || id.intValue() <= 0) {
            throw badRequest("INVALID_ID", "A positive measurement id is required");
        }
        String comments = optionalText(fields, FIELD_COMMENTS, TEXT_COLUMN_MAX_LENGTH, true);
        final long nowMillis = currentTimeMillis.getAsLong();
        String instruction = optionalText(fields, FIELD_INSTRUCTION, TEXT_COLUMN_MAX_LENGTH, false);
        Long observed = optionalDateObservedEpochMillis(fields, nowMillis);
        LoggedInInfo caller = getLoggedInInfo();
        if (!securityInfoManager.hasPrivilege(caller, "_measurement", "d", null)
                || !securityInfoManager.hasPrivilege(caller, "_measurement", "d", demoId.toString())) {
            throw new RestForbiddenException("Measurement correction requires delete access");
        }
        String provider = requireWriteAccess(caller, demoId);
        projections.requireRestSupported(demoId, Set.of("CareElements"));
        Long canonicalObserved = observed == null ? null : Long.valueOf(canonicalizeDateObserved(observed));
        Measurement saved;
        try {
            saved = measurementManager.correctMeasurement(caller, demoId, id.intValue(), original -> {
                if (fields.has(FIELD_TYPE) && !original.getType().equals(fields.get(FIELD_TYPE).textValue())) {
                    throw badRequest("TYPE_MISMATCH", "A correction cannot change measurement type");
                }
                Measurement replacement = buildReading(demoId, provider, original.getType(),
                        fields.get(FIELD_DATA).textValue(),
                        instruction == null ? original.getMeasuringInstruction() : instruction,
                        comments == null ? original.getComments() : comments,
                        canonicalObserved == null ? original.getDateObserved() : new Date(canonicalObserved));
                // The manager truncates both timestamps. Only new readings default an unknown
                // observation time to the entry time. Corrections must preserve that distinction.
                replacement.setCreateDate(new Date(currentTimeMillis.getAsLong()));
                return replacement;
            });
        } catch (MeasurementManager.CorrectionConflict conflict) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.APPLICATION_JSON).body(java.util.Map.of("code", "CORRECTION_CONFLICT",
                            "message", "Measurement already archived or requires correction at its source")));
        }
        if (saved == null) throw new RestNotFoundException("Measurement not found");
        return new CorrectionResponse(id.intValue(), EmbeddedRecordSnapshots.measurement(caller, saved));
    }

    /**
     * Corrects an existing clinical measurement via the HTTP stream, applying strict bounded
     * JSON parsing before delegating to {@link #correctMeasurement(JsonNode, Integer)}.
     *
     * @param requestBody InputStream raw HTTP request entity stream
     * @param demoId Integer the patient's demographic identifier from the URL path
     * @return CorrectionResponse the archived measurement ID and detached replacement snapshot
     * @since 2026-12-13
     */
    @PutMapping(value = "/{demographicNo}",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public CorrectionResponse correctMeasurement(
            InputStream requestBody, @PathVariable("demographicNo") Integer demoId) {
        return correctMeasurement(parseStrictJsonBody(requestBody, demoId), demoId);
    }

    /** The id-in-path spelling uses the same correction transaction and permissions as PUT. */
    public Correction correctMeasurement(JsonNode body, Integer demoId, int originalId) {
        ObjectNode fields = requireWellFormedRequest(body, demoId, false);
        CorrectionResponse result = correctMeasurement(fields.deepCopy().put(FIELD_ID, originalId), demoId);
        return new Correction(result.archivedId(), result.measurement());
    }

    /**
     * Corrects an existing clinical measurement by path ID via the HTTP stream, applying
     * strict bounded JSON parsing before delegating to {@link #correctMeasurement(JsonNode, Integer, int)}.
     *
     * @param requestBody InputStream raw HTTP request entity stream
     * @param demoId Integer the patient's demographic identifier from the URL path
     * @param originalId int the original measurement ID from the URL path
     * @return Correction the archived measurement ID and detached replacement snapshot
     * @since 2026-12-13
     */
    @PostMapping(value = "/{demographicNo}/{measurementId}/correct",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public Correction correctMeasurement(
            InputStream requestBody, @PathVariable("demographicNo") Integer demoId,
            @PathVariable("measurementId") int originalId) {
        return correctMeasurement(parseStrictJsonBody(requestBody, demoId), demoId, originalId);
    }

    public record Correction(int archivedMeasurementId, EmbeddedMeasurementTo1 measurement) { }

    private static JsonNode parseStrictJsonBody(InputStream requestBody, Integer demoId) {
        if (demoId == null || demoId <= 0) {
            throw badRequest("INVALID_PATIENT", INVALID_DEMOGRAPHIC_ID);
        }
        if (requestBody == null) {
            throw badRequest(INVALID_REQUEST, MEASUREMENT_DATA_REQUIRED);
        }
        final byte[] payload = readBoundedPayload(requestBody);
        if (payload.length == 0) {
            throw badRequest(INVALID_REQUEST, MEASUREMENT_DATA_REQUIRED);
        }
        try {
            return STRICT_JSON_READER.readValue(payload);
        } catch (IOException _) {
            throw badRequest(INVALID_REQUEST, "Malformed JSON request body");
        }
    }

    private static byte[] readBoundedPayload(InputStream in) {
        try {
            byte[] data = in.readNBytes(MAX_REQUEST_BYTES + 1);
            if (data.length > MAX_REQUEST_BYTES) {
                throw badRequest(INVALID_REQUEST, "Request body exceeds maximum size");
            }
            return data;
        } catch (IOException _) {
            throw badRequest(INVALID_REQUEST, "Malformed JSON request body");
        }
    }

    private Measurement buildReading(int demoId, String providerNo, String type, String value,
                                     String instruction, String comments, Date observed) {
        MeasurementType configured = resolveType(type, instruction);
        validateMeasurementValue(configured, value);
        measurementTypeDao.lockForMeasurementEntry(configured.getId());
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
            throw badRequest("INVALID_PATIENT", INVALID_DEMOGRAPHIC_ID);
        }
        if (!(body instanceof ObjectNode json)) {
            throw badRequest(INVALID_REQUEST, MEASUREMENT_DATA_REQUIRED);
        }
        for (var field = json.fieldNames(); field.hasNext();) {
            String name = field.next();
            if (!ACCEPTED_FIELDS.contains(name) && !(correction && FIELD_ID.equals(name))) {
                throw badRequest("UNSUPPORTED_FIELD", "Unsupported measurement field");
            }
        }
        if ((!correction || json.has(FIELD_TYPE)) && !isNonBlankText(json, FIELD_TYPE, TYPE_MAX_LENGTH, false)) {
            throw badRequest("INVALID_TYPE", "A valid measurement type is required");
        }
        if (!isNonBlankText(json, FIELD_DATA, API_DATA_FIELD_MAX_LENGTH, true)) {
            throw badRequest("INVALID_VALUE", "A valid measurement dataField is required");
        }
        return json;
    }

    private static int characterCount(String text) {
        return text.codePointCount(0, text.length());
    }

    private static boolean isNonBlankText(ObjectNode json, String field, int maxLength, boolean allowLineWhitespace) {
        if (!json.has(field) || !json.get(field).isTextual()) {
            return false;
        }
        String text = json.get(field).textValue();
        // Check both isBlank (Unicode whitespace) and trim().isEmpty() (ASCII <= 0x20), plus control/surrogate guards.
        return !text.isBlank()
                && !text.trim().isEmpty()
                && characterCount(text) <= maxLength
                && !MeasurementManager.containsDisallowedTextCharacters(text, allowLineWhitespace);
    }

    /** Pre-auth validation of optional {@code dateObserved} epoch milliseconds without collaborator access. */
    private static Long optionalDateObservedEpochMillis(ObjectNode json, long nowMillis) {
        if (!json.hasNonNull(FIELD_DATE_OBSERVED)) {
            return null;
        }
        if (!json.get(FIELD_DATE_OBSERVED).isIntegralNumber() || !json.get(FIELD_DATE_OBSERVED).canConvertToLong()) {
            throw badRequest(INVALID_DATE_OBSERVED, "dateObserved must be epoch milliseconds");
        }
        long timestamp = json.get(FIELD_DATE_OBSERVED).longValue();
        if (timestamp < GLOBAL_MIN_DATETIME_MILLIS || timestamp > MAX_DATETIME_MILLIS) {
            throw badRequest(INVALID_DATE_OBSERVED, "dateObserved is outside the supported database DATETIME range");
        }
        if (timestamp > nowMillis + MAX_FUTURE_SKEW_MILLIS) {
            throw badRequest("DATE_OBSERVED_IN_FUTURE", "dateObserved is in the future");
        }
        return Long.valueOf(timestamp);
    }

    /** Canonicalizes a validated {@code dateObserved} in the persistence timezone, rejecting out-of-range dates. */
    private long canonicalizeDateObserved(long timestamp) {
        // optionalDateObservedEpochMillis already checked the exact instant against the clock.
        // Whole-second truncation can only leave it unchanged or move it earlier.
        try {
            return MeasurementManagerImpl.canonicalDatabaseEpochMillis(timestamp, measurementManager);
        } catch (IllegalArgumentException _) {
            throw badRequest(INVALID_DATE_OBSERVED, "dateObserved is outside the supported database DATETIME range");
        }
    }

    /**
     * Checks measurement write privilege, patient-record access, and caller provider identity before
     * checking whether the patient exists.
     *
     * @return the caller's validated provider number
     */
    private String requireWriteAccess(LoggedInInfo loggedInInfo, Integer demoId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", demoId.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demoId)) {
            throw new RestForbiddenException("Access Denied: measurement or patient-record access is restricted");
        }
        String providerNo = loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            throw new RestForbiddenException("A provider identity is required to record a measurement");
        }
        String trimmedProviderNo = providerNo.trim();
        if (characterCount(trimmedProviderNo) > PROVIDER_NO_MAX_LENGTH
                || MeasurementManager.containsDisallowedTextCharacters(trimmedProviderNo, false)) {
            throw new RestForbiddenException("A valid provider identity is required to record a measurement");
        }
        if (demographicDao.getDemographicById(demoId) == null) {
            throw new RestNotFoundException("Patient not found");
        }
        return trimmedProviderNo;
    }

    /** A 400 whose JSON body names the refusal, so a client can tell its causes apart. */
    private static RestBadRequestException badRequest(String code, String message) {
        return new RestBadRequestException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body(java.util.Map.of("code", code, "message", message)));
    }

    private static String optionalText(ObjectNode json, String field, int maxLength, boolean allowLineWhitespace) {
        // JSON null is "not sent", as many client serializers write an unset optional field.
        if (!json.hasNonNull(field)) {
            return null;
        }
        if (!json.get(field).isTextual()
                || characterCount(json.get(field).textValue()) > maxLength
                || MeasurementManager.containsDisallowedTextCharacters(json.get(field).textValue(), allowLineWhitespace)) {
            throw badRequest("INVALID_" + Ascii.toUpperCase(field), "Invalid measurement " + field);
        }
        return json.get(field).textValue();
    }

    /**
     * Total order used when collapsing duplicate {@link MeasurementType} configuration rows whose
     * type, measuring instruction, and validation rule differ only by letter case or outer rule
     * whitespace. Prefers the lowest database {@code id} so retries always pick the same canonical
     * spelling regardless of un-ordered DAO query results.
     */
    private static final java.util.Comparator<MeasurementType> REPRESENTATIVE_TYPE_ORDER =
            java.util.Comparator.comparing(
                    MeasurementType::getId,
                    java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder()))
            .thenComparing(
                    MeasurementType::getType,
                    java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))
            .thenComparing(row -> row.getMeasuringInstruction() == null ? "" : row.getMeasuringInstruction())
            .thenComparing(row -> row.getValidation() == null ? "" : row.getValidation().trim());

    /**
     * Finds the one configured type a request names. Filters DAO results in Java so accent-folding
     * or pad-space database collations (e.g. {@code utf8mb4_general_ci}) never match a different
     * type or instruction, while duplicate seed rows sharing the same type, instruction, and
     * validation rule collapse deterministically to the lowest-id row.
     */
    private MeasurementType resolveType(String type, String instruction) {
        List<MeasurementType> rows = instruction == null
                ? measurementTypeDao.findByType(type)
                : measurementTypeDao.findByTypeAndMeasuringInstruction(type, instruction);
        if (rows == null || rows.isEmpty()) {
            throw badRequest("UNKNOWN_TYPE", "Unknown measurement type or measuringInstruction");
        }
        java.util.Map<List<String>, MeasurementType> distinct = collectDistinctMatchingTypes(rows, type, instruction);
        if (distinct.isEmpty()) {
            throw badRequest("UNKNOWN_TYPE", "Unknown measurement type or measuringInstruction");
        }
        if (distinct.size() != 1) {
            throw instruction == null
                    ? badRequest("INSTRUCTION_REQUIRED", "measuringInstruction is required for this type")
                    : badRequest("AMBIGUOUS_TYPE", "The type and measuringInstruction match more than one configured type");
        }
        return distinct.values().iterator().next();
    }

    private static java.util.Map<List<String>, MeasurementType> collectDistinctMatchingTypes(
            List<MeasurementType> rows, String type, String instruction) {
        java.util.Map<List<String>, MeasurementType> distinct = new java.util.LinkedHashMap<>();
        java.util.function.BinaryOperator<MeasurementType> pickRepresentative =
                java.util.function.BinaryOperator.minBy(REPRESENTATIVE_TYPE_ORDER);
        for (MeasurementType row : rows) {
            if (matchesRequestedTypeAndInstruction(row, type, instruction)) {
                String rowInstruction = row.getMeasuringInstruction() == null ? "" : row.getMeasuringInstruction();
                List<String> key = Arrays.asList(
                        row.getType().toLowerCase(java.util.Locale.ROOT),
                        rowInstruction.toLowerCase(java.util.Locale.ROOT),
                        row.getValidation() == null ? "" : row.getValidation().trim());
                distinct.merge(key, row, pickRepresentative);
            }
        }
        return distinct;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean matchesRequestedTypeAndInstruction(
            MeasurementType row, String type, String instruction) {
        if (row == null || row.getType() == null || !row.getType().equalsIgnoreCase(type)) {
            return false;
        }
        String rowInstruction = row.getMeasuringInstruction() == null ? "" : row.getMeasuringInstruction();
        return instruction == null || rowInstruction.equalsIgnoreCase(instruction);
    }

    private void validateMeasurementValue(MeasurementType configured, String value) {
        String validationId = configured.getValidation();

        // A configured type without a validation rule is permitted.
        if (validationId == null || validationId.isBlank()) {
            return;
        }
        Validations rule = loadRequiredValidationRule(validationId);
        try {
            if (!matchesValidationRule(configured, rule, value)) {
                throw badRequest("VALUE_REJECTED", "Measurement value violates its configured validation rules");
            }
        } catch (java.util.regex.PatternSyntaxException _) {
            throw new RestInternalServerErrorException("Invalid measurement validation configuration");
        }
    }

    private Validations loadRequiredValidationRule(String validationId) {
        final int id;
        try {
            id = Integer.parseInt(validationId.trim());
        } catch (NumberFormatException _) {
            throw new RestInternalServerErrorException("Invalid measurement validation configuration");
        }
        Validations rule = validationsDao.find(id);
        if (rule == null) {
            throw new RestInternalServerErrorException("Measurement validation rule not found");
        }
        return rule;
    }

    private boolean matchesValidationRule(MeasurementType configured, Validations rule, String value) {
        Double rawMin = rule.getMinValue();
        Double rawMax = rule.getMaxValue();
        boolean hasBoundedRange = !((rawMin == null && rawMax == null)
                || (rawMin != null && rawMax != null && rawMin.doubleValue() == 0.0 && rawMax.doubleValue() == 0.0));
        int length = characterCount(value);
        int maxLength = Objects.requireNonNullElse(rule.getMaxLength(), 0);
        int minLength = Objects.requireNonNullElse(rule.getMinLength(), 0);
        String regex = rule.getRegularExp();
        Boolean numeric = rule.isNumeric();
        boolean requiresNumeric = Boolean.TRUE.equals(numeric) || hasBoundedRange;
        boolean dateOnly = Boolean.TRUE.equals(rule.isDate());
        boolean hasRegex = regex != null && !regex.isBlank();
        boolean bloodPressureRule = isBloodPressureValidation(configured, rule);

        // Evaluate Pattern.compile(regex) directly rather than ectValidation.matchRegExp, whose
        // GenericValidator.isBlankOrNull(value) calls String.trim() and would skip control-padded text.
        // Validate blood pressure via isValidBloodPressureReading rather than ectValidation.isValidBloodPressure,
        // which logs clinical systolic/diastolic values (PHI / CRLF) and permits negative integers.
        return (maxLength == 0 || length <= maxLength)
                && (minLength == 0 || length >= minLength)
                && (!hasRegex || java.util.regex.Pattern.compile(regex).matcher(value).matches())
                && (!bloodPressureRule || isValidBloodPressureReading(value))
                && ectValidation.isNumeric(numeric, value)
                // isNumeric and isInRange use Double.valueOf, which trims whitespace and takes NaN,
                // Infinity, hex ("0x1p3") and type suffixes ("5d"). Require an unpadded plain decimal,
                // and evaluate one-sided or two-sided bounds without coercing null to 0.0.
                && (!requiresNumeric || satisfiesNumericBounds(rule, value, rawMin, rawMax, hasBoundedRange))
                // SimpleDateFormat.parse stops at the first unparsed character, so the shape is
                // checked too: "2026-01-01x" must not pass as a date.
                && (!dateOnly || (DATE_ONLY.matcher(value).matches() && ectValidation.isDate(value)));
    }

    private static boolean isValidBloodPressureReading(String value) {
        int slashIndex = value.indexOf('/');
        if (slashIndex <= 0 || slashIndex != value.lastIndexOf('/') || slashIndex + 1 >= value.length()) {
            return false;
        }
        String systolicPart = value.substring(0, slashIndex);
        String diastolicPart = value.substring(slashIndex + 1);
        if (!isUnsignedAsciiDigits(systolicPart) || !isUnsignedAsciiDigits(diastolicPart)) {
            return false;
        }
        int systolic;
        int diastolic;
        try {
            systolic = Integer.parseInt(systolicPart);
            diastolic = Integer.parseInt(diastolicPart);
        } catch (NumberFormatException _) {
            return false;
        }
        return systolic >= diastolic && systolic <= 300;
    }

    private static boolean isUnsignedAsciiDigits(String text) {
        // The caller has already required one or more characters on both sides of the slash.
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    private static boolean satisfiesNumericBounds(
            Validations rule, String value, Double rawMin, Double rawMax, boolean hasBoundedRange) {
        if (!isPlainDecimal(value)) {
            return false;
        }
        // Compare the decimal we will store. A double can round an out-of-range reading onto a limit.
        BigDecimal parsed = new BigDecimal(value);
        if ("Numeric Value greater than or equal to 0".equals(rule.getName()) && parsed.signum() < 0) {
            return false;
        }
        if (!hasBoundedRange) {
            return true;
        }
        return (rawMin == null || parsed.compareTo(BigDecimal.valueOf(rawMin)) >= 0)
                && (rawMax == null || parsed.compareTo(BigDecimal.valueOf(rawMax)) <= 0);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean isBloodPressureValidation(MeasurementType configured, Validations rule) {
        return "BP".equalsIgnoreCase(configured.getType())
                || (rule.getName() != null && "Blood Pressure".equalsIgnoreCase(rule.getName().trim()));
    }

    private static boolean isPlainDecimal(String value) {
        return PLAIN_DECIMAL.matcher(value).matches() && Double.isFinite(Double.parseDouble(value));
    }
}
