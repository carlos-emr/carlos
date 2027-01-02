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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.service;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileOwnerAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao.ImageReferenceStatus;
import io.github.carlos_emr.carlos.eform.EFormImageFolder;
import io.github.carlos_emr.carlos.eform.EFormImagePublicationLock;
import io.github.carlos_emr.carlos.eform.EFormPdfPages;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The files of the eForm image library: the pictures, scripts and style sheets that the forms of the clinic load.
 *
 * <p>Every change holds {@link EFormImagePublicationLock}. An import of forms puts its files into the folder before it
 * commits and takes them out again if it fails; a change in between would lose its file with them.
 *
 * @since 2026-12-31
 */
@Service
public class EFormImageLibraryService {

    private static final Logger LOG = MiscUtils.getLogger();

    private final EFormDao forms;

    public EFormImageLibraryService(EFormDao forms) {
        this.forms = forms;
    }

    /** What became of an uploaded file. Only with {@link #STORED} has the folder changed. */
    public enum Upload {
        STORED,
        /** The name belongs to a page that CARLOS made from a PDF. */
        IS_PDF_PAGE,
        /** The file that would be replaced cannot be read, so its permissions cannot be carried over. */
        UNREADABLE_ORIGINAL,
        /** The new file would have another owner or group than the one that it replaces. */
        OTHER_OWNER
    }

    /** What became of a file that was to be deleted. */
    public enum Deletion {
        DELETED,
        USED_BY_A_FORM,
        /** So many saved forms could use the page that they cannot be searched while the user waits. */
        TOO_MANY_FORMS
    }

    /**
     * Puts a file into the folder, or puts it in the place of the one with this name. The forms see either the old file or
     * the whole new one.
     *
     * @param fileName a name that {@link PathValidationUtils#validateStrictFileName} has returned
     * @throws SecurityException if the name leads out of the folder
     */
    public Upload store(MultipartFile file, String fileName) throws IOException {
        File folder = EFormImageFolder.getImageFolder();
        try (var _ = EFormImagePublicationLock.acquire(folder)) {
            Path destination = PathValidationUtils.validatePath(fileName, folder).toPath();
            boolean linux = "Linux".equals(System.getProperty("os.name"));
            if (Files.exists(destination)) {
                if (EFormPdfPages.isPageName(destination.getFileName().toString())) {
                    return Upload.IS_PDF_PAGE;
                }
                // Moving a file over another one asks for the right to the folder alone.
                if (!Files.isWritable(destination)) {
                    throw new AccessDeniedException(destination.toString(), null, "Existing image is not writable");
                }
                if (linux && !Files.isReadable(destination)) {
                    return Upload.UNREADABLE_ORIGINAL;
                }
            }
            publish(file, folder.toPath(), destination, linux);
            return Upload.STORED;
        } catch (ImageOwnershipException _) {
            return Upload.OTHER_OWNER;
        }
    }

