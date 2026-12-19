/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 2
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
package io.github.carlos_emr.carlos.eform.service;

import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.viewmodel.ApConfigLookupViewModel;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Resolves interactive eForm APCache database-tag lookups cleanly without exposing PHI in logs.
 *
 * @since 2026-12-19
 */
@Service
public class ApConfigLookupService {

    private static final Logger logger = MiscUtils.getLogger();
    static final String PREVENTION_TIMING_REVIEW_MESSAGE = "Prevention timing requires review";

    /**
     * Evaluates all requested AP keys in order against the specified form and canonical patient
     * context.
     *
     * @param fid                    validated positive 32-bit form template id
     * @param canonicalDemographicNo canonical integer demographic string, or {@code null}
     * @param providerNo             logged-in provider number, or {@code null}
     * @param appointmentNo          digits-only appointment number, or {@code null}
     * @param lookupType             requested {@code oscarAPCacheLookupType}, possibly {@code null}
     * @param requestedKeys          ordered AP key names (possibly {@code null} or empty)
     * @return immutable {@link ApConfigLookupViewModel} containing rendered entries and failures
     */
    public ApConfigLookupViewModel lookup(
            String fid,
            String canonicalDemographicNo,
            String providerNo,
            String appointmentNo,
            String lookupType,
            List<String> requestedKeys) {
        EFormLoader.getInstance();

        Integer demographicId = parseCanonicalDemographicId(canonicalDemographicNo);
        String normalizedDemoStr = demographicId != null ? demographicId.toString() : null;
        EForm form = new EForm(fid, normalizedDemoStr);
        if (providerNo != null) {
            form.setProviderNo(providerNo);
        }
        if (isAsciiDigits(appointmentNo)) {
            form.setAppointmentNo(appointmentNo);
        } else {
            form.setAppointmentNo(null);
        }

        List<String> keys = requestedKeys == null ? List.of() : requestedKeys;
        List<ApConfigLookupViewModel.Entry> entries = new ArrayList<>(keys.size());
        List<String> unresolvedKeys = new ArrayList<>();

        for (String rawKey : keys) {
            String key = rawKey == null ? "" : rawKey;
            String rendered = resolveSingleKey(form, fid, demographicId, key, unresolvedKeys);
            entries.add(new ApConfigLookupViewModel.Entry(key, rendered));
        }

        String failuresCsv = String.join(",", unresolvedKeys);
        return new ApConfigLookupViewModel(lookupType, entries, failuresCsv);
    }

    private String resolveSingleKey(
            EForm form,
            String fid,
            Integer demographicId,
            String key,
            List<String> unresolvedKeys) {
        try {
            DatabaseAP ap = EFormLoader.getAP(key);
            if (ap == null) {
                logger.error("AP config lookup requested an unconfigured key={} fid={}",
                        LogSafe.sanitize(key), fid);
                unresolvedKeys.add(key);
                return "";
            }

            String sql = ap.getApSQL();
            String outputTemplate = ap.getApOutput() == null ? "" : ap.getApOutput();
            if (sql == null || sql.isBlank()) {
                return outputTemplate;
            }

            ParameterizedSql parameterizedSql = form.parameterizeAllFields(sql);
            ArrayList<String> placeholderNames = DatabaseAP.parserGetNames(outputTemplate);

            if (ap.isJsonOutput()) {
                ArrayNode jsonValues =
                        EFormUtil.getJsonValuesOrNull(placeholderNames, parameterizedSql, demographicId);
                if (jsonValues == null) {
                    logger.error("AP config JSON lookup failed for key={} fid={}",
                            LogSafe.sanitize(key), fid);
                    unresolvedKeys.add(key);
                    return "";
                }
                if (placeholderNames.isEmpty()) {
                    return outputTemplate;
                }
                return jsonValues.toString();
            }

            ArrayList<String> values =
                    EFormUtil.getValuesOrNull(placeholderNames, parameterizedSql, demographicId);
            if (values == null) {
                logger.error("AP config SQL lookup failed for key={} fid={}",
                        LogSafe.sanitize(key), fid);
                unresolvedKeys.add(key);
                return "";
            }
            if (placeholderNames.isEmpty()) {
                return outputTemplate;
            }
            if (values.isEmpty()) {
                return "";
            }
            if (values.size() != placeholderNames.size()) {
                logger.error("AP config lookup placeholder count mismatch for key={} fid={}",
                        LogSafe.sanitize(key), fid);
                unresolvedKeys.add(key);
                return "";
            }

            ArrayList<String> encodedValues = new ArrayList<>(values.size());
            for (String value : values) {
                encodedValues.add(SafeEncode.forHtml(value));
            }
            return DatabaseAP.renderOutput(outputTemplate, placeholderNames, encodedValues);
        } catch (PreventionDatePrecisionException _) {
            unresolvedKeys.add(key);
            return PREVENTION_TIMING_REVIEW_MESSAGE;
        } catch (Exception _) {
            logger.error("AP config lookup encountered an unexpected error for key={} fid={}",
                    LogSafe.sanitize(key), fid);
            unresolvedKeys.add(key);
            return "";
        }
    }

    static Integer parseCanonicalDemographicId(String raw) {
        if (raw == null || raw.isBlank() || "null".equals(raw)) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    static boolean isAsciiDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
