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
package io.github.carlos_emr;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.locks.ReentrantLock;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Servlet for handling document file uploads with path validation and security.
 *
 * <p>This servlet processes multipart/form-data file uploads and stores documents
 * in configured directories. Key features:</p>
 * <ul>
 *   <li>File upload processing using the Jakarta Servlet Part API</li>
 *   <li>Path traversal attack prevention via {@link PathValidationUtils}</li>
 *   <li>Configurable upload directories (documents, inbox, archive)</li>
 *   <li>Request forwarding to configured success pages</li>
 * </ul>
 *
 * <p>Configuration properties:</p>
 * <ul>
 *   <li><code>DOCUMENT_DIR</code> - Main document storage directory</li>
 *   <li><code>ONEDT_INBOX</code> - Inbox folder for incoming documents</li>
 *   <li><code>ONEDT_ARCHIVE</code> - Archive folder for processed documents</li>
 *   <li><code>RA_FORWORD</code> - Forward destination after upload</li>
 * </ul>
 *
 * <p><strong>Security:</strong> Uses PathValidationUtils to prevent directory
 * traversal attacks. All uploaded files are validated before storage.</p>
 *
 * <p><strong>File names are never reused for different content.</strong> The Ministry
 * names a remittance advice (RA) after the month, group and a sequence, so a later RA
 * can arrive under the name of one already stored, and the RA views read a stored RA's
 * file again by name. A file is therefore stored under its own name only when that name
 * is free or already holds the same bytes (a repeated upload, which the RA import then
 * treats as already imported); otherwise it is stored as {@code name-2},
 * {@code name-3}, and so on, and the import is told the name it was actually stored
 * under. A stored file is never overwritten.</p>
 *
 * @see PathValidationUtils
 * @see CarlosProperties
 */
public class DocumentUploadServlet extends HttpServlet {

    /**
     * Width of {@code raheader.filename}, which records the stored name of an imported
     * RA. A numbered name is kept within it so the recorded name still finds the file.
     */
    static final int MAX_STORED_NAME_LENGTH = 30;

    /** Numbered names tried before an upload is refused. */
    private static final int MAX_NUMBERED_NAMES = 999;

    /**
     * Serialises storing, so a request that finds a name taken compares against a complete
     * file. An exclusive create makes a name visible before its bytes are written: without
     * this, a second upload of the same RA could read the first one half-written, take the
     * two for different files, and store a copy that the RA import would load a second time.
     * The lock covers one CARLOS server; the exclusive create still stops another server
     * sharing the folder from overwriting a stored file. A {@link ReentrantLock} rather than a
     * monitor, so a request thread waiting on a slow copy never pins a virtual carrier thread.
     */
    private static final ReentrantLock STORE_LOCK = new ReentrantLock();

    /**
     * Request attribute the RA page ({@code onGenRA.jsp}) reads to warn that the file
     * was not imported. Set here when an uploaded file could not be stored, so the
     * operator is not shown the RA list as if the import had run.
     */
    static final String IMPORT_FAILED_ATTRIBUTE = "raImportFailed";

    /**
     * Request attribute the RA page reads to warn that an upload was stored for import but its
     * copy for Ministry file management (the {@code ONEDT_INBOX} folder the MOH files page
     * lists) could not be made. The import itself is not affected, so it is reported apart
     * from {@link #IMPORT_FAILED_ATTRIBUTE}.
     */
    static final String INBOX_COPY_FAILED_ATTRIBUTE = "raInboxCopyFailed";

    /**
     * Request attribute the RA page reads to warn that an upload was stored for import but not
     * copied to the Ministry inbox, because the inbox already holds a different file under the
     * name it was stored as. The copy is never written under another name: importing it from
     * the inbox later would store and import the same RA a second time under that other name.
     * Set instead of {@link #INBOX_COPY_FAILED_ATTRIBUTE}, whose advice to copy the file there by
     * hand would overwrite the inbox file.
     */
    static final String INBOX_NAME_TAKEN_ATTRIBUTE = "raInboxNameTaken";

    /** What became of the inbox copy of an upload stored for import. */
    enum InboxCopy {
        /** The inbox holds the upload under its stored name (copied now, or already there). */
        COPIED,
        /** The inbox holds a different file under the stored name; nothing was written. */
        NAME_TAKEN,
        /** The copy could not be made; the reason is logged. */
        FAILED
    }

