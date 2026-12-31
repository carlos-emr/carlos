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

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.function.Consumer;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The patients with an appointment in a range of dates, as a file with one line for each appointment: name, telephone
 * numbers, time, date, type, provider and location. Every request of a signed-in user leaves an entry in the audit log,
 * also a refused one and one that failed; the entry holds the selection and the number of rows, no patient data.
 */
@Service
public class PatientAppointmentExportService {

    /** The longest range of dates, both ends included (one leap year). */
    public static final int MAX_DATE_RANGE_DAYS = 366;
    /** The most appointments in one file. */
    public static final int MAX_EXPORT_ROWS = 50_000;
    /** The largest file, in bytes. */
    public static final long MAX_SPOOL_BYTES = 10L * 1024 * 1024;

    private static final String ALL_PROVIDERS = "all";
    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager rights;
    private final OscarAppointmentDao appointments;

    public PatientAppointmentExportService(SecurityInfoManager rights, OscarAppointmentDao appointments) {
        this.rights = rights;
        this.appointments = appointments;
    }

    /** Why there is no file. */
    public enum Refusal {
        MISSING_PROVIDER("MissingProvider", "provider_no is required"),
        INVALID_PROVIDER("InvalidProvider", "provider_no is invalid"),
        INVALID_DATE("InvalidDate", "date_from and date_to must use YYYY-MM-DD"),
        REVERSED_RANGE("ReversedDateRange", "date_from must not be after date_to"),
        RANGE_TOO_LARGE("DateRangeTooLarge", "date range cannot exceed " + MAX_DATE_RANGE_DAYS + " days"),
        TOO_MANY_ROWS("RowLimitExceeded", "Export exceeds maximum of " + MAX_EXPORT_ROWS + " rows"),
        TOO_MANY_BYTES("SpoolSizeLimitExceeded",
                "Export exceeds maximum size of " + (MAX_SPOOL_BYTES / (1024 * 1024)) + " MB");

        private final String auditCode;
        private final String message;

        Refusal(String auditCode, String message) {
            this.auditCode = auditCode;
            this.message = message;
        }

        /** What the user reads. */
        public String message() {
            return message;
        }

        /** Whether the selection is right but gives too much for one file. */
        public boolean isTooLarge() {
            return this == TOO_MANY_ROWS || this == TOO_MANY_BYTES;
        }
    }

    /** The export was refused, and the audit log says so. */
    public static final class RefusedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final Refusal refusal;

        RefusedException(Refusal refusal) {
            super(refusal.message());
            this.refusal = refusal;
        }

