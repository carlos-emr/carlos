/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** A selected specialist must resolve against the same active directory as the host billing picker. */
final class NativeRowReferral {
    static final String KEY = "billingreferral_no";
    static final String URL = "/billing/CA/ON/ViewSearchRefDoc";
    private static final Map<String, String> ROLES = Map.of("name", "t_name", "address", "t_address1",
            "phone", "t_phone", "fax", "t_fax");

    private NativeRowReferral() {}

    static void verify(JsonNode geometry, boolean expected) throws IOException {
        var branches = geometry.findParents("referral");
        if (!expected) {
            if (!branches.isEmpty()) throw new IOException("Unexpected referral control");
            return;
        }
        if (branches.size() != 1 || !"field".equals(branches.getFirst().path("kind").textValue())
                || !KEY.equals(branches.getFirst().path("key").textValue())) {
            throw new IOException("Missing linked referral control");
        }
        var role = branches.getFirst().path("referral");
        if (role.size() != ROLES.size() + 1 || !role.path("label").isTextual() || role.path("label").asText().isBlank()
                || !ROLES.entrySet().stream().allMatch(e -> e.getValue().equals(role.path(e.getKey()).textValue()))) {
            throw new IOException("Inconsistent referral destination");
        }
    }

    /** A missing referral is SQL NULL. VARCHAR directory identifiers may start with zeroes. */
    static String number(String value) {
        if (value == null || value.isEmpty()) return null;
        if (!value.matches("[0-9]{1,10}")) throw new IllegalArgumentException("Invalid referral number");
        long id = Long.parseLong(value);
        if (id < 1 || id > Integer.MAX_VALUE) throw new IllegalArgumentException("Referral number out of range");
        return Long.toString(id);
    }

    static List<ProfessionalSpecialist> matches(String code) {
        return SpringUtils.getBean(ProfessionalSpecialistDao.class).findActiveReferralCandidates(spellings(code));
    }

    /** The referral directory stores text. The historical letter column stores a positive SQL integer. */
    static List<String> spellings(String code) {
        String stored = number(code);
        if (stored == null) return List.of();
        return java.util.stream.IntStream.rangeClosed(stored.length(), 10)
                .mapToObj(width -> "0".repeat(width - stored.length()) + stored).toList();
    }

    private static ProfessionalSpecialist resolve(String code, Function<String, List<ProfessionalSpecialist>> lookup) {
        var matches = lookup.apply(code);
        if (matches == null || matches.size() != 1) return null;
        var specialist = matches.getFirst();
        return specialist.getReferralNo() != null && spellings(code).contains(specialist.getReferralNo())
                ? specialist : null;
    }

    /** Leave the letter editable with an explicit warning if the chart referral cannot be resolved. */
    static boolean prefill(Map<String, String> row, String code, boolean allowed,
                           Function<String, List<ProfessionalSpecialist>> lookup) {
        if (code == null || code.isBlank()) return true;
        if (!allowed) return false;
        String stored;
        try {
            stored = number(code);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        var match = resolve(code, lookup);
        if (match == null) return false;
        var destination = Map.of("t_name", "Dr. " + text(match.getFirstName()) + " " + text(match.getLastName()),
                "t_address1", text(match.getStreetAddress()), "t_phone", text(match.getPhoneNumber()),
                "t_fax", text(match.getFaxNumber()));
        for (var field : destination.entrySet()) {
            var column = NativeRowForm.LETTERHEAD.controls.get(field.getKey());
            if (!column.fits(field.getValue())) return false;
        }
        row.putAll(destination);
        row.put(KEY, stored);
        return true;
    }

    static void validateSelection(String code, boolean allowed, Function<String, List<ProfessionalSpecialist>> lookup) {
        if (!allowed) throw new SecurityException("Referral picker unavailable");
        if (number(code) != null && resolve(code, lookup) == null) {
            throw new IllegalArgumentException("Selected referral is no longer available");
        }
    }

    private static String text(String value) {
        return Objects.requireNonNullElse(value, "");
    }
}
