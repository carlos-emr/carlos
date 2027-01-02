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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.apache.logging.log4j.Logger;
import org.openpdf.text.pdf.PdfReader;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Puts the finished page of a prescription into the fax queue: the files first, then the job.
 *
 * <p>No file is ever overwritten. As soon as the job may have been stored, the files stay and the answer is "uncertain", so
 * that nobody sends the same prescription twice.</p>
 */
@Service
public class RxPrescriptionFaxService {

    private static final Logger log = MiscUtils.getLogger();
    private static final String FILE_PREFIX = "prescription_";

    private final FaxConfigDao lines;
    private final FaxJobDao jobs;
    private final FaxManager faxes;
    private final RxPharmacyService pharmacies;

    public RxPrescriptionFaxService(FaxConfigDao lines, FaxJobDao jobs, FaxManager faxes, RxPharmacyService pharmacies) {
        this.lines = lines;
        this.jobs = jobs;
        this.faxes = faxes;
        this.pharmacies = pharmacies;
    }

    private record Recipient(String name, String number) {
    }

    /** Ends the preparation with the answer for the user. */
    private static final class RefusedException extends Exception {

        private static final long serialVersionUID = 1L;
        private final transient RxFaxResult answer;

        RefusedException(RxFaxResult answer) {
            this.answer = answer;
        }
    }

    RxFaxResult send(LoggedInInfo user, Prescription prescription, RxPrescriptionPdfForm form, ByteArrayOutputStream pdf) {
        try {
            if (form.pharmaFax() == null || form.pharmaFax().isBlank()) {
                throw new RefusedException(RxFaxResult.INVALID_NUMBER);
            }
            // Refused instead of changed: two attempts must never lead to the same name of a signed document.
            if (form.pdfId() == null || !form.pdfId().matches("[a-zA-Z0-9_-]{1,128}")) {
                throw new RefusedException(RxFaxResult.INVALID_ATTEMPT);
            }
            FaxConfig line = line(form.clinicFax());
            Recipient recipient = recipient(form, line);
            String name = FILE_PREFIX + form.pdfId() + ".pdf";
            return queue(user, prescription, line, recipient, files(name, form.pdfId(), recipient.number(), pdf));
        } catch (RefusedException refused) {
            return refused.answer;
        }
    }

    private FaxConfig line(String number) throws RefusedException {
        FaxConfig line;
        try {
            line = lines.getActiveConfigByNumber(FaxDestination.accountNumber(number));
        } catch (RuntimeException failure) {
            throw failed("Prescription fax account lookup failed", failure);
        }
        if (line == null) {
            throw new RefusedException(RxFaxResult.UNKNOWN_LINE);
        }
        return line;
    }

    /** The pharmacy that the preview showed. An older open preview names no pharmacy, only a number. */
    private Recipient recipient(RxPrescriptionPdfForm form, FaxConfig line) throws RefusedException {
        PharmacyInfo pharmacy = form.faxPharmacyId() == null ? null : pharmacy(form);
        try {
            PhoneNumber number = pharmacy == null ? FaxDestination.readTyped(form.pharmaFax()) : pharmacy.faxAsNumber();
            return new Recipient(pharmacy == null ? form.pharmaName() : pharmacy.getName(),
                    FaxDestination.forQueue(number, line.getProviderType()));
        } catch (FaxProviderException | FaxNumberRefusedException _) {
            throw new RefusedException(RxFaxResult.INVALID_NUMBER);
        }
    }

    private PharmacyInfo pharmacy(RxPrescriptionPdfForm form) throws RefusedException {
        PharmacyInfo pharmacy;
        try {
            pharmacy = pharmacies.getPharmacy(form.faxPharmacyId());
        } catch (RuntimeException failure) {
            throw failed("Prescription pharmacy lookup failed", failure);
        }
        if (pharmacy == null || !Objects.equals(pharmacy.getFax(), form.pharmaFax())) {
            throw new RefusedException(RxFaxResult.PHARMACY_CHANGED);
        }
        return pharmacy;
    }

    private Published files(String name, String attempt, String number, ByteArrayOutputStream pdf) throws RefusedException {
        // A missing file does not mean that the name is free: an older waiting job can still refer to it.
        try {
            if (!jobs.findByFileName(name).isEmpty()) {
                throw uncertain(new IllegalStateException("Fax artifact name is already owned by a job"));
            }
        } catch (RuntimeException failure) {
            throw uncertain(failure);
        }
        try {
            return publish(name, attempt, number, pdf);
        } catch (FileAlreadyExistsException replayed) {
            throw uncertain(replayed);
        } catch (IOException | RuntimeException failure) {
            throw failed("Prescription fax file preparation failed", failure);
        }
    }

