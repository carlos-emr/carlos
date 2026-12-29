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
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;


import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletResponse;


import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Sends a file of a server directory as a download. The servlets below it decide who may have
 * which file.
 *
 * @author Jay Gallagher
 */
public abstract class GenericDownload extends HttpServlet {

    private static final long serialVersionUID = 1L;

    public void download(boolean bDownload, HttpServletResponse res, String dir, String filename)
            throws IOException {
        if (bDownload) {
            ServletOutputStream stream = res.getOutputStream();
            transferFile(res, stream, dir, filename);
        } else {
            res.sendError(HttpServletResponse.SC_FORBIDDEN, "You have no right to download the file(s).");
        }
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "PathValidationUtils validates filename containment under the canonical configured directory before opening the file")
    protected void transferFile(HttpServletResponse res, ServletOutputStream stream, String dir, String filename) throws IOException {
        int bufferSizeBytes = 8192;

        // Use PathValidationUtils for security validation
        // This sanitizes the filename and validates directory containment
        File directory;
        try {
            directory = new File(dir).getCanonicalFile();
        } catch (IOException unavailable) {
            res.sendError(HttpServletResponse.SC_NOT_FOUND, "Download file not found.");
            return;
        }
        File curfile = PathValidationUtils.validatePath(filename, directory);

        // Open before setting attachment headers: a deleted or unavailable file is a normal 404.
        FileInputStream input;
        try {
            input = new FileInputStream(curfile);
        } catch (FileNotFoundException unavailable) {
            DownloadStorageWarnings.reportIfUnavailable(directory);
            res.sendError(HttpServletResponse.SC_NOT_FOUND, "Download file not found.");
            return;
        }

        try (input) {
            res.setContentType("application/octet-stream");
            res.setHeader("X-Content-Type-Options", "nosniff");
            res.setHeader("Content-Disposition", ContentDispositionHeader.attachment(curfile.getName(), "download"));
            res.setContentLengthLong(input.getChannel().size());
            byte[] buffer = new byte[bufferSizeBytes];
            int bytesRead;
            while ((bytesRead = input.read(buffer)) != -1) {
                stream.write(buffer, 0, bytesRead); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- binary response
            }
        }
    }
}
