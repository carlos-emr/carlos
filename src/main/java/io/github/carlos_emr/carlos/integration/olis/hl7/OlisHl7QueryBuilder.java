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

import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.v251.message.QBP_Q11;
import ca.uhn.hl7v2.model.v251.segment.DSC;
import ca.uhn.hl7v2.model.v251.segment.MSH;
import ca.uhn.hl7v2.model.v251.segment.RCP;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Standards-compliant HL7 v2.5.1 ({@code R01.32}) {@code QBP^Q11} / {@code QBP^Zxx} ER7 query
 * builder backed by {@code ca.uhn.hl7v2} ({@code hapi-structures-v251:2.6.0}).
 *
 * <p>Supports all 8 Ontario Health OLIS query profiles ({@code Z01}, {@code Z02}, {@code Z04},
 * {@code Z05}, {@code Z06}, {@code Z07}, {@code Z08}, {@code Z50}), {@code DSC} continuation
 * pointers, and HL7-native inline consent overrides on {@code Z01}/{@code Z02}. Escapes all HL7
 * delimiter characters ({@code |}, {@code ^}, {@code ~}, {@code \}, {@code &amp;}) and strips
 * control characters ({@code \r}, {@code \n}) on every dynamic input to prevent HL7 segment or
 * field injection.</p>
 *
 * @since 2026-12-20
 */
public class OlisHl7QueryBuilder {

    /** Ontario Health OLIS receiving application identifier. */
    public static final String RECEIVING_APPLICATION = "OLIS";

    /** Ontario Health OLIS receiving facility identifier. */
    public static final String RECEIVING_FACILITY = "OLIS";

    /** HL7 v2.5.1 version identifier. */
    public static final String HL7_VERSION = "2.5.1";

    private static final DateTimeFormatter HL7_TS_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssZ");
    private static final DateTimeFormatter HL7_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd");

    private final Clock clock;

    /**
     * Constructs the HL7 v2.5.1 query builder using UTC system clock.
     */
    public OlisHl7QueryBuilder() {
        this(Clock.systemUTC());
    }

