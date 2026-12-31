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

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Sends a file that lies in a directory of the server. Who may have it is decided before.
 *
 * @since 2026-12-31
 */
public final class StoredFileDownload {

    private StoredFileDownload() {
    }

    /**
     * Sends the file with this name. A link is no file here, and a name cannot leave the directory.
     *
     * @param opened runs when the file is open and before anything is sent, for the entry in the audit log
     * @return whether there is such a file; without one nothing is written to the response
     */
    public static boolean send(File directory, String filename, Runnable opened, HttpServletResponse response) throws IOException {
        Path file;
        try {
            file = PathValidationUtils.validatePath(filename, directory).toPath();
        } catch (SecurityException outside) {
            return false;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            return false;
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             InputStream input = Channels.newInputStream(channel)) {
            opened.run();
            send(input, channel.size(), filename, response);
            return true;
        } catch (FileNotFoundException | NoSuchFileException gone) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            return false;
        }
    }

    /** Sends a file that is open already. */
    public static void send(InputStream input, long size, String filename, HttpServletResponse response) throws IOException {
        response.setContentType("application/octet-stream");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(filename, "download"));
        response.setContentLengthLong(size);
        input.transferTo(response.getOutputStream()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- validated binary response
    }
}
