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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn.Text;
import io.github.carlos_emr.carlos.form.model.clinical.FormConsult;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** An unselected referral is nullable even under MariaDB strict SQL mode. */
@Tag("form")
class FrmConsultantSaveUnitTest {
    private static final String REFERRAL = "billingreferral_no";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void writeSqlNullForAnUnselectedSpecialist(String value) {
        var posted = new Properties();
        posted.setProperty("comments", "\nFirst line\nSecond line");
        if (value != null) posted.setProperty(REFERRAL, value);
        var form = ClinicalFormValues.fromProperties(ClinicalForms.CONSULTANT, posted);
        assertNull(valueOf(form, REFERRAL));
        assertEquals(posted.getProperty("comments"), valueOf(form, "comments"));
        assertEquals(value, posted.getProperty(REFERRAL));
    }

    @Test
    void keepTheChosenSpecialistNumber() {
        var posted = new Properties();
        posted.setProperty(REFERRAL, "001234");
        var form = ClinicalFormValues.fromProperties(ClinicalForms.CONSULTANT, posted);
        assertEquals("001234", valueOf(form, REFERRAL));
    }

    private static String valueOf(FormConsult form, String name) {
        var column = ClinicalForms.CONSULTANT.columns().stream().filter(field -> field.name().equals(name)).findFirst().orElseThrow();
        return ((Text<FormConsult>) column).reader().apply(form);
    }
}
