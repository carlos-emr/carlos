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


package io.github.carlos_emr.carlos.util;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import io.github.carlos_emr.carlos.utility.ImportZipInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.ZipOutputStream;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class zip {

    private static Logger logger = MiscUtils.getLogger();
    private static final ConcurrentHashMap<Path, ReentrantLock> DIR_LOCKS = new ConcurrentHashMap<>();

    /**
     * default contructor
     * this constructor is used to avoid unused local variables/for clean code
     */
    zip() {
    }

    zip(String fileformat) {
        write2Zip(fileformat);
    }

    // PATH_TRAVERSAL_IN: form_record_path is server-configured; listed files come from that directory, and fileformat is only an extension filter.
    // No CRLF_INJECTION_LOGS suppression: a POSIX filename may itself contain CR/LF, so the listed
    // name is sanitized at the log call rather than assumed safe because it came from File.list().
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
        justification = "form_record_path is server-configured and files are listed from that directory; "
            + "fileformat is only an extension filter.")
    public void write2Zip(String fileformat) {
        MiscUtils.getLogger().debug("writing to Zip");
        try {
            int BUFFER = 1024;
            String form_record_path = CarlosProperties.getInstance().getProperty("form_record_path", "/root");
            File formRecordDir = PathValidationUtils.resolveConfiguredDirectory(form_record_path, "form_record_path");
            byte data[] = new byte[BUFFER];
            //get a list of files from current directory
            File f = formRecordDir;
            String files[] = f.list();
            if (files == null) {
                // resolveConfiguredDirectory may return a non-existent/unreadable directory;
                // listing it yields null. Treat as nothing to archive instead of NPE-ing.
                MiscUtils.getLogger().warn("form_record_path directory is missing or unreadable; nothing to zip");
                return;
            }

            try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(PathValidationUtils.validateGeneratedChildPath("formRecords.zip", formRecordDir))))) {
                out.setMethod(ZipOutputStream.DEFLATED);
                for (int i = 0; i < files.length; i++) {
                    MiscUtils.getLogger().debug("Adding: {}", LogSafe.sanitize(files[i])); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                    if (files[i].endsWith("." + fileformat)) {
                        File inputFile = PathValidationUtils.validateGeneratedChildPath(files[i], formRecordDir);
                        try (BufferedInputStream origin = new BufferedInputStream(new FileInputStream(inputFile), BUFFER)) {
                            ZipEntry entry = new ZipEntry(PathValidationUtils.validateZipEntryName(inputFile, formRecordDir));
                            out.putNextEntry(entry);
                            int count;
                            while ((count = origin.read(data, 0, BUFFER)) != -1) {
                                out.write(data, 0, count);
                            }
                            out.closeEntry();
                        }
                    }
                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }
    }

    public static boolean unzipXML(String dirName, String fName) {
        return unzipXML(dirName, fName, 256L << 20, 1L << 30, 10_000);
    }

    static boolean unzipXML(String dirName, String fName, long maxEntry, long maxTotal, int limit) {
        if (fName == null || fName.length() < 4 || !fName.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
            if (logger.isErrorEnabled()) {
                logger.error("unzipXML rejected file without .zip extension; file name omitted from log.");
            }
            return false;
        }
        File targetDir;
        File zipInputFile;
        try {
            // A blank/misconfigured dirName or a traversal-bearing fName throws SecurityException here;
            // honour this method's boolean "never throws" contract by returning false instead.
            targetDir = PathValidationUtils.resolveConfiguredDirectory(dirName, "unzip target directory");
            zipInputFile = PathValidationUtils.validatePath(fName, targetDir);
        } catch (SecurityException e) {
            logger.error("unzipXML: invalid target directory or zip file path: {}", LogSafe.exceptionTrace(e));
            return false;
        }
        Path root = targetDir.toPath().toAbsolutePath().normalize();
        ReentrantLock dirLock = DIR_LOCKS.computeIfAbsent(root, k -> new ReentrantLock());
        dirLock.lock();
        try {
            if (!extractAndPublishEntries(zipInputFile, targetDir, root, maxEntry, maxTotal, limit)) {
                return false;
            }
            archiveProcessedZip(zipInputFile, targetDir);
            return true;
        } finally {
            dirLock.unlock();
        }
    }

    private static boolean extractAndPublishEntries(
            File zipInputFile, File targetDir, Path root, long maxEntry, long maxTotal, int limit) {
        Map<Path, Path> staged = new LinkedHashMap<>();
        var published = new ArrayList<Path>();
        try {
            if (!stageZipEntries(zipInputFile, targetDir, root, maxEntry, maxTotal, limit, staged)) {
                return false;
            }
            if (staged.isEmpty()) {
                return false;
            }
            for (var entry : staged.entrySet()) {
                Path output = entry.getKey();
                Path parent = output.getParent();
                validateNoSymlinkAncestors(root, parent);
                PathValidationUtils.validateZipEntryPath(new ZipEntry(root.relativize(output).toString()), targetDir);
                Files.createDirectories(parent);
                validateNoSymlinkAncestors(root, parent);
                Files.move(entry.getValue(), output);
                published.add(output);
            }
            return true;
        } catch (IOException | SecurityException rejected) {
            published.forEach(zip::deleteExtracted);
            logger.error("ZIP extraction refused ({})", rejected.getClass().getSimpleName());
            return false;
        } finally {
            staged.values().forEach(zip::deleteExtracted);
        }
    }

    private static boolean stageZipEntries(
            File zipInputFile, File targetDir, Path root, long maxEntry, long maxTotal, int limit,
            Map<Path, Path> staged) throws IOException {
        try (var zis = new ImportZipInputStream(Files.newInputStream(zipInputFile.toPath()),
                maxEntry, maxTotal, limit)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                Path output = resolveSafeEntryTarget(entry.getName(), targetDir, root);
                if (output == null) {
                    continue;
                }
                if (staged.containsKey(output) || Files.exists(output, LinkOption.NOFOLLOW_LINKS)) {
                    return false;
                }
                Path temporary = Files.createTempFile(root, ".moh-", ".part");
                staged.put(output, temporary);
                try (var dest = new BufferedOutputStream(Files.newOutputStream(temporary))) {
                    zis.transferTo(dest);
                }
            }
        }
        return true;
    }

    private static Path resolveSafeEntryTarget(String rawName, File targetDir, Path root) {
        String name = rawName;
        if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
            name += ".xml";
        }
        try {
            Path output = root.resolve(name.replace('\\', '/')).normalize();
            if (!output.startsWith(root)) {
                throw new SecurityException("ZIP entry outside the import directory");
            }
            PathValidationUtils.validateZipEntryPath(new ZipEntry(name), targetDir);
            return output;
        } catch (SecurityException | IllegalArgumentException invalid) {
            logger.warn("Skipped an invalid ZIP entry");
            return null;
        }
    }

    private static void validateNoSymlinkAncestors(Path root, Path targetDir) {
        if (targetDir == null || !targetDir.startsWith(root)) {
            throw new SecurityException("ZIP extraction parent outside target directory");
        }
        Path current = root;
        if (Files.isSymbolicLink(current)) {
            throw new SecurityException("ZIP extraction root must not be a symbolic link");
        }
        Path rel = root.relativize(targetDir);
        for (Path segment : rel) {
            if (segment.toString().isEmpty()) {
                continue;
            }
            current = current.resolve(segment);
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS)
                    && (Files.isSymbolicLink(current) || !Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS))) {
                throw new SecurityException("ZIP extraction ancestor is a symbolic link or non-directory");
            }
        }
    }

    private static void archiveProcessedZip(File zipInputFile, File targetDir) {
        // Archive only after closing the stream. Renaming while an open stream
        // holds the file open fails on Windows (file lock). A failed archive does not fail the unzip.
        try {
            File afile = PathValidationUtils.validateExistingPath(zipInputFile, targetDir);
            File dir = PathValidationUtils.resolveConfiguredDirectory(new File(targetDir, "unzip_archive").getPath(), "unzip archive directory");
            if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                logger.error("Zip archive directory could not be created");
                return;
            }
            boolean success = afile.renameTo(PathValidationUtils.validateGeneratedChildPath(afile.getName(), dir));
            if (!success) {
                logger.error("Zip file was not archived"); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
            }
        } catch (Exception e) {
            logger.error("unzipXML: failed to archive the zip file: {}", LogSafe.exceptionTrace(e)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
        }
    }

    private static void deleteExtracted(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException failure) {
            logger.warn("Could not remove a staged import");
        }
    }
}
