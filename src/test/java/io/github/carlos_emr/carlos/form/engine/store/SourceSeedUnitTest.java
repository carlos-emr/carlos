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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SourceSeedUnitTest {
    /** Relations that an import registers later must become history in the same way as those of the upgrade. */
    @Test
    void shouldRegisterRelations_asMigrationDoes() throws Exception {
        // The narrow test runner starts elsewhere and puts the test resources of the same tree on the class path.
        Path root = Path.of(getClass().getResource("/native-forms/samples/inventory.json").toURI());
        while (!Files.isDirectory(root.resolve("database/mysql/migration"))) root = root.getParent();
        String migration = Files.readString(root.resolve("database/mysql/migration/common/V1.0.59.104__native_form_store.sql"));

        // SourceInventory uses INSERT IGNORE so concurrent runtime reloads tolerate duplicate-key races;
        // the Flyway migration runs once under exclusive migration locking and stays byte-identical to carlos-ctl's fixture.
        assertThat(SourceInventory.REGISTERED).startsWith("INSERT IGNORE INTO ");
        String migrationInsert = SourceInventory.REGISTERED.replaceFirst("^INSERT IGNORE INTO ", "INSERT INTO ");
        assertThat(plain(migration)).contains(plain(migrationInsert) + " ;");
        assertThat(migration).doesNotContain("SET GLOBAL");
    }

    private static String plain(String sql) {
        return sql.strip().replace(";", " ;").replaceAll("\\s+", " ");
    }
}