    /**
     * Handles HTTP requests for document uploads.
     * Processes multipart form data and stores uploaded files securely.
     *
     * @param request the HTTP servlet request containing the uploaded file
     * @param response the HTTP servlet response
     * @throws IOException if an I/O error occurs
     * @throws ServletException if a servlet error occurs
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"}, justification = "IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use")
    public void service(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Login required");
            return;
        }
        if (!hasUploadPrivilege(loggedInInfo)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Upload privilege required");
            return;
        }

        String foldername = "", fileheader = "", forwardTo = "";
        forwardTo = CarlosProperties.getInstance().getProperty("RA_FORWORD");
        foldername = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        String inboxFolder = CarlosProperties.getInstance().getProperty("ONEDT_INBOX");
        String archiveFolder = CarlosProperties.getInstance().getProperty("ONEDT_ARCHIVE");

        if (forwardTo == null || forwardTo.length() < 1)
            return;

        String providedFilename = request.getParameter("filename");
        if (providedFilename != null) {
            fileheader = storeNamedFile(URLDecoder.decode(providedFilename, "UTF-8"),
                    foldername, inboxFolder, archiveFolder);
            if (fileheader.isEmpty()) {
                // The RA page then says the file was not imported, rather than a blank page.
                request.setAttribute(IMPORT_FAILED_ATTRIBUTE, Boolean.TRUE);
            }
        } else {

            boolean uploadNotStored = false;
            try {
                for (Part part : request.getParts()) {
                    String submittedFilename = part.getSubmittedFileName();
                    if (submittedFilename == null || submittedFilename.isEmpty()) {
                        continue;
                    }

                    try {
                        // Use PathValidationUtils to sanitize and validate the destination path
                        File documentDir = new File(foldername);
                        String requestedName = PathValidationUtils.validatePath(submittedFilename, documentDir).getName();

                        Path spool = spool(part);
                        try {
                            // The name is recorded only once the file is stored under it: naming a
                            // file that was not written would import whatever older file has it.
                            String storedName = storeWithoutOverwriting(spool, requestedName, documentDir);
                            fileheader = storedName;

                            if (CarlosProperties.getInstance().isPropertyActive("moh_file_management_enabled")) {
                                // The file is stored and will import; only its inbox copy can be missing.
                                InboxCopy copy = copyToInbox(spool, storedName, inboxFolder);
                                if (copy == InboxCopy.NAME_TAKEN) {
                                    request.setAttribute(INBOX_NAME_TAKEN_ATTRIBUTE, Boolean.TRUE);
                                } else if (copy == InboxCopy.FAILED) {
                                    request.setAttribute(INBOX_COPY_FAILED_ATTRIBUTE, Boolean.TRUE);
                                }
                            }
                        } finally {
                            Files.deleteIfExists(spool);
                        }
                    } catch (SecurityException e) {
                        MiscUtils.getLogger().error("Invalid uploaded filename: {}", LogSafe.sanitize(submittedFilename), e);
                        uploadNotStored = true;
                        continue;
                    } catch (IOException e) {
                        MiscUtils.getLogger().error("Error processing file: {}", LogSafe.sanitize(submittedFilename), e);
                        uploadNotStored = true;
                        continue;
                    }
                }
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
                uploadNotStored = true;
            }
            if (uploadNotStored) {
                // Also when another file in the request was stored: the file that failed was
                // not imported, and the page must not read as if every upload had been.
                request.setAttribute(IMPORT_FAILED_ATTRIBUTE, Boolean.TRUE);
            }
        }

        DocumentBean documentBean = new DocumentBean();
        request.setAttribute("documentBean", documentBean);
        documentBean.setFilename(fileheader);
        RequestDispatcher dispatch = getServletContext().getRequestDispatcher(forwardTo);
        dispatch.forward(request, response);
    }

    /**
     * Copies a file named from the Ministry inbox (or, failing that, the archive) into the
     * document directory without overwriting a stored file.
     *
     * @return the name it was stored under, or an empty string when it could not be stored;
     *         the reason is logged
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the directories are configuration; the file name is validated for containment via PathValidationUtils before use
    // FindSecBugs WEAK_FILENAMEUTILS: a name containing a null byte is refused before FilenameUtils.getName runs
    @SuppressFBWarnings(value = {"PATH_TRAVERSAL_IN", "WEAK_FILENAMEUTILS"}, justification = "PATH_TRAVERSAL_IN: the directories are configuration; the file name is validated for containment via PathValidationUtils before use. WEAK_FILENAMEUTILS: a name containing a null byte is refused before FilenameUtils.getName runs")
    private static String storeNamedFile(String providedFilename, String foldername,
            String inboxFolder, String archiveFolder) {
        // FilenameUtils.getName keeps a null byte, which some file APIs read as the end of the
        // name; a Ministry file name never contains one.
        if (providedFilename.indexOf('\0') >= 0) {
            MiscUtils.getLogger().error("Refused a Ministry file name containing a null byte");
            return "";
        }
        // Validate and sanitize the filename to prevent path traversal
        String sanitizedFilename = FilenameUtils.getName(providedFilename);
        if (sanitizedFilename == null || sanitizedFilename.isEmpty()) {
            MiscUtils.getLogger().error("Invalid filename provided: {}", LogSafe.sanitize(providedFilename)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return "";
        }

        File documentDirectory = new File(foldername);
        File inboxDir = new File(inboxFolder);
        File archiveDir = new File(archiveFolder);

        try {
            // Use PathValidationUtils for secure path validation
            File providedFile;
            try {
                // First try inbox directory
                providedFile = PathValidationUtils.validatePath(sanitizedFilename, inboxDir);

                // If file doesn't exist in inbox, check archive
                if (!providedFile.exists()) {
                    providedFile = PathValidationUtils.validatePath(sanitizedFilename, archiveDir);
                }
            } catch (SecurityException e) {
                MiscUtils.getLogger().error("File does not reside in a valid path: {}", LogSafe.sanitize(providedFilename), e);
                return "";
            }

            // Verify the file exists before copying
            if (!providedFile.exists()) {
                MiscUtils.getLogger().error("File not found: {}", LogSafe.sanitize(sanitizedFilename)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                return "";
            }

            return storeWithoutOverwriting(providedFile.toPath(), sanitizedFilename, documentDirectory);
        } catch (IOException e) {
            MiscUtils.getLogger().error("Error processing file: {}", LogSafe.sanitize(sanitizedFilename), e);
            return "";
        }
    }

    /**
     * Copies an upload already stored in the document directory into the Ministry inbox, for
     * Ministry file management. The copy is made from the private spool, not read back from the
     * document directory, where the stored file could have been replaced.
     *
     * <p>The copy takes exactly the name the upload was stored under, never a numbered form of
     * it. The MOH files page imports an inbox file by its name, and the import stores it under
     * that name or, when the stored file differs, a numbered one; RA import recognises a file it
     * already imported by stored name and payment date. An inbox copy under another name would
     * therefore import the same RA a second time. When the inbox already holds a different file
     * under the stored name, nothing is written and the operator is told.</p>
     *
     * @return what became of the copy; a failure's reason is logged
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the inbox directory is configuration; the stored name was validated for containment and is validated again by storeUnderName
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "The inbox directory is configuration; the stored name was validated for containment and is validated again by storeUnderName")
    private static InboxCopy copyToInbox(Path spool, String storedName, String inboxFolder) {
        if (inboxFolder == null || inboxFolder.isBlank()) {
            MiscUtils.getLogger().error("Ministry file management is on but ONEDT_INBOX is not set; the upload was not copied to the inbox");
            return InboxCopy.FAILED;
        }
        try {
            boolean copied;
            STORE_LOCK.lock();
            try {
                copied = storeUnderName(spool, storedName, new File(inboxFolder));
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
     * Spools an uploaded part to a private temporary file, which the caller deletes. Storing
     * reads it more than once: a taken name means its bytes are compared and then written
     * again under another name, and the inbox copy is made from it too.
     */
    private static Path spool(Part part) throws IOException {
        // Owner-only (0600) on POSIX: the spool holds the uploaded Ministry file, and the default
        // temp directory may be shared (Sonar java:S5443).
        Path spool = PathValidationUtils.createSecureTempFile("carlos-moh-upload-", ".tmp").toPath();
        try (InputStream in = part.getInputStream()) {
            Files.copy(in, spool, StandardCopyOption.REPLACE_EXISTING);
            return spool;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(spool);
            throw e;
        }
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
    static String storeWithoutOverwriting(Path source, String requestedName, File directory) throws IOException {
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

    /**
     * Returns {@code name} for {@code number} 1, otherwise {@code name-number}, shortening
     * the name so the result fits {@link #MAX_STORED_NAME_LENGTH}: a longer stored name
     * would not match the one {@code raheader.filename} records. The leading letter, which
     * says what kind of Ministry file it is, is kept.
     */
    static String numberedName(String name, int number) {
        if (number == 1) {
            return name.length() > MAX_STORED_NAME_LENGTH ? name.substring(0, MAX_STORED_NAME_LENGTH) : name;
        }
        String suffix = "-" + number;
        int room = MAX_STORED_NAME_LENGTH - suffix.length();
        String base = name.length() > room ? name.substring(0, room) : name;
        return base + suffix;
    }

    private boolean hasUploadPrivilege(LoggedInInfo loggedInInfo) {
        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        return securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null);
    }
}
