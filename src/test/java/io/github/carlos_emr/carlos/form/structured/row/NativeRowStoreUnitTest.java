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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which type of a column at the site may stand for the type that a form declares. */
@Tag("unit")
@Tag("form")
class NativeRowStoreUnitTest {
    /** 16383 characters of four bytes are 65532 bytes, the longest varchar that a text column of 65535 bytes holds. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "varchar(80);varchar(80)", "varchar(80);varchar(81)", "char(2);char(3)", "mediumtext;mediumtext", "int(11);int", "bigint(20);bigint",
            "varchar(1);text", "varchar(255);text", "varchar(16383);text", "varchar(80);mediumtext", "varchar(16384);mediumtext", "varchar(80);longtext"})
    void shouldAcceptType_thatHoldsEveryDeclaredValue(String declared, String actual) {
        assertThat(NativeRowStore.compatibleType(declared, actual)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "varchar(80);varchar(79)", "varchar(80);char(80)", "varchar(80);tinytext", "varchar(1);tinytext", "varchar(16384);text",
            "char(3);char(2)", "char(2);varchar(2)", "char(2);tinytext", "char(2);text", "char(2);mediumtext", "char(2);longtext",
            "varchar(80);blob", "varchar(80);mediumblob", "varchar(80);varbinary(80)", "varchar(80);int",
            "text;varchar(255)", "text;tinytext", "text;mediumtext", "mediumtext;text", "mediumtext;longtext", "date;text", "tinyint(1);int", "int(11);text"})
    void shouldRefuseType_thatIsShorterOrOfAnotherKind(String declared, String actual) {
        assertThat(NativeRowStore.compatibleType(declared, actual)).isFalse();
    }
}