    /**
     * Constructs the HL7 v2.5.1 query builder with an injected clock.
     *
     * @param clock Clock UTC clock for deterministic message timestamps
     */
    public OlisHl7QueryBuilder(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Escapes HL7 v2.5.1 special delimiters ({@code \}, {@code |}, {@code ^}, {@code ~},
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
     * Builds an HL7 v2.5.1 ER7 {@code QBP^Zxx^QBP_Q11} query message for the supplied request.
     *
     * @param request            OlisHl7QueryRequest validated query specification
     * @param sendingApplication String MSH-3 sending application identifier
     * @param sendingFacility    String MSH-4 sending facility identifier
     * @param messageControlId   String optional MSH-10 control ID (generated UUID if null/blank)
     * @return String CR-delimited HL7 v2.5.1 ER7 query message
     */
    public String buildQuery(
            OlisHl7QueryRequest request,
            String sendingApplication,
            String sendingFacility,
            String messageControlId) {
        Objects.requireNonNull(request, "request");
        Instant now = clock.instant();
        String controlId = (messageControlId == null || messageControlId.isBlank())
                ? UUID.randomUUID().toString()
                : stripControls(messageControlId.trim());
        String sendApp = (sendingApplication == null || sendingApplication.isBlank())
                ? "CARLOS_EMR"
                : stripControls(sendingApplication.trim());
        String sendFac = (sendingFacility == null || sendingFacility.isBlank())
                ? "CARLOS_CLINIC"
                : stripControls(sendingFacility.trim());

        try (DefaultHapiContext context = new DefaultHapiContext()) {
            context.getParserConfiguration().setValidating(false);
            QBP_Q11 qbp = new QBP_Q11();
            qbp.initQuickstart("QBP", request.getProfile().getCode(), "P");

            MSH msh = qbp.getMSH();
            msh.getSendingApplication().getNamespaceID().setValue(sendApp);
            msh.getSendingFacility().getNamespaceID().setValue(sendFac);
            msh.getReceivingApplication().getNamespaceID().setValue(RECEIVING_APPLICATION);
            msh.getReceivingFacility().getNamespaceID().setValue(RECEIVING_FACILITY);
            msh.getDateTimeOfMessage().getTime().setValue(localTime(now));
            msh.getMessageType().getMessageStructure().setValue("QBP_Q11");
            msh.getMessageControlID().setValue(controlId);
            msh.getVersionID().getVersionID().setValue(HL7_VERSION);
            msh.getAcceptAcknowledgmentType().setValue("AL");
            msh.getApplicationAcknowledgmentType().setValue("AL");
            msh.getCountryCode().setValue("CAN");
            msh.getMessageProfileIdentifier(0).getEntityIdentifier()
                    .setValue(request.getProfile().getMessageProfileId());

            RCP rcp = qbp.getRCP();
            rcp.getQueryPriority().setValue("I");
            rcp.getQuantityLimitedRequest().getQuantity().setValue(String.valueOf(request.getMaxQuantity()));
            rcp.getQuantityLimitedRequest().getUnits().getIdentifier().setValue("RD");

            if (request.getContinuationPointer() != null) {
                DSC dsc = qbp.getDSC();
                dsc.getContinuationPointer().setValue(stripControls(request.getContinuationPointer()));
                dsc.getContinuationStyle().setValue("I");
            }

            String encodedBase = context.getPipeParser().encode(qbp);
            String qpdSegment = buildQpdSegment(request, controlId);
            return replaceEmptyQpdSegment(encodedBase, qpdSegment);
        } catch (HL7Exception | IOException ex) {
            throw new OlisValidationException("Failed to encode OLIS HL7 v2.5.1 query message", ex);
        }
    }

    private String buildQpdSegment(OlisHl7QueryRequest req, String queryTag) {
        OlisHl7QueryProfile profile = req.getProfile();
        StringBuilder qpd = new StringBuilder(256);
        qpd.append("QPD|")
                .append(profile.getCode())
                .append('^')
                .append(profile.getDescription())
                .append("^HL7nnn|")
                .append(escapeHl7Field(queryTag));

        switch (profile) {
            case Z01:
                appendDateRange(qpd, req);
                appendPatientIdentity(qpd, req);
                qpd.append('|').append(req.getPatientDob() != null ? HL7_DATE_FORMAT.format(req.getPatientDob()) : "");
                qpd.append('|').append(req.getPatientSex() != null ? escapeHl7Field(req.getPatientSex()) : "");
                appendCodeFilters(qpd, req.getRequestCodes());
                appendCodeFilters(qpd, req.getResultCodes());
                appendInlineConsentOverride(qpd, req);
                break;
            case Z02:
                qpd.append('|').append(escapeHl7Field(req.getPlacerGroupNumber()));
                appendPatientIdentity(qpd, req);
                qpd.append('|').append(req.getPatientDob() != null ? HL7_DATE_FORMAT.format(req.getPatientDob()) : "");
                qpd.append('|').append(req.getPatientSex() != null ? escapeHl7Field(req.getPatientSex()) : "");
                appendInlineConsentOverride(qpd, req);
                break;
            case Z04:
                appendDateRange(qpd, req);
                qpd.append('|')
                        .append(escapeHl7Field(req.getPractitionerLicenseNumber()))
                        .append("^^^^^^")
                        .append(escapeHl7Field(req.getPractitionerLicenseType()));
                break;
            case Z05:
                appendDateRange(qpd, req);
                qpd.append('|').append(escapeHl7Field(req.getDestinationLabLicense()));
                break;
            case Z06:
                appendDateRange(qpd, req);
                qpd.append('|').append(escapeHl7Field(req.getFacilityId()));
                break;
            case Z07:
                appendDateRange(qpd, req);
                qpd.append('|').append(escapeHl7Field(req.getSpecimenCollectionCenter()));
                appendCodeFilters(qpd, req.getRequestCodes());
                break;
            case Z08:
                appendDateRange(qpd, req);
                qpd.append('|').append(escapeHl7Field(req.getSpecialQueryCategory()));
                break;
            case Z50:
                appendPatientIdentity(qpd, req);
                qpd.append('|')
                        .append(escapeHl7Field(req.getPatientLastName()))
                        .append('^')
                        .append(escapeHl7Field(req.getPatientFirstName()));
                qpd.append('|').append(req.getPatientDob() != null ? HL7_DATE_FORMAT.format(req.getPatientDob()) : "");
                qpd.append('|').append(req.getPatientSex() != null ? escapeHl7Field(req.getPatientSex()) : "");
                break;
            default:
                throw new OlisValidationException("Unsupported OLIS HL7 query profile");
        }
        return qpd.toString();
    }

    /** The Interface Specification asks for the local time of the site, followed by its offset from UTC. */
    private static String localTime(Instant instant) {
        return HL7_TS_FORMAT.format(instant.atZone(ZoneId.systemDefault()));
    }

    private static void appendDateRange(StringBuilder qpd, OlisHl7QueryRequest req) {
        qpd.append('|');
        if (req.getStartTimestamp() != null) {
            qpd.append(localTime(req.getStartTimestamp()));
        }
        if (req.getEndTimestamp() != null) {
            qpd.append('^').append(localTime(req.getEndTimestamp()));
        }
    }

    private static void appendPatientIdentity(StringBuilder qpd, OlisHl7QueryRequest req) {
        qpd.append('|');
        if (req.getPatientHin() != null) {
            qpd.append(escapeHl7Field(req.getPatientHin())).append("^^^ON^JHN");
        } else if (req.getPatientMrn() != null) {
            String authority = req.getPatientMrnAssigningAuthority();
            qpd.append(escapeHl7Field(req.getPatientMrn()))
                    .append("^^^")
                    .append(authority != null && !authority.isBlank() ? escapeHl7Field(authority.trim()) : "")
                    .append("^MR");
        }
    }

    private static void appendCodeFilters(StringBuilder qpd, List<String> codes) {
        qpd.append('|');
        if (codes != null && !codes.isEmpty()) {
            for (int i = 0; i < codes.size(); i++) {
                if (i > 0) {
                    qpd.append('~');
                }
                qpd.append(escapeHl7Field(codes.get(i)));
            }
        }
    }

    private static void appendInlineConsentOverride(StringBuilder qpd, OlisHl7QueryRequest req) {
        if (!req.isConsentOverrideActive()) {
            return;
        }
        qpd.append('|')
                .append(escapeHl7Field(req.getConsentBlockIndicator()))
                .append('^')
                .append(escapeHl7Field(req.getOverridingPractitionerLicense()))
                .append('^')
                .append(escapeHl7Field(req.getOverridingPractitionerLicenseType()))
                .append('^')
                .append(req.getConsentBasis().name());
    }

    private static String replaceEmptyQpdSegment(String encodedBase, String qpdSegment) {
        String[] segments = encodedBase.split("\r", -1);
        StringBuilder rebuilt = new StringBuilder(encodedBase.length() + qpdSegment.length());
        boolean inserted = false;
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i];
            if (seg.isEmpty() && i == segments.length - 1) {
                continue;
            }
            if (seg.startsWith("QPD|") || "QPD".equals(seg)) {
                rebuilt.append(qpdSegment).append('\r');
                inserted = true;
            } else {
                rebuilt.append(seg).append('\r');
                if (!inserted && seg.startsWith("MSH|")) {
                    // Insert QPD right after MSH if HAPI omitted the empty QPD segment.
                    boolean hasQpdAhead = false;
                    for (int j = i + 1; j < segments.length; j++) {
                        if (segments[j].startsWith("QPD|") || "QPD".equals(segments[j])) {
                            hasQpdAhead = true;
                            break;
                        }
                    }
                    if (!hasQpdAhead) {
                        rebuilt.append(qpdSegment).append('\r');
                        inserted = true;
                    }
                }
            }
        }
        return rebuilt.toString();
    }

    private static String stripControls(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
