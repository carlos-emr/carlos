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

package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.form.LegacyFormColumns.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import org.hibernate.dialect.MariaDBDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
class FormImportChecksUnitTest {
    @ParameterizedTest
    @CsvSource({"true, 10, false, false, true", "false, 10, false, false, false", "true, 9, false, false, false",
            "true, 10, true, false, false", "true, 10, false, true, false"})
    void shouldRequireOneMatchingTransactionalTableAndInstant(boolean found, long epoch, boolean wasNull,
                                                              boolean another, boolean valid) throws Exception {
        var em = mock(EntityManager.class, RETURNS_DEEP_STUBS);
        var factory = mock(SessionFactoryImplementor.class, RETURNS_DEEP_STUBS);
        when(em.getEntityManagerFactory().unwrap(SessionFactoryImplementor.class)).thenReturn(factory);
        when(factory.getJdbcServices().getDialect()).thenReturn(new MariaDBDialect());
        var statement = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery(anyString())).thenReturn(statement);
        when(statement.getResultList()).thenReturn(!found ? List.of() : another ? List.of(epoch, epoch) : Collections.singletonList(wasNull ? null : epoch));
        if (valid) {
            FormImportChecks.requireStorage(em, "formInvoice", "19700101000010", 10);
        } else {
            assertThatThrownBy(() -> FormImportChecks.requireStorage(em, "formInvoice", "19700101000010", 10))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("InnoDB");
        }
        verify(statement).setParameter(1, "19700101000010");
        verify(statement).setParameter(2, "formInvoice");
    }

    @Test
    void shouldNormalizeOnlyLegacyNullableNumbersAndDates() {
        var number = new Column("weight", "double", true);
        var time = new Column("edited", "timestamp", true);
        var text = new Column("notes", "varchar", true);
        assertThat(FormImportChecks.equivalent("0.0", "0", number, false)).isTrue();
        assertThat(FormImportChecks.equivalent("0.0", "0", number, true)).isFalse();
        assertThat(FormImportChecks.equivalent("0.0", "0.1", number, false)).isFalse();
        assertThat(FormImportChecks.equivalent("0.0", "?", number, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, " ", time, false)).isTrue();
        assertThat(FormImportChecks.equivalent(null, " ", text, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "X", text, false)).isFalse();
        assertThat(FormImportChecks.equivalent("", null, text, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "", text, true)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "", text, false)).isTrue();
        assertThat(FormImportChecks.equivalent("0001", "1", text, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, null, text, true)).isTrue();
    }

    @Test
    void shouldRefusePhysicalAliasesEvenWhenTheFirstValueIsNull() throws Exception {
        var columns = List.of(new Column("notes", "text", true));
        var values = new LinkedHashMap<String, String>();
        values.put("notes", null);
        values.put("NOTES", "other");
        assertThatThrownBy(() -> FormImportChecks.matches(List.of(), columns, values, true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("duplicate");
    }
}
