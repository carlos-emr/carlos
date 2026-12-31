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


package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import java.time.Instant;
import java.util.ArrayList;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Segment;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * When implementing this class a global variable 'msg' should be created as
 * follows:
 * ORU_R01 msg = null;
 * <p>
 * ORU_R01 is located at 'ca.uhn.hl7v2.model.vXX.message.ORU_R01' where 'vXX'
 * is the version specified by the hl7 messages that you inted to parse, it is
 * stored in the 12th field of the MSH segment.
 * <p>
 * 'msg' should be initialized in the init(String hl7Body) method
 * <p>
 * The results for the majority of the methods should be retrieved from the
 * 'msg' object
 * <p>
 * <b>Line breaks.</b> Many handlers translate the HL7 {@code \.br\} escape into a
 * literal {@code <br />} inside the text they return (results, comments, and
 * sometimes other fields). That marker is a shared contract: the lab PDF, the
 * upload splitter and the demographic export all parse it. Views must therefore
 * never print the returned text raw, and must not plain-HTML-encode it either
 * (that shows a visible {@code <br />}); render it with
 * {@code SafeEncode.forHtmlContentWithBreakMarkers} (tag context
 * {@code htmlWithBreakMarkers}), which encodes the text and turns only the
 * markers into line breaks.
 */
public interface MessageHandler {


    /**
     * Initialize the 'msg' object and any other global variables that may be
     * needed.
     * <p>
     * The 'msg' object should be initialized with the following code:
     * Parser p = new PipeParser();
     * p.setValidationContext(new NoValidation());
     * msg = (ORU_R01) p.parse(hl7Body.replaceAll( "\n", "\r\n" ));
     * - If you wish to validate the message please see the hapi documentation at
     * 'http://hl7api.sourceforge.net/'
     * - The replaceAll statement is necessary to ensure that the parser
     * correctly reads the end of each line.
     */
    public void init(String hl7Body) throws HL7Exception;

    /**
     * Return the message type
     * - The message type returned should be the same as the prefix of your
     * handlers name
     * ie/ message type = XXXX
     * handler name = XXXXHandler
     */
    public String getMsgType();

    /**
     * Return the date and time of the message, usually located in the 7th
     * field of the MSH segment
     */
    public String getMsgDate();

    /**
     * A String containing a single letter represinting the priority
     * "C" - Critical 		"S" - Stat/Urgent
     * "U" - Unclaimed 	"A" - ASAP
     * "L" - Alert 		""  - Routine
     * If there is no priority specified in the documentation for your message
     * type then just return the empty string ""
     */
    public String getMsgPriority();

    /**
     * Return the number of OBR Segments in the message
     */
    public int getOBRCount();

    /**
     * Return the number of OBX Segments within the OBR group specified by i.
     */
    public int getOBXCount(int i);

    /**
     * Return the name of the ith OBR Segment, usually stored in the
     * UniversalServiceIdentifier
     */
    public String getOBRName(int i);

    /**
     * Return the cell identifier of the ith OBR Segment
     */
    public String getOBRIdentifier(int i);

    /**
     * Return the date and time of the observation refered to by the jth obx
     * segment of the ith obr group. If the date and time is not specified
     * within the obx segment it should be specified within the obr segment.
     */
    public String getTimeStamp(int i, int j);

    /**
     * Exact time for filing when the source distinguishes instants that have the same local display
     * time. Return null to use the existing observation and service date parsing rules.
     */
    default Instant getObservationInstant(int i, int j) {
        return null;
    }

