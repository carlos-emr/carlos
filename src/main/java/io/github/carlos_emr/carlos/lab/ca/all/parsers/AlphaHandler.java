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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.model.Primitive;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.Type;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room HL7 v2.2 and v2.3 {@code ORU_R01} laboratory result parser for Alpha Laboratories
 * ({@code "ALPHA"}) messages.
 *
 * <p>Supports embedded document ({@code ED}) observations through
 * {@link #getOBXSegment(int, int)}, exposes {@link #getObxSetId(int, int)} for display pages,
 * enforces v2.2 {@code FORM} suppression and deleted-{@code OBR-25} header filtering, and
 * never logs patient demographics or raw HL7 payload content.</p>
 *
 * @since 2026-12-19
 */
public class AlphaHandler extends DefaultGenericHandler {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String MSG_TYPE_ALPHA = "ALPHA";
    private static final String HL7_V22 = "2.2";

    private ca.uhn.hl7v2.model.v22.message.ORU_R01 msgV22;
    private ca.uhn.hl7v2.model.v23.message.ORU_R01 msgV23;
    private String version = "";

    /**
     * Creates a new Alpha Laboratories HL7 message parser.
     */
    public AlphaHandler() {
        super();
    }

    /**
     * Parses an Alpha HL7 v2.2 or v2.3 {@code ORU_R01} message body and initializes inherited
     * {@code terser}, {@code segmentNames}, and {@code obrGroups}.
     *
     * @param hl7Body String raw HL7 message text
     * @throws HL7Exception if HAPI cannot parse the message structure, or it is not one of these two
     */
    @Override
    public void init(String hl7Body) throws HL7Exception {
        msgV22 = null;
        msgV23 = null;
        version = "";

        // Alpha writes "&" between the parts of a comment, which the report shows as one space. In v2.2
        // the comments are the repetitions that follow the reference range in OBX-7.
        UnaryOperator<String> joinParts = text -> Arrays.stream(text.split("[\\^&]")).map(String::trim)
                .filter(part -> !part.isEmpty()).collect(Collectors.joining(" "));
        String normalized = normalizeSegments(hl7Body == null ? "" : hl7Body);
        normalized = rewriteText(normalized, "NTE", 3, 0, joinParts);
        normalized = rewriteText(normalized, "OBX", 7, 1, joinParts);
        Parser parser = new PipeParser();
        parser.setValidationContext(new NoValidation());

        Message parsed = parser.parse(normalized);
        this.msg = parsed;
        this.terser = new Terser(parsed);
        this.segmentNames = GenericSegmentNames.of(this.terser.getFinder().getRoot());
        this.version = safeTerser("/.MSH-12");
        if (this.version.isEmpty() && parsed.getVersion() != null) {
            this.version = parsed.getVersion().trim();
        }

        if (parsed instanceof ca.uhn.hl7v2.model.v22.message.ORU_R01 v22) {
            this.msgV22 = v22;
        } else if (parsed instanceof ca.uhn.hl7v2.model.v23.message.ORU_R01 v23) {
            this.msgV23 = v23;
        } else {
            // Read here, the report would look final and empty. Refused, Factory gives it to the general reader.
            throw new HL7Exception("The Alpha reader supports ORU_R01 in HL7 2.2 and 2.3 only");
        }

        this.obrGroups = buildObrGroups();
    }

    /**
     * Returns the lab message type key {@code "ALPHA"}.
     *
     * @return String {@code "ALPHA"}
     */
    @Override
    public String getMsgType() {
        return MSG_TYPE_ALPHA;
    }

    /**
     * Returns the parsed HL7 version string (e.g., {@code "2.2"} or {@code "2.3"}).
     *
     * @return String HL7 version identifier
     */
    public String getVersion() {
        return version;
    }

    /**
     * Returns the number of {@code ORDER_OBSERVATION} groups in the parsed message.
     *
     * @return int OBR count
     */
    @Override
    public int getOBRCount() {
        if (msgV22 != null) {
            return msgV22.getPATIENT_RESULT().getORDER_OBSERVATIONReps();
        }
        if (msgV23 != null) {
            return msgV23.getRESPONSE().getORDER_OBSERVATIONReps();
        }
        return 0;
    }

    /**
     * Returns the number of observations in {@code ORDER_OBSERVATION(i)}, returning {@code 0}
     * when the sole observation has a null {@code OBX-3.2} text placeholder.
     *
     * @param i int zero-based OBR index
     * @return int effective OBX count
     */
    @Override
    public int getOBXCount(int i) {
        int rawCount = rawObservationCount(i);
        if (rawCount == 1) {
            Segment single = getOBXSegment(i, 0);
            if (single == null || getRawField(single, 3, 0, 2, 1) == null) {
                return 0;
            }
        }
        return rawCount;
    }

    /**
     * Returns the HAPI {@code OBX} {@link Segment} for {@code ORDER_OBSERVATION(i).OBSERVATION(j)}.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return Segment underlying OBX segment, or {@code null} when out of range
     */
    @Override
    public Segment getOBXSegment(int i, int j) {
        if (i < 0 || j < 0 || i >= getOBRCount() || j >= rawObservationCount(i)) {
            return null;
        }
        if (msgV22 != null) {
            return msgV22.getPATIENT_RESULT().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
        }
        if (msgV23 != null) {
            return msgV23.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
        }
        return null;
    }

    /**
     * Returns {@code OBX-1} (Set ID) for the requested observation.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String set identifier or {@code ""}
     */
    public String getObxSetId(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 1, 0, 1, 1));
    }

    /**
     * Returns the observation header ({@code OBR-4.2} for v2.2, {@code OBR-4.4} for v2.3).
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation header or {@code ""}
     */
    @Override
    public String getObservationHeader(int i, int j) {
        Segment obr = getOBRSegment(i);
        if (obr == null) {
            return "";
        }
        int component = isV22() ? 2 : 4;
        return getString(getRawField(obr, 4, 0, component, 1));
    }

    /**
     * Collects the observation headers across all OBR groups, each one once even when its section
     * comes back after another, omitting deleted/superseded v2.2 OBR entries where {@code OBR-25.1.2 == "D"}.
     *
     * @return ArrayList of observation header labels in encounter order
     */
    @Override
    public ArrayList<String> getHeaders() {
        ArrayList<String> headers = new ArrayList<>();
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            if (isV22() && isDeletedV22Obr(i)) {
                continue;
            }
            String header = getObservationHeader(i, 0);
            if (!headers.contains(header)) {
                headers.add(header);
            }
        }
        return headers;
    }

    /**
     * Returns the first non-empty {@code OBR-3.1} accession number across all OBR groups.
     *
     * @return String accession number or {@code ""}
     */
    @Override
    public String getAccessionNum() {
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            String acc = getString(getRawField(getOBRSegment(i), 3, 0, 1, 1));
            if (!acc.isEmpty()) {
                return acc;
            }
        }
        return "";
    }

    /**
     * Returns {@code PID-3} (Patient Identifier).
     *
     * @return String client reference or {@code ""}
     */
    @Override
    public String getClientRef() {
        return getString(safeTerser("/.PID-3"));
    }

    /**
     * Returns {@code OBX-3.1} observation identifier.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation identifier or {@code ""}
     */
    @Override
    public String getOBXIdentifier(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 3, 0, 1, 1));
    }

    /**
     * Returns {@code OBX-2} observation value type.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String value type or {@code ""}
     */
    @Override
    public String getOBXValueType(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 2, 0, 1, 1));
    }

    /**
     * Returns {@code OBX-3.2} observation name, applying v2.2 {@code CE} and {@code FORM}
     * sibling suppression rules when parsing HL7 v2.2 messages.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation display name or {@code ""}
     */
    @Override
    public String getOBXName(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        if (obx == null) {
            return "";
        }
        if (isV22()) {
            String valueType = getOBXValueType(i, j);
            if ("CE".equals(valueType)) {
                return "";
            }
            if (!"FT".equals(valueType) && hasMatchingFormSibling(i, getOBXIdentifier(i, j))) {
                return "";
            }
        }
        return getString(getRawField(obx, 3, 0, 2, 1));
    }

    /**
     * Returns {@code OBX-3.3} long observation name, applying v2.2 {@code FORM} rules when applicable.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation long name or {@code ""}
     */
    @Override
    public String getOBXNameLong(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        if (obx == null) {
            return "";
        }
        if (isV22()) {
            String valueType = getOBXValueType(i, j);
            boolean isFormFt = "FT".equals(valueType) && "FORM".equals(getString(getRawField(obx, 3, 0, 6, 1)));
            boolean isUnreplacedRegular = !"CE".equals(valueType)
                    && !"FT".equals(valueType)
                    && !hasMatchingFormSibling(i, getOBXIdentifier(i, j));
            if (!isFormFt && !isUnreplacedRegular) {
                return "";
            }
        }
        return getString(getRawField(obx, 3, 0, 3, 1));
    }

    /**
     * Returns {@code OBX-5.1} observation value, with every line of a text value.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation result or {@code ""}
     */
    @Override
    public String getOBXResult(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        if (obx == null) {
            return "";
        }
        try {
            return TextObservationValue.read(obx, this::getString);
        } catch (HL7Exception | RuntimeException unreadable) {
            return "";
        }
    }

    /**
     * Returns {@code OBX-7} component 2 reference range.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String reference range or {@code ""}
     */
    @Override
    public String getOBXReferenceRange(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 7, 0, 2, 1));
    }

    /**
     * Returns {@code OBX-6.1} units.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String units or {@code ""}
     */
    @Override
    public String getOBXUnits(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 6, 0, 1, 1));
    }

    /**
     * Returns {@code OBX-11} observation result status.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String result status or {@code ""}
     */
    @Override
    public String getOBXResultStatus(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 11, 0, 1, 1));
    }

    /**
     * Returns every populated {@code OBX-8} repetition in wire order, joined by {@code ~}
     * (e.g., {@code "N~HH"}).
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String abnormal flags or {@code ""}
     */
    @Override
    public String getOBXAbnormalFlag(int i, int j) {
        return getOBXSegment(i, j) == null ? "" : super.getOBXAbnormalFlag(i, j);
    }

    /**
     * Classifies whether the observation is abnormal via {@link MessageHandler#isAbnormalFlag(String)};
     * a normal flag never hides another flag of the same result.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return boolean {@code true} when abnormal
     */
    @Override
    public boolean isOBXAbnormal(int i, int j) {
        return MessageHandler.isAbnormalFlag(MessageHandler.effectiveFlag(getOBXAbnormalFlag(i, j)));
    }

    /**
     * Returns formatted {@code OBR(i)-6} request date/time.
     *
     * @param i int zero-based OBR index
     * @return String formatted timestamp or {@code ""}
     */
    @Override
    public String getRequestDate(int i) {
        return safeFormatDateTime(getRawField(getOBRSegment(i), 6, 0, 1, 1));
    }

    /**
     * Returns formatted {@code OBR(i)-7} observation date/time.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String formatted timestamp or {@code ""}
     */
    @Override
    public String getTimeStamp(int i, int j) {
        return safeFormatDateTime(getRawField(getOBRSegment(i), 7, 0, 1, 1));
    }

    /**
     * Returns the first non-empty {@code OBR-7} timestamp across all OBR groups, falling back to
     * {@code MSH-7}.
     *
     * @return String formatted service date/time or {@code ""}
     */
    @Override
    public String getServiceDate() {
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            String raw = getRawField(getOBRSegment(i), 7, 0, 1, 1);
            if (raw != null && !raw.isBlank()) {
                return safeFormatDateTime(raw);
            }
        }
        return safeFormatDateTime(safeTerser("/.MSH-7"));
    }

    /**
     * Returns {@code "P"} when any OBR carries {@code OBR-25 == "P"}, otherwise {@code "F"}.
     *
     * @return String {@code "P"} or {@code "F"}
     */
    @Override
    public String getOrderStatus() {
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            if ("P".equals(getString(getRawField(getOBRSegment(i), 25, 0, 1, 1)))) {
                return "P";
            }
        }
        return "F";
    }

    /**
     * Counts observations with status {@code "F"} or {@code "C"} (case-insensitive) plus
     * the order-status offset ({@code +100} when {@link #getOrderStatus()} equals {@code "F"}).
     *
     * @return int weighted final result count
     */
    @Override
    public int getOBXFinalResultCount() {
        int finalCount = 0;
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            int obxCount = getOBXCount(i);
            for (int j = 0; j < obxCount; j++) {
                String status = getOBXResultStatus(i, j);
                if (status != null) {
                    String normalized = status.toUpperCase(Locale.ROOT);
                    if ("F".equals(normalized) || "C".equals(normalized)) {
                        finalCount++;
                    }
                }
            }
        }
        if ("F".equals(getOrderStatus())) {
            finalCount += 100;
        }
        return finalCount;
    }

    /**
     * Returns the observation comment count ({@code OBX-7} extra repetitions in v2.2,
     * attached {@code NTE} count in v2.3).
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return int comment count
     */
    @Override
    public int getOBXCommentCount(int i, int j) {
        if (i < 0 || j < 0 || i >= getOBRCount() || j >= rawObservationCount(i)) {
            return 0;
        }
        if (isV22()) {
            Segment obx = getOBXSegment(i, j);
            if (obx == null) {
                return 0;
            }
            try {
                Type[] reps = obx.getField(7);
                return Math.max(0, reps.length - 1);
            } catch (HL7Exception e) {
                LOG.debug("Unable to read OBX-7 repetition count at ({}, {})", i, j, e);
                return 0;
            }
        }
        if (msgV23 != null) {
            return msgV23.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getNTEReps();
        }
        return 0;
    }

    /**
     * Returns the whole {@code k}-th comment for observation {@code (i, j)}; in v2.3 every
     * repetition of {@code NTE-3} is a line of its own.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @param k int zero-based comment index
     * @return String comment text or {@code ""}
     */
    @Override
    public String getOBXComment(int i, int j, int k) {
        if (k < 0 || k >= getOBXCommentCount(i, j)) {
            return "";
        }
        if (isV22()) {
            return getString(getRawField(getOBXSegment(i, j), 7, k + 1, 1, 1));
        }
        if (msgV23 != null) {
            return MessageHandler.commentText(msgV23.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j)
                    .getNTE(k).getComment()).trim();
        }
        return "";
    }

    /**
     * Returns every note about the patient: each {@code NTE} after {@code PID}, and each repetition of
     * its {@code NTE-3}, is a line of its own, separated by {@code <br />}.
     *
     * @return String patient notes or {@code ""}
     */
    @Override
    public String getNteForPID() {
        try {
            Stream<Primitive> comments;
            if (msgV22 != null) {
                comments = msgV22.getPATIENT_RESULT().getPATIENT().getNTEAll().stream()
                        .flatMap(note -> Arrays.stream(note.getComment()));
            } else if (msgV23 != null) {
                comments = msgV23.getRESPONSE().getPATIENT().getNTEAll().stream()
                        .flatMap(note -> Arrays.stream(note.getComment()));
            } else {
                return "";
            }
            return comments.map(comment -> getString(comment.getValue())).filter(text -> !text.isEmpty())
                    .collect(Collectors.joining("<br />"));
        } catch (HL7Exception | RuntimeException e) {
            LOG.debug("Unable to read patient-level NTE segment", e);
            return "";
        }
    }

    @Override
    protected String getString(String retrieve) {
        if (retrieve == null) {
            return "";
        }
        return retrieve.trim().replace("\\.br\\", "<br />");
    }

    private boolean isV22() {
        return msgV22 != null || HL7_V22.equals(version);
    }

    private Segment getOBRSegment(int i) {
        if (i < 0 || i >= getOBRCount()) {
            return null;
        }
        if (msgV22 != null) {
            return msgV22.getPATIENT_RESULT().getORDER_OBSERVATION(i).getOBR();
        }
        if (msgV23 != null) {
            return msgV23.getRESPONSE().getORDER_OBSERVATION(i).getOBR();
        }
        return null;
    }

    private int rawObservationCount(int i) {
        if (i < 0 || i >= getOBRCount()) {
            return 0;
        }
        if (msgV22 != null) {
            return msgV22.getPATIENT_RESULT().getORDER_OBSERVATION(i).getOBSERVATIONReps();
        }
        if (msgV23 != null) {
            return msgV23.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATIONReps();
        }
        return 0;
    }

    private boolean isDeletedV22Obr(int i) {
        Segment obr = getOBRSegment(i);
        return "D".equals(getString(getRawField(obr, 25, 0, 1, 2)));
    }

    private boolean hasMatchingFormSibling(int obrIndex, String identifier) {
        if (identifier == null || identifier.isEmpty()) {
            return false;
        }
        int total = rawObservationCount(obrIndex);
        for (int idx = 0; idx < total; idx++) {
            Segment sibling = getOBXSegment(obrIndex, idx);
            if (sibling == null) {
                continue;
            }
            if ("FT".equals(getString(getRawField(sibling, 2, 0, 1, 1)))
                    && "FORM".equals(getString(getRawField(sibling, 3, 0, 6, 1)))) {
                String siblingId = getString(getRawField(sibling, 3, 0, 1, 1));
                if (!siblingId.isEmpty() && identifier.contains(siblingId)) {
                    return true;
                }
            }
        }
        return false;
    }

    private ArrayList<ArrayList<Segment>> buildObrGroups() {
        int obrCount = getOBRCount();
        ArrayList<ArrayList<Segment>> groups = new ArrayList<>(obrCount);
        for (int i = 0; i < obrCount; i++) {
            int obsCount = rawObservationCount(i);
            ArrayList<Segment> obxList = new ArrayList<>(obsCount);
            for (int j = 0; j < obsCount; j++) {
                Segment obx = getOBXSegment(i, j);
                if (obx != null) {
                    obxList.add(obx);
                }
            }
            groups.add(obxList);
        }
        return groups;
    }

    private String safeTerser(String path) {
        if (terser == null) {
            return "";
        }
        try {
            String value = terser.get(path);
            return value == null ? "" : value.trim();
        } catch (HL7Exception | RuntimeException e) {
            return "";
        }
    }

    private static String getRawField(Segment segment, int field, int rep, int component, int subcomponent) {
        if (segment == null) {
            return null;
        }
        try {
            return Terser.get(segment, field, rep, component, subcomponent);
        } catch (HL7Exception | RuntimeException e) {
            return null;
        }
    }

    private String safeFormatDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        // Hours and minutes with an offset are longer than whole seconds: the offset goes first.
        String digits = raw.trim().replaceFirst("[-+]\\d{4}$", "");
        if (digits.length() > 14) {
            digits = digits.substring(0, 14);
        }
        String pattern;
        String outputPattern;
        if (digits.length() >= 14) {
            pattern = "yyyyMMddHHmmss";
            outputPattern = "yyyy-MM-dd HH:mm:ss";
        } else if (digits.length() >= 12) {
            digits = digits.substring(0, 12);
            pattern = "yyyyMMddHHmm";
            outputPattern = "yyyy-MM-dd HH:mm";
        } else if (digits.length() >= 8) {
            digits = digits.substring(0, 8);
            pattern = "yyyyMMdd";
            outputPattern = "yyyy-MM-dd";
        } else {
            return "";
        }
        Date parsed = UtilDateUtilities.StringToDate(digits, pattern);
        return parsed == null ? "" : UtilDateUtilities.DateToString(parsed, outputPattern);
    }
}
