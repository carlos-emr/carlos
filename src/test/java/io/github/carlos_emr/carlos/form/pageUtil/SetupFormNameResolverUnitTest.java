/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The name of a measurement form")
@Tag("unit")
@Tag("form")
class SetupFormNameResolverUnitTest {

    private final EncounterFormDao forms = mock(EncounterFormDao.class);
    private final SetupFormNameResolver names = new SetupFormNameResolver(forms);

    @ParameterizedTest
    @ValueSource(strings = {"../form/SetupForm.do?formName=VTForm&demographic_no=", "../form/SetupForm?formName=VTForm",
        "SetupForm?formId=0&formName=VTForm#top", "/form/SetupForm?demographic_no=&formName=VTForm"})
    void shouldFindTheForm_inItsStoredAddress(String address) {
        register("VTForm", null, address);

        assertThat(names.registeredName("VTForm")).contains("VTForm");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SetupForm.doUnexpected?formName=VTForm", "SetupFormOther?formName=VTForm",
        "../form/NotSetupForm?formName=VTForm", "Other?formName=VTForm", "../form/SetupForm?formName=VTFormOther",
        "../form/SetupForm?otherformName=VTForm", "../form/SetupForm"})
    void shouldFindNothing_forAnAddressOfAnotherKind(String address) {
        register("VTForm", address);

        assertThat(names.registeredName("VTForm")).isEmpty();
    }

    @Test
    void shouldFindNothing_forAFormThatIsNotRegistered() {
        assertThat(names.registeredName("VTForm")).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "../VTForm", "VT Form", "VTForm.jsp", "VT\\Form", "VTForm\n", "V\u0130Form"})
    void shouldNotAskTheDatabase_forATextThatIsNoName(String text) {
        assertThat(names.registeredName(text)).isEmpty();
        verifyNoInteractions(forms);
    }

    private void register(String name, String... addresses) {
        List<EncounterForm> rows = Arrays.stream(addresses).map(address -> {
            EncounterForm row = new EncounterForm();
            row.setFormValue(address);
            return row;
        }).toList();
        when(forms.findByFormTable("form" + name)).thenReturn(rows);
    }
}