    /** The document that a job refers to, and every file that was written for it. */
    record Published(Path document, List<Path> created) {
    }

    /** @return the files; if one of them cannot be written there are none */
    Published publish(String name, String attempt, String number, ByteArrayOutputStream pdf) throws IOException {
        // Every target is known and valid before the first one is written. A document that is left alone would refuse the next
        // attempt with the same id.
        CarlosProperties settings = CarlosProperties.getInstance();
        File documents = PathValidationUtils.resolveConfiguredDirectory(settings.getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        Path document = PathValidationUtils.validatePath(name, documents).toPath();
        File spool = PathValidationUtils.resolveConfiguredDirectory(
                settings.getProperty("fax_file_location", System.getProperty("java.io.tmpdir")), "fax_file_location");
        Path copy = PathValidationUtils.validatePath(name, spool).toPath();
        Path destination = PathValidationUtils.validatePath(FILE_PREFIX + attempt + ".txt", spool).toPath();

        List<Path> created = new ArrayList<>(3);
        try {
            // The document last: the sender can take it as soon as it exists. Both directories can be the same one.
            if (!isSameFile(document, copy)) {
                write(copy, pdf, created);
            }
            write(destination, number, created);
            write(document, pdf, created);
            return new Published(document, List.copyOf(created));
        } catch (IOException | RuntimeException failure) {
            delete(created);
            throw failure;
        }
    }

    private static boolean isSameFile(Path first, Path second) throws IOException {
        return first.toAbsolutePath().normalize().equals(second.toAbsolutePath().normalize())
                || first.getFileName().equals(second.getFileName()) && Files.isSameFile(first.getParent(), second.getParent());
    }

    private static void write(Path file, ByteArrayOutputStream pdf, List<Path> created) throws IOException {
        try (OutputStream out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            created.add(file);
            pdf.writeTo(out);
        }
    }

    private static void write(Path file, String number, List<Path> created) throws IOException {
        try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
            created.add(file);
            if (number != null) {
                out.write(number);
            }
        }
    }

    private static void delete(List<Path> created) {
        for (Path file : created.reversed()) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException | RuntimeException failure) {
                log.warn("Unable to clean up failed prescription fax artifact: {}", LogSafe.exceptionTrace(failure));
            }
        }
    }

    private RxFaxResult queue(LoggedInInfo user, Prescription prescription, FaxConfig line, Recipient recipient, Published files)
            throws RefusedException {
        FaxJob job;
        try {
            job = job(user, prescription, line, recipient, files.document());
        } catch (IOException | RuntimeException failure) {
            delete(files.created());
            throw failed("Prescription fax preparation failed", failure);
        }
        try {
            faxes.persistAndLogFaxJob(user, job, TransactionType.RX, prescription.getId());
        } catch (RuntimeException failure) {
            // The job can be there although its confirmation was lost. The files stay for it.
            throw uncertain(failure);
        }
        try {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.SENT, LogConst.CON_FAX, "PRESCRIPTION " + job.getFile_name());
        } catch (RuntimeException failure) {
            // The fax is queued, and its own audit row with it. An answer with a failure would only invite a second one.
            log.error("Prescription fax was queued, but the legacy SENT audit entry failed: {}", LogSafe.exceptionTrace(failure));
        }
        return RxFaxResult.queued(recipient.name(), recipient.number(), job.getStamp().toInstant());
    }

    private static FaxJob job(LoggedInInfo user, Prescription prescription, FaxConfig line, Recipient recipient, Path document)
            throws IOException {
        FaxJob job = new FaxJob();
        try (PdfReader reader = new PdfReader(document.toString())) {
            job.setNumPages(reader.getNumberOfPages());
        }
        job.setDestination(recipient.number());
        job.setFax_line(line.getFaxNumber());
        job.setFile_name(document.getFileName().toString());
        job.setUser(line.getFaxUser());
        job.setRecipient(recipient.name());
        job.setStamp(Date.from(Instant.now()));
        job.setStatus(FaxJob.STATUS.WAITING);
        job.setOscarUser(user.getLoggedInProviderNo());
        job.setDemographicNo(prescription.getDemographicId());
        job.setSenderEmail(line.getSenderEmail());
        job.setDirection(FaxJob.Direction.OUT);
        return job;
    }

    private static RefusedException failed(String stage, Exception failure) {
        log.warn("{}: {}", stage, LogSafe.exceptionTrace(failure));
        return new RefusedException(RxFaxResult.FAILED);
    }

    private static RefusedException uncertain(Exception failure) {
        log.error("Prescription fax outcome is uncertain; preserving existing fax artifacts: {}", LogSafe.exceptionTrace(failure));
        return new RefusedException(RxFaxResult.UNCERTAIN);
    }
}
