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
 */


package io.github.carlos_emr.carlos.integration.hl7.handlers;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.phone.adapter.XtnPhoneParser;
import io.github.carlos_emr.carlos.integration.hl7.model.PatientId;
import io.github.carlos_emr.carlos.integration.hl7.model.StaffId;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.util.Terser;

public class BasePhsStarHandler {

    Logger logger = MiscUtils.getLogger();

    Message msg = null;
    Terser t = null;

    SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMddHHmm");
    SimpleDateFormat sdfShort = new SimpleDateFormat("yyyyMMdd");

    protected String extractOrEmpty(String path) throws HL7Exception {
        String value = t.get(path);
        if (value == null)
            value = "";
        return value;
    }

    protected String extractXtnPhone(int field) throws HL7Exception {
        return extractXtnPhone("PID-" + field + "-");
    }

    protected String extractXtnPhone(String path) throws HL7Exception {
        String formatted = extractOrEmpty(path + "1");
        if (!formatted.isBlank()) return formatted;
        return XtnPhoneParser.typedValue(formatted, extractOrEmpty(path + "5"), extractOrEmpty(path + "6"),
                extractOrEmpty(path + "7"), extractOrEmpty(path + "8"), extractOrEmpty(path + "12"));
    }

    protected Date convertToDate(String hl7Data) {
        Date d = null;
        try {
            if (hl7Data.length() == 8)
                d = sdfShort.parse(hl7Data);
            else if (hl7Data.length() == 12) {
                d = sdf.parse(hl7Data);
            }
        } catch (ParseException e) {
            logger.warn("Invalid PHS/STAR date");
            return null;
        }
        return d;
    }


    ///////////////////////////////////////////////////////////////////////////////////////////
    // ADT SEGMENTS
    ///////////////////////////////////////////////////////////////////////////////////////////

    protected Map<String, PatientId> extractInternalPatientIds() throws HL7Exception {
        Map<String, PatientId> ids = new LinkedHashMap<String, PatientId>();
        int x = 0;
        while (true) {
            String identifier = t.get("PID-3(" + x + ")-1");
            String authority = t.get("PID-3(" + x + ")-4");
            String typeId = t.get("PID-3(" + x + ")-5");

            if (identifier != null) {
                PatientId tmp = new PatientId(identifier, authority, typeId);
                if (typeId.equals("MR") && authority.equals("ST01L")) {
                    x++;
                    continue;
                }
                ids.put(typeId, tmp);
            }

            if (identifier == null && t.get("PID-3(" + (x + 1) + ")-1") == null) {
                break;
            }
            x++;
        }
        return ids;
    }


    protected String getHealthCardVer() throws HL7Exception {
        int x = 0;
        while (true) {
            String identifier = t.get("PID-3(" + x + ")-1");
            //String authority = t.get("PID-3("+x+")-4");
            String typeId = t.get("PID-3(" + x + ")-5");
            //String renewDate = t.get("PID-3("+x+")-8");
            String ver = t.get("PID-3(" + x + ")-10");


            if (identifier == null && t.get("PID-3(" + (x + 1) + ")-1") == null) {
                break;
            }

            if (typeId != null && typeId.equals("JHN")) {
                return ver;
            }
            x++;
        }
        return null;
    }

    protected String getHealthCardRenewDate() throws HL7Exception {
        int x = 0;
        while (true) {
            String identifier = t.get("PID-3(" + x + ")-1");
            //String authority = t.get("PID-3("+x+")-4");
            String typeId = t.get("PID-3(" + x + ")-5");
            String renewDate = t.get("PID-3(" + x + ")-8");
            //String ver = t.get("PID-3("+x+")-10");


            if (identifier == null && t.get("PID-3(" + (x + 1) + ")-1") == null) {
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

        String identifier = t.get("PID-18-1");
        String authority = t.get("PID-18-4");
        String typeId = t.get("PID-18-5");

        if (identifier == null)
            return null;

        id = new PatientId(identifier, authority, typeId);

        return id;
    }
}
