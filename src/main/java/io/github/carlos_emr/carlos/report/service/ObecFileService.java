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
package io.github.carlos_emr.carlos.report.service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The files for the overnight check of health cards (Overnight Batch Eligibility Checking): one line with the health number
 * and its version for every patient with an appointment in a period.
 *
 * @since 2003-07-22
 */
@Service
public class ObecFileService {

    /** Directory below {@code DOCUMENT_DIR} that holds nothing but these files. */
    static final String DIRECTORY = "obec";

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_CREATE_ATTEMPTS = 64;
    /** Each file has a number of its own, also when two are made in the same millisecond. */
    private static final AtomicLong LAST_NUMBER = new AtomicLong();

    private final OscarAppointmentDao appointments;
    private final BillingOnFileAccessService billingFiles;

    public ObecFileService(OscarAppointmentDao appointments, BillingOnFileAccessService billingFiles) {
        this.appointments = appointments;
        this.billingFiles = billingFiles;
    }

    /**
     * Writes the file for the patients with an appointment from the first to the last day, both included.
     *
     * @return the name of the file; empty if there is no such patient, or if the file could not be written
     */
    public String create(LocalDate first, LocalDate last) {
        List<Object[]> booked = appointments.findAppointments(startOf(first), startOf(last));
        if (booked.isEmpty()) {
            return "";
        }
        return write(booked.stream().map(row -> line((Demographic) row[1])).collect(Collectors.joining("\n")),
                CarlosProperties.getInstance());
    }

    private static Date startOf(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /** The version may never have been stored; it is blank then, like an empty one. */
    private static String line(Demographic patient) {
        return "OBEC01" + StringUtils.rightPad(StringUtils.defaultString(patient.getHin()), 10)
                + StringUtils.rightPad(StringUtils.defaultString(patient.getVer()), 2) + '\r';
    }

    /**
     * The file itself is what the user asked for. The copy in the outbox of the transfer to the Ministry is an extra: a clinic
     * may have none, and a copy that fails does not take the file away.
     */
    String write(String text, Properties settings) {
        File file;
        try {
            File directory = directory(settings);
            Files.createDirectories(directory.toPath());
            file = createNew(directory, text.getBytes(StandardCharsets.ISO_8859_1));
        } catch (IOException | RuntimeException failure) {
            logger.error("OBEC file not written to DOCUMENT_DIR/{}: {}", DIRECTORY, LogSafe.exceptionTrace(failure));
            return "";
        }
        copyToOutbox(file, settings.getProperty("ONEDT_OUTBOX", ""));
        return file.getName();
    }

    /** The Ministry asks for names of the form {@code OBECE<13 digits>.TXT}. */
    private static File createNew(File directory, byte[] content) throws IOException {
        for (int attempt = 0; attempt < MAX_CREATE_ATTEMPTS; attempt++) {
            long number = LAST_NUMBER.updateAndGet(last -> Math.max(System.currentTimeMillis(), last + 1));
            File file = PathValidationUtils.validateGeneratedChildPath("OBECE" + number + ".TXT", directory);
            try {
                Files.write(file.toPath(), content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return file;
            } catch (FileAlreadyExistsException taken) {
                // The next number is tried.
            }
        }
        throw new FileAlreadyExistsException("no free name for an OBEC file");
    }

    private static void copyToOutbox(File file, String outbox) {
        if (outbox.isBlank()) {
            logger.warn("ONEDT_OUTBOX is not configured; OBEC file written to DOCUMENT_DIR/{} but not copied to the outbox", DIRECTORY);
            return;
        }
        try {
            File directory = PathValidationUtils.resolveConfiguredDirectory(outbox, "ONEDT_OUTBOX");
            if (!directory.exists()) {
                ActionUtils.createOnEDTOutboxDir();
            }
            ActionUtils.copyFileToDirectory(file, directory, false, true);
        } catch (IOException | RuntimeException failure) {
            logger.error("OBEC written to DOCUMENT_DIR/{} but copy to ONEDT_OUTBOX failed: {}", DIRECTORY, LogSafe.exceptionTrace(failure));
        }
    }

    /** The directory with the files. */
    public File directory() {
        return directory(CarlosProperties.getInstance());
    }

    private static File directory(Properties settings) {
        File documents = PathValidationUtils.resolveConfiguredDirectory(settings.getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        return PathValidationUtils.validateGeneratedChildPath(DIRECTORY, documents);
    }

    /**
     * Whether the name belongs to a file of the billing module, which only the owners of its bills may have. That needs a
     * configuration in which both modules use the same directory.
     */
    public boolean isBillingFile(String name) throws IOException {
        String billing = CarlosProperties.getInstance().getProperty("HOME_DIR", "");
        return !billing.isBlank() && new File(billing).getCanonicalFile().equals(directory().getCanonicalFile())
                && billingFiles.filePermissions(List.of(name), Set.of()).containsKey(name);
    }
}
