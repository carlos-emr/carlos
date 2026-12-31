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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.util.DownloadStorageWarnings;
import jakarta.servlet.http.HttpServletResponse;

import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Sends a file from a directory of the server as a download.
 *
 * <p>Opening and sending are two steps, so that a handler knows that there is a file, and can enter who read it, before
 * the first byte of the answer has left. Who may have the file, and that its path lies in the directory, is for the
 * caller to decide before it opens it.</p>
 */
public final class StoredFileDownload {

    private StoredFileDownload() {
    }

    /**
     * A file that is open for reading.
     *
     * @param name    the name the browser is to give the file
     * @param content what is sent
     * @param size    number of bytes in {@code content}
     * @param source  what has to be closed after the file was sent
     */
    public record OpenFile(String name, InputStream content, long size, Closeable source) implements Closeable {
        @Override
        public void close() throws IOException {
            source.close();
        }
    }

    /**
     * @param directory where the file is stored; a warning is logged if the server cannot read it
     * @param file      the file, already found to lie in the directory
     * @param links     {@code NOFOLLOW_LINKS} if a symbolic link does not count as a file
     * @throws FileNotFoundException if there is no such file, or none that can be read
     */
    public static OpenFile open(File directory, Path file, LinkOption... links) throws FileNotFoundException {
        try {
            if (!Files.isRegularFile(file, links)) {
                throw new FileNotFoundException();
            }
            return openRegularFile(file, links);
        } catch (IOException _) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            // The cause names the path, which is nothing for a log or a page.
            throw new FileNotFoundException("The file is not there, or cannot be read.");
        }
    }

    private static OpenFile openRegularFile(Path file, LinkOption... links) throws IOException {
        Set<OpenOption> options = new HashSet<>(List.of(links));
        options.add(StandardOpenOption.READ);
        FileChannel channel = FileChannel.open(file, options);
        try {
            InputStream content = Channels.newInputStream(channel);
            return new OpenFile(file.getFileName().toString(), content, channel.size(), content);
        } catch (IOException unreadable) {
            channel.close();
            throw unreadable;
        }
    }

    /** The headers of a download that no browser shows as a page, then the content. The caller closes the file. */
    public static void send(HttpServletResponse response, OpenFile file) throws IOException {
        response.setContentType("application/octet-stream");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(file.name(), "download"));
        response.setContentLengthLong(file.size());
        file.content().transferTo(response.getOutputStream()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- a stored file sent as an octet-stream attachment
    }
}
