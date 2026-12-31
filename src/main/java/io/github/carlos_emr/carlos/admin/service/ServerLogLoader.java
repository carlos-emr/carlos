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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Reads the daily log files that the server writes into the directory {@code LOGGING_PATH}: {@code report<day>.html} and
 * {@code reportmysql<day>.html}.
 *
 * @since 2026-12-31
 */
@Service
public class ServerLogLoader {

    private static final Map<String, String> FILE_NAME_BY_TYPE = Map.of("general", "report", "mysql", "reportmysql");

    /**
     * @param text    the log; null if there is none of this day
     * @param problem why it cannot be shown, or null
     */
    public record ServerLog(String text, String problem) {

        private static ServerLog cannotBeShown(String problem) {
            return new ServerLog(null, problem);
        }
    }

    /**
     * @param type {@code general} or {@code mysql}
     * @param day  a day as {@code YYYY-MM-DD}; the caller has checked the form
     */
    // The directory is a setting of the clinic, the name one of two constants with a day; validateExistingPath holds the
    // result inside the directory.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN",
            justification = "the directory comes from carlos.properties, and PathValidationUtils holds the file inside it")
    public ServerLog load(String type, String day) {
        String directory = CarlosProperties.getInstance().getProperty("LOGGING_PATH");
        if (StringUtils.isBlank(directory)) {
            return ServerLog.cannotBeShown("Logging path is not configured.");
        }
        String name = FILE_NAME_BY_TYPE.get(type);
        if (name == null) {
            return ServerLog.cannotBeShown("Invalid report type.");
        }
        try {
            File logs = new File(directory);
            File file = PathValidationUtils.validateExistingPath(
                    new File(logs, name + StringUtils.remove(day, '-') + ".html"), logs);
            return new ServerLog(file.isFile() ? FileUtils.readFileToString(file, StandardCharsets.UTF_8) : null, null);
        } catch (SecurityException refused) {
            return ServerLog.cannotBeShown("Invalid file path.");
        } catch (IOException failure) {
            MiscUtils.getLogger().error("A server log could not be read: {}", LogSafe.exceptionTrace(failure));
            return ServerLog.cannotBeShown("Error reading log file.");
        }
    }
}
