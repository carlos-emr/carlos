/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/**
 * Compares recorded Rourke identity fields with usable values on the selected chart without mutating either source.
 *
 * @since 2026-12-25
 */
public final class RourkeDemographics {
    static final String NAME = "c_pName";
    static final String BIRTH = "c_birthDate";
    static final String FSA = "c_fsa";
    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);

    private RourkeDemographics() {}

    /**
     * Checks whether the signed-in provider holds write rights for the form and read rights for the patient chart.
     *
     * @param actor LoggedInInfo authenticated provider
     * @param patient int demographic number
     * @return boolean true if the editor may suggest demographic updates
     */
    public static boolean canEdit(LoggedInInfo actor, int patient) {
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        String chart = Integer.toString(patient);
        return security.hasPrivilege(actor, "_form", "w", chart)
                && security.hasPrivilege(actor, "_demographic", "r", chart);
    }

    /**
     * Computes only the nonempty chart identity changes that fit the legacy Rourke schema.
     *
     * @param chart Demographic authorized demographic for the selected patient
     * @param previous UnaryOperator stored field lookup for the exact revision
     * @return Map of changed fields
     */
    public static Map<String, String> changes(Demographic chart, UnaryOperator<String> previous) {
        var updates = new HashMap<String, String>();
        if (hasName(chart)) {
            String name = chart.getFormattedName();
            if (name.length() <= 60 && name.chars().noneMatch(Character::isISOControl)) updates.put(NAME, name);
        }
        var birth = birthDate(chart);
        if (birth != null) updates.put(BIRTH, DISPLAY_DATE.format(birth));
        String postal = Objects.toString(chart.getPostal(), "").replaceAll("\\s+", "");
        if (postal.length() >= 6) {
            updates.put(FSA, postal.substring(0, 3));
        }
        updates.entrySet().removeIf(entry -> entry.getValue().equals(previous.apply(entry.getKey())));
        return Map.copyOf(updates);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static boolean hasName(Demographic chart) {
        return hasText(chart.getFirstName()) && hasText(chart.getLastName());
    }

    /** Flag only known differences that cannot be offered as an update. Missing parts are not evidence. */
    static boolean skippedIdentityDiffers(Demographic chart, Map<String, String> stored, Map<String, String> changes) {
        String name = stored.get(NAME);
        if (!changes.containsKey(NAME) && hasText(name) && hasName(chart) && !name.equals(chart.getFormattedName())) {
            return true;
        }
        String birth = stored.get(BIRTH);
        if (changes.containsKey(BIRTH) || birth == null || !birth.matches("\\d{2}/\\d{2}/\\d{4}")) return false;
        return differs(chart.getDateOfBirth(), birth.substring(0, 2))
                || differs(chart.getMonthOfBirth(), birth.substring(3, 5))
                || differs(chart.getYearOfBirth(), birth.substring(6));
    }

    private static boolean differs(String value, String recorded) {
        if (!hasText(value) || value.matches("0+")) return false;
        return !recorded.equals(value) && !recorded.equals("0" + value);
    }

    /** Preserve missing or invalid dates. A lenient Calendar could fabricate a different birthday. */
    private static LocalDate birthDate(Demographic chart) {
        String year = chart.getYearOfBirth();
        String month = chart.getMonthOfBirth();
        String day = chart.getDateOfBirth();
        if (year == null || !year.matches("[1-9]\\d{3}") || month == null || !month.matches("\\d{1,2}")
                || day == null || !day.matches("\\d{1,2}")) return null;
        try {
            var date = LocalDate.of(Integer.parseInt(year), Integer.parseInt(month), Integer.parseInt(day));
            return date.isAfter(LocalDate.now(ZoneId.systemDefault())) ? null : date;
        } catch (DateTimeException _) {
            // A partially populated chart cannot replace the saved date.
            return null;
        }
    }

    /**
     * Binds the reviewed identity fields to this patient and revision, even across chart edits in another window.
     *
     * @param patient int demographic number
     * @param source int source revision ID
     * @param changes Map proposed identity updates
     * @return String SHA-256 hex fingerprint
     */
    public static String version(int patient, int source, Map<String, String> changes) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
                writeText(out, "form-snapshot-1");
                writeFields(out, changes);
                writeFields(out, Map.of());
                writeFields(out, Map.of("patient", Integer.toString(patient), "source", Integer.toString(source)));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Required digest unavailable", ex);
        } catch (IOException _) {
            throw new IllegalArgumentException("Invalid submission encoding");
        }
    }

    /**
     * Recomputes all accepted fields under the writer's patient and revision locks.
     *
     * @param patient int demographic number
     * @param source int source revision ID
     * @param latest int latest revision ID for the patient
     * @param previous UnaryOperator stored field lookup for the exact revision
     * @param chart Demographic current patient record
     * @param accepted String fingerprint previously accepted by the clinician
     * @return Map only the authorized, still-current values for the new revision
     * @throws StaleFormRevisionException if the source, current identity or proposal changed
     */
    public static Map<String, String> verified(int patient, int source, int latest, UnaryOperator<String> previous,
                                               Demographic chart, String accepted) {
        var changes = changes(chart, previous);
        if (source <= 0 || latest != source || changes.isEmpty()
                || !Integer.valueOf(patient).equals(chart.getDemographicNo())
                || !version(patient, source, changes).equals(accepted)) {
            throw new StaleFormRevisionException();
        }
        return changes;
    }

    private static void writeFields(DataOutputStream out, Map<String, String> values) throws IOException {
        out.writeInt(values.size());
        for (var field : new TreeMap<>(values).entrySet()) {
            writeText(out, field.getKey());
            writeText(out, field.getValue());
        }
    }

    private static void writeText(DataOutputStream out, String value) throws IOException {
        if (value == null) {
            out.writeInt(-1);
        } else {
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(value));
            out.writeInt(bytes.remaining());
            if (bytes.hasArray()) {
                out.write(bytes.array(), bytes.arrayOffset() + bytes.position(), bytes.remaining());
            } else {
                while (bytes.hasRemaining()) out.writeByte(bytes.get());
            }
        }
    }
}
