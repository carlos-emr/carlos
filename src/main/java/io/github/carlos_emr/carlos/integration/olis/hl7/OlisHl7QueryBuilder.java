/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.hl7;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Writes the HL7 v2.3.1 {@code SPQ^Znn^SPQ_Q08} query messages of the OLIS Interface Specification R01.33: the
 * {@code MSH}, {@code ZSH} and {@code SPR} segments and, to fetch the next part of an answer, {@code DSC}.
 *
 * <p>The parameters stand in the order of the printed examples (section 10.3.2). All parts of a composite parameter
 * are sent, empty ones too, and a simple parameter without a value is left out (section 10.2.4.7). What the
 * parameters matrix (Table 60) calls mandatory is checked here, so that OLIS never gets a query it must refuse.</p>
 *
 * @since 2026-12-20
 */
public class OlisHl7QueryBuilder {

    /** HL7 version of every OLIS message. */
    public static final String HL7_VERSION = "2.3.1";

    /** Longest given name of a substitute decision maker ({@code @ZSD.1}). */
    public static final int MAX_DECISION_MAKER_FIRST_NAME = 20;

    /** Longest last name of a substitute decision maker ({@code @ZSD.2}). */
    public static final int MAX_DECISION_MAKER_LAST_NAME = 30;

    private static final String RECEIVING_APPLICATION = "^OLIS^X500";
    private static final String PERSON_TABLE = "HL70347";
    private static final int MAX_QUERY_TAG = 32;
    private static final int MAX_GIVEN_NAME = 20;
    private static final int MAX_REQUEST_CODES = 100;
    private static final int MAX_RESULT_CODES = 200;

    private static final DateTimeFormatter HL7_TS_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssZ");
    private static final DateTimeFormatter HL7_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd");

    private final Clock clock;

    /**
     * Constructs the query builder using UTC system clock.
     */
    public OlisHl7QueryBuilder() {
        this(Clock.systemUTC());
    }

