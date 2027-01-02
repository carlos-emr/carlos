/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.service;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.FileSortByDate;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;

/**
 * Finds the backups that something outside CARLOS has put into the directory {@code backup_path}.
 *
 * @since 2026-12-31
 */
@Service
public class BackupFileLoader {

    /** Why there is nothing to download. */
    public enum Problem {
        NOT_CONFIGURED, NO_DIRECTORY, NO_FILES
    }

    /** @param bytes the size of the file */
    public record BackupFile(String name, long bytes) {

        public String size() {
            return FileUtils.byteCountToDisplaySize(bytes);
        }
    }

    /**
     * @param files     the newest first
     * @param problem   null when there are files
     * @param directory as it is configured
     */
    public record Backups(List<BackupFile> files, Problem problem, String directory) {

        private static Backups none(Problem problem, String directory) {
            return new Backups(List.of(), problem, directory);
        }
    }

    // The directory is the setting backup_path of the clinic; nothing of a request reaches it.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the directory comes from carlos.properties, not from a request")
    public Backups list() {
        String configured = configuredDirectory();
        if (StringUtils.isBlank(configured)) {
            return Backups.none(Problem.NOT_CONFIGURED, configured);
        }
        File directory = new File(configured);
        if (!directory.isDirectory()) {
            return Backups.none(Problem.NO_DIRECTORY, configured);
        }
        File[] stored = directory.listFiles(BackupFileLoader::isBackup);
        if (stored == null || stored.length == 0) {
            return Backups.none(Problem.NO_FILES, configured);
        }
        List<BackupFile> files = Arrays.stream(stored).sorted(BackupFileLoader::newestFirst)
                .map(file -> new BackupFile(file.getName(), file.length())).toList();
        return new Backups(files, null, configured);
    }

    public boolean isConfigured() {
        return StringUtils.isNotBlank(configuredDirectory());
    }

    /**
     * Where a backup of this name lies, if there is one. The caller has found {@link #isConfigured()}.
     *
     * @param requested the name as it is: it was given to the backup outside CARLOS, with blanks for example
     * @throws FileValidationException if it is no plain name of a file, or that of a program such as a JSP
     */
    // The directory is a setting of the clinic; the requested name goes through PathValidationUtils twice.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the directory comes from carlos.properties, and the name is checked by PathValidationUtils")
    public Path locate(String requested) {
        String name = PathValidationUtils.validatePathComponent(requested, "backup");
        return PathValidationUtils.validatePath(name, new File(configuredDirectory())).toPath();
    }

    /**
     * Opens a backup for sending. The caller closes it.
     *
     * @param backup the result of {@link #locate(String)}
     * @throws FileNotFoundException if there is no such file, or none that can be read
     */
    public OpenFile open(Path backup) throws FileNotFoundException {
        return StoredFileDownload.open(backup.getParent().toFile(), backup);
    }

    private static int newestFirst(File one, File other) {
        return new FileSortByDate().compare(one, other);
    }

    private static boolean isBackup(File file) {
        return file.isFile() && !file.getName().startsWith(".") && !"BackupClient.class".equals(file.getName());
    }

    private static String configuredDirectory() {
        return CarlosProperties.getInstance().getProperty("backup_path");
    }
}
