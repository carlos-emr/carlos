/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/**
 * The province or territory of each Canadian area code, for typo fix L, which drops a leading
 * area code only when it names the same province as the number after it. The list is
 * {@code phone/canadian-area-codes.json}, taken from the Canadian Numbering Administrator's
 * relief history and naming its source and the date it was checked. A code shared by more than
 * one province or territory (902 and 782 for Nova Scotia and Prince Edward Island, 867 for the
 * three territories) names no single one, so fix L never compares it. The library's geocoding
 * data is not used: its place names are not consistent enough to compare.
 */
public final class CanadianAreaCodes {

    private static final String RESOURCE = "/phone/canadian-area-codes.json";

    private CanadianAreaCodes() {
    }

    /** Loaded on first use. */
    private static final class Holder {
        static final Map<String, String> PROVINCES = load();
    }

    /**
     * @param areaCode three digits; may be null
     * @return the province or territory, as its two-letter code ({@code BC}, {@code ON}), or null
     *     for a code that is not Canadian, is shared by more than one, or is not three digits
     */
    public static String provinceOf(String areaCode) {
        return areaCode == null ? null : Holder.PROVINCES.get(areaCode);
    }

    private static Map<String, String> load() {
        try (InputStream in = CanadianAreaCodes.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(RESOURCE + " is missing from the class path");
            }
            return parse(new ObjectMapper().readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(RESOURCE + " cannot be read", e);
        }
    }

    /**
     * Reads the list. A code named twice, under two provinces or under a province and as shared,
     * stops the load: fix L must never compare a code whose province the list does not settle.
     *
     * @param file the list as the resource holds it
     * @return each code under a single province, with its province
     * @throws IllegalStateException when a code is named more than once
     */
    static Map<String, String> parse(JsonNode file) {
        Map<String, String> byCode = new HashMap<>();
        for (Map.Entry<String, JsonNode> province : file.path("provinces").properties()) {
            for (JsonNode code : province.getValue()) {
                if (byCode.put(code.asText(), province.getKey()) != null) {
                    throw new IllegalStateException(RESOURCE + " names area code " + code.asText() + " twice");
                }
            }
        }
        for (Map.Entry<String, JsonNode> shared : file.path("shared").properties()) {
            if (byCode.containsKey(shared.getKey())) {
                throw new IllegalStateException(RESOURCE + " names area code " + shared.getKey()
                        + " both as shared and under " + byCode.get(shared.getKey()));
            }
        }
        return Map.copyOf(byCode);
    }
}
