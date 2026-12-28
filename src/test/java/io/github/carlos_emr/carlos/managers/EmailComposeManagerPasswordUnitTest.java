/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The password CARLOS proposes for the PDF files of an encrypted email. */
@Tag("unit")
@Tag("email")
@DisplayName("EmailComposeManager proposed password")
class EmailComposeManagerPasswordUnitTest {

    private final EmailComposeManager emailComposeManager = new EmailComposeManager(mock(SecurityInfoManager.class));

    @Test
    @DisplayName("should propose a password that is easy to pass on and long enough")
    void shouldProposeAReadablePassword_forTheEmail() {
        assertThat(emailComposeManager.createEmailPDFPassword())
                .matches("[b-df-hj-km-np-tv-xz2-9]{4}(-[b-df-hj-km-np-tv-xz2-9]{4}){3}");
    }

    @Test
    @DisplayName("should propose another password for every email")
    void shouldProposeAnotherPassword_forEveryEmail() {
        Set<String> proposed = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            proposed.add(emailComposeManager.createEmailPDFPassword());
        }
        assertThat(proposed).hasSize(50);
    }
}
