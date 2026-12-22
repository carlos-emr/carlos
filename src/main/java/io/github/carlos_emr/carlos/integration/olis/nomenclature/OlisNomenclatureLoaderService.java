/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.nomenclature;

import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runtime loader and lookup service for operator-uploaded Ontario Health OLIS Test Request
 * ({@code TR*}) and Test Result ({@code LOINC}) TSV/CSV nomenclature tables.
 *
 * <p>No copyrighted Ontario Health vendor nomenclature files are ever committed to source control.
 * Administrators holding {@code _admin.olis w} upload licensed nomenclature tables at runtime; this
 * service enforces a strict 10 MiB payload ceiling, strict UTF-8 decoding, row/column bounds,
 * SHA-256 content digesting, idempotent batch upserts, and spreadsheet formula-injection
 * neutralization for display exports.</p>
 *
 * @since 2026-12-20
 */
public class OlisNomenclatureLoaderService {

    /** Strict maximum nomenclature upload size (10 MiB). */
    public static final int MAX_UPLOAD_BYTES = 10 * 1024 * 1024;

    /** Maximum permitted rows per single upload to prevent memory/CPU exhaustion. */
    public static final int MAX_LINES = 100_000;

    /** Maximum permitted characters per line. */
    public static final int MAX_LINE_LENGTH = 2048;

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,32}$");
    private static final Pattern VERSION_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");

    private final OlisRequestNomenclatureDao requestDao;
    private final OlisResultNomenclatureDao resultDao;
    private final SecurityInfoManager securityInfoManager;
    private final Clock clock;

    /**
     * Constructs the nomenclature loader and lookup service.
     *
     * @param requestDao          OlisRequestNomenclatureDao request nomenclature DAO
     * @param resultDao           OlisResultNomenclatureDao result nomenclature DAO
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param clock               Clock UTC clock
     */
    public OlisNomenclatureLoaderService(
            OlisRequestNomenclatureDao requestDao,
            OlisResultNomenclatureDao resultDao,
            SecurityInfoManager securityInfoManager,
            Clock clock) {
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.resultDao = Objects.requireNonNull(resultDao, "resultDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Imports an operator-uploaded OLIS Test Request ({@code TR*}) TSV or CSV file.
     *
     * @param loggedInInfo        LoggedInInfo authenticated administrator context
     * @param payloadBytes        byte[] UTF-8 TSV/CSV payload (max 10 MiB)
     * @param nomenclatureVersion String version metadata tag
     * @return OlisNomenclatureImportResult SHA-256 digest and row counts
     * @throws SecurityException if caller lacks {@code _admin.olis w}
     */
    @Transactional
    public OlisNomenclatureImportResult importRequestNomenclature(
            LoggedInInfo loggedInInfo, byte[] payloadBytes, String nomenclatureVersion) {
        requireAdminWrite(loggedInInfo);
        return importRequestNomenclatureInternal(payloadBytes, nomenclatureVersion, loggedInInfo.getLoggedInProviderNo());
    }

    /**
     * Imports an operator-uploaded OLIS Test Result ({@code LOINC}) TSV or CSV file.
     *
     * @param loggedInInfo        LoggedInInfo authenticated administrator context
     * @param payloadBytes        byte[] UTF-8 TSV/CSV payload (max 10 MiB)
     * @param nomenclatureVersion String version metadata tag
     * @return OlisNomenclatureImportResult SHA-256 digest and row counts
     * @throws SecurityException if caller lacks {@code _admin.olis w}
     */
    @Transactional
    public OlisNomenclatureImportResult importResultNomenclature(
            LoggedInInfo loggedInInfo, byte[] payloadBytes, String nomenclatureVersion) {
        requireAdminWrite(loggedInInfo);
        return importResultNomenclatureInternal(payloadBytes, nomenclatureVersion, loggedInInfo.getLoggedInProviderNo());
    }

    /**
     * Internal import routine for Test Request nomenclature rows.
     *
     * @param payloadBytes        byte[] raw TSV/CSV bytes
     * @param nomenclatureVersion String version tag
     * @param actor               String audit provider number
     * @return OlisNomenclatureImportResult import summary
     */
    OlisNomenclatureImportResult importRequestNomenclatureInternal(
            byte[] payloadBytes, String nomenclatureVersion, String actor) {
        String version = validateVersion(nomenclatureVersion);
        String content = validateAndDecodeUtf8(payloadBytes);
        String sha256 = sha256Hex(payloadBytes);
        Instant now = clock.instant();
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : truncate(actor.trim(), 16);

        List<String> lines = splitBoundedLines(content);
        char delimiter = detectDelimiter(lines);
        int processed = 0;
        int upserted = 0;
        int skipped = 0;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isBlank()) {
                continue;
            }
            if (delimiter != '\t') {
                line = line.trim();
            } else {
                line = line.replace("\r", "").replace("\n", "");
            }
            List<String> cols = parseRow(line, delimiter);
            if (i == 0 && looksLikeHeader(cols)) {
                continue;
            }
            processed++;
            if (cols.size() < 2) {
                skipped++;
                continue;
            }
            String code = cols.get(0).trim();
            String name = stripControls(cols.get(1));
            if (!CODE_PATTERN.matcher(code).matches() || name.isEmpty()) {
                skipped++;
                continue;
            }
            String category = cols.size() > 2 ? trimToNull(stripControls(cols.get(2))) : null;
            String sortKey = cols.size() > 3 ? trimToNull(stripControls(cols.get(3))) : null;
            boolean active = cols.size() <= 4 || parseActiveFlag(cols.get(4));

            OlisRequestNomenclature entry = new OlisRequestNomenclature();
            entry.setCode(code);
            entry.setName(truncate(name, 255));
            entry.setCategory(truncate(category, 128));
            entry.setSortKey(truncate(sortKey, 64));
            entry.setActive(active);
            entry.setNomenclatureVersion(version);
            entry.setLastUpdateUser(safeActor);
            entry.setLastUpdateDate(now);
            requestDao.upsert(entry);
            upserted++;
            if (upserted % 500 == 0) {
                requestDao.flushAndClear();
            }
        }
        return new OlisNomenclatureImportResult("REQUEST", version, sha256, processed, upserted, skipped);
    }

    /**
     * Internal import routine for Test Result (LOINC) nomenclature rows.
     *
     * @param payloadBytes        byte[] raw TSV/CSV bytes
     * @param nomenclatureVersion String version tag
     * @param actor               String audit provider number
     * @return OlisNomenclatureImportResult import summary
     */
    OlisNomenclatureImportResult importResultNomenclatureInternal(
            byte[] payloadBytes, String nomenclatureVersion, String actor) {
        String version = validateVersion(nomenclatureVersion);
        String content = validateAndDecodeUtf8(payloadBytes);
        String sha256 = sha256Hex(payloadBytes);
        Instant now = clock.instant();
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : truncate(actor.trim(), 16);

        List<String> lines = splitBoundedLines(content);
        char delimiter = detectDelimiter(lines);
        int processed = 0;
        int upserted = 0;
        int skipped = 0;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isBlank()) {
                continue;
            }
            if (delimiter != '\t') {
                line = line.trim();
            } else {
                line = line.replace("\r", "").replace("\n", "");
            }
            List<String> cols = parseRow(line, delimiter);
            if (i == 0 && looksLikeHeader(cols)) {
                continue;
            }
            processed++;
            if (cols.size() < 2) {
                skipped++;
                continue;
            }
            String code = cols.get(0).trim();
            String name = stripControls(cols.get(1));
            if (!CODE_PATTERN.matcher(code).matches() || name.isEmpty()) {
                skipped++;
                continue;
            }
            String category = cols.size() > 2 ? trimToNull(stripControls(cols.get(2))) : null;
            String units = cols.size() > 3 ? trimToNull(stripControls(cols.get(3))) : null;
            boolean active = cols.size() <= 4 || parseActiveFlag(cols.get(4));

            OlisResultNomenclature entry = new OlisResultNomenclature();
            entry.setCode(code);
            entry.setName(truncate(name, 255));
            entry.setCategory(truncate(category, 128));
            entry.setUnits(truncate(units, 64));
            entry.setActive(active);
            entry.setNomenclatureVersion(version);
            entry.setLastUpdateUser(safeActor);
            entry.setLastUpdateDate(now);
            resultDao.upsert(entry);
            upserted++;
            if (upserted % 500 == 0) {
                resultDao.flushAndClear();
            }
        }
        return new OlisNomenclatureImportResult("RESULT", version, sha256, processed, upserted, skipped);
    }

    /**
     * Looks up the display name for a Test Request code.
     *
     * @param code String Test Request code (e.g. {@code TR10101-1})
     * @return Optional&lt;String&gt; display name if present
     */
    @Transactional(readOnly = true)
    public Optional<String> findRequestNameByCode(String code) {
        return requestDao.findByCode(code).map(OlisRequestNomenclature::getName);
    }

    /**
     * Looks up the display name for a Test Result LOINC code.
     *
     * @param code String Test Result LOINC code (e.g. {@code 718-7})
     * @return Optional&lt;String&gt; display name if present
     */
    @Transactional(readOnly = true)
    public Optional<String> findResultNameByCode(String code) {
        return resultDao.findByCode(code).map(OlisResultNomenclature::getName);
    }

    /**
     * Searches active Test Request nomenclature entries by code or name substring.
     *
     * @param query      String search string
     * @param maxResults int result cap
     * @return List&lt;OlisRequestNomenclature&gt; matching entries
     */
    @Transactional(readOnly = true)
    public List<OlisRequestNomenclature> searchRequestCodes(String query, int maxResults) {
        return requestDao.search(query, maxResults);
    }

    /**
     * Searches active Test Result nomenclature entries by code or name substring.
     *
     * @param query      String search string
     * @param maxResults int result cap
     * @return List&lt;OlisResultNomenclature&gt; matching entries
     */
    @Transactional(readOnly = true)
    public List<OlisResultNomenclature> searchResultCodes(String query, int maxResults) {
        return resultDao.search(query, maxResults);
    }

    /**
     * Returns {@code true} iff the supplied Test Request code exists and is active.
     *
     * @param code String Test Request code
     * @return boolean {@code true} when active in {@code olis_request_nomenclature}
     */
    @Transactional(readOnly = true)
    public boolean isValidRequestCode(String code) {
        return requestDao.findByCode(code).map(OlisRequestNomenclature::isActive).orElse(false);
    }

    /**
     * Returns {@code true} iff the supplied Test Result LOINC code exists and is active.
     *
     * @param code String Test Result LOINC code
     * @return boolean {@code true} when active in {@code olis_result_nomenclature}
     */
    @Transactional(readOnly = true)
    public boolean isValidResultCode(String code) {
        return resultDao.findByCode(code).map(OlisResultNomenclature::isActive).orElse(false);
    }

    /**
     * Neutralizes spreadsheet formula injection (CSV/TSV injection) on display export cells by
     * prefixing leading {@code =}, {@code +}, {@code -}, {@code @}, {@code \t}, or {@code \r}
     * characters with a single quote.
     *
     * @param value String raw cell value (nullable)
     * @return String neutralized export cell value
     */
    public static String neutralizeSpreadsheetFormula(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private void requireAdminWrite(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (_admin.olis)");
        }
    }

    private static String validateVersion(String version) {
        if (version == null || version.isBlank()) {
            throw new OlisValidationException("Nomenclature version metadata is required");
        }
        String trimmed = version.trim();
        if (!VERSION_PATTERN.matcher(trimmed).matches()) {
            throw new OlisValidationException("Nomenclature version contains invalid characters");
        }
        return trimmed;
    }

    private static String validateAndDecodeUtf8(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new OlisValidationException("Nomenclature upload payload must not be empty");
        }
        if (bytes.length > MAX_UPLOAD_BYTES) {
            throw new OlisValidationException(
                    "Nomenclature upload exceeds maximum permitted size of 10 MiB");
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            String decoded = decoder.decode(ByteBuffer.wrap(bytes)).toString();
            if (!decoded.isEmpty() && decoded.charAt(0) == '\uFEFF') {
                return decoded.substring(1);
            }
            return decoded;
        } catch (CharacterCodingException ex) {
            throw new OlisValidationException("Nomenclature upload must be valid UTF-8", ex);
        }
    }

    private static List<String> splitBoundedLines(String content) {
        String[] raw = content.split("\r?\n");
        if (raw.length > MAX_LINES) {
            throw new OlisValidationException("Nomenclature upload exceeds maximum row limit of " + MAX_LINES);
        }
        List<String> lines = new ArrayList<>(raw.length);
        for (String line : raw) {
            if (line.length() > MAX_LINE_LENGTH) {
                throw new OlisValidationException(
                        "Nomenclature row exceeds maximum line length of " + MAX_LINE_LENGTH + " characters");
            }
            lines.add(line);
        }
        return lines;
    }

    private static char detectDelimiter(List<String> lines) {
        for (String line : lines) {
            if (!line.isBlank()) {
                return line.indexOf('\t') >= 0 ? '\t' : ',';
            }
        }
        return ',';
    }

    private static List<String> parseRow(String line, char delimiter) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == delimiter && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private static boolean looksLikeHeader(List<String> cols) {
        if (cols.isEmpty()) {
            return false;
        }
        String first = cols.get(0).trim().toLowerCase(Locale.ROOT);
        return "code".equals(first)
                || "loinc".equals(first)
                || "loinc_code".equals(first)
                || "request_code".equals(first)
                || "test_request_code".equals(first)
                || "test_result_code".equals(first);
    }

    private static boolean parseActiveFlag(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return !("0".equals(lower) || "false".equals(lower) || "n".equals(lower)
                || "no".equals(lower) || "inactive".equals(lower));
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String stripControls(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
