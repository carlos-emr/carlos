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
package io.github.carlos_emr.carlos.billings.ca.on;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

import org.apache.logging.log4j.Logger;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Stores Ministry (MOH) return files in the document directory and copies them to the MOH
 * inbox without ever overwriting a stored file. Shared by the MCEDT download
 * ({@code DownloadController}), the RA upload
 * ({@code DocumentUploadServlet}) and the billing report upload
 * ({@code BillingDocumentErrorReportUploadController}), because both write into
 * {@code DOCUMENT_DIR}, which also holds patient documents and stored RA files, and into
 * {@code ONEDT_INBOX}, which the MOH files page imports from by name.
 *
 * <p>The Ministry reuses file names (an RA is named after the month, group and a sequence), and
 * the RA views and report pages read a stored file again by name. A file is therefore stored
 * under its own name only when that name is free or already holds the same bytes (a repeated
 * upload, which keeps its name); otherwise it is stored as {@code name-2}, {@code name-3}, and so
 * on, and the caller is told the name it was actually stored under. Every name is validated with
 * {@link PathValidationUtils#validatePath(String, File)} against its directory before it is
 * written.</p>
 *
 * @since 2026-12-10
 */
public final class MohFileStore {

    /**
     * Width of {@code raheader.filename}, which records the stored name of an imported
     * RA. A numbered name is kept within it so the recorded name still finds the file.
     */
    public static final int MAX_STORED_NAME_LENGTH = 30;

    /** Numbered names tried before an upload is refused. */
    private static final int MAX_NUMBERED_NAMES = 999;

    /**
     * Serialises storing, so a request that finds a name taken compares against a complete
     * file. An exclusive create makes a name visible before its bytes are written: without
     * this, a second upload of the same file could read the first one half-written, take the
     * two for different files, and store a copy under a numbered name (for an RA, a copy the
     * import would load a second time). The lock covers one CARLOS server; the exclusive create
     * still stops another server sharing the folder from overwriting a stored file. A
     * {@link ReentrantLock} rather than a monitor, so a request thread waiting on a slow copy
     * never pins a virtual carrier thread.
     */
    private static final ReentrantLock STORE_LOCK = new ReentrantLock();

    /** What became of the inbox copy of a stored upload. */
    public enum InboxCopy {
        /** The inbox holds the upload under its stored name (copied now, or already there). */
        COPIED,
        /** The inbox holds a different file under the stored name; nothing was written. */
        NAME_TAKEN,
        /** The copy could not be made; the reason is logged. */
        FAILED
    }

    private MohFileStore() {
    }

    /**
     * Copies {@code source} into {@code directory} under {@code requestedName}, or under
     * the first free numbered form of it, and returns the name it is stored under.
     *
     * <p>A name that already holds the same bytes is reused and nothing is written, so a
     * repeated upload keeps its name. Each name is claimed by an exclusive create
     * ({@link Files#copy(Path, Path, java.nio.file.CopyOption...)} without
     * {@code REPLACE_EXISTING}), so two uploads at once cannot both take it, and the whole
     * store runs under {@link #STORE_LOCK}, so a taken name is only ever compared once its
     * file is complete.</p>
     *
     * @param source the file to store
     * @param requestedName the validated file name the upload asked for
     * @param directory the directory to store it in
     * @return the name of the stored file in {@code directory}
     * @throws IOException if the file cannot be written, or every numbered name is taken
     * @throws SecurityException if a numbered name would leave {@code directory}
     */
    public static String storeWithoutOverwriting(Path source, String requestedName, File directory) throws IOException {
        STORE_LOCK.lock();
        try {
            for (int number = 1; number <= MAX_NUMBERED_NAMES; number++) {
                String name = numberedName(requestedName, number);
                if (storeUnderName(source, name, directory)) {
                    // The name of the file actually written: validation may have normalised the one asked for.
                    return PathValidationUtils.validatePath(name, directory).getName();
                }
            }
            throw new IOException("No free name left for the uploaded file");
        } finally {
            STORE_LOCK.unlock();
        }
    }

    /**
     * Copies a file already stored in the document directory into the MOH inbox. The copy is made
     * from the caller's private source (a spool or the upload temp file), not read back from the
     * document directory, where the stored file could have been replaced.
     *
     * <p>The copy takes exactly the name the upload was stored under, never a numbered form of
     * it. The MOH files page and the outside-use report open an inbox file by its name, and RA
     * import recognises a file it already imported by stored name and payment date; an inbox copy
     * under another name would be read as a different file. When the inbox already holds a
     * different file under the stored name, nothing is written and the caller tells the
     * operator.</p>
     *
     * @param source the file to copy
     * @param storedName the name the file was stored under in the document directory
     * @param inboxDirectory the MOH inbox
     * @return what became of the copy; a failure's reason is logged
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the inbox directory is configuration; the stored name is validated for containment by storeUnderName
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "The inbox directory is configuration; the stored name is validated for containment by storeUnderName")
    public static InboxCopy copyToInbox(Path source, String storedName, File inboxDirectory) {
        try {
            boolean copied;
            STORE_LOCK.lock();
            try {
                copied = storeUnderName(source, storedName, inboxDirectory);
            } finally {
                STORE_LOCK.unlock();
            }
            if (copied) {
                return InboxCopy.COPIED;
            }
            Logger logger = MiscUtils.getLogger();
            if (logger.isWarnEnabled()) {
                logger.warn("The Ministry inbox already holds a different file named {}; the stored upload was not copied there", // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                        LogSafe.sanitize(storedName));
            }
            return InboxCopy.NAME_TAKEN;
        } catch (IOException | SecurityException e) {
            MiscUtils.getLogger().error("Could not copy the stored upload {} to the Ministry inbox", // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                    LogSafe.sanitize(storedName), e);
            return InboxCopy.FAILED;
        }
    }

    /**
     * Stores a file downloaded from the Ministry in the MOH inbox under the name the Ministry gave it.
     * When the inbox holds a different file of that name, the new one takes the first free numbered
     * form of it: a Ministry name has a month but no year, so it can come back while last year's file
     * is not archived yet. The inbox pages tell the kind of a file from the start of its name and from
     * a final {@code .zip} or {@code .xml}; a numbered name keeps both.
     *
     * @param content the bytes of the file
     * @param ministryName the validated file name the Ministry gave
     * @param inboxDirectory the MOH inbox
     * @return the name of the file in {@code inboxDirectory}
     * @throws IOException if the file cannot be written, or every numbered name is taken
     * @throws SecurityException if a numbered name would leave {@code inboxDirectory}
     */
    // FindSecBugs PATH_TRAVERSAL_IN: every name is validated for containment before it is written
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "every name is validated for containment before it is written")
    public static String storeDownload(byte[] content, String ministryName, File inboxDirectory) throws IOException {
        java.util.Objects.requireNonNull(content, "content must not be null");
        STORE_LOCK.lock();
        try {
            for (int number = 1; number <= MAX_NUMBERED_NAMES; number++) {
                String name = number == 1 ? ministryName : numberedName(ministryName, number);
                Path target = PathValidationUtils.validatePath(name, inboxDirectory).toPath();
                if (writeUnderName(content, target)) {
                    return target.getFileName().toString();
                }
            }
            throw new IOException("No free name left for the downloaded file");
        } finally {
            STORE_LOCK.unlock();
        }
    }

    /**
     * Returns {@code name} for {@code number} 1, otherwise {@code name-number}, shortening
     * the stem so the result (including any preserved {@code .zip} or {@code .xml} extension) fits
     * {@link #MAX_STORED_NAME_LENGTH}: a longer stored name would not match the one
     * {@code raheader.filename} records. The leading letter, which says what kind of Ministry file
     * it is, is kept.
     *
     * @param name the requested file name
     * @param number 1 for the name itself, 2 and up for its numbered forms
     * @return the candidate name, at most {@link #MAX_STORED_NAME_LENGTH} characters
     */
    public static String numberedName(String name, int number) {
        String lower = name.toLowerCase(Locale.ROOT);
        int extLen = (lower.endsWith(".zip") || lower.endsWith(".xml")) ? 4 : 0;
        String stem = name.substring(0, name.length() - extLen);
        String ext = name.substring(name.length() - extLen);
        if (number == 1) {
            if (name.length() <= MAX_STORED_NAME_LENGTH) {
                return name;
            }
            int room = MAX_STORED_NAME_LENGTH - ext.length();
            return stem.substring(0, Math.min(stem.length(), room)) + ext;
        }
        String suffix = "-" + number;
        int room = MAX_STORED_NAME_LENGTH - suffix.length() - ext.length();
        String base = stem.length() > room ? stem.substring(0, room) : stem;
        return base + suffix + ext;
    }

    /**
     * Copies {@code source} into {@code directory} under exactly {@code name}, claiming the name
     * with an exclusive create. Callers hold {@link #STORE_LOCK}.
     *
     * @return {@code true} when the file is now stored under that name, written here or already
     *         holding the same bytes (or being {@code source} itself); {@code false} when the name
     *         holds a different file, which is left untouched
     * @throws IOException if the file cannot be written or compared
     * @throws SecurityException if the name would leave {@code directory}
     */
    private static boolean storeUnderName(Path source, String name, File directory) throws IOException {
        Path target = PathValidationUtils.validatePath(name, directory).toPath();
        if (source.toAbsolutePath().normalize().equals(target.toAbsolutePath().normalize())) {
            return true;
        }
        try {
            Files.copy(source, target);
            return true;
        } catch (FileAlreadyExistsException taken) {
            return Files.isRegularFile(target) && Files.mismatch(source, target) == -1L;
        }
    }

    /** The counterpart of {@link #storeUnderName} for a file that is held in memory. */
    private static boolean writeUnderName(byte[] content, Path target) throws IOException {
        java.util.Objects.requireNonNull(content, "content must not be null");
        try {
            Files.createFile(target);
        } catch (FileAlreadyExistsException taken) {
            return Files.isRegularFile(target) && Arrays.equals(content, Files.readAllBytes(target));
        }
        try {
            Files.write(target, content);
            return true;
        } catch (IOException | RuntimeException e) {
            // Half a file would keep the name, and the next attempt would store a second one beside it.
            Files.deleteIfExists(target);
            throw e;
        }
    }
}
