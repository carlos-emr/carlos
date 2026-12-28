/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */

package io.github.carlos_emr.carlos.demographic.pageUtil;

import cds.LaboratoryResultsDocument;
import cdsDt.DateTimeFullOrPartial;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.util.StringUtils;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * HL7 message generator for laboratory results integration in OpenO EMR.
 *
 * <p>This class constructs HL7 v2.3 ORU^R01 (Unsolicited Observation Result) messages
 * from laboratory result data. It supports multiple Canadian laboratory information
 * systems including MDS (LifeLabs), GDML (Gamma-Dynacare), CML (Calgary Medical Labs),
 * PATHL7, and ExcellerisON.</p>
 *
 * <p>The generated HL7 messages conform to different message structure variants based
 * on the laboratory type:</p>
 * <ul>
 *   <li><b>MDS</b> - Uses custom Z-segments (ZLB, ZRG, ZMN, ZMC, ZCL, ZPD, ZFR, ZCT) for
 *       LifeLabs-specific data elements</li>
 *   <li><b>GDML</b> - Gamma-Dynacare format with standard HL7 segments</li>
 *   <li><b>CML</b> - Calgary Medical Labs standard format with ORC/OBR/OBX segments</li>
 *   <li><b>PATHL7</b> - Wrapped in XML container for laboratory systems requiring XML transport</li>
 *   <li><b>ExcellerisON</b> - Ontario-specific Excelleris format with XML wrapper</li>
 * </ul>
 *
 * <p>Key HL7 message components generated:</p>
 * <ul>
 *   <li><b>MSH</b> - Message Header with sender/receiver identification and message type</li>
 *   <li><b>PID</b> - Patient Identification with demographics and health card number</li>
 *   <li><b>ORC</b> - Common Order segment for order control information</li>
 *   <li><b>OBR</b> - Observation Request with test code and collection times</li>
 *   <li><b>OBX</b> - Observation Result with test results, units, and reference ranges</li>
 *   <li><b>NTE</b> - Notes and Comments for lab-provided narrative text</li>
 *   <li><b>Z-segments</b> - Custom segments for laboratory-specific data (MDS only)</li>
 * </ul>
 *
 * <p>The class handles various data formats including embedded PDF results encoded in Base64,
 * multi-line notes, and province-specific health card number formatting.</p>
 *
 * <p><b>Healthcare Context:</b></p>
 * <ul>
 *   <li>Supports Canadian provincial health insurance number (HIN) formats</li>
 *   <li>Handles laboratory result status (Final, Preliminary, Corrected)</li>
 *   <li>Processes abnormal flags (Normal, Abnormal, Critical, Low, High)</li>
 *   <li>Manages reference ranges and units of measure</li>
 *   <li>Supports blocked test results (privacy-protected)</li>
 * </ul>
 *
 * @see io.github.carlos_emr.carlos.commn.model.Demographic
 * @see cds.LaboratoryResultsDocument
 * @since 2026-01-24
 */
public class HL7CreateFile {
    private Demographic demographic;
    private final Clock clock;
    String LAB_TYPE = "CML";
    Integer resultCount = 1;
    private static final Logger logger = MiscUtils.getLogger();
    // SimpleDateFormat is NOT thread-safe. These were previously shared static instances used for
    // parse/format without synchronization, which corrupts dates under concurrent HL7 generation.
    // They are now pattern constants; each use site builds its own short-lived formatter (default
    // locale/timezone, identical behavior) so no formatter state is shared across threads.
    private static final String INPUT_FORMAT = "yyyy-MM-dd HH:mm:ss";
    private static final String INPUT_DATE_ONLY_FORMAT = "yyyy-MM-dd";
    private static final String XML_TIMEZONE_OFFSET_DATE_TIME = "yyyy-MM-dd'T'HH:mm:ssXXX";
    private static final String FULL_DATE_TIME = "yyyyMMddHHmmss";
    private static final String FULL_DATE = "yyyyMMdd";


    /**
     * Constructs an HL7 message generator for a specific patient.
     *
     * @param demographic Demographic the patient demographic information including name, date of birth,
     *                    sex, health insurance number, and contact information
     */
    public HL7CreateFile(Demographic demographic) {
        this(demographic, Clock.systemDefaultZone());
    }

    HL7CreateFile(Demographic demographic, Clock clock) {
        this.demographic = demographic;
        this.clock = clock;
    }

