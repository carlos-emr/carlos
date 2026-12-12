/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Use only an explicit country. Province, origin, postal code and clinic location are not evidence. */
final class ConversionRegion {
    private static final Map<String, String> COUNTRIES = countries();

    private ConversionRegion() {}

    private static Map<String, String> countries() {
        Map<String, String> result = new HashMap<>();
        for (String code : Locale.getISOCountries()) {
            var locale = Locale.of("", code);
            result.put(locale.getDisplayCountry(Locale.ENGLISH).toLowerCase(Locale.ROOT), code);
            result.put(locale.getDisplayCountry(Locale.FRENCH).toLowerCase(Locale.ROOT), code);
        }
        result.put("hong kong", "HK");
        result.put("uk", "GB");
        return Map.copyOf(result);
    }

    static String of(String country, String address) {
        if (country != null && !country.isBlank()) {
            String name = country.strip().toLowerCase(Locale.ROOT);
            return COUNTRIES.getOrDefault(name, name.length() == 2 ? name.toUpperCase(Locale.ROOT) : null);
        }
        if (address != null) {
            String text = address.strip().toLowerCase(Locale.ROOT);
            for (int i = 0; i < text.length(); i++) {
                if (i == 0 || text.charAt(i - 1) == ',' || Character.isWhitespace(text.charAt(i - 1))) {
                    String region = COUNTRIES.get(text.substring(i));
                    if (region != null && text.length() - i > 2) {
                        return region;
                    }
                }
            }
        }
        return null;
    }
}
