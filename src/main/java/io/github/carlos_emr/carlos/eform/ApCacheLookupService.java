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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room service executing interactive eForm {@code APCache} database-tag lookups with
 * strict error vs. empty-result separation, constant-literal preservation, and
 * {@link PreventionDatePrecisionException} handling.
 *
 * @since 2026-12-18
 */
public class ApCacheLookupService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");
    private static final String PREVENTION_PRECISION_MESSAGE = "Prevention timing requires review";

    /**
     * Evaluates the requested AP keys against an {@link EForm} context and produces an immutable
     * {@link ApCacheLookupViewModel}.
     *
     * @param fid resolved eForm definition ID
     * @param demographicNo resolved patient demographic number (nullable for patient-independent forms)
     * @param providerNo active session provider number (nullable)
     * @param appointmentParam raw {@code appointment} query parameter (validated digits-only)
     * @param lookupType requested {@code oscarAPCacheLookupType}
     * @param keys requested AP key names (nullable)
     * @return populated {@link ApCacheLookupViewModel}
     */
    public ApCacheLookupViewModel executeLookup(
            String fid,
            String demographicNo,
            String providerNo,
            String appointmentParam,
            String lookupType,
            String[] keys) {
        EForm form = new EForm(fid, demographicNo);
        form.setProviderNo(providerNo);
        String sanitizedAppointment =
                (appointmentParam != null && DIGITS_ONLY.matcher(appointmentParam).matches())
                        ? appointmentParam
                        : null;
        form.setAppointmentNo(sanitizedAppointment);
        return executeLookup(form, fid, demographicNo, lookupType, keys);
    }

    /**
     * Testable package-private entry point accepting a pre-constructed {@link EForm}.
     */
    ApCacheLookupViewModel executeLookup(
            EForm form,
            String fid,
            String demographicNo,
            String lookupType,
            String[] keys) {
        List<ApCacheLookupViewModel.Entry> entries = new ArrayList<>();
        List<String> unresolvedKeys = new ArrayList<>();
        Integer parsedDemo = demographicNo == null ? null : Integer.valueOf(demographicNo);

        if (keys != null) {
            for (String key : keys) {
                if (key == null) {
                    continue;
                }
                resolveSingleKey(form, fid, parsedDemo, key, entries, unresolvedKeys);
            }
        }

        return new ApCacheLookupViewModel(
                lookupType == null ? "" : lookupType,
                entries,
                String.join(",", unresolvedKeys));
    }

    private static void resolveSingleKey(
            EForm form,
            String fid,
            Integer parsedDemo,
            String key,
            List<ApCacheLookupViewModel.Entry> entries,
            List<String> unresolvedKeys) {
        DatabaseAP ap = EFormLoader.getAP(key);
        if (ap == null) {
            logger.error("Unconfigured APCache lookup key requested: key={} fid={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid));
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupViewModel.Entry(key, ""));
            return;
        }

        try {
            String sql = ap.getApSQL();
            String output = ap.getApOutput();
            if (sql != null) {
                ParameterizedSql query = form.parameterizeAllFields(sql);
                ArrayList<String> names = DatabaseAP.parserGetNames(output);
                ArrayList<String> values = EFormUtil.getValuesOrNull(names, query, parsedDemo);

                if (values == null) {
                    logger.error("APCache lookup query failed or was blocked: key={} fid={}",
                            LogSafe.sanitize(key), LogSafe.sanitize(fid));
                    unresolvedKeys.add(key);
                    output = "";
                } else if (names.isEmpty()) {
                    // Constant literal output with no placeholders: preserve verbatim even if rows empty.
                } else if (values.isEmpty()) {
                    output = "";
                } else if (values.size() != names.size()) {
                    logger.error("APCache lookup cardinality mismatch: key={} fid={} expected={} actual={}",
                            LogSafe.sanitize(key), LogSafe.sanitize(fid), names.size(), values.size());
                    unresolvedKeys.add(key);
                    output = "";
                } else {
                    ArrayList<String> encodedValues = new ArrayList<>(values.size());
                    for (String rawValue : values) {
                        encodedValues.add(SafeEncode.forHtml(rawValue));
                    }
                    output = DatabaseAP.renderOutput(output, names, encodedValues);
                }
            }
            entries.add(new ApCacheLookupViewModel.Entry(key, output == null ? "" : output));
        } catch (PreventionDatePrecisionException e) {
            logger.warn("APCache prevention date precision review required: key={} fid={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid));
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupViewModel.Entry(key, PREVENTION_PRECISION_MESSAGE));
        } catch (Exception e) {
            logger.error("APCache lookup failed: key={} fid={} error={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid), LogSafe.exceptionTrace(e));
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupViewModel.Entry(key, ""));
        }
    }
}