    /**
     * Constructs the query builder with an injected clock.
     *
     * @param clock Clock UTC clock for deterministic message timestamps
     */
    public OlisHl7QueryBuilder(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Escapes the HL7 delimiters ({@code \}, {@code |}, {@code ^}, {@code ~},
     * {@code &amp;}) and removes all ASCII control characters (including {@code \r} and {@code \n})
     * so dynamic inputs can never inject HL7 segments or fields.
     *
     * @param raw String untrusted or dynamic field text (nullable)
     * @return String HL7-escaped text (empty string when {@code raw} is null)
     */
    public static String escapeHl7Field(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                continue;
            }
            switch (ch) {
                case '\\':
                    out.append("\\E\\");
                    break;
                case '|':
                    out.append("\\F\\");
                    break;
                case '^':
                    out.append("\\S\\");
                    break;
                case '~':
                    out.append("\\R\\");
                    break;
                case '&':
                    out.append("\\T\\");
                    break;
                default:
                    out.append(ch);
                    break;
            }
        }
        return out.toString();
    }

    /**
     * Writes the query message for a request.
     *
     * @param request              OlisHl7QueryRequest what is asked
     * @param sendingApplication   String identifier that Ontario Health gave this system ({@code OID:instance}, MSH-3)
     * @param conformanceId        String conformance identifier that Ontario Health gave the product (MSH-4)
     * @param messageControlId     String MSH-10 control ID (generated UUID if null/blank)
     * @param requestingHic        OlisHl7RequestingHic custodian who asks; for {@code Z04} the practitioner whose
     *                             results are asked for (mandatory for {@code Z01}, {@code Z02} and {@code Z04})
     * @param initiatingPerson     OlisHl7InitiatingPerson person who starts the query, or {@code null} when nobody
     *                             at this site sees the answer
     * @return String ER7 message whose segments end with a carriage return
     * @throws OlisValidationException when something is missing that OLIS requires
     */
    public String buildQuery(
            OlisHl7QueryRequest request,
            String sendingApplication,
            String conformanceId,
            String messageControlId,
            OlisHl7RequestingHic requestingHic,
            OlisHl7InitiatingPerson initiatingPerson) {
        Objects.requireNonNull(request, "request");
        if (!OlisHl7RequestingHic.isOrganizationIdentifier(sendingApplication)) {
            throw new OlisValidationException(
                    "The OLIS settings need the system identifier from Ontario Health, in the form OID:instance");
        }
        if (conformanceId == null || conformanceId.isBlank()) {
            throw new OlisValidationException("The OLIS settings need the conformance identifier from Ontario Health");
        }
        String controlId = (messageControlId == null || messageControlId.isBlank())
                ? UUID.randomUUID().toString()
                : messageControlId.trim();
        OlisHl7QueryProfile profile = request.getProfile();

        StringBuilder message = new StringBuilder(1024);
        message.append("MSH|^~\\&|^").append(value(sendingApplication)).append("^ISO|")
                .append(value(conformanceId)).append('|')
                .append(RECEIVING_APPLICATION).append("||")
                .append(localTime(clock.instant())).append("||SPQ^")
                .append(profile.getCode()).append("^SPQ_Q08|")
                .append(value(controlId)).append("|P|")
                .append(HL7_VERSION).append("||||||8859/1\r");
        if (initiatingPerson != null) {
            message.append("ZSH|").append(value(initiatingPerson.localIdentifier())).append('|')
                    .append(value(initiatingPerson.fullName())).append('\r');
        }
        message.append("SPR|").append(queryTag(controlId)).append('|')
                .append(profile.getResponseFormat()).append('|')
                .append(profile.getStoredProcedure()).append("^^HL70471|")
                .append(String.join("~", parameters(request, requestingHic))).append('\r');
        if (request.getContinuationPointer() != null) {
            // OLIS gets its own pointer back exactly as it was in its answer.
            message.append("DSC|").append(displayable(request.getContinuationPointer()).replace("|", "")).append('\r');
        }
        return message.toString();
    }

    private static List<String> parameters(OlisHl7QueryRequest request, OlisHl7RequestingHic requestingHic) {
        List<String> parameters = new ArrayList<>();
        switch (request.getProfile()) {
            case Z01 -> {
                addPeriod(parameters, request);
                addPatientIdentifier(parameters, request);
                addPatientSexAndBirthDate(parameters, request);
                addRequestingHic(parameters, request, requestingHic);
                addConsentOverride(parameters, request);
                addCodes(parameters, request);
                addQuantityLimit(parameters, request);
            }
            case Z02 -> {
                addPatientIdentifier(parameters, request);
                addRequestingHic(parameters, request, requestingHic);
                addConsentOverride(parameters, request);
                addPlacerGroupNumber(parameters, request);
            }
            case Z04 -> {
                addPeriod(parameters, request);
                addRequestingHic(parameters, request, requestingHic);
                addCodes(parameters, request);
                addQuantityLimit(parameters, request);
            }
            case Z05 -> {
                addOrganization(parameters, "ZBR.8.6", request.getDestinationLabLicense(), "destination laboratory");
                addPeriod(parameters, request);
                addQuantityLimit(parameters, request);
            }
            case Z06 -> {
                addPeriod(parameters, request);
                addOrganization(parameters, "ORC.21.6", request.getFacilityId(), "ordering facility");
                addQuantityLimit(parameters, request);
            }
            case Z07, Z08 -> {
                addPeriod(parameters, request);
                addQuantityLimit(parameters, request);
            }
            case Z50 -> {
                add(parameters, "PID.5.1", request.getPatientLastName());
                add(parameters, "PID.5.2", request.getPatientFirstName());
                add(parameters, "PID.5.3", request.getPatientSecondName());
                parameters.add("@PID.7^" + HL7_DATE_FORMAT.format(request.getPatientDob()));
                add(parameters, "PID.8", request.getPatientSex());
            }
            default -> throw new IllegalStateException("No parameters are known for this OLIS query");
        }
        return parameters;
    }

    private static void addPeriod(List<String> parameters, OlisHl7QueryRequest request) {
        if (request.getStartTimestamp() == null) {
            throw new OlisValidationException(
                    "OLIS needs the start of the period for a " + request.getProfile().getCode() + " query");
        }
        String period = localTime(request.getStartTimestamp());
        if (request.getEndTimestamp() != null) {
            // This separator is part of the parameter: OLIS warns about an escaped one (code 911).
            period += "&" + localTime(request.getEndTimestamp());
        }
        parameters.add("@OBR.22^" + period);
    }

    private static void addPatientIdentifier(List<String> parameters, OlisHl7QueryRequest request) {
        boolean healthNumber = request.getPatientHin() != null;
        if (!healthNumber && !OlisHl7RequestingHic.isOrganizationIdentifier(request.getPatientMrnAssigningAuthority())) {
            throw new OlisValidationException(
                    "OLIS needs the identifier (OID:instance) of the organization that gave the medical record number");
        }
        add(parameters, "PID.3.1", healthNumber ? request.getPatientHin() : request.getPatientMrn());
        add(parameters, "PID.3.4.2", healthNumber ? null : request.getPatientMrnAssigningAuthority());
        add(parameters, "PID.3.4.3", healthNumber ? null : "ISO");
        add(parameters, "PID.3.5", healthNumber ? "JHN" : "MR");
        add(parameters, "PID.3.9.1", healthNumber ? "ON" : null);
        add(parameters, "PID.3.9.3", healthNumber ? PERSON_TABLE : null);
    }

    private static void addPatientSexAndBirthDate(List<String> parameters, OlisHl7QueryRequest request) {
        if (request.getPatientSex() != null) {
            add(parameters, "PID.8", request.getPatientSex());
        }
        parameters.add("@PID.7^" + HL7_DATE_FORMAT.format(request.getPatientDob()));
    }

    private static void addRequestingHic(
            List<String> parameters, OlisHl7QueryRequest request, OlisHl7RequestingHic hic) {
        if (hic == null || (request.getProfile() == OlisHl7QueryProfile.Z04 && hic.isOrganization())) {
            throw new OlisValidationException(
                    "OLIS needs the requesting practitioner or organization for a "
                            + request.getProfile().getCode() + " query");
        }
        boolean practitioner = !hic.isOrganization();
        parameters.add("@ZRP.1.1^" + value(hic.identifier()));
        parameters.add("@ZRP.1.13^" + value(hic.identifierType()));
        parameters.add("@ZRP.1.22.1^" + (practitioner ? "ON" : ""));
        parameters.add("@ZRP.1.22.3^" + (practitioner ? PERSON_TABLE : ""));
        parameters.add("@ZRP.1.2^" + value(hic.lastName()));
        parameters.add("@ZRP.1.3^" + value(shortened(hic.firstName())));
        parameters.add("@ZRP.1.4^" + value(shortened(hic.secondName())));
    }

    private static void addConsentOverride(List<String> parameters, OlisHl7QueryRequest request) {
        if (request.isConsentOverrideWithdrawn()) {
            // Empty quotes end every override between the patient and the requesting custodian.
            parameters.add("@ZPD.1^\"\"");
        }
        if (!request.isConsentOverrideActive()) {
            return;
        }
        String code = switch (request.getConsentBasis()) {
            case PATIENT_EXPRESS -> "Z";
            case SDM_EXPRESS -> "X";
            case EMERGENCY -> {
                String risk = request.getConsentBlockIndicator();
                if (!"R".equals(risk) && !"Q".equals(risk)) {
                    throw new OlisValidationException(
                            "An emergency override must state whether the patient (R) or another person (Q) is at risk");
                }
                yield risk;
            }
        };
        parameters.add("@ZPD.1^" + code);
        if ("X".equals(code)) {
            if (value(request.getSubstituteFirstName()).isEmpty()
                    || value(request.getSubstituteLastName()).isEmpty()) {
                throw new OlisValidationException(
                        "OLIS needs the first and last name of the substitute decision maker who gave consent");
            }
            add(parameters, "ZSD.1", request.getSubstituteFirstName());
            add(parameters, "ZSD.2", request.getSubstituteLastName());
        }
    }

    private static void addPlacerGroupNumber(List<String> parameters, OlisHl7QueryRequest request) {
        if (!OlisHl7RequestingHic.isOrganizationIdentifier(request.getPlacerGroupAuthority())) {
            throw new OlisValidationException(
                    "OLIS needs the identifier (OID:instance) of the organization that gave the order number");
        }
        add(parameters, "ORC.4.1", request.getPlacerGroupNumber());
        add(parameters, "ORC.4.3", request.getPlacerGroupAuthority());
        add(parameters, "ORC.4.4", "ISO");
    }

    private static void addOrganization(List<String> parameters, String field, String identifier, String role) {
        if (!OlisHl7RequestingHic.isOrganizationIdentifier(identifier)) {
            throw new OlisValidationException("OLIS needs the identifier of the " + role + " in the form OID:instance");
        }
        add(parameters, field + ".2", identifier);
        add(parameters, field + ".3", "ISO");
    }

    private static void addCodes(List<String> parameters, OlisHl7QueryRequest request) {
        addCodes(parameters, "OBR.4", "HL79901", request.getRequestCodes(), MAX_REQUEST_CODES);
        addCodes(parameters, "OBX.3", "HL79902", request.getResultCodes(), MAX_RESULT_CODES);
    }

    private static void addCodes(
            List<String> parameters, String field, String codingSystem, List<String> codes, int limit) {
        if (codes.isEmpty()) {
            return;
        }
        if (codes.size() > limit) {
            throw new OlisValidationException("OLIS accepts at most " + limit + " codes for @" + field);
        }
        parameters.add("@" + field + ".1^" + String.join("&", codes.stream().map(OlisHl7QueryBuilder::value).toList()));
        parameters.add("@" + field + ".3^" + String.join("&", Collections.nCopies(codes.size(), codingSystem)));
    }

    private static void addQuantityLimit(List<String> parameters, OlisHl7QueryRequest request) {
        parameters.add("@QRD.7.1^" + request.getMaxQuantity());
        parameters.add("@QRD.7.2.1^RD");
        parameters.add("@QRD.7.2.3^HL70126");
    }

    /** The printed examples write a part without a value as its name alone. */
    private static void add(List<String> parameters, String name, String raw) {
        String text = value(raw);
        parameters.add(text.isEmpty() ? "@" + name : "@" + name + "^" + text);
    }

    /** The specification asks for the local time of the site, followed by its offset from UTC. */
    private static String localTime(Instant instant) {
        return HL7_TS_FORMAT.format(instant.atZone(ZoneId.systemDefault()));
    }

    /** OLIS returns the tag in {@code QAK-1}; it is shorter than a control ID may be. */
    private static String queryTag(String controlId) {
        String tag = value(controlId.replace("-", ""));
        return tag.length() <= MAX_QUERY_TAG ? tag : tag.substring(0, MAX_QUERY_TAG);
    }

    /** Given names are only recommended in the requesting custodian parameter, so a long one may be cut. */
    private static String shortened(String givenName) {
        return givenName.length() <= MAX_GIVEN_NAME ? givenName : givenName.substring(0, MAX_GIVEN_NAME).trim();
    }

    private static String value(String raw) {
        return raw == null ? "" : escapeHl7Field(displayable(raw).trim());
    }

    /**
     * Keeps the characters that a query may hold: displayable ISO 8859-1 without double quotes. OLIS refuses a
     * message with any other character (code 106), so an accent it does not know is taken off its letter.
     */
    private static String displayable(String raw) {
        String text = raw.replaceAll("[\u2018\u2019]", "'").replaceAll("[\u2010-\u2014]", "-").replace("\"", "");
        StringBuilder out = new StringBuilder(text.length());
        Normalizer.normalize(text, Normalizer.Form.NFC).codePoints().forEach(codePoint -> {
            if (isDisplayable(codePoint)) {
                out.appendCodePoint(codePoint);
            } else if (!Character.isISOControl(codePoint)) {
                String letter = Normalizer.normalize(Character.toString(codePoint), Normalizer.Form.NFD)
                        .replaceAll("\\p{M}+", "");
                if (letter.isEmpty() || !letter.codePoints().allMatch(OlisHl7QueryBuilder::isDisplayable)) {
                    throw new OlisValidationException(
                            "OLIS accepts only letters of Western European languages; write the name or number with them");
                }
                out.append(letter);
            }
        });
        return out.toString();
    }

    private static boolean isDisplayable(int codePoint) {
        return (codePoint >= 0x20 && codePoint < 0x7F) || (codePoint >= 0xA0 && codePoint <= 0xFF);
    }
}
