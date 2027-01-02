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
 * Modifications by CARLOS Contributors, 2026: rewritten from DocumentTeleplanReportUploadServlet.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Keeps the remittance files of Teleplan in the directory of the documents, where the import reads them.
 *
 * @since 2026-12-31
 */
@Service
public class TeleplanReportFileService {

    /** Whether the installation names a directory for the files. */
    public boolean isConfigured() {
        return StringUtils.isNotBlank(directory());
    }

    private static String directory() {
        return CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
    }

    /**
     * Stores a file under its own name. A file of that name that is there already stays as it is: the import tells the
     * remittances apart by the name.
     *
     * @param name    the name that the sender gave
     * @param content is read to its end
     * @return the name under which the file is stored
     * @throws SecurityException                           if the name is not one of a file in the directory
     * @throws java.nio.file.FileAlreadyExistsException    if there is a file of that name
     * @throws IOException                                 if it could not be stored; then nothing of it is left
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the directory is configured, and PathValidationUtils keeps the name below it.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the directory is configured, and PathValidationUtils keeps the name below it")
    public String store(String name, InputStream content) throws IOException {
        File directory = new File(directory());
        Path target = PathValidationUtils.validatePath(name, directory).toPath();
        var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW);
        try (output) {
            content.transferTo(output);
        } catch (IOException | RuntimeException failure) {
            Files.deleteIfExists(target);
            throw failure;
        }
        return target.getFileName().toString();
    }
}