        public Refusal refusal() {
            return refusal;
        }
    }

    /** Takes the finished file, which is gone afterwards. */
    @FunctionalInterface
    public interface Delivery {
        void deliver(Path file) throws IOException;
    }

    /** The checked part of a selection; the audit log gets nothing else of what was sent. */
    private record Selection(String provider, LocalDate from, LocalDate to) {
        private static final Selection NONE = new Selection(null, null, null);
    }

    /** What the audit log gets about one export. */
    private static final class AuditEntry {
        private Selection selection = Selection.NONE;
        private int rows;
        private String outcome = "error";
        private String error;
    }

    /**
     * Writes the file and hands it over. The rows go to a file of the server first, so that a failure of the database
     * cannot look like a shorter list.
     *
     * @param provider the number of a provider, or {@code all}
     * @param from     the first day, {@code YYYY-MM-DD}
     * @param to       the last day, {@code YYYY-MM-DD}
     * @throws SecurityException if the user may not read reports
     * @throws RefusedException  if the selection cannot be exported
     */
    public void export(LoggedInInfo user, String provider, String from, String to, Delivery delivery) throws IOException {
        AuditEntry audit = new AuditEntry();
        try {
            requireReports(user, audit);
            select(provider, from, to, audit);
            writeAndDeliver(audit, delivery);
            audit.outcome = "success";
        } catch (RefusedException refused) {
            audit.outcome = "rejected";
            audit.error = refused.refusal().auditCode;
            throw refused;
        } catch (IOException | RuntimeException failure) {
            if (audit.error == null) {
                audit.error = failure.getClass().getSimpleName();
            }
            throw failure;
        } finally {
            write(user, audit);
        }
    }

    private void requireReports(LoggedInInfo user, AuditEntry audit) {
        if (!rights.hasPrivilege(user, "_report,_admin.reporting", SecurityInfoManager.READ, null)) {
            audit.outcome = "rejected";
            audit.error = "Forbidden";
            throw new SecurityException("missing required sec object (_report)");
        }
    }

    private static void select(String provider, String sentFrom, String sentTo, AuditEntry audit) {
        if (provider == null || provider.isBlank()) {
            throw new RefusedException(Refusal.MISSING_PROVIDER);
        }
        if (!provider.matches("[A-Za-z0-9_-]{1,6}")) {
            throw new RefusedException(Refusal.INVALID_PROVIDER);
        }
        LocalDate from = date(sentFrom);
        LocalDate to = date(sentTo);
        audit.selection = new Selection(provider, from, to);
        if (from == null || to == null) {
            throw new RefusedException(Refusal.INVALID_DATE);
        }
        if (from.isAfter(to)) {
            throw new RefusedException(Refusal.REVERSED_RANGE);
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DATE_RANGE_DAYS) {
            throw new RefusedException(Refusal.RANGE_TOO_LARGE);
        }
    }

    private static LocalDate date(String sent) {
        if (sent == null || !sent.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return null;
        }
        try {
            return LocalDate.parse(sent);
        } catch (DateTimeParseException noSuchDay) {
            return null;
        }
    }

    private void writeAndDeliver(AuditEntry audit, Delivery delivery) throws IOException {
        Path file = PathValidationUtils.createSecureTempFile("carlos-patient-export-", ".csv").toPath();
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                Selection selection = audit.selection;
                appointments.streamPatientAppointments(
                        ALL_PROVIDERS.equals(selection.provider()) ? null : selection.provider(),
                        java.sql.Date.valueOf(selection.from()), java.sql.Date.valueOf(selection.to()),
                        limitedLines(writer, audit));
            }
            delivery.deliver(file);
        } finally {
            delete(file);
        }
    }

    private static Consumer<PatientAppointmentExportRow> limitedLines(BufferedWriter writer, AuditEntry audit) {
        long[] bytes = {0};
        return row -> {
            if (audit.rows >= MAX_EXPORT_ROWS) {
                throw new RefusedException(Refusal.TOO_MANY_ROWS);
            }
            String line = line(row);
            bytes[0] += line.getBytes(StandardCharsets.UTF_8).length;
            if (bytes[0] > MAX_SPOOL_BYTES) {
                throw new RefusedException(Refusal.TOO_MANY_BYTES);
            }
            try {
                writer.write(line);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            audit.rows++;
        };
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException failure) {
            logger.error("The file of a patient export could not be deleted: {}", LogSafe.exceptionTrace(failure));
        }
    }

    /** A missing entry must not hide why an export failed, nor stop one that has been delivered. */
    private static void write(LoggedInInfo user, AuditEntry audit) {
        String data = "dateFrom=" + audit.selection.from() + "; dateTo=" + audit.selection.to()
                + "; rows=" + audit.rows + "; outcome=" + audit.outcome
                + (audit.error == null ? "" : "; error=" + audit.error);
        try {
            LogAction.addLogSynchronous(user, LogConst.EXPORT, "patient_list_by_appointment", audit.selection.provider(),
                    null, data);
        } catch (RuntimeException failure) {
            logger.error("Unable to persist patient export audit: {}", LogSafe.exceptionTrace(failure));
        }
    }

    private static String line(PatientAppointmentExportRow row) {
        // The type is free text: one appointment stays on one line.
        String type = Objects.toString(row.appointmentType(), "").replace("\r", "").replace("\n", "");
        return String.join(",",
                field(row.patientLastName()), field(row.patientFirstName()),
                field(row.phone()), field(row.alternatePhone()),
                ConversionUtils.toTimeString(row.startTime()), ConversionUtils.toDateString(row.appointmentDate()),
                field(type), field(providerName(row.providerFirstName(), row.providerLastName())),
                field(row.location())) + "\n";
    }

    private static String providerName(String firstName, String lastName) {
        if (firstName == null || firstName.isEmpty()) {
            return Objects.toString(lastName, "");
        }
        if (lastName == null || lastName.isEmpty()) {
            return firstName;
        }
        return firstName + " " + lastName;
    }

    /**
     * A value as a field of the file (RFC 4180). A value that a spreadsheet would take for a formula gets a single quote
     * in front; telephone numbers that begin with a plus sign are the usual case.
     */
    private static String field(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String text = "=+-@\t\r\n\0\uFF1D\uFF0B\uFF0D\uFF20".indexOf(value.charAt(0)) < 0 ? value : "'" + value;
        boolean needsQuotes = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
        return needsQuotes ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }
}