    /**
     * Return true if an abnormal flag other than 'N' is returned by
     * getOBXAbnormalFlag( i, j ) for the OBX segment specified by j, in the
     * ith OBR group. Return false otherwise.
     */
    /** Preserve all populated NTE-3 repetitions in their transmitted order. */
    static String commentText(ca.uhn.hl7v2.model.Primitive[] values) {
        return java.util.Arrays.stream(values).map(ca.uhn.hl7v2.model.Primitive::getValue)
                .filter(text -> text != null && !text.isEmpty())
                .map(text -> text.replace("\\.br\\", "<br />"))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    /** Keep the populated OBX-8 repetitions in wire order for chart provenance and display. */
    static String abnormalFlags(ca.uhn.hl7v2.model.Primitive[] values) {
        return java.util.Arrays.stream(values).map(ca.uhn.hl7v2.model.Primitive::getValue)
                .map(org.apache.commons.lang3.StringUtils::trimToEmpty).filter(flag -> !flag.isEmpty())
                .collect(java.util.stream.Collectors.joining("~"));
    }

    /** {@link #abnormalFlags(ca.uhn.hl7v2.model.Primitive[])} for a parser that reaches only the raw OBX segment. */
    static String abnormalFlags(Segment obx) throws HL7Exception {
        java.util.StringJoiner flags = new java.util.StringJoiner("~");
        for (int rep = 0; rep < obx.getField(8).length; rep++) {
            String flag = org.apache.commons.lang3.StringUtils.trimToEmpty(
                    ca.uhn.hl7v2.util.Terser.get(obx, 8, rep, 1, 1));
            if (!flag.isEmpty()) flags.add(flag);
        }
        return flags.toString();
    }

    /** Only an entirely normal set can assert normality. Mixed high/low flags remain abnormal. */
    static String effectiveFlag(String source) {
        String flags = com.google.common.base.Ascii.toUpperCase(org.apache.commons.lang3.StringUtils.trimToEmpty(source));
        if (flags.indexOf('~') < 0) return flags;
        boolean low = false;
        boolean normal = false;
        String other = "";
        for (String raw : flags.split("~")) {
            String flag = raw.trim();
            if (flag.isEmpty()) continue;
            switch (flag) {
                case "L", "LL", "<", "LOW" -> low = true;
                case "N" -> normal = true;
                default -> {
                    if (isAbnormalFlag(flag)) return "A";
                    other = flag;
                }
            }
        }
        if (low) return "L";
        return !other.isEmpty() ? other : (normal ? "N" : "");
    }

    /**
     * OBX-8 flags for clinical review. Table 0078 also reports significant changes
     * up/down (U/D), worse (W) and resistant (R). None of these implies a low value.
     * U here is a wire code, distinct from the chart's internal unknown marker.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    static boolean isAbnormalFlag(String value) {
        return switch (org.apache.commons.lang3.StringUtils.trimToEmpty(value).toUpperCase(java.util.Locale.ROOT)) {
            case "A", "AA", "C", "H", "HH", "HIGH", "L", "LL", "LOW", ">", "<",
                 "U", "D", "W", "R" -> true;
            default -> false;
        };
    }

    /** Keep the legacy chart codes A (abnormal/high) and L (low). Only an explicit normal flag means N. */
    static String measurementFlag(MessageHandler handler, int order, int observation, String source) {
        String flag = effectiveFlag(source);
        return switch (flag) {
            case "" -> "U";
            case "N" -> "N";
            case "L", "LL", "<", "LOW" -> "L";
            default -> isAbnormalFlag(flag) || handler.isOBXAbnormal(order, observation) ? "A" : "U";
        };
    }

    /**
     * Use the same collection time for filing and history. Excelleris sends the specimen
     * collection in OBR-7 and completion in OBX-14, which can be days later.
     */
    static String measurementTime(MessageHandler handler, int order, int result) {
        String collected = switch (handler) {
            case PATHL7Handler bc -> bc.getObservationDate(order);
            case ExcellerisOntarioHandler on -> on.getObservationDate(order);
            default -> null;
        };
        return ObservationTime.parse(collected) != null ? collected : handler.getTimeStamp(order, result);
    }

    /** Reports can retain a historical observation after a subsequent delivery replaces it on the chart. */
    static boolean isCurrentMeasurement(MessageHandler handler, int order, int result) {
        return !(handler instanceof GDMLHandler gdml) || gdml.isCurrentMeasurement(order, result);
    }

    /** The inbox flag describes the current observations, including distinct panels of a split report. */
    static boolean hasCurrentAbnormalResult(MessageHandler handler) {
        for (int order = 0; order < handler.getOBRCount(); order++) {
            for (int result = 0; result < handler.getOBXCount(order); result++) {
                if (handler.isOBXAbnormal(order, result) && isCurrentMeasurement(handler, order, result)) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isOBXAbnormal(int i, int j);

    /**
     * Retrieve the abnormal flag if any from the OBX segment specified by j in
     * the ith OBR group.
     */
    public String getOBXAbnormalFlag(int i, int j);

    /**
     * Return true if a text result is BLOCKED. Return false otherwise.
     * for OMD validation
     */
    public boolean isTestResultBlocked(int i, int j);

    /**
     * Return the observation header which represents the observation stored in
     * the jth OBX segment of the ith OBR group. May be stored in either the
     * OBR or OBX segment. It is used to separate the observations into groups.
     * ie/ 'CHEMISTRY' 'HEMATOLOGY' '
     */
    public String getObservationHeader(int i, int j);

    /**
     * Return the identifier from jth OBX segment of the ith OBR group. It is
     * usually stored in the first component of the third field of the OBX
     * segment.
     */
    public String getOBXIdentifier(int i, int j);

    /**
     * Return the obx value type
     *
     * @param i
     * @param j
     * @return String the obx value
     */
    public String getOBXValueType(int i, int j);

    /**
     * Whether the jth OBX segment of the ith OBR group carries an embedded
     * document rather than a result value: HL7 value type {@code ED}
     * (encapsulated data, typically a base64 PDF or image in OBX-5).
     *
     * <p>Detection is by the declared value type (OBX-2), never by inspecting
     * the result text. A long ordinary result made only of base64-alphabet
     * characters is still a result; an {@code ED} segment is a document even
     * when its payload is short. Consumers such as the OMD CDS export use this
     * to route documents to {@code Reports} instead of {@code LaboratoryResults}.
     * Handlers whose value type is not HL7-derived (for example IHA's
     * {@code "NA"}) are unaffected.</p>
     *
     * <p>Adapted from the embedded-content detection added to the lab parsers
     * in open-osp/Open-O f54daef859 (Colcamex Resources Inc.). Upstream decides
     * per message ("every OBX is ED"); CARLOS decides per OBX so a message
     * mixing a PDF with discrete results exports both correctly.</p>
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return {@code true} when OBX-2 is {@code ED}
     * @since 2026-09-26
     */
    default boolean isOBXEmbeddedDocument(int i, int j) {
        String valueType = getOBXValueType(i, j);
        return valueType != null && "ED".equals(valueType.trim());
    }

    /**
     * The parsed OBX segment behind {@code (i, j)}, for the embedded-document accessors below.
     *
     * <p>Handlers whose {@code getOBXResult} reads OBX-5 component 1 override this so a
     * standards-compliant {@code ED} value ({@code ^TEXT^PDF^Base64^<data>}) yields its ED.5
     * data and ED.4 encoding wherever the parser can reach the segment, instead of the empty
     * source-application component. The default, {@code null}, keeps the handler's own
     * {@link #getOBXResult(int, int)} (PATHL7, for example, decodes ED values there itself).</p>
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return the OBX segment, or {@code null} when the handler does not expose it
     * @throws Exception when the indices do not resolve; callers treat it as "not available"
     * @since 2026-10-01
     */
    default Segment getOBXSegment(int i, int j) throws Exception {
        return null;
    }

    /**
     * Encoding of the returned embedded-document payload (HL7 ED.4), when exposed by the parser.
     * A means unencoded text, Base64 and Hex explicitly identify encoded octets. An absent
     * value retains the legacy signature-based fallback for handlers without this metadata.
     * The default reads ED.4 from {@link #getOBXSegment(int, int)} when ED.5 carries the data.
     */
    default String getOBXDocumentEncoding(int i, int j) {
        return EdObservationValue.encoding(this, i, j, () -> getOBXSegment(i, j));
    }

    /**
     * The payload of an embedded document (see {@link #isOBXEmbeddedDocument(int, int)}): HL7
     * ED.5 where the parser exposes the segment ({@link #getOBXSegment(int, int)}), otherwise the
     * ordinary {@link #getOBXResult(int, int)}. For a standards-compliant {@code ED} value
     * component 1 is the (empty) source application and the document is in component 5.
     *
     * <p>The value is returned exactly as sent: it feeds the PDF decoder, so it is neither
     * trimmed nor line-break translated. Views showing a text payload use
     * {@link #getOBXEmbeddedDocumentText(int, int)}.</p>
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return the encoded document, or the result text; may be empty
     * @since 2026-09-30
     */
    default String getOBXEmbeddedDocumentData(int i, int j) {
        return EdObservationValue.data(this, i, j, () -> getOBXSegment(i, j));
    }

    /**
     * Whether {@link #getOBXEmbeddedDocumentData(int, int)} is the handler's OBX-5.1
     * {@link #getOBXResult(int, int)} because ED.5 is empty, rather than an ED component. Such a
     * payload is a legacy feed's result value: when it is not a PDF it is shown as text, as it
     * was before ED documents were detected, even if it happens to look like base64. The default
     * answers from {@link #getOBXSegment(int, int)} and is {@code false} when the segment is not
     * exposed (PATHL7, for example, decodes its ED values itself).
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return {@code true} when the payload is known to be the OBX-5.1 fallback
     * @since 2026-10-02
     */
    default boolean isOBXEmbeddedDocumentResultFallback(int i, int j) {
        return EdObservationValue.resultFallback(this, i, j, () -> getOBXSegment(i, j));
    }

    /**
     * An embedded document declared as text (ED.4 {@code A}), ready for display: the
     * {@link #getOBXEmbeddedDocumentData(int, int)} payload with the same normalisation
     * {@code getOBXResult} applies to ordinary results (trimmed, HL7 {@code \.br\} turned into
     * the {@code <br />} marker described on this interface), so views render it with the
     * {@code htmlWithBreakMarkers} context. When ED.5 is empty, or
     * {@link #getOBXDocumentEncoding(int, int)} is not {@code A} (an encoded document is never
     * shown as text), this is the handler's own {@link #getOBXResult(int, int)}, already
     * normalised.
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return the text; may be empty, never {@code null}
     * @since 2026-10-01
     */
    default String getOBXEmbeddedDocumentText(int i, int j) {
        return EdObservationValue.text(this, i, j, () -> getOBXSegment(i, j));
    }



    /**
     * Return the name of the jth OBX segment of the ith OBR group. It is
     * usually stored in the second component of the third field of the OBX
     * segment.
     */
    public String getOBXName(int i, int j);

    /**
     * Whether the parser itself keeps a row without a name out of the results: a comment row, or a second
     * copy of a result. {@link #displayName} then leaves the name blank.
     */
    default boolean isOBXNameWithheld(int i, int j) {
        return false;
    }

    /** The code that stands for a missing name, for a parser whose identifier can be blank although a code was sent. */
    default String getOBXCode(int i, int j) {
        return getOBXIdentifier(i, j);
    }

    /**
     * The name under which the report views show an observation, blank for a row they leave out. OBX-3.2 is
     * optional, so a result can arrive with its test code alone, and leaving such a row out would hide a
     * result from the clinician. {@link #getOBXName} stays what the laboratory sent, for exports and the chart.
     *
     * @param unnamed what to call a result that has no test code either
     */
    static String displayName(MessageHandler handler, int i, int j, String unnamed) {
        String name = org.apache.commons.lang3.StringUtils.trimToEmpty(handler.getOBXName(i, j));
        if (!name.isEmpty() || handler.isOBXNameWithheld(i, j)) return name;
        String value = handler.getOBXResult(i, j);
        boolean says = value != null && !value.replaceAll("(?i)<br\\s*/?>", "").isBlank()
                || handler.isOBXEmbeddedDocument(i, j)
                || isAbnormalFlag(effectiveFlag(handler.getOBXAbnormalFlag(i, j)));
        for (int k = 0; !says && k < handler.getOBXCommentCount(i, j); k++) {
            says = org.apache.commons.lang3.StringUtils.isNotBlank(handler.getOBXComment(i, j, k));
        }
        return says ? org.apache.commons.lang3.StringUtils.defaultIfBlank(handler.getOBXCode(i, j), unnamed) : "";
    }

    /**
     * Whether an observation belongs to the test of the row before it, so that a view which names a test once
     * leaves the name of this row out. Different tests can share a local code, so compare their names too.
     *
     * @param unnamed what the view calls a result that has neither name nor code
     */
    static boolean isSameTestAsRowBefore(MessageHandler handler, int i, int j, String unnamed) {
        if (j == 0) return false;
        String code = handler.getOBXCode(i, j);
        return code.equalsIgnoreCase(handler.getOBXCode(i, j - 1))
                && displayName(handler, i, j, unnamed).equals(displayName(handler, i, j - 1, unnamed));
    }

    /**
     * The entry of {@link #getHeaders} under which the report views list an observation. A MEDITECH order without a
     * name of its own is listed under a heading that stands in for it, which {@link #getObservationHeader} leaves
     * blank; compared with that, all its results would disappear.
     */
    static String headingOf(MessageHandler handler, int i, int j) {
        return handler instanceof MEDITECHHandler meditech ? meditech.getHeading(i) : handler.getObservationHeader(i, j);
    }

    public String getOBXNameLong(int i, int j);

    /**
     * Return the result from the jth OBX segment of the ith OBR group
     */
    public String getOBXResult(int i, int j);

    /**
     * Return the reference range from the jth OBX segment of the ith OBR group
     */
    public String getOBXReferenceRange(int i, int j);

    /**
     * Return the units from the jth OBX segment of the ith OBR group
     */
    public String getOBXUnits(int i, int j);

    /**
     * Return the result status from the jth OBX segment of the ith OBR group
     */
    public String getOBXResultStatus(int i, int j);

    /**
     * Return a list of all possible headers retrieved from getObservationHeader
     * each header will only occur once in the list
     */
    public ArrayList<String> getHeaders();

    /**
     * Return the header under which the comments of the ith OBR group belong: that of its first
     * observation, unless the handler puts some observations of a group under another header.
     */
    default String getOBRCommentHeader(int i) {
        return headingOf(this, i, 0);
    }

    /**
     * Return the number of comments (usually NTE segments) that follow ith
     * OBR segment, this should usually be either 0 or 1.
     */
    public int getOBRCommentCount(int i);

    /**
     * Return the jth comment of the ith OBR segment.
     */
    public String getOBRComment(int i, int j);

    /**
     * Return the number of comments (usually NTE segments) following the jth
     * OBX segment of the ith OBR group.
     */
    public int getOBXCommentCount(int i, int j);

    /**
     * Return the kth comment of the jth OBX segment of the ith OBR group
     */
    public String getOBXComment(int i, int j, int k);


    /**
     * Return the name of the patient. The format should be the first name
     * followed by the last name while being separated by a space.
     * String firstName = getFirstName();
     * String lastName = getLastName();
     */
    public String getPatientName();

    /**
     * Return the given name of the patient
     */
    public String getFirstName();

    /**
     * Return the family name of the patient
     */
    public String getLastName();

    /**
     * Return the patients date of birth
     */
    public String getDOB();


    /**
     * Return the age of the patient (this is not specified in the message but
     * can be calculated using the patients date of birth)
     * <p>
     * Please see the other implementations of MessageHandler for an example of
     * how this is done.
     */
    public String getAge();

    /**
     * Return the gender of the patient: 'M' or 'F'
     */
    public String getSex();

    /**
     * Return the patients health number
     */
    public String getHealthNum();

    /**
     * Return the home phone number of the patient
     */
    public String getHomePhone();

    /**
     * Return the work phone number of the patient
     */
    public String getWorkPhone();


    /**
     * Return the patients location, usually the facility from which the
     * report has been sent ( the 4th field of the MSH segment )
     */
    public String getPatientLocation();


    /**
     * Return the service date of the message
     */
    public String getServiceDate();

    /**
     * Return the request date of the message
     */
    public String getRequestDate(int i);

    /**
     * Return the status of the report, 'F' is returned for a final report,
     * otherwise the report is partial
     */
    public String getOrderStatus();

    /**
     * Returns the number used to order labs with matching accession numbers.
     * <p>
     * - Multiple labs with the same accession number must display in a certain
     * order. They are ordered by their date but if two labs with the same
     * accession number have the same date they are ordered by the number
     * retrievied by this method
     * <p>
     * - The newest lab will have the greatest number returned from this method.
     * <p>
     * - If the hl7 messages do not contain a version number or other such
     * number, the total number of obx segments with final results should be
     * returned
     */
    public int getOBXFinalResultCount();

    /**
     * Return the clients reference number, usually corresponds to the doctor
     * who requested the report or the requesting facility.
     */
    public String getClientRef();

    /**
     * Return the accession number
     */
    public String getAccessionNum();

    /**
     * Return the name of the doctor who requested the report, the name should
     * be formatted as follows:
     * 'PREFIX' 'GIVEN NAME' 'MIDDLE INITIALS' 'FAMILY NAME' 'SUFFIX' 'DEGREE'
     */
    public String getDocName();

    /**
     * Return the names of the doctors which the report should be copied to. The
     * formatting of the names should be the same as in the method above. The
     * names should be separated by a comma and a space.
     */
    public String getCCDocs();

    /**
     * Return an ArrayList of the requesting doctors billing number and the
     * billing numbers of the cc'd docs
     */
    public ArrayList getDocNums();

    /**
     * Returns a string audit of the messages.  If not required handler should just return an empty string;
     */
    public String audit();

    public String getFillerOrderNumber();

    public String getNteForOBX(int i, int j);

    public String getNteForPID();

    /**
     * Return the version/letter code for the patient's health number (e.g. the
     * two-character suffix following the HIN in PID-19).  Returns an empty
     * string when not available.
     */
    default String getHealthNumVersion() { return ""; }

    /**
     * Return the patient's mailing street address (PID-11, component 1).
     * Returns an empty string when not available.
     */
    default String getPatientAddress() { return ""; }

    /**
     * Return the city from the patient's mailing address (PID-11, component 3).
     * Returns an empty string when not available.
     */
    default String getPatientCity() { return ""; }

    /**
     * Return the province/state from the patient's mailing address
     * (PID-11, component 4).  Returns an empty string when not available.
     */
    default String getPatientProvince() { return ""; }

    /**
     * Return the postal/ZIP code from the patient's mailing address
     * (PID-11, component 5).  Returns an empty string when not available.
     */
    default String getPatientPostal() { return ""; }
}
