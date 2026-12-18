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
package io.github.carlos_emr.carlos.eform.apcache;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.node.ArrayNode;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Executes eForm APCache database AP lookups for a validated form and patient context.
 *
 * <p>Guarantees cold-start initialization via {@link EFormLoader#getInstance()}, isolates
 * per-key errors, preserves constant-output and zero-row semantics, skips HTML encoding only
 * for JSON-output APs, and never records patient data or SQL results in application logs.</p>
 *
 * @since 2026-12-18
 */
@Service
public class ApCacheLookupService {

    static final String PREVENTION_REVIEW_MESSAGE = "Prevention timing requires review";

    private static final Pattern ASCII_DIGITS = Pattern.compile("^[0-9]+$");
    private static final Logger LOGGER = MiscUtils.getLogger();

    /**
     * Executes all requested AP keys in order and builds an immutable {@link ApCacheLookupViewModel}.
     *
     * @param lookupType    requested {@code oscarAPCacheLookupType}
     * @param fid           validated eForm definition ID
     * @param demographicNo optional patient demographic number (canonicalized defensively)
     * @param providerNo    optional provider number from existing session
     * @param appointmentNo optional appointment parameter (passed through only if ASCII digits)
     * @param keys          requested AP key names (may be {@code null} or empty)
     * @return immutable lookup view model
     */
    public ApCacheLookupViewModel executeLookup(
            String lookupType,
            String fid,
            String demographicNo,
            String providerNo,
            String appointmentNo,
            String[] keys) {

        Integer demographicId = parseDemographicIdSafely(demographicNo, fid);
        String canonicalDemographicNo = demographicId == null ? null : Integer.toString(demographicId);
        String validAppointment = isAsciiDigits(appointmentNo) ? appointmentNo : null;

        // Cold-start safety: ensure apconfig.xml is loaded before looking up any key.
        EFormLoader.getInstance();

        EForm form = createEForm(fid, canonicalDemographicNo);
        form.setProviderNo(providerNo);
        form.setAppointmentNo(validAppointment);

        List<ApCacheLookupEntry> entries = new ArrayList<>();
        List<String> unresolvedKeys = new ArrayList<>();

        if (keys != null) {
            for (String rawKey : keys) {
                String key = rawKey == null ? "" : rawKey;
                resolveKey(key, fid, form, demographicId, entries, unresolvedKeys);
            }
        }

        return new ApCacheLookupViewModel(lookupType, entries, unresolvedKeys);
    }

    /** Factory seam allowing unit tests to supply a test {@link EForm} without database I/O. */
    protected EForm createEForm(String fid, String canonicalDemographicNo) {
        return new EForm(fid, canonicalDemographicNo);
    }

    private void resolveKey(
            String key,
            String fid,
            EForm form,
            Integer demographicId,
            List<ApCacheLookupEntry> entries,
            List<String> unresolvedKeys) {

        DatabaseAP ap = key.isEmpty() ? null : EFormLoader.getAP(key);
        if (ap == null) {
            LOGGER.error("Unconfigured eForm AP key={} for fid={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid));
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupEntry(key, ""));
            return;
        }

        String sql = ap.getApSQL();
        String outputTemplate = ap.getApOutput() == null ? "" : ap.getApOutput();
        if (sql == null || sql.isBlank()) {
            entries.add(new ApCacheLookupEntry(key, outputTemplate));
            return;
        }

        try {
            ParameterizedSql query = form.parameterizeAllFields(sql);
            ArrayList<String> placeholderNames = DatabaseAP.parserGetNames(outputTemplate);

            if (ap.isJsonOutput()) {
                ArrayNode jsonValues = EFormUtil.getJsonValuesOrNull(placeholderNames, query, demographicId);
                if (jsonValues == null) {
                    LOGGER.error("eForm AP JSON query failed for key={} fid={}",
                            LogSafe.sanitize(key), LogSafe.sanitize(fid));
                    unresolvedKeys.add(key);
                    entries.add(new ApCacheLookupEntry(key, ""));
                    return;
                }
                if (placeholderNames.isEmpty()) {
                    entries.add(new ApCacheLookupEntry(key, outputTemplate));
                    return;
                }
                entries.add(new ApCacheLookupEntry(key, jsonValues.toString()));
                return;
            }

            ArrayList<String> values = EFormUtil.getValuesOrNull(placeholderNames, query, demographicId);
            if (values == null) {
                LOGGER.error("eForm AP query failed for key={} fid={}",
                        LogSafe.sanitize(key), LogSafe.sanitize(fid));
                unresolvedKeys.add(key);
                entries.add(new ApCacheLookupEntry(key, ""));
                return;
            }
            if (placeholderNames.isEmpty()) {
                entries.add(new ApCacheLookupEntry(key, outputTemplate));
                return;
            }
            if (values.isEmpty()) {
                entries.add(new ApCacheLookupEntry(key, ""));
                return;
            }
            if (values.size() != placeholderNames.size()) {
                LOGGER.error("eForm AP cardinality mismatch for key={} fid={} expected={} actual={}",
                        LogSafe.sanitize(key), LogSafe.sanitize(fid), placeholderNames.size(), values.size());
                unresolvedKeys.add(key);
                entries.add(new ApCacheLookupEntry(key, ""));
                return;
            }

            ArrayList<String> encodedValues = new ArrayList<>(values.size());
            for (String value : values) {
                encodedValues.add(SafeEncode.forHtml(value));
            }
            String rendered = DatabaseAP.renderOutput(outputTemplate, placeholderNames, encodedValues);
            entries.add(new ApCacheLookupEntry(key, rendered));
        } catch (PreventionDatePrecisionException ex) {
            LOGGER.warn("eForm AP prevention date precision review required for key={} fid={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid));
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupEntry(key, PREVENTION_REVIEW_MESSAGE));
        } catch (Exception ex) {
            LOGGER.error("eForm AP lookup exception for key={} fid={} type={}",
                    LogSafe.sanitize(key), LogSafe.sanitize(fid), ex.getClass().getName());
            unresolvedKeys.add(key);
            entries.add(new ApCacheLookupEntry(key, ""));
        }
    }

    private static Integer parseDemographicIdSafely(String demographicNo, String fid) {
        if (demographicNo == null || demographicNo.isBlank() || "null".equals(demographicNo)) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(demographicNo));
        } catch (NumberFormatException ex) {
            LOGGER.warn("Ignoring non-numeric demographicNo in direct APCache lookup for fid={}",
                    LogSafe.sanitize(fid));
            return null;
        }
    }

    private static boolean isAsciiDigits(String value) {
        return value != null && ASCII_DIGITS.matcher(value).matches();
    }
}
