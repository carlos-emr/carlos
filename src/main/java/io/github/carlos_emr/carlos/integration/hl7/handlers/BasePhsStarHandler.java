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


package io.github.carlos_emr.carlos.integration.hl7.handlers;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.phone.adapter.XtnPhoneParser;
import io.github.carlos_emr.carlos.integration.hl7.model.PatientId;
import io.github.carlos_emr.carlos.integration.hl7.model.StaffId;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.Structure;
import ca.uhn.hl7v2.util.ReadOnlyMessageIterator;
import ca.uhn.hl7v2.util.Terser;

public class BasePhsStarHandler {

    private static final DateTimeFormatter STRICT_DATE =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DATE_MINUTES =
            DateTimeFormatter.ofPattern("uuuuMMddHHmm").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DATE_SECONDS =
            DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);

    Logger logger = MiscUtils.getLogger();

    /** The explicit null of HL7: the sender asks for the stored value to be deleted. A field left out keeps it. */
    protected static final String HL7_NULL = "\"\"";

    Message msg = null;
    Terser t = null;

    /**
     * The value at a Terser path. In an appointment message (SIU), a path that starts with {@code "/."}
     * reads the first segment of its name that the message holds, wherever HAPI filed it: for the HL7
     * versions it has a structure for, HAPI puts a segment in a group that depends on the segments sent
     * before it, and for the others it leaves all segments side by side. The Terser alone would stop at the
     * first place the structure has for the segment, even when that place is empty and the segment stands
     * in a later one.
     *
     * <p>Every other message is left to the Terser. In those versions it does not see a visit (PV1) that a
     * patient message (ADT) sends out of place, and the appointment is then found by the patient's account
     * number; searching for the visit would change which appointment such a message updates.
     *
     * @param path a Terser path, for example {@code "/.PID-3(1)-4"}
     * @return the value, or {@code null} when the segment does not have it
     * @throws HL7Exception if the message has no such segment and its structure has no place for one
     */
    protected String get(String path) throws HL7Exception {
        if (path.startsWith("/.") && "SIU".equals(t.get("/MSH-9-1"))) {
            Segment segment = firstSegment(path.substring(2, path.indexOf('-')));
            if (segment != null) {
                int[] field = Terser.getIndices(path);
                return Terser.get(segment, field[0], field[1], field[2], field[3]);
            }
        }
        return t.get(path);
    }

    private Segment firstSegment(String name) {
        Iterator<Structure> segments =
                ReadOnlyMessageIterator.createPopulatedStructureIterator(t.getFinder().getRoot(), name);
        return segments.hasNext() ? (Segment) segments.next() : null;
    }

    protected String extractOrEmpty(String path) throws HL7Exception {
        String value = get(path);
        if (value == null || HL7_NULL.equals(value))
            value = "";
        return value;
    }

    protected String extractXtnPhone(int field) throws HL7Exception {
        return extractXtnPhone("/.PID-" + field + "-");
    }

    protected String extractXtnPhone(String path) throws HL7Exception {
        String formatted = extractOrEmpty(path + "1");
        if (!formatted.isBlank()) return formatted;
        return XtnPhoneParser.typedValue(formatted, extractOrEmpty(path + "5"), extractOrEmpty(path + "6"),
                extractOrEmpty(path + "7"), extractOrEmpty(path + "8"), extractOrEmpty(path + "12"));
    }

    protected Date convertToDate(String hl7Data) {
        if (hl7Data == null) {
            return null;
        }
        String trimmed = hl7Data.trim();
        try {
            LocalDateTime parsed;
            if (trimmed.length() == 8) {
                parsed = LocalDate.parse(trimmed, STRICT_DATE).atStartOfDay();
            } else if (trimmed.length() == 12) {
                parsed = LocalDateTime.parse(trimmed, STRICT_DATE_MINUTES);
            } else if (trimmed.length() == 14) {
                parsed = LocalDateTime.parse(trimmed, STRICT_DATE_SECONDS);
            } else {
                return null;
            }
            return Date.from(parsed.atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException e) {
            logger.warn("Invalid PHS/STAR date");
            return null;
        }
    }


    ///////////////////////////////////////////////////////////////////////////////////////////
    // ADT SEGMENTS
    ///////////////////////////////////////////////////////////////////////////////////////////

    protected Map<String, PatientId> extractInternalPatientIds() throws HL7Exception {
        Map<String, PatientId> ids = new LinkedHashMap<String, PatientId>();
        int x = 0;
        while (true) {
            String identifier = get("/.PID-3(" + x + ")-1");
            String authority = get("/.PID-3(" + x + ")-4");
            String typeId = get("/.PID-3(" + x + ")-5");

            // A null in the place of a number names nobody.
            if (identifier != null && !HL7_NULL.equals(identifier)) {
                PatientId tmp = new PatientId(identifier, authority, typeId);
                if (typeId.equals("MR") && authority.equals("ST01L")) {
                    x++;
                    continue;
                }
                ids.put(typeId, tmp);
            }

            if (identifier == null && get("/.PID-3(" + (x + 1) + ")-1") == null) {
                break;
            }
            x++;
        }
        return ids;
    }


    protected String getHealthCardVer() throws HL7Exception {
        int x = 0;
        while (true) {
            String identifier = get("/.PID-3(" + x + ")-1");
            //String authority = t.get("PID-3("+x+")-4");
            String typeId = get("/.PID-3(" + x + ")-5");
            //String renewDate = t.get("PID-3("+x+")-8");
            String ver = get("/.PID-3(" + x + ")-10");


            if (identifier == null && get("/.PID-3(" + (x + 1) + ")-1") == null) {
                break;
            }

            if (typeId != null && typeId.equals("JHN")) {
                return HL7_NULL.equals(ver) ? "" : ver;
            }
            x++;
        }
        return null;
    }

    protected String getHealthCardRenewDate() throws HL7Exception {
        int x = 0;
        while (true) {
            String identifier = get("/.PID-3(" + x + ")-1");
            //String authority = t.get("PID-3("+x+")-4");
            String typeId = get("/.PID-3(" + x + ")-5");
            String renewDate = get("/.PID-3(" + x + ")-8");
            //String ver = t.get("PID-3("+x+")-10");


            if (identifier == null && get("/.PID-3(" + (x + 1) + ")-1") == null) {
                break;
            }

            if (typeId != null && typeId.equals("JHN")) {
                return renewDate;
            }
            x++;
        }
        return null;
    }

    protected Map<String, StaffId> extractStaffIds() throws HL7Exception {
        Map<String, StaffId> ids = new LinkedHashMap<String, StaffId>();
        int x = 0;
        while (true) {
            String identifier = t.get("/MF_STAFF/STF-2(" + x + ")-1");
            String typeCode = t.get("/MF_STAFF/STF-2(" + x + ")-3");

            if (identifier == null)
                break;

            StaffId tmp = new StaffId(identifier, typeCode);
            ids.put(typeCode, tmp);
            x++;
        }
        return ids;
    }


    protected PatientId extractPatientAccountNumber() throws HL7Exception {
        PatientId id = null;

        String identifier = get("/.PID-18-1");
        String authority = get("/.PID-18-4");
        String typeId = get("/.PID-18-5");

        if (identifier == null)
            return null;

        id = new PatientId(identifier, authority, typeId);

        return id;
    }
}
