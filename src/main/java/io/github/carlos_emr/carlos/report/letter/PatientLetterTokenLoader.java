/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.report.letter;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.eform.APExecute;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import org.springframework.stereotype.Service;

/**
 * Loads non-JSON eForm placeholder token definitions and patient-specific values for patient
 * letter templates.
 *
 * @since 2026-12-04
 */
@Service
public class PatientLetterTokenLoader {

    private static final Pattern DIGITS_ONLY = Pattern.compile("[0-9]+");

    /**
     * Returns every non-JSON {@code <ap-name>} configured in {@link EFormLoader} whose SQL query
     * requires only {@code ${demographic}} (or no parameters).
     *
     * @return Set&lt;String&gt; unmodifiable set of known placeholder token names
     */
    public Set<String> knownTokens() {
        EFormLoader loader = EFormLoader.getInstance();
        List<String> names = loader == null ? List.of() : loader.getNames();
        if (names == null || names.isEmpty()) {
            return Set.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            DatabaseAP ap = EFormLoader.getAP(name);
            if (ap != null && !ap.isJsonOutput() && usesOnlyDemographicSqlParameter(ap.getApSQL())) {
                tokens.add(name);
            }
        }
        return Collections.unmodifiableSet(tokens);
    }

    static boolean usesOnlyDemographicSqlParameter(String apSql) {
        if (apSql == null || apSql.isEmpty()) {
            return true;
        }
        int cursor = 0;
        while (cursor < apSql.length()) {
            int open = apSql.indexOf("${", cursor);
            if (open < 0) {
                return true;
            }
            int close = apSql.indexOf('}', open + 2);
            if (close < 0) {
                return false;
            }
            if (!"demographic".equals(apSql.substring(open + 2, close))) {
                return false;
            }
            cursor = close + 1;
        }
        return true;
    }

    /**
     * Evaluates each distinct requested token for a patient, coalescing missing values to empty
     * string.
     *
     * @param tokens Collection&lt;String&gt; token names referenced by a letter template
     * @param demographicNo String patient demographic number (ASCII digits only)
     * @return Map&lt;String, String&gt; unmodifiable map with one entry per distinct token
     * @throws IllegalArgumentException if {@code demographicNo} is not digits-only
     */
    public Map<String, String> load(Collection<String> tokens, String demographicNo) {
        Objects.requireNonNull(tokens, "tokens");
        if (demographicNo == null || !DIGITS_ONLY.matcher(demographicNo).matches()) {
            throw new IllegalArgumentException("demographicNo must contain digits only");
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String token : tokens) {
            Objects.requireNonNull(token, "token");
            distinct.add(token);
        }
        if (distinct.isEmpty()) {
            return Map.of();
        }
        APExecute executor = new APExecute();
        Map<String, String> values = new LinkedHashMap<>();
        for (String token : distinct) {
            String value = executor.execute(token, demographicNo);
            values.put(token, value == null ? "" : value);
        }
        return Collections.unmodifiableMap(values);
    }
}
