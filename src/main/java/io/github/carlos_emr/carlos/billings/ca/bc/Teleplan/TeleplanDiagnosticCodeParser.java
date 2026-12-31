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
 * Modifications by CARLOS Contributors, 2026: rewritten from ManageTeleplan2Action.java.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;

/**
 * Reads Teleplan's list of diagnostic codes: the code in the first five columns, then its text. A text that is too
 * long for one line goes on in the next line, which repeats the code. Lines that begin with REM are remarks, and the
 * last line ({@code #TID=…}) is Teleplan's report about the request. Neither is a code, nor is a line without a text.
 *
 * @since 2026-12-29
 */
public final class TeleplanDiagnosticCodeParser {

    private TeleplanDiagnosticCodeParser() {
    }

    /** @return the text of each code in the list */
    public static SortedMap<String, String> parse(BufferedReader list) throws IOException {
        SortedMap<String, String> codes = new TreeMap<>();
        String line;
        while ((line = list.readLine()) != null) {
            String code = StringUtils.left(line, 5).trim();
            String text = StringUtils.substring(line, 4).trim();
            if (!StringUtils.startsWithAny(line, "REM", "#") && !code.isEmpty() && !text.isEmpty()) {
                codes.merge(code, text, (start, more) -> start + " " + more);
            }
        }
        return codes;
    }
}