    /**
     * Generates a complete HL7 v2.3 ORU^R01 message from laboratory results.
     *
     * <p>This method constructs an HL7 message by assembling multiple segments in the proper
     * sequence based on the laboratory type. The message structure varies depending on whether
     * the results are from MDS (LifeLabs), GDML (Gamma-Dynacare), CML, PATHL7, or ExcellerisON.</p>
     *
     * <p>The laboratory type is automatically detected from the laboratory name in the first
     * result and determines which segments and segment order to use:</p>
     * <ul>
     *   <li><b>MDS</b>: MSH, ZLB, ZRG, ZMN, ZMC, ZCL, PID, ZPD (if blocked), PV1, ZFR, ZCT, OBR, OBX, NTE</li>
     *   <li><b>GDML</b>: MSH, PID, OBR, OBX, NTE</li>
     *   <li><b>CML/PATHL7/ExcellerisON</b>: MSH, PID, ORC, OBR, OBX, NTE (wrapped in XML for PATHL7/ExcellerisON)</li>
     * </ul>
     *
     * <p>The method handles special cases including:</p>
     * <ul>
     *   <li>Blocked test results (privacy-protected results indicated by ZPD segment)</li>
     *   <li>Base64-encoded PDF results embedded in OBX segments</li>
     *   <li>Multi-line laboratory notes split across multiple NTE or ZMC segments</li>
     *   <li>XML wrapper for PATHL7 and ExcellerisON laboratory systems</li>
     * </ul>
     *
     * @param labs List&lt;LaboratoryResultsDocument.LaboratoryResults&gt; the laboratory results to include
     *             in the HL7 message; must contain at least one result
     * @return String the complete HL7 message with newline-separated segments, or empty string if
     *         the labs list is null or empty
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String generateHL7(List<LaboratoryResultsDocument.LaboratoryResults> labs) {
        StringBuilder hl7 = new StringBuilder();

        if (labs != null && !labs.isEmpty()) {
            resultCount = labs.size();
            LaboratoryResultsDocument.LaboratoryResults firstLab = labs.get(0);

            String labType = "";
            if (StringUtils.filled(firstLab.getLaboratoryName())) {
                if (firstLab.getLaboratoryName().split("\\^").length > 1) {
                    labType = StringUtils.noNull(firstLab.getLaboratoryName().split("\\^")[1]);
                } else {
                    labType = StringUtils.noNull(firstLab.getLaboratoryName());
                }
            }
            if (labType.equalsIgnoreCase("LifeLabs") || labType.equalsIgnoreCase("MDS")) {
                LAB_TYPE = "MDS";
            } else if (labType.equalsIgnoreCase("Gamma") || labType.equalsIgnoreCase("GDML")) {
                LAB_TYPE = "GDML";
            } else if (labType.equalsIgnoreCase("PATHL7")) {
                LAB_TYPE = "PATHL7";
            } else if (labType.equalsIgnoreCase("ExcellerisON")) {
                LAB_TYPE = "ExcellerisON";
            }

            hl7.append(generateMSH(firstLab)).append("\n");

            if (LAB_TYPE.equals("MDS")) {
                hl7.append("ZLB||||||||||||||||").append("\n");
                hl7.append(generateZRG(labs));
                hl7.append(generateZMN(labs));
                hl7.append(generateZMC(labs));
                hl7.append("ZCL||^^^^^^^^^^^^|^^^|||||||||").append("\n");
            }

            hl7.append(generatePID(demographic, firstLab)).append("\n");
            if (firstLab.getBlockedTestResult() != null && "Y".equals(firstLab.getBlockedTestResult().toString())) {
                hl7.append("ZPD|||Y|").append("\n");
            }

            if (LAB_TYPE.equals("MDS")) {
                hl7.append("PV1||R|^^^^^^^^|||||^^^^^|||||||||^^^^^^^^^^^^||||||||||||||||||||||||1|||").append("\n");
                hl7.append(generateZFR(firstLab)).append("\n");
                hl7.append("ZCT|||||||").append("\n");
            }

            if (LAB_TYPE.equals("CML") || LAB_TYPE.equals("PATHL7") || LAB_TYPE.equals("ExcellerisON")) {
                hl7.append(generateORC(firstLab)).append("\n");
            }

            hl7.append(generateOBR(firstLab)).append("\n");
            hl7.append(generateOBX(labs));

            if (LAB_TYPE.equals("PATHL7") || LAB_TYPE.equals("ExcellerisON")) {
                addXMLWrapper(hl7);
            }
        }

        return hl7.toString();
    }


    private String generateMSH(LaboratoryResultsDocument.LaboratoryResults lab) {
        String labName = "";
        if (StringUtils.filled(lab.getLaboratoryName())) {
            if (lab.getLaboratoryName().split("\\^").length > 1) {
                labName = StringUtils.noNull(lab.getLaboratoryName().split("\\^")[0]);
            } else {
                labName = StringUtils.noNull(lab.getLaboratoryName());
            }
        }
        String labNameType = LAB_TYPE + "|" + labName;
        String messageCreationDate = DateTimeFormatter.ofPattern(FULL_DATE_TIME)
                .withZone(clock.getZone())
                .format(clock.instant());
        String version = "2.3";
        if (LAB_TYPE.equals("MDS")) {
            labNameType = labName + "|" + LAB_TYPE;
            version = version + ".0";
        }
        if (LAB_TYPE.equals("ExcellerisON")) {
            labNameType = "PATHL7" + "|" + labName;
            version = version + ".1";
        }

        return "MSH|^~\\&|" + labNameType + "|||" + messageCreationDate + "||ORU^R01|" + StringUtils.noNull(lab.getAccessionNumber()) + "-" + resultCount + "|P|" + version + "||||";
    }

    private String generateNTE(LaboratoryResultsDocument.LaboratoryResults lab) {
        StringBuilder nte = new StringBuilder();

        if (StringUtils.filled(lab.getNotesFromLab())) {
            if (LAB_TYPE.equals("MDS")) {
                nte.append("NTE||MC|^").append(lab.getLabTestCode()).append("\n");
            } else {
                String[] noteParts = lab.getNotesFromLab().split("\n");

                StringBuilder nteSegment = new StringBuilder();
                for (int n = 0; n < noteParts.length; n++) {
                    int noteNum = (n + 1);
                    nteSegment.append("NTE|" + noteNum + "|L|" + noteParts[n]).append("\n");
                }

                nte.append(nteSegment.toString());
            }
        }

        return nte.toString();
    }

    private String generateOBR(LaboratoryResultsDocument.LaboratoryResults lab) {
        DateTimeFullOrPartial reqDate = lab.getLabRequisitionDateTime();
        DateTimeFullOrPartial collectDate = lab.getCollectionDateTime();
        String requisitionDate = getDateTime(reqDate != null ? reqDate : collectDate);
        String collectionDate = getDateTime(collectDate != null ? collectDate : reqDate);
        String orderObservation = "";

        if (!LAB_TYPE.equals("GDML")) {
            orderObservation = "1";
        }

        return "OBR|" + orderObservation + "|101||" + lab.getLabTestCode() + "^" + lab.getTestNameReportedByLab() + "^0000^Imported Test Results|R|" + requisitionDate + "|" + collectionDate + "|||||||" + requisitionDate + "||||||||" + collectionDate + "||LAB|F|||";
    }

    private String generateOBX(List<LaboratoryResultsDocument.LaboratoryResults> labs) {
        int obxNo = 0;
        StringBuilder obx = new StringBuilder();

        for (LaboratoryResultsDocument.LaboratoryResults lab : labs) {
            String result = "";
            String unit = "";
            String valueType = "ST";
            if (lab.getResult() != null) {
                result = StringUtils.noNull(lab.getResult().getValue());
                result = result.replaceAll("\\n", "<br \\\\>");
                if (isBase64Pdf(result)) {
                    if (!LAB_TYPE.equals("ExcellerisON")) { result = "^TEXT^PDF^Base64^" + result; }
                    valueType = "ED";
                }

                unit = StringUtils.noNull(lab.getResult().getUnitOfMeasure());
            }
            String collectionDate = getDateTime(lab.getCollectionDateTime());
            String referenceRange = "";
            String resultNormalAbnormalFlag = "";
            String testResultStatus = StringUtils.noNull(lab.getTestResultStatus());

            if (lab.getResultNormalAbnormalFlag() != null) {
                if (lab.getResultNormalAbnormalFlag().isSetResultNormalAbnormalFlagAsPlainText()) {
                    resultNormalAbnormalFlag = lab.getResultNormalAbnormalFlag().getResultNormalAbnormalFlagAsPlainText();
                } else if (lab.getResultNormalAbnormalFlag().isSetResultNormalAbnormalFlagAsEnum()) {
                    resultNormalAbnormalFlag = lab.getResultNormalAbnormalFlag().getResultNormalAbnormalFlagAsEnum().toString();
                }
            }
            if (lab.getReferenceRange() != null) {
                if (lab.getReferenceRange().getReferenceRangeText() != null) {
                    referenceRange = lab.getReferenceRange().getReferenceRangeText();
                } else if (lab.getReferenceRange().getLowLimit() != null && lab.getReferenceRange().getHighLimit() != null) {
                    referenceRange = lab.getReferenceRange().getLowLimit() + "-" + lab.getReferenceRange().getHighLimit();
                }
            }

            obxNo += 1;
            String labTest = lab.getLabTestCode() + "^" + lab.getTestNameReportedByLab() + "^" + lab.getTestName();

            if (isFinal(testResultStatus)) {
                testResultStatus = "F";
            }

            String obxSegment = "OBX|" + obxNo + "|" + valueType + "|" + labTest+ "|Imported Test Results|" + result+ "|" +unit+ "|" + referenceRange + "|" + resultNormalAbnormalFlag+ "|||" + testResultStatus + "|||" + collectionDate;
            obx.append(obxSegment).append("\n");
            obx.append(generateNTE(lab));
        }

        return obx.toString();
    }

    private String generateORC(LaboratoryResultsDocument.LaboratoryResults lab) {
        String collectionDate = getDateTime(lab.getCollectionDateTime());
        String testResultStatus = StringUtils.noNull(lab.getTestResultStatus());
        if (isFinal(testResultStatus)) {
            testResultStatus = "F";
        }

        return "ORC|RE|" + lab.getAccessionNumber() + "|||" + testResultStatus + "||||||||||" + collectionDate;
    }

    private String generatePID(Demographic demographic, LaboratoryResultsDocument.LaboratoryResults lab) {
        String demographicPhone = StringUtils.noNull(demographic.getPhone());
        String demographicPhone2 = StringUtils.noNull(demographic.getPhone2());
        String healthCard = StringUtils.noNull(demographic.getHin());
        String pid19 = healthCard + " " + StringUtils.noNull(demographic.getVer());
        if (LAB_TYPE.equals("MDS")) {
            pid19 = "X" + healthCard;
        }

        // getBirthDay() is nullable — a demographic with no recorded date of birth threw an NPE out
        // of HL7 generation here, failing the whole message rather than emitting a PID with an empty
        // DOB field. HL7 treats an empty component as "not supplied", which is the honest encoding
        // of a birth date CARLOS does not hold.
        String birthDate = demographic.getBirthDay() == null
                ? ""
                : new SimpleDateFormat(FULL_DATE).format(demographic.getBirthDay().getTime());

        return "PID|1|" + StringUtils.noNull(demographic.getHin()) + "|" + lab.getAccessionNumber() + "|" + healthCard + "|" + demographic.getLastName() + "^" + demographic.getFirstName() + "||" + birthDate + "|" + demographic.getSex() + "|||||" + demographicPhone + "|" + demographicPhone2 + "|||||" + pid19;
    }

    private String generateZFR(LaboratoryResultsDocument.LaboratoryResults lab) {
        String testResultStatus = StringUtils.noNull(lab.getTestResultStatus());
        if (isFinal(testResultStatus)) {
            testResultStatus = "1";
        } else {
            testResultStatus = "0";
        }

        return "ZFR||1|" + testResultStatus + "|||0|0";
    }

    private String generateZMC(List<LaboratoryResultsDocument.LaboratoryResults> labs) {
        StringBuilder zmc = new StringBuilder();
        Integer zmcNo = 0;

        for (LaboratoryResultsDocument.LaboratoryResults lab : labs) {
            zmcNo += 1;
            if (StringUtils.filled(lab.getNotesFromLab())) {
                String[] noteParts = lab.getNotesFromLab().split("\n");

                StringBuilder zmcSegment = new StringBuilder();
                for (int n = 0; n < noteParts.length; n++) {
                    int noteNum = (n + 1);
                    zmcSegment.append("ZMC|" + zmcNo + "." + (n + 1) + "|" + lab.getLabTestCode() + "||" + noteParts.length + "|Y|" + noteParts[n]).append("\n");
                }

                zmc.append(zmcSegment.toString());
            }
        }

        return zmc.toString();
    }

    private String generateZMN(List<LaboratoryResultsDocument.LaboratoryResults> labs) {
        StringBuilder zmn = new StringBuilder();

        for (LaboratoryResultsDocument.LaboratoryResults lab : labs) {
            if (lab.getResult() != null) {
                String referenceRange = "";
                String unit = StringUtils.noNull(lab.getResult().getUnitOfMeasure());

                if (lab.getReferenceRange() != null) {
                    if (lab.getReferenceRange().getReferenceRangeText() != null) {
                        referenceRange = lab.getReferenceRange().getReferenceRangeText();
                    } else if (lab.getReferenceRange().getLowLimit() != null && lab.getReferenceRange().getHighLimit() != null) {
                        referenceRange = lab.getReferenceRange().getLowLimit() + "-" + lab.getReferenceRange().getHighLimit();
                    }
                }

                String zmnSegment = "ZMN||" + lab.getTestNameReportedByLab() + "||" + lab.getTestName() + "|" + unit + "||" + referenceRange + "|Imported Test Results||" + lab.getLabTestCode();

                zmn.append(zmnSegment).append("\n");
            }
        }

        return zmn.toString();
    }

    private String generateZRG(List<LaboratoryResultsDocument.LaboratoryResults> labs) {
        StringBuilder zrg = new StringBuilder();
        int zrgNo = 0;

        for (LaboratoryResultsDocument.LaboratoryResults lab : labs) {
            if (lab.getResult() != null) {
                zrgNo += 1;
                String zrgSegment = "ZRG|" + zrgNo + ".1|" + lab.getLabTestCode() + "|||Imported Test Results|1|";
                zrg.append(zrgSegment).append("\n");
            }
        }

        return zrg.toString();
    }

    /**
     * Attempts to parse a Date from the provided DateTimeFullOrPartial across the known input formats.
     *
     * @param dateObj The provided DateTimeFullOrPartial object
     * @return the formatted {@code yyyyMMddHHmmss} timestamp, or an empty string when the date is
     *         absent or unparseable. It deliberately does NOT substitute the current time: fabricating
     *         a plausible-but-wrong clinical timestamp is worse than an empty field.
     */
    private String getDateTime(DateTimeFullOrPartial dateObj) {
        Date date = null;
        if (dateObj != null) {
            SimpleDateFormat[] formats = {new SimpleDateFormat(INPUT_FORMAT),
                    new SimpleDateFormat(XML_TIMEZONE_OFFSET_DATE_TIME), new SimpleDateFormat(INPUT_DATE_ONLY_FORMAT)};
            for (SimpleDateFormat format : formats) {
                try {
                    if (dateObj.isSetFullDate()) {
                        date = format.parse(dateObj.getFullDate().toString() + " 00:00:00");
                    } else if (dateObj.isSetFullDateTime()) {
                        date = format.parse(dateObj.getFullDateTime().toString());
                    }
                } catch (ParseException e) {
                    // Expected while probing formats: this one did not match, try the next. The
                    // terminal all-formats-failed case is surfaced below rather than swallowed.
                }
                if (date != null) {
                    break;
                }
            }
        }
        if (date == null) {
            // Do NOT fabricate the current time for an absent/unparseable clinical date: a wrong but
            // plausible collection/requisition timestamp silently corrupts the lab record downstream and
            // is undebuggable months later. Surface it (no PHI) and emit an empty HL7 date component.
            logger.warn("HL7 export: a date component was absent or could not be parsed in any known "
                    + "format; emitting an empty timestamp instead of a fabricated one");
            return "";
        }

        return new SimpleDateFormat(FULL_DATE_TIME).format(date);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean isFinal(String testResultStatus) {
        testResultStatus = StringUtils.noNull(testResultStatus);

        return testResultStatus.equalsIgnoreCase("Final") || testResultStatus.isEmpty();
    }

    private boolean isBase64Pdf(String str) {
        // Check if the string is null or empty
        if (str == null || str.isEmpty()) {
            return false; // Null or empty strings are not valid Base64
        }

        try {
            // Attempt to decode the string as Base64
            byte[] decodedBytes = Base64.getDecoder().decode(str);

            // Check if the decoded bytes represent a PDF file
            // PDF files start with the signature "%PDF-" (in ASCII)
            String pdfSignature = "%PDF-";
            if (decodedBytes.length < pdfSignature.length()) {
                return false; // Not enough bytes to match the PDF signature
            }

            // Convert the first few bytes to a string and compare with the PDF signature
            String header = new String(decodedBytes, 0, pdfSignature.length(), "UTF-8");
            return pdfSignature.equals(header);

        } catch (IllegalArgumentException e) {
            // Decoding failed, so it's not valid Base64
            return false;
        } catch (Exception e) {
            // Handle unexpected exceptions (e.g., character encoding issues)
            return false;
        }
    }

    private void addXMLWrapper(StringBuilder hl7Message) {
        if (hl7Message == null || hl7Message.length() == 0) {
            throw new IllegalArgumentException("HL7 message cannot be null or empty");
        }

        StringBuilder xmlBuilder = new StringBuilder();
        xmlBuilder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                  .append("<HL7Messages MessageFormat=\"ORUR01\" MessageCount=\"1\" Version=\"2.3\">")
                  .append("<Message MsgID=\"1\"><![CDATA[")
                  .append(hl7Message)
                  .append("]]></Message>")
                  .append("</HL7Messages>");

        hl7Message.setLength(0); // Clear the original content
        hl7Message.append(xmlBuilder); // Replace it with the XML-wrapped content
    }
}
