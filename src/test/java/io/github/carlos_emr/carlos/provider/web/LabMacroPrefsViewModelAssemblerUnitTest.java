/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link LabMacroPrefsViewModelAssembler}. */
@Tag("unit")
@Tag("lab")
@DisplayName("LabMacroPrefsViewModelAssembler")
class LabMacroPrefsViewModelAssemblerUnitTest {

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final LabMacroPrefsViewModelAssembler assembler =
            new LabMacroPrefsViewModelAssembler(providerDao, userPropertyDao);

    private static Provider provider(String providerNo, String firstName, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        return provider;
    }

    private void storeJson(String json) {
        UserProperty property = new UserProperty();
        property.setValue(json);
        when(userPropertyDao.getProp("999998", UserProperty.LAB_MACRO_JSON)).thenReturn(property);
    }

    @Test
    void shouldAssembleMacrosAndProviders_whenStoredJsonIsValidArray() {
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider("101", "Alice", "FAKE-Smith")));
        storeJson("[{\"name\":\"FAKE Normal\",\"acknowledge\":{\"comment\":\"FAKE OK\"},"
                + "\"tickler\":{\"taskAssignedTo\":\"101\",\"message\":\"FAKE call\",\"quantity\":7,\"timeUnits\":1}}]");

        LabMacroPrefsViewModel model = assembler.assemble("999998", null, null, null, null);

        assertThat(model.status()).isNull();
        assertThat(model.parseError()).isFalse();
        assertThat(model.rawEditorOpen()).isFalse();
        assertThat(model.providers()).containsExactly(
                new LabMacroPrefsViewModel.ProviderOption("101", "Alice FAKE-Smith"));
        assertThat(model.macros()).containsExactly(
                new LabMacroPrefsViewModel.MacroRow("FAKE Normal", "FAKE OK", "FAKE call", "101", "7", "1"));
        assertThatThrownBy(() -> model.macros().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> model.providers().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldDefaultTicklerFields_whenOptionalFieldsAreAbsent() {
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        storeJson("[{\"name\":\"FAKE Minimal\",\"tickler\":{\"taskAssignedTo\":\"101\"}}]");

        LabMacroPrefsViewModel model = assembler.assemble("999998", null, null, null, null);

        assertThat(model.macros()).containsExactly(
                new LabMacroPrefsViewModel.MacroRow("FAKE Minimal", "", "", "101", "0", "1"));
    }

    @Test
    void shouldOpenRawEditorWithoutParseError_whenInvalidJsonIsSubmitted() {
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        storeJson("[{\"name\":\"FAKE Stored\"}]");

        LabMacroPrefsViewModel model = assembler.assemble("999998", "error", "[{\"broken", null, null);

        assertThat(model.status()).isEqualTo("error");
        assertThat(model.parseError()).isFalse();
        assertThat(model.rawEditorOpen()).isTrue();
        assertThat(model.macros()).isEmpty();
        assertThat(model.rawJsonValue()).isEqualTo("[{\"broken");
    }

    @Test
    void shouldKeepSubmittedArrayInForm_whenTooLongJsonIsValidArray() {
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        storeJson("[{\"name\":\"FAKE Stored\"}]");
        String submitted = "[{\"name\":\"FAKE One\"},{\"name\":\"FAKE Two\"}]";

        LabMacroPrefsViewModel model = assembler.assemble("999998", "tooLong", submitted, 4120, 4000);

        assertThat(model.rawEditorOpen()).isFalse();
        assertThat(model.parseError()).isFalse();
        assertThat(model.labMacroLength()).isEqualTo(4120);
        assertThat(model.labMacroMaxLength()).isEqualTo(4000);
        assertThat(model.rawJsonValue()).isEqualTo(submitted);
        assertThat(model.macros()).extracting(LabMacroPrefsViewModel.MacroRow::name)
                .containsExactly("FAKE One", "FAKE Two");
    }

    @Test
    void shouldOpenRawEditor_whenTooLongJsonIsNotAnArray() {
        when(providerDao.getActiveProviders()).thenReturn(List.of());

        LabMacroPrefsViewModel model = assembler.assemble("999998", "tooLong", "{\"name\":\"FAKE\"}", 4050, 4000);

        assertThat(model.rawEditorOpen()).isTrue();
        assertThat(model.parseError()).isFalse();
        assertThat(model.macros()).isEmpty();
    }

    @Test
    void shouldSetParseErrorAndOpenRawEditor_whenStoredJsonIsCorrupt() {
        when(providerDao.getActiveProviders()).thenReturn(List.of());
        storeJson("[{\"name\":\"FAKE cut");

        LabMacroPrefsViewModel model = assembler.assemble("999998", null, null, null, null);

        assertThat(model.parseError()).isTrue();
        assertThat(model.rawEditorOpen()).isTrue();
        assertThat(model.macros()).isEmpty();
        assertThat(model.rawJsonValue()).isEqualTo("[{\"name\":\"FAKE cut");
    }

    @Test
    void shouldReturnEmptyModel_whenNoPropertyExists() {
        when(providerDao.getActiveProviders()).thenReturn(null);

        LabMacroPrefsViewModel model = assembler.assemble("999998", "success", null, null, null);

        assertThat(model.status()).isEqualTo("success");
        assertThat(model.parseError()).isFalse();
        assertThat(model.rawEditorOpen()).isFalse();
        assertThat(model.rawJsonValue()).isEmpty();
        assertThat(model.macros()).isEmpty();
        assertThat(model.providers()).isEmpty();
    }
}
