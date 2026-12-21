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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.structured.service.CivilAgeCalculator;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/**
 * Page-scoped age display for the 2017 and 2020 JSPs. Derive the four readings
 * from the displayed birth date and one clinic day, just like the installed forms.
 */
public final class LegacyRourkeAge {
    private final LocalDate today;

    public LegacyRourkeAge() {
        this(LocalDate.now(ZoneId.systemDefault()));
    }

    LegacyRourkeAge(LocalDate today) {
        this.today = today;
    }

    /** Missing or unusable imported dates must stay visible without inventing an age. */
    public Map<String, Long> completed(String birthDate) {
        if (birthDate == null || !birthDate.contains("/")) return Map.of();
        LocalDate birth;
        try {
            birth = RourkeSchema.parseDate(birthDate);
        } catch (IllegalArgumentException _) {
            return Map.of();
        }
        if (birth.getYear() < 1 || birth.isAfter(today)) return Map.of();
        var age = CivilAgeCalculator.calculate(birth, today).orElseThrow();
        return Map.of("day", age.days(), "week", age.weeks(), "month", age.months(), "year", age.years());
    }
}
