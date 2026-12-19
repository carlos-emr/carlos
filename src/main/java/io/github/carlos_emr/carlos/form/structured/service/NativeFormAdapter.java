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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

/** Only host-owned implementations can read and append to clinical storage. */
public interface NativeFormAdapter {
    record Opening(String created, String studyId, String fingerprint, LegacyFormValues values,
                   Set<String> extensionKeys, Map<String, Object> context, Map<String, String> issues,
                   boolean readOnly) {
        public Opening {
            extensionKeys = Set.copyOf(extensionKeys);
            context = Map.copyOf(context);
            issues = Map.copyOf(issues);
        }
        @Override public String toString() { return "Opening[redacted]"; }
    }

    String family();
    /** Platform operations this adapter can provide to declarative packages. */
    Set<String> capabilities();
    boolean supports(String view, String formClass, String table);
    void verify(Definition definition) throws IOException;
    Opening open(LoggedInInfo actor, Definition definition, int patient, int source, String view) throws IOException;
    int save(LoggedInInfo actor, Definition definition, int patient, int source, String fingerprint,
             Map<String, String> posted);
    default boolean supportsCompletionRules() { return false; }
    /** Additional transactional child tables. Identifiers are compiled into the storage service. */
    default Set<String> childTables() { return Set.of(); }

    /** Older formname handlers have no editor token. Each family defines its safe transition. */
    default String legacyRoute(FrmRecord record) { return null; }
    default boolean canFinishLegacyWindow() { return false; }
    default Set<String> legacyReports() { return Set.of(); }

    default int screenCount() { return 1; }
    default boolean sparse() { return true; }
    default Opening resumeAutosave(LoggedInInfo actor, Definition d, int patient, int saved) throws IOException {
        throw new UnsupportedOperationException("Autosave unavailable");
    }
    default boolean needsDemographicWrite() { return false; }
    default boolean autosave() { return false; }
    String legacyTable(String view);
    default boolean legacyView(String view) { return legacyTable(view) != null; }
}
