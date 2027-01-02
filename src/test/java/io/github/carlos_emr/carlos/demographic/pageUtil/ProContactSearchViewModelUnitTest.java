/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;

/**
 * Unit tests for {@link ProContactSearchViewModel}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("demographic")
class ProContactSearchViewModelUnitTest {

    @Test
    void shouldLeaveSearchedFalse_whenRawContactsNull() {
        ProContactSearchViewModel model = ProContactSearchViewModel.of(
                null, null, null, null, null, null, null, null);

        assertThat(model.searched()).isFalse();
        assertThat(model.contacts()).isEmpty();
        assertThat(model.listAll()).isFalse();
        assertThat(model.form()).isEmpty();
        assertThat(model.keyword()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null,3", "2,2", "3,3", "0,3", "2x,3"})
    void shouldNormalizeContactType_forRequestedValues(String requested, String expected) {
        ProContactSearchViewModel model = ProContactSearchViewModel.of(
                "contactForm", "contact_1.contactName", "contact_1.contactId",
                "FAKE", "Surgeon", requested, null, List.of());

        assertThat(model.contactType()).isEqualTo(expected);
        assertThat(model.searched()).isTrue();
        assertThat(URI.create(model.addContactUrl()).getQuery().split("&"))
                .contains("contactType=" + expected, "keyword=FAKE", "contactRole=Surgeon",
                        "parentForm=contactForm", "parentElementName=contact_1.contactName",
                        "parentElementId=contact_1.contactId");
    }

    @Test
    void shouldBuildSelectionRows_forProfessionalAndPlainContacts() {
        ProfessionalContact professional = new ProfessionalContact();
        professional.setId(7001);
        professional.setSystemId("2");
        professional.setLastName("FAKE-Surgeon");
        professional.setFirstName("Pat");
        professional.setResidencePhone("555-0199");

        Contact plain = new Contact();
        plain.setId(7002);
        plain.setLastName("FAKE-Plain");

        ProContactSearchViewModel model = ProContactSearchViewModel.of(
                "updatedelete", "contactName", "contactId", "FAKE", "", null, "all",
                List.of(professional, plain));

        assertThat(model.listAll()).isTrue();
        assertThat(model.settings()).isEqualTo(
                new ProContactSearchViewModel.Settings("updatedelete", "contactName", "contactId"));
        assertThat(model.contacts()).containsExactly(
                new ProContactSearchViewModel.Row("2_7001", "FAKE-Surgeon,Pat", "FAKE-Surgeon", "Pat", "555-0199"),
                new ProContactSearchViewModel.Row("_7002", "FAKE-Plain,", "FAKE-Plain", "", ""));
    }
}
