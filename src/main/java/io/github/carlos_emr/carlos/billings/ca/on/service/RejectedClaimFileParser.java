/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Reads the report of a claim file that the Ministry has rejected ({@code X}): what is wrong with the record, its picture, and
 * the file it belongs to.
 *
 * @since 2026-12-31
 */
public final class RejectedClaimFileParser {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final List<String> lines = new ArrayList<>(List.of(
            "M01 | Message Reason         Length     Msg Type   Filler  Record Image",
            "M02 | File:    File Name    Date:   Mail Date   Time: Mail Time     Process Date"));
    private boolean isComplete;

    private RejectedClaimFileParser() { }

    static RejectedClaimFileParser parse(InputStream file) {
        RejectedClaimFileParser parser = new RejectedClaimFileParser();
        parser.isComplete = parser.read(new BufferedReader(new InputStreamReader(file)));
        return parser;
    }

    /** @return the lines for the page, after two lines with the names of their columns */
    public List<String> lines() {
        return List.copyOf(lines);
    }

    /** @return whether the file could be read to its end */
    public boolean isComplete() {
        return isComplete;
    }

    private boolean read(BufferedReader file) {
        int row = 0;
        String line = null;
        try {
            while ((line = file.readLine()) != null) {
                row++;
                switch (line.charAt(2)) {
                    case '1' -> lines.add(rejection(line));
                    case '2' -> lines.add(rejectedFile(line));
                    default -> {
                        // The page shows the rejections only.
                    }
                }
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("I/O error parsing MOH X-report claim-rejection file: {}", LogSafe.exceptionTrace(e));
        } catch (StringIndexOutOfBoundsException e) {
            LOGGER.warn("Malformed MOH X-report row (row={}, length={}): {}", row, line.length(), LogSafe.exceptionTrace(e));
        }
        return false;
    }

    private static String rejection(String line) {
        String reason = line.substring(3, 23);
        String recordLength = line.substring(23, 28);
        String messageType = line.substring(28, 31);
        String filler = line.substring(32, 39);
        String rejected = line.substring(39, 76);
        return "M01 | " + reason + "   " + recordLength + "   " + messageType + "   " + filler + "   " + rejected;
    }

    private static String rejectedFile(String line) {
        String name = line.substring(8, 20);
        String mailDate = line.substring(25, 33);
        String mailTime = line.substring(38, 44);
        String processDate = line.substring(50, 58);
        return "M02 | File:   " + name + "    " + "Date:   " + mailDate + "   " + "Time: " + mailTime + "     PDate: "
                + processDate;
    }
}
