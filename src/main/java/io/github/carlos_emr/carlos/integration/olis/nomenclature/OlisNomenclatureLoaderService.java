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
import java.io.IOException;
import java.io.UncheckedIOException;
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
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runtime loader and lookup service for operator-uploaded Ontario Health OLIS Test Request
 * ({@code TR*}) and Test Result ({@code LOINC}) TSV/CSV nomenclature tables.
 *
 * <p>No copyrighted Ontario Health vendor nomenclature files are ever committed to source control.
 * Administrators holding {@code _admin.olis w} upload licensed nomenclature tables at runtime; this
 * service enforces a strict 20 MiB payload ceiling, strict UTF-8 decoding, row/column bounds,
 * SHA-256 content digesting, idempotent batch upserts, and spreadsheet formula-injection
 * neutralization for display exports.</p>
 *
 * @since 2026-12-20
 */
public class OlisNomenclatureLoaderService {

    /** Strict maximum nomenclature upload size: Ontario Health's list of test results is 11.7 MB as CSV. */
    public static final int MAX_UPLOAD_BYTES = 20 * 1024 * 1024;

    /** Maximum permitted rows per single upload to prevent memory/CPU exhaustion. */
    public static final int MAX_LINES = 100_000;

    /** Maximum permitted characters per row. */
    public static final int MAX_LINE_LENGTH = 2048;

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,32}$");
    private static final Pattern VERSION_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");

    /**
     * The columns of a code list by their names in the first line, in lower case and without spaces or
     * punctuation: short names of our own, and the names in Ontario Health's published workbook.
     */
    private enum Layout {
        REQUEST(
                Set.of("code", "requestcode", "testrequestcode", "olistestrequestcode"),
                Set.of("name", "testrequestname"),
                Set.of("category", "testrequestcategory"),
                Set.of("sortkey")),
        RESULT(
                Set.of("code", "loinc", "loinccode", "testresultcode"),
                Set.of("name", "resultalternatename1"),
                Set.of("category", "resultcategory"),
                Set.of("units"));

        private static final Set<String> STATUS =
                Set.of("active", "status", "validationstatusindicator", "workflowstatusindicator");

        private final Set<String> code;
        private final Set<String> name;
        private final Set<String> category;
        private final Set<String> detail;

        Layout(Set<String> code, Set<String> name, Set<String> category, Set<String> detail) {
            this.code = code;
            this.name = name;
            this.category = category;
            this.detail = detail;
        }
    }

    /** Where the columns of a file are; -1 for an optional column that it does not have. */
    private record Columns(int code, int name, int category, int detail, List<Integer> status) {

        static Columns named(CSVRecord header, Layout layout) {
            List<String> names = header.stream()
                    .map(name -> name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "")).toList();
            Columns columns = new Columns(first(names, layout.code), first(names, layout.name),
                    first(names, layout.category), first(names, layout.detail),
                    positions(names, Layout.STATUS).boxed().toList());
            if (columns.code < 0 || columns.name < 0) {
                throw new OlisValidationException("Nomenclature file does not name the columns of a " + layout + " list");
            }
            return columns;
        }

        private static int first(List<String> names, Set<String> accepted) {
            return positions(names, accepted).findFirst().orElse(-1);
        }

        private static IntStream positions(List<String> names, Set<String> accepted) {
            return IntStream.range(0, names.size()).filter(column -> accepted.contains(names.get(column)));
        }
    }

    /** One usable row; {@code detail} is the sort key of a test request or the units of a test result. */
    private record CodeRow(String code, String name, String category, String detail, boolean active) {
    }

    private record CodeList(List<CodeRow> rows, int skipped) {
    }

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
     * @param payloadBytes        byte[] UTF-8 TSV/CSV payload (max 20 MiB)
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
     * @param payloadBytes        byte[] UTF-8 TSV/CSV payload (max 20 MiB)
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

        CodeList list = readCodeList(content, Layout.REQUEST);
        int upserted = 0;
        for (CodeRow row : list.rows()) {
            OlisRequestNomenclature entry = new OlisRequestNomenclature();
            entry.setCode(row.code());
            entry.setName(truncate(row.name(), 255));
            entry.setCategory(truncate(row.category(), 128));
            entry.setSortKey(truncate(row.detail(), 64));
            entry.setActive(row.active());
            entry.setNomenclatureVersion(version);
            entry.setLastUpdateUser(safeActor);
            entry.setLastUpdateDate(now);
            requestDao.upsert(entry);
            upserted++;
            if (upserted % 500 == 0) {
                requestDao.flushAndClear();
            }
        }
        return new OlisNomenclatureImportResult(
                "REQUEST", version, sha256, upserted + list.skipped(), upserted, list.skipped());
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

        CodeList list = readCodeList(content, Layout.RESULT);
        int upserted = 0;
        for (CodeRow row : list.rows()) {
            OlisResultNomenclature entry = new OlisResultNomenclature();
            entry.setCode(row.code());
            entry.setName(truncate(row.name(), 255));
            entry.setCategory(truncate(row.category(), 128));
            entry.setUnits(truncate(row.detail(), 64));
            entry.setActive(row.active());
            entry.setNomenclatureVersion(version);
            entry.setLastUpdateUser(safeActor);
            entry.setLastUpdateDate(now);
            resultDao.upsert(entry);
            upserted++;
            if (upserted % 500 == 0) {
                resultDao.flushAndClear();
            }
        }
        return new OlisNomenclatureImportResult(
                "RESULT", version, sha256, upserted + list.skipped(), upserted, list.skipped());
    }

    /** @return how many test request codes are loaded */
    @Transactional(readOnly = true)
    public long countRequestCodes() {
        return requestDao.countAll();
    }

    /** @return how many test result codes are loaded */
    @Transactional(readOnly = true)
    public long countResultCodes() {
        return resultDao.countAll();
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
     * Looks up the category (Chemistry, Microbiology, ...) of a Test Request code. OLIS does not send it
     * with a report; its nomenclature gives one for every request.
     *
     * @param code String Test Request code (e.g. {@code TR10101-1})
     * @return Optional&lt;String&gt; category if the code is loaded with one
     */
    @Transactional(readOnly = true)
    public Optional<String> findRequestCategoryByCode(String code) {
        return requestDao.findByCode(code).map(OlisRequestNomenclature::getCategory)
                .filter(category -> !category.isBlank());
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
                    "Nomenclature upload exceeds maximum permitted size of 20 MiB");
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

    /**
     * Reads a code list and refuses it as a whole when it is not one: nothing is stored from a file
     * whose columns are unknown or whose rows are mostly unusable, because the rest would be wrong too.
     */
    private static CodeList readCodeList(String content, Layout layout) {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(detectDelimiter(content))
                .setIgnoreSurroundingSpaces(true)
                .get();
        List<CodeRow> rows = new ArrayList<>();
        int skipped = 0;
        Columns columns = null;
        try (CSVParser parser = CSVParser.parse(content, format)) {
            for (CSVRecord row : parser) {
                requireWithinBounds(row);
                // Excel exports the empty rows below a sheet as lines of delimiters.
                if (row.stream().allMatch(String::isBlank)) {
                    continue;
                }
                if (columns == null) {
                    columns = Columns.named(row, layout);
                    continue;
                }
                String code = cell(row, columns.code());
                String name = cell(row, columns.name());
                if (!CODE_PATTERN.matcher(code).matches() || name.isEmpty()) {
                    skipped++;
                    continue;
                }
                rows.add(new CodeRow(code, name, trimToNull(cell(row, columns.category())),
                        trimToNull(cell(row, columns.detail())),
                        columns.status().stream().allMatch(column -> parseActiveFlag(cell(row, column)))));
            }
        } catch (IOException | UncheckedIOException unreadable) {
            throw new OlisValidationException("Nomenclature file is not a readable CSV or TSV file", unreadable);
        }
        if (rows.isEmpty() || skipped > rows.size()) {
            throw new OlisValidationException("Nomenclature file has too few rows with a valid code and name");
        }
        return new CodeList(rows, skipped);
    }

    private static void requireWithinBounds(CSVRecord row) {
        if (row.getRecordNumber() > MAX_LINES) {
            throw new OlisValidationException("Nomenclature upload exceeds maximum row limit of " + MAX_LINES);
        }
        if (row.stream().mapToInt(String::length).sum() > MAX_LINE_LENGTH) {
            throw new OlisValidationException(
                    "Nomenclature row exceeds maximum length of " + MAX_LINE_LENGTH + " characters");
        }
    }

    private static char detectDelimiter(String content) {
        String header = content.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
        if (header.indexOf('\t') >= 0) {
            return '\t';
        }
        // Excel separates the cells of a CSV file with semicolons where Windows does, as under French (Canada).
        return header.indexOf(';') >= 0 && header.indexOf(',') < 0 ? ';' : ',';
    }

    private static String cell(CSVRecord row, int column) {
        return column < 0 || column >= row.size() ? "" : stripControls(row.get(column).replaceAll("[\\r\\n]+", " "));
    }

    private static boolean parseActiveFlag(String raw) {
        if (raw == null || raw.isBlank()) {
            return true;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return !("0".equals(lower) || "false".equals(lower) || "n".equals(lower)
                || "no".equals(lower) || "inactive".equals(lower) || lower.startsWith("retired"));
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
