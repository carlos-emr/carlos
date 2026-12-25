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
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.v23.message.ORU_R01;
import ca.uhn.hl7v2.model.v23.segment.NTE;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room HL7 v2.3 {@code ORU_R01} laboratory result parser for CDL ({@code "CDL"}) messages.
 *
 * <p>Supports embedded document ({@code ED}) payloads via {@link #getOBXSegment(int, int)},
 * aligns abnormal-flag detection with {@link MessageHandler#isAbnormalFlag(String)}, and
 * avoids PHI exposure in all diagnostic logs.</p>
 *
 * @since 2026-12-19
 */
public class CDLHandler extends DefaultGenericHandler {

    private static final Logger LOG = MiscUtils.getLogger();
    private static final String MSG_TYPE_CDL = "CDL";
    private static final String STATUS_PENDING = "Pending";
    private static final String STATUS_FINAL = "Final";

    private ORU_R01 typedMsg;

    /**
     * Creates a new CDL HL7 v2.3 message parser.
     */
    public CDLHandler() {
        super();
    }

    /**
     * Parses a CDL HL7 v2.3 {@code ORU_R01} message body and initializes inherited
     * {@code terser}, {@code segmentNames}, and {@code obrGroups}.
     *
     * @param hl7Body String raw HL7 message text
     * @throws HL7Exception if HAPI cannot parse the message structure, or it is another one
     */
    @Override
    public void init(String hl7Body) throws HL7Exception {
        typedMsg = null;

        // The comment keeps the character the laboratory typed, as if it had been escaped.
        String normalized = rewriteText(normalizeSegments(hl7Body == null ? "" : hl7Body), "NTE", 3, 0,
                text -> text.replace("^", "\\S\\").replace("&", "\\T\\"));
        Parser parser = new PipeParser();
        parser.setValidationContext(new NoValidation());

        Message parsed = parser.parse(normalized);
        this.msg = parsed;
        this.terser = new Terser(parsed);
        this.segmentNames = GenericSegmentNames.of(this.terser.getFinder().getRoot());

        if (parsed instanceof ORU_R01 oru) {
            this.typedMsg = oru;
        } else {
            // Read here, the report would look empty. Refused, Factory gives it to the general reader.
            throw new HL7Exception("The CDL reader supports ORU_R01 in HL7 2.3 only");
        }
        this.obrGroups = buildObrGroups();
    }

    /**
     * Returns the lab message type key {@code "CDL"}.
     *
     * @return String {@code "CDL"}
     */
    @Override
    public String getMsgType() {
        return MSG_TYPE_CDL;
    }

    /**
     * Returns {@code OBR(0)-7} formatted date/time, or {@code ""} if no OBR exists.
     *
     * @return String formatted message date/time
     */
    @Override
    public String getMsgDate() {
        if (getOBRCount() == 0) {
            return "";
        }
        return safeFormatDateTime(getRawField(getOBRSegment(0), 7, 0, 1, 1));
    }

    /**
     * Returns empty routine priority per CDL contract.
     *
     * @return String {@code ""}
     */
    @Override
    public String getMsgPriority() {
        return "";
    }

    /**
     * Returns the number of {@code RESPONSE.ORDER_OBSERVATION} repetitions.
     *
     * @return int OBR count
     */
    @Override
    public int getOBRCount() {
        return typedMsg == null ? 0 : typedMsg.getRESPONSE().getORDER_OBSERVATIONReps();
    }

    /**
     * Returns {@code OBR(i)-4.2} (Universal Service ID text).
     *
     * @param i int zero-based OBR index
     * @return String OBR display name or {@code ""}
     */
    @Override
    public String getOBRName(int i) {
        return getString(getRawField(getOBRSegment(i), 4, 0, 2, 1));
    }

    /**
     * Preserves legacy CDL contract returning {@code null} for OBR cell identifier.
     *
     * @param i int zero-based OBR index
     * @return String always {@code null}
     */
    @Override
    public String getOBRIdentifier(int i) {
        return null;
    }

    /**
     * Returns {@code 0} per CDL OBR comment contract.
     *
     * @param i int zero-based OBR index
     * @return int {@code 0}
     */
    @Override
    public int getOBRCommentCount(int i) {
        return 0;
    }

    /**
     * Returns {@code ""} per CDL OBR comment contract.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based comment index
     * @return String {@code ""}
     */
    @Override
    public String getOBRComment(int i, int j) {
        return "";
    }

    /**
     * Returns formatted {@code OBR(i)-6} request date/time.
     *
     * @param i int zero-based OBR index
     * @return String formatted request timestamp or {@code ""}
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
     * Composes the observation header from {@code OBX-4} components 1, 2, and 3 joined by single spaces.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String trimmed header label
     */
    @Override
    public String getObservationHeader(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        if (obx == null) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(" ");
        for (int comp = 1; comp <= 3; comp++) {
            String part = getString(getRawField(obx, 4, 0, comp, 1));
            if (!part.isEmpty()) {
                joiner.add(part);
            }
        }
        return joiner.toString().trim();
    }

    /**
     * Collects distinct observation headers across all observations with non-empty names,
     * preserving first-seen encounter order.
     *
     * @return ArrayList of distinct headers
     */
    @Override
    public ArrayList<String> getHeaders() {
        Set<String> distinct = new LinkedHashSet<>();
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            int obxCount = getOBXCount(i);
            for (int j = 0; j < obxCount; j++) {
                if (!getOBXName(i, j).isEmpty()) {
                    distinct.add(getObservationHeader(i, j));
                }
            }
        }
        return new ArrayList<>(distinct);
    }

    /**
     * Returns the number of {@code OBSERVATION} repetitions in {@code ORDER_OBSERVATION(i)}.
     *
     * @param i int zero-based OBR index
     * @return int OBX count
     */
    @Override
    public int getOBXCount(int i) {
        if (typedMsg == null || i < 0 || i >= getOBRCount()) {
            return 0;
        }
        return typedMsg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATIONReps();
    }

    /**
     * Returns the HAPI {@code OBX} {@link Segment} for {@code ORDER_OBSERVATION(i).OBSERVATION(j)}.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return Segment OBX segment or {@code null} when out of range
     */
    @Override
    public Segment getOBXSegment(int i, int j) {
        if (typedMsg == null || i < 0 || j < 0 || i >= getOBRCount() || j >= getOBXCount(i)) {
            return null;
        }
        return typedMsg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
    }

    /**
     * Returns {@code OBX-3.1.1}, appending {@code "&" + OBX-3.1.2} when subcomponent 2 is non-empty.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation identifier
     */
    @Override
    public String getOBXIdentifier(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        String primary = getString(getRawField(obx, 3, 0, 1, 1));
        String secondary = getString(getRawField(obx, 3, 0, 1, 2));
        if (!secondary.isEmpty()) {
            return primary + "&" + secondary;
        }
        return primary;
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
     * Returns {@code OBX-3.2} observation name.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation name or {@code ""}
     */
    @Override
    public String getOBXName(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 3, 0, 2, 1));
    }

    /**
     * Returns {@code OBX-3.3} long observation name.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String observation long name or {@code ""}
     */
    @Override
    public String getOBXNameLong(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 3, 0, 3, 1));
    }

    /**
     * Returns {@code OBX-5.1} observation result value, with every line of a text value.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String result value or {@code ""}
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
     * Returns {@code OBX-7} reference range.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String reference range or {@code ""}
     */
    @Override
    public String getOBXReferenceRange(int i, int j) {
        return getString(getRawField(getOBXSegment(i, j), 7, 0, 1, 1));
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
     * Returns every populated {@code OBX-8} repetition, joined by {@code "~"} in transmitted order.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String abnormal flags or {@code ""}
     */
    @Override
    public String getOBXAbnormalFlag(int i, int j) {
        Segment obx = getOBXSegment(i, j);
        if (obx == null) {
            return "";
        }
        try {
            return MessageHandler.abnormalFlags(obx);
        } catch (HL7Exception e) {
            LOG.debug("Unable to read OBX-8 repetitions", e);
            return "";
        }
    }

    /**
     * Classifies whether the observation is abnormal via {@link MessageHandler#effectiveFlag(String)}
     * and {@link MessageHandler#isAbnormalFlag(String)}.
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
     * Maps {@code OBX-11} code {@code "I"} to {@code "Pending"}, {@code "F"} to {@code "Final"},
     * and returns any other trimmed code unchanged.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return String human-readable result status
     */
    @Override
    public String getOBXResultStatus(int i, int j) {
        String raw = getString(getRawField(getOBXSegment(i, j), 11, 0, 1, 1));
        String upper = raw.toUpperCase(Locale.ROOT);
        if ("I".equals(upper)) {
            return STATUS_PENDING;
        }
        if ("F".equals(upper)) {
            return STATUS_FINAL;
        }
        return raw;
    }

    /**
     * Counts all observations whose mapped {@link #getOBXResultStatus(int, int)} equals {@code "Final"}.
     *
     * @return int count of final observations
     */
    @Override
    public int getOBXFinalResultCount() {
        int count = 0;
        int obrCount = getOBRCount();
        for (int i = 0; i < obrCount; i++) {
            int obxCount = getOBXCount(i);
            for (int j = 0; j < obxCount; j++) {
                if (STATUS_FINAL.equals(getOBXResultStatus(i, j))) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Returns the count of {@code NTE} segments attached to {@code ORDER_OBSERVATION(i).OBSERVATION(j)},
     * returning {@code 0} if a single placeholder NTE has no text in any part of {@code NTE-3}.
     *
     * @param i int zero-based OBR index
     * @param j int zero-based OBX index
     * @return int comment count
     */
    @Override
    public int getOBXCommentCount(int i, int j) {
        if (typedMsg == null || i < 0 || j < 0 || i >= getOBRCount() || j >= getOBXCount(i)) {
            return 0;
        }
        var obs = typedMsg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j);
        int reps = obs.getNTEReps();
        if (reps == 1 && commentText(obs.getNTE(0)).isEmpty()) {
            return 0;
        }
        return reps;
    }

    /**
     * Returns the whole {@code NTE(k)-3} text for observation {@code (i, j)}, one line per repetition.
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
        return commentText(typedMsg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getNTE(k));
    }

    private static String commentText(NTE nte) {
        return MessageHandler.commentText(nte.getComment()).trim();
    }

    /**
     * Returns {@code OBX-11} of the first observation {@code (0, 0)}, or {@code ""} if absent.
     *
     * @return String raw order status code
     */
    @Override
    public String getOrderStatus() {
        if (getOBRCount() == 0 || getOBXCount(0) == 0) {
            return "";
        }
        return getString(getRawField(getOBXSegment(0, 0), 11, 0, 1, 1));
    }

    @Override
    public String getFirstName() {
        return getString(getRawField(getPidSegment(), 5, 0, 2, 1));
    }

    @Override
    public String getLastName() {
        return getString(getRawField(getPidSegment(), 5, 0, 1, 1));
    }

    @Override
    public String getPatientName() {
        return getFirstName() + " " + getLastName();
    }

    @Override
    public String getDOB() {
        return safeFormatDateTime(getRawField(getPidSegment(), 7, 0, 1, 1));
    }

    @Override
    public String getAge() {
        String dob = getDOB();
        if (dob.isEmpty()) {
            return "N/A";
        }
        Date birthDate = UtilDateUtilities.StringToDate(dob, "yyyy-MM-dd");
        if (birthDate == null) {
            return "N/A";
        }
        String age = UtilDateUtilities.calcAge(birthDate);
        return (age == null || age.isBlank()) ? "N/A" : age;
    }

    @Override
    public String getSex() {
        return getString(getRawField(getPidSegment(), 8, 0, 1, 1));
    }

    @Override
    public String getHealthNum() {
        return getString(getRawField(getPidSegment(), 19, 0, 1, 1));
    }

    @Override
    public String getHomePhone() {
        return joinPidFieldRepetitions(13);
    }

    @Override
    public String getWorkPhone() {
        return joinPidFieldRepetitions(14);
    }

    @Override
    public String getPatientLocation() {
        return typedMsg == null ? "" : getString(typedMsg.getMSH().getSendingApplication().getNamespaceID().getValue());
    }

    @Override
    public String getServiceDate() {
        return getString(getRawField(getPv1Segment(), 44, 0, 1, 1));
    }

    @Override
    public String getClientRef() {
        return getString(getRawField(getPv1Segment(), 7, 0, 1, 1));
    }

    @Override
    public String getAccessionNum() {
        return getString(getRawField(getPv1Segment(), 19, 0, 1, 1));
    }

    @Override
    public String getDocName() {
        return formatDoctorLastCommaFirst(getPv1Segment(), 7);
    }

    @Override
    public String getCCDocs() {
        return formatDoctorLastCommaFirst(getPv1Segment(), 9);
    }

    @Override
    public ArrayList<String> getDocNums() {
        ArrayList<String> nums = new ArrayList<>();
        String docNum = getClientRef();
        if (!docNum.isEmpty()) {
            nums.add(docNum);
        }
        return nums;
    }

    @Override
    public String audit() {
        return "";
    }

    @Override
    public String getFillerOrderNumber() {
        return "";
    }

    @Override
    public String getNteForOBX(int i, int j) {
        return "";
    }

    @Override
    public String getNteForPID() {
        return "";
    }

    @Override
    public boolean isTestResultBlocked(int i, int j) {
        return false;
    }

    @Override
    protected String getString(String retrieve) {
        if (retrieve == null) {
            return "";
        }
        return retrieve.trim().replace("\\.br\\", "<br />");
    }

    private Segment getOBRSegment(int i) {
        if (typedMsg == null || i < 0 || i >= getOBRCount()) {
            return null;
        }
        return typedMsg.getRESPONSE().getORDER_OBSERVATION(i).getOBR();
    }

    private Segment getPidSegment() {
        return typedMsg == null ? null : typedMsg.getRESPONSE().getPATIENT().getPID();
    }

    private Segment getPv1Segment() {
        return typedMsg == null ? null : typedMsg.getRESPONSE().getPATIENT().getVISIT().getPV1();
    }

    private String formatDoctorLastCommaFirst(Segment pv1, int field) {
        String last = getString(getRawField(pv1, field, 0, 2, 1));
        String first = getString(getRawField(pv1, field, 0, 3, 1));
        if (last.isEmpty() && first.isEmpty()) {
            return "";
        }
        return last + "," + first;
    }

    private String joinPidFieldRepetitions(int field) {
        Segment pid = getPidSegment();
        if (pid == null) {
            return "";
        }
        try {
            int reps = pid.getField(field).length;
            StringJoiner joiner = new StringJoiner(", ");
            for (int rep = 0; rep < reps; rep++) {
                String value = getString(getRawField(pid, field, rep, 1, 1));
                if (!value.isEmpty()) {
                    joiner.add(value);
                }
            }
            return joiner.toString();
        } catch (HL7Exception e) {
            LOG.debug("Unable to read PID field {} repetitions", field, e);
            return "";
        }
    }

    private ArrayList<ArrayList<Segment>> buildObrGroups() {
        int obrCount = getOBRCount();
        ArrayList<ArrayList<Segment>> groups = new ArrayList<>(obrCount);
        for (int i = 0; i < obrCount; i++) {
            int obsCount = getOBXCount(i);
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

    private static String getRawField(Segment segment, int field, int rep, int component, int subcomponent) {
        if (segment == null) {
            return null;
        }
        try {
            return Terser.get(segment, field, rep, component, subcomponent);
        } catch (HL7Exception | RuntimeException e) {
            LOG.debug("Unable to read HL7 field {} component {}", field, component, e);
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
