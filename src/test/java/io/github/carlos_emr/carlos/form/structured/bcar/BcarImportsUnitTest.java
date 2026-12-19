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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("form")
@Tag("unit")
class BcarImportsUnitTest {
    private static final int PATIENT = 42;
    private static final String PROVIDER = "999998";
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final Opening original = new Opening("2026-01-16", "study", "digest",
            new LegacyFormValues(Map.of("note", "saved"), Map.of(), Map.of()), Set.of("extension"),
            Map.of("page", 6), Map.of("field", "warning"), true);
    private final BcarWorkflow workflow = new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(),
            Map.of("notes", List.of(new BcarWorkflow.Import("History", "MedHistory", ""),
                    new BcarWorkflow.Import("Allergies", "", "fetchAllergies"))));

    private Opening include() {
        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(UserPropertyDAO.class)).thenReturn(preferences);
            spring.when(() -> SpringUtils.getBean(CaseManagementManager.class)).thenReturn(manager);
            return BcarImports.include(actor, PATIENT, original, workflow);
        }
    }

    @Test
    void keepsAttachmentsAvailableWithoutReadingNotesWhenChartAccessIsDenied() {
        var result = include();
        verify(security).hasPrivilege(actor, "_eChart", "r", PATIENT);
        verifyNoInteractions(actor, preferences, manager);
        assertEquals(Map.of("page", 6, "importsUnavailable", true), result.context());
        assertPreserved(result);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"single", "SINGLE", "multiple"})
    void appliesTheAuthenticatedProvidersPasteFormatOnlyToTheRequestedNotes(String mode) {
        var preference = new UserProperty();
        preference.setValue(mode);
        when(preferences.getProp(PROVIDER, UserProperty.CONSULTATION_REQ_PASTE_FMT)).thenReturn(preference);
        assertImports(!"multiple".equals(mode));
    }

    @Test
    void defaultsToOneLineWhenThereIsNoPreference() {
        assertImports(true);
    }

    private void assertImports(boolean single) {
        when(security.hasPrivilege(actor, "_eChart", "r", PATIENT)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn(PROVIDER);
        var result = include();
        verifyNoInteractions(manager);
        assertEquals(Map.of("page", 6, "demographicNo", PATIENT,
                "importUrl", "/oscarConsultationRequest/consultationClinicalData",
                "imports", Map.of("notes", List.of(Map.of("label", "History", "method", "fetchIssueNote",
                                "issueType", "MEDHISTORY", "singleLine", single),
                        Map.of("label", "Allergies", "method", "fetchAllergies",
                                "noteType", "Allergies")))), result.context());
        assertPreserved(result);
    }

    @Test
    void shouldRefuseUnavailablePreferences_withoutReadingAnyPatientNotes() {
        when(security.hasPrivilege(actor, "_eChart", "r", PATIENT)).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn(PROVIDER);
        var failure = new IllegalStateException("unavailable");
        when(preferences.getProp(PROVIDER, UserProperty.CONSULTATION_REQ_PASTE_FMT)).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class, this::include));
        verifyNoInteractions(manager);
        assertEquals(Map.of("page", 6), original.context());
    }

    private void assertPreserved(Opening result) {
        assertEquals(Map.of("page", 6), original.context());
        assertEquals(new Opening(original.created(), original.studyId(), original.fingerprint(), original.values(),
                original.extensionKeys(), result.context(), original.issues(), original.readOnly()), result);
    }
}
