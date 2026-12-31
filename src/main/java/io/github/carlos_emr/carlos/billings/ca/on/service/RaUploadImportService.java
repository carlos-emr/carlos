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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Stores a remittance advice (RA) in the document directory and imports it: a file that was uploaded, or one that already
 * lies in the inbox or the archive of the Ministry files.
 *
 * <p>The settings name the directories: {@code DOCUMENT_DIR}, {@code ONEDT_INBOX} and {@code ONEDT_ARCHIVE}.</p>
 *
 * <p><strong>File names are never reused for different content.</strong> The Ministry names an RA after the month, group
 * and a sequence, so a later RA can arrive under the name of one already stored, and the RA pages read the file of a
 * stored RA again by its name. A file is therefore stored under its own name only when that name is free or already holds
 * the same bytes (a repeated upload, which the RA import then treats as already imported). Otherwise it is stored as
 * {@code name-2}, {@code name-3}, and so on, and the import is told the name it was stored under. A stored file is never
 * overwritten.</p>
 *
 * <p>{@link MohFileStore.RaUpload} remembers which files this request created. It stays open until the import has ended,
 * because the import removes them again when it finds that the same RA was imported before.</p>
 */
@Service
public class RaUploadImportService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OnRaImportService imports;

    public RaUploadImportService(OnRaImportService imports) {
        this.imports = imports;
    }

    /**
     * What became of the files of one request.
     *
     * @param isEveryFileStored {@code false} if one could not be stored; the reason is in the log
     * @param inboxCopies what became of the copies for the page of the Ministry files; the import does not depend on them
     * @param imported what became of the import of the last file that was stored
     */
    public record Result(boolean isEveryFileStored, Set<MohFileStore.InboxCopy> inboxCopies,
                         OnRaImportService.Result imported) {
    }

    /** Stores all files and imports the last one that could be stored. */
    public Result importUploaded(List<MultipartFile> files) {
        String storedName = "";
        boolean isEveryFileStored = true;
        Set<MohFileStore.InboxCopy> inboxCopies = EnumSet.noneOf(MohFileStore.InboxCopy.class);
        try (var upload = new MohFileStore.RaUpload()) {
            for (MultipartFile file : files) {
                if (StringUtils.isEmpty(file.getOriginalFilename())) {
                    continue;
                }
                try {
                    storedName = store(file, upload, inboxCopies);
                } catch (IOException | RuntimeException failure) {
                    LOGGER.error("Could not store the uploaded file {}: {}", LogSafe.sanitize(file.getOriginalFilename()),
                            LogSafe.exceptionTrace(failure));
                    isEveryFileStored = false;
                }
            }
            return new Result(isEveryFileStored, inboxCopies, imports.importFile(storedName, upload));
        }
    }

    /** Imports a file that lies in the inbox of the Ministry files or, failing that, in the archive. */
    public Result importFromInbox(String filename) {
        try (var upload = new MohFileStore.RaUpload()) {
            String storedName = storeNamedFile(filename, upload);
            return new Result(!storedName.isEmpty(), Set.of(), imports.importFile(storedName, upload));
        }
    }

    /**
     * Only a completed write selects a name for the import, because an older file may own the name.
     *
     * @return the name of the stored file
     */
    private static String store(MultipartFile file, MohFileStore.RaUpload upload, Set<MohFileStore.InboxCopy> inboxCopies)
            throws IOException {
        File documents = directory("DOCUMENT_DIR");
        if (documents == null) {
            throw new IOException("DOCUMENT_DIR is not set");
        }
        String requested = PathValidationUtils.validatePath(file.getOriginalFilename(), documents).getName();
        Path spool = spool(file);
        try {
            String storedName = MohFileStore.storeWithoutOverwriting(spool, requested, documents, upload);
            if (CarlosProperties.getInstance().isPropertyActive("moh_file_management_enabled")) {
                inboxCopies.add(copyToInbox(upload, spool, storedName));
            }
            return storedName;
        } finally {
            Files.deleteIfExists(spool);
        }
    }

    /** @return {@code null} if the setting is missing */
    // FindSecBugs PATH_TRAVERSAL_IN: the directories are configuration
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "The directories are configuration")
    private static File directory(String setting) {
        String path = CarlosProperties.getInstance().getProperty(setting);
        return StringUtils.isBlank(path) ? null : new File(path.trim());
    }

    /**
     * Copies a file out of the Ministry inbox or, failing that, the archive into the document directory without
     * overwriting a stored file.
     *
     * @return the name it was stored under, or an empty text if it could not be stored; the reason is in the log
     */
    // FindSecBugs WEAK_FILENAMEUTILS: a name with a null byte is refused before FilenameUtils.getName runs
    @SuppressFBWarnings(value = "WEAK_FILENAMEUTILS",
            justification = "A name with a null byte is refused before FilenameUtils.getName runs")
    private static String storeNamedFile(String requested, MohFileStore.RaUpload upload) {
        // FilenameUtils.getName keeps a null byte, which some file APIs read as the end of the name. No name of the Ministry
        // has one.
        if (requested.indexOf('\0') >= 0) {
            LOGGER.error("Refused the name of a Ministry file with a null byte");
            return "";
        }
        String filename = FilenameUtils.getName(requested);
        File documents = directory("DOCUMENT_DIR");
        if (filename.isEmpty() || documents == null) {
            LOGGER.error("Cannot import the Ministry file {}: it has no name, or DOCUMENT_DIR is not set",
                    () -> LogSafe.sanitize(requested)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return "";
        }
        try {
            File source = findMinistryFile(filename);
            if (source == null) {
                LOGGER.error("Ministry file not found: {}", () -> LogSafe.sanitize(filename)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                return "";
            }
            return MohFileStore.storeWithoutOverwriting(source.toPath(), filename, documents, upload);
        } catch (IOException | SecurityException failure) {
            LOGGER.error("Could not store the Ministry file {}: {}", LogSafe.sanitize(filename),
                    LogSafe.exceptionTrace(failure));
            return "";
        }
    }

    /** @return {@code null} if neither directory has the file */
    private static File findMinistryFile(String filename) {
        for (String setting : List.of("ONEDT_INBOX", "ONEDT_ARCHIVE")) {
            File directory = directory(setting);
            if (directory == null) {
                LOGGER.warn("{} is not set; the Ministry file is not looked for there", setting);
                continue;
            }
            File file = PathValidationUtils.validatePath(filename, directory);
            if (file.exists()) {
                return file;
            }
        }
        return null;
    }

    /**
     * Copies an upload that is already stored into the Ministry inbox. The copy is made from the private spool and not read
     * back from the document directory, where the stored file could have been replaced.
     *
     * <p>The copy takes exactly the name the upload was stored under, never a numbered form of it. The page of the Ministry
     * files imports an inbox file by its name, and the import stores it under that name or, when the stored file differs,
     * under a numbered one; the RA import recognises a file it already imported by the stored name and the payment date. A
     * copy under another name would therefore import the same RA a second time. When the inbox already holds a different
     * file under the stored name, nothing is written and the operator is told.</p>
     */
    private static MohFileStore.InboxCopy copyToInbox(MohFileStore.RaUpload upload, Path spool, String storedName) {
        File inbox = directory("ONEDT_INBOX");
        if (inbox == null) {
            LOGGER.error("Ministry file management is on but ONEDT_INBOX is not set; the upload was not copied to the inbox");
            return MohFileStore.InboxCopy.FAILED;
        }
        return MohFileStore.copyToInbox(spool, storedName, inbox, upload);
    }

    /**
     * Writes an upload to a private temporary file, which the caller deletes. Storing reads it more than once: under a
     * taken name its bytes are compared and then written again under another name, and the inbox copy is made from it too.
     */
    static Path spool(MultipartFile file) throws IOException {
        Path spool = PathValidationUtils.createSecureTempFile("carlos-moh-upload-", ".tmp").toPath();
        // Write into the existing private file. Files.copy with REPLACE_EXISTING creates a new file.
        try (InputStream in = file.getInputStream();
             OutputStream out = Files.newOutputStream(spool, StandardOpenOption.WRITE,
                     StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS)) {
            in.transferTo(out);
            return spool;
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(spool);
            } catch (IOException | RuntimeException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }
}
