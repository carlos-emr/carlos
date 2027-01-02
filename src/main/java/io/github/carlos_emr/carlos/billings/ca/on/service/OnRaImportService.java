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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.File;


import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Imports a remittance advice (RA) that is stored in the document directory, and says what became of it.
 *
 * <p>The import writes to the database, so a controller calls this before {@code OnRaViewModelAssembler} reads the list for
 * the page.</p>
 */
@Service
public class OnRaImportService {

    private final BillingOnRaService remittanceAdviceService;

    public enum ImportOutcome {
        EMPTY_FILENAME(true),
        IMPORTED(true),
        /** A renamed copy of an RA already imported; nothing was written, the page says so. */
        ALREADY_IMPORTED(true),
        /** Metadata identifies a possible copy of a legacy RA. The page asks the operator to verify it. */
        POSSIBLE_DUPLICATE(true),
        DOCUMENT_DIR_MISSING(false),
        BLOCKED_PATH(false),
        IMPORT_BUSY(false),
        IMPORT_LOCK_UNAVAILABLE(false),
        IMPORT_FAILED(false);

        private final boolean ok;

        ImportOutcome(boolean ok) {
            this.ok = ok;
        }

        public boolean ok() {
            return ok;
        }
    }

    public OnRaImportService(BillingOnRaService remittanceAdviceService) {
        this.remittanceAdviceService = remittanceAdviceService;
    }

    /**
     * An RA that is already in the database.
     *
     * @param isConfirmed {@code false} for an RA of an older import that only looks the same; the page asks the operator to
     *                    compare the two files
     */
    public record Duplicate(String storedFilename, String paymentDate, String total, boolean isConfirmed) {
    }

    /** @param duplicate the RA that kept the file from being imported, otherwise {@code null} */
    public record Result(ImportOutcome outcome, Duplicate duplicate) {

        private static Result of(ImportOutcome outcome) {
            return new Result(outcome, null);
        }
    }

    /**
     * Imports a file of the document directory. The caller has to show an outcome that is not {@code ok}: a payments import
     * that fails silently leaves {@code billing_on_payment} out of step with what OHIP has paid.
     *
     * @param filename the name the file is stored under; empty if no file was chosen or none could be stored
     * @param upload   the files of this request. A copy of an RA that was imported before is removed again.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public Result importFile(String filename, MohFileStore.RaUpload upload) {
        if (StringUtils.isEmpty(filename)) {
            return Result.of(ImportOutcome.EMPTY_FILENAME);
        }
        String documentDir = CarlosProperties.getInstance()
                .getProperty("DOCUMENT_DIR", "").trim();
        try {
            if (documentDir.isEmpty()) {
                MiscUtils.getLogger().warn("Skipping RA import because DOCUMENT_DIR is not configured");
                return Result.of(ImportOutcome.DOCUMENT_DIR_MISSING);
            }
            File safeFile = PathValidationUtils.validatePath(filename, new File(documentDir));
            remittanceAdviceService.importRAFile(safeFile.getPath());
            return Result.of(ImportOutcome.IMPORTED);
        } catch (SecurityException e) {
            MiscUtils.getLogger().error("Blocked unsafe RA import filename '{}': {}",
                    LogSafe.sanitize(filename), LogSafe.exceptionTrace(e));
            return Result.of(ImportOutcome.BLOCKED_PATH);
        } catch (RaAlreadyImportedException e) {
            Duplicate duplicate = new Duplicate(e.getStoredFilename(), e.getPaymentDate(), e.getTotal(), e.isConfirmedCopy());
            if (!duplicate.isConfirmed()) {
                MiscUtils.getLogger().info(
                        "RA file {} was held for review: a similar legacy remittance advice was imported from {}",
                        LogSafe.sanitize(filename), LogSafe.sanitize(e.getStoredFilename()));
                return new Result(ImportOutcome.POSSIBLE_DUPLICATE, duplicate);
            }
            upload.discardDuplicate(new File(documentDir), filename, e.getStoredFilename());
            MiscUtils.getLogger().info(
                    "RA file {} was not imported: the same remittance advice was already imported from {}",
                    LogSafe.sanitize(filename), LogSafe.sanitize(e.getStoredFilename()));
            return new Result(ImportOutcome.ALREADY_IMPORTED, duplicate);
        } catch (RaImportLockException e) {
            if (e.isBusy()) {
                MiscUtils.getLogger().info("RA import deferred because another import still holds its lock.");
                return Result.of(ImportOutcome.IMPORT_BUSY);
            }
            MiscUtils.getLogger().error("RA import cancelled because its database lock could not be held: {}",
                    LogSafe.exceptionTrace(e));
            return Result.of(ImportOutcome.IMPORT_LOCK_UNAVAILABLE);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to import RA file {}: {}",
                    LogSafe.sanitize(filename), LogSafe.exceptionTrace(e));
            return Result.of(ImportOutcome.IMPORT_FAILED);
        }
    }
}