    private static void publish(MultipartFile file, Path folder, Path destination, boolean linux) throws IOException {
        FileStore store = Files.getFileStore(folder);
        boolean posix = store.supportsFileAttributeView(PosixFileAttributeView.class);
        // The private directory protects the staged file while ordinary creation retains the umask.
        Path stagingDirectory = posix
                ? Files.createTempDirectory(folder, ".carlos-image-",
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                : Files.createTempDirectory(folder, ".carlos-image-");
        try (var cleanup = new StagingCleanup(stagingDirectory)) {
            Path staged = cleanup.staged;
            try (InputStream content = file.getInputStream()) {
                Files.copy(content, staged);
            }
            preserveReplacementMetadata(destination, staged, store, posix, linux);
            Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            cleanup.published = true;
        }
    }

    private static void preserveReplacementMetadata(Path existing, Path staged, FileStore store, boolean posix,
            boolean linux) throws IOException {
        if (Files.notExists(existing, LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isRegularFile(existing, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Existing eForm image must be a regular file");
        }
        if (linux) {
            // GNU cp can copy named POSIX ACLs, which the Linux NIO provider does not expose.
            // Explicit preservation options cause copy failures to fail the upload.
            copyLinuxMetadata(existing, staged);
            verifyLinuxReplacementMetadata(existing, staged, posix);
            return;
        }
        if (store.supportsFileAttributeView(UserDefinedFileAttributeView.class)) {
            copyUserDefinedAttributes(existing, staged);
        }
        if (posix) {
            var original = Files.readAttributes(existing, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            var replacement = Files.getFileAttributeView(staged, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            replacement.setPermissions(original.permissions());
            if (!original.group().equals(replacement.readAttributes().group())) replacement.setGroup(original.group());
        }
        if (store.supportsFileAttributeView(AclFileAttributeView.class)) {
            var source = Files.getFileAttributeView(existing, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            var target = Files.getFileAttributeView(staged, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            target.setAcl(source.getAcl());
        }
        if (store.supportsFileAttributeView(FileOwnerAttributeView.class)) {
            var owner = Files.getOwner(existing, LinkOption.NOFOLLOW_LINKS);
            if (!owner.equals(Files.getOwner(staged, LinkOption.NOFOLLOW_LINKS))) Files.setOwner(staged, owner);
        }
    }

    private static void verifyLinuxReplacementMetadata(Path existing, Path staged, boolean posix) throws IOException {
        if (!Files.isRegularFile(staged, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("eForm image metadata staging must retain a regular file");
        }
        if (!posix) return;
        var original = Files.readAttributes(existing, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        var replacement = Files.readAttributes(staged, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        // GNU cp can skip ownership changes that the current user cannot make.
        if (!original.owner().equals(replacement.owner()) || !original.group().equals(replacement.group())) {
            throw new ImageOwnershipException();
        }
        if (!original.permissions().equals(replacement.permissions())) {
            throw new IOException("Unable to retain existing eForm image permissions");
        }
    }

    private static void copyUserDefinedAttributes(Path existing, Path staged) throws IOException {
        var source = Files.getFileAttributeView(existing, UserDefinedFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        var target = Files.getFileAttributeView(staged, UserDefinedFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        for (String name : source.list()) {
            int size = source.size(name);
            var value = ByteBuffer.allocate(size);
            if (source.read(name, value) != size || target.write(name, value.flip()) != size) {
                throw new IOException("Unable to retain an existing eForm image attribute");
            }
        }
    }

    @SuppressFBWarnings(value = "COMMAND_INJECTION", justification = "Direct /usr/bin/cp invocation with fixed "
            + "options and an option terminator. The validated regular source and server-generated staging path "
            + "are separate arguments within the image directory. The staging directory is mode 0700 on POSIX stores.")
    private static void copyLinuxMetadata(Path existing, Path staged) throws IOException {
        Process copy = new ProcessBuilder("/usr/bin/cp", "--attributes-only", "--preserve=mode,ownership,xattr",
                "--no-dereference", "--", existing.toAbsolutePath().toString(), staged.toAbsolutePath().toString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
        try {
            if (!copy.waitFor(30, TimeUnit.SECONDS) || copy.exitValue() != 0) {
                throw new IOException("Unable to retain existing eForm image access metadata");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while retaining existing eForm image access metadata", interrupted);
        } finally {
            if (copy.isAlive()) copy.destroyForcibly();
        }
    }

    private static final class ImageOwnershipException extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /** Cleanup failure after atomic publication cannot make a completed upload retryable. */
    private static final class StagingCleanup implements Closeable {
        private final Path directory;
        private final Path staged;
        private boolean published;

        private StagingCleanup(Path directory) {
            this.directory = directory;
            this.staged = directory.resolve("image");
        }

        @Override
        public void close() throws IOException {
            // Before publication, try-with-resources preserves the original copy failure
            // and suppresses cleanup failures; both deletion attempts still run.
            try (Closeable _ = () -> Files.deleteIfExists(directory)) {
                Files.deleteIfExists(staged);
            } catch (IOException | SecurityException failure) {
                if (!published) throw failure;
                LOG.warn("Image upload succeeded but temporary staging cleanup failed: {}", LogSafe.exceptionTrace(failure));
            }
        }
    }

    /**
     * Deletes a file. A page that CARLOS made from a PDF stays as long as a form of the library or a saved form of a patient
     * shows it.
     *
     * @throws SecurityException if the name is not the name of a file in the folder
     * @throws IOException       also if there is no such file
     */
    public Deletion delete(String fileName) throws IOException {
        String name = PathValidationUtils.validatePathComponent(fileName, "image name");
        File folder = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getEformImageDirectory(), "eForm images");
        File image = PathValidationUtils.validateGeneratedChildPath(name, folder);
        String pdfPage = EFormPdfPages.canonicalPageName(name);
        if (pdfPage != null) {
            // The search can take long, so it runs before the lock, for which uploads and imports wait.
            ImageReferenceStatus used = forms.checkImageReferences(
                    pdfPage, EFormPdfPages.pageDate(pdfPage), EFormDao.DEFAULT_MAX_SYNC_IMAGE_SCAN_ROWS);
            if (used != ImageReferenceStatus.UNUSED) {
                return used == ImageReferenceStatus.REFERENCED ? Deletion.USED_BY_A_FORM : Deletion.TOO_MANY_FORMS;
            }
        }
        try (var _ = EFormImagePublicationLock.acquire(folder)) {
            // The editor holds the lock while it stores a form with new pages.
            if (pdfPage != null && forms.referencesTemplateImage(pdfPage)) {
                return Deletion.USED_BY_A_FORM;
            }
            Path validated = PathValidationUtils.validateExistingPath(image, folder).toPath();
            if (!Files.isRegularFile(validated, LinkOption.NOFOLLOW_LINKS)) {
                throw new SecurityException("Expected a regular image file");
            }
            Files.delete(validated);
        }
        return Deletion.DELETED;
    }
}
