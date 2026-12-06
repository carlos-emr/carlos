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


package io.github.carlos_emr.carlos.report.data;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * This classes main function ObecGenerate collects a group of patients with health insurance number for OHIP validation in the last specified date
 */
public class ObecData {
    private static Logger logger = MiscUtils.getLogger();

    //public ArrayList demoList = null;
    public String sql = "";
    public String results = null;
    public String text = null;
    public String connect = null;
    public ObecData() {
    }

    public String generateOBEC(String sDate, String eDate, Properties pp) {
        int count = 0;
        String retval = "";
        String filename = "";
        if (sDate == null || sDate.compareTo("") == 0) {
            sDate = null;
        }
        if (eDate == null || eDate.compareTo("") == 0) {
            eDate = null;
        }

        OscarAppointmentDao dao = SpringUtils.getBean(OscarAppointmentDao.class);
        for (Object[] o : dao.findAppointments(ConversionUtils.fromDateString(sDate), ConversionUtils.fromDateString(eDate))) {
            Appointment a = (Appointment) o[0];
            Demographic d = (Demographic) o[1];

            count = count + 1;
            if (count == 1) {
                retval = retval + "OBEC01" + space(d.getHin(), 10) + space(d.getVer(), 2) + "\r";
            } else {
                retval = retval + "\n" + "OBEC01" + space(d.getHin(), 10) + space(d.getVer(), 2) + "\r";
            }
        }

        if (retval.compareTo("") == 0) {
            filename = "0";
        } else {
            filename = writeFile(retval, pp);
        }

        return filename;
    }

    public static String space(String oldString, int leng) {
        // A version code that was never stored is NULL (demographic.ver has no default; HL7 feeds and the REST API
        // leave it unset): pad it as blank, like an empty one, instead of failing the whole file (#4967).
        if (oldString == null) {
            oldString = "";
        }

        String outputString = "";
        int i;
        for (i = oldString.length(); i < leng; i++) {
            outputString = outputString + " ";
        }
        outputString = oldString + outputString;
        return outputString;
    }

    /** Subdirectory beneath {@code DOCUMENT_DIR} dedicated exclusively to generated OBEC files. */
    public static final String OBEC_SUBDIRECTORY = "obec";

    /** Monotonic millisecond stamp so concurrent OBEC exports never overwrite the same filename. */
    private static final AtomicLong LAST_OBEC_TIMESTAMP = new AtomicLong();
    private static final int MAX_CREATE_ATTEMPTS = 64;

    /**
     * Resolves the dedicated OBEC staging directory beneath {@code DOCUMENT_DIR}.
     *
     * @param properties Properties holding the configured {@code DOCUMENT_DIR}
     * @return File the validated {@code <DOCUMENT_DIR>/obec} directory path
     * @throws java.io.IOException if {@code DOCUMENT_DIR} is missing or cannot be canonicalized
     */
    public static File resolveObecDirectory(Properties properties) throws java.io.IOException {
        String oscarHome = properties == null ? null : properties.getProperty("DOCUMENT_DIR");
        File documentDir = PathValidationUtils.resolveConfiguredDirectory(oscarHome, "DOCUMENT_DIR");
        return PathValidationUtils.validateGeneratedChildPath(OBEC_SUBDIRECTORY, documentDir);
    }

    public String writeFile(String value1, Properties pp) {
        // Write the OBEC file to the dedicated DOCUMENT_DIR/obec subdirectory first: this is the
        // primary deliverable and must not depend on the optional outbox being configured, while
        // keeping OBEC exports isolated from general eDocs stored directly under DOCUMENT_DIR.
        // Use atomic CREATE_NEW with a monotonic 13-digit millisecond stamp so concurrent exports
        // never overwrite one another while preserving the Ministry OBECE<13-digits>.TXT format.
        byte[] payload = (value1 == null ? "" : value1).getBytes(StandardCharsets.ISO_8859_1);
        String obecFilename = null;
        File srcFile = null;
        try {
            File obecDir = resolveObecDirectory(pp);
            Files.createDirectories(obecDir.toPath());
            for (int attempt = 0; attempt < MAX_CREATE_ATTEMPTS; attempt++) {
                long stamp = LAST_OBEC_TIMESTAMP.updateAndGet(prev -> Math.max(System.currentTimeMillis(), prev + 1));
                String candidate = "OBECE" + stamp + ".TXT";
                File candidateFile = PathValidationUtils.validateGeneratedChildPath(candidate, obecDir);
                try {
                    Files.write(candidateFile.toPath(), payload, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                    obecFilename = candidate;
                    srcFile = candidateFile;
                    break;
                } catch (FileAlreadyExistsException collision) {
                    // Retry with next monotonic stamp.
                }
            }
            if (obecFilename == null) {
                logger.error("Could not allocate a unique OBEC filename under DOCUMENT_DIR/{} after {} attempts",
                        OBEC_SUBDIRECTORY, MAX_CREATE_ATTEMPTS);
                return "";
            }
        } catch (Exception e) {
            // The primary OBEC write failed (disk/permission/misconfiguration): return an empty
            // name so callers/the UI surface failure instead of a filename that was never written.
            logger.error("Error writing OBEC file to DOCUMENT_DIR/{}", OBEC_SUBDIRECTORY, e);
            return "";
        }

        // Copy to the EDT outbox as a best-effort step only when ONEDT_OUTBOX is configured.
        // resolveConfiguredDirectory rejects a blank path, so guard it here rather than let an
        // unset outbox prevent the OBEC write above from ever happening. A failed copy does not
        // void the OBEC (already written to DOCUMENT_DIR/obec); it is logged but the filename is kept.
        try {
            String outbox = pp.getProperty("ONEDT_OUTBOX", "");
            if (outbox.trim().isEmpty()) {
                logger.warn("ONEDT_OUTBOX is not configured; OBEC file written to DOCUMENT_DIR/{} but not copied to the outbox", OBEC_SUBDIRECTORY);
            } else {
                File outboxFile = PathValidationUtils.resolveConfiguredDirectory(outbox, "ONEDT_OUTBOX");
                if (!outboxFile.exists()) { ActionUtils.createOnEDTOutboxDir(); }
                ActionUtils.copyFileToDirectory(srcFile, outboxFile, false, true);
            }
        } catch (Exception e) {
            logger.error("OBEC written to DOCUMENT_DIR/{} but copy to ONEDT_OUTBOX failed", OBEC_SUBDIRECTORY, e);
        }
        return obecFilename;
    }
};
