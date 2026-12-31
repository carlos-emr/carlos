/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code DiagCodeDescriptionPersister} description save/update behavior. */
@DisplayName("DiagCodeDescriptionPersister")
@Tag("unit")
@Tag("billing")
class DiagCodeDescriptionPersisterUnitTest {

    private final DiagnosticCodeDao dao = mock(DiagnosticCodeDao.class);
    private final DiagCodeDescriptionPersister persister = new DiagCodeDescriptionPersister(dao);

    @Test
    void shouldUpdateDescription_forEveryEntryOfTheCode() {
        DiagnosticCode first = new DiagnosticCode();
        DiagnosticCode second = new DiagnosticCode();
        when(dao.findByDiagnosticCode("2740")).thenReturn(List.of(first, second));

        assertThat(persister.updateDescription("2740", "Gout")).isEqualTo(2);

        assertThat(List.of(first, second)).extracting(DiagnosticCode::getDescription).containsOnly("Gout");
        verify(dao).merge(first);
        verify(dao).merge(second);
    }

    @Test
    void shouldWriteNothing_whenDiagnosticCodeDoesNotExist() {
        when(dao.findByDiagnosticCode("999")).thenReturn(List.of());

        assertThat(persister.updateDescription("999", "ignored")).isZero();

        verify(dao, never()).merge(any(DiagnosticCode.class));
    }

    @Test
    void shouldPassTheFailureOn_whenTheDatabaseRefusesTheChange() {
        DiagnosticCode code = new DiagnosticCode();
        RuntimeException failure = new RuntimeException("deadlock");
        when(dao.findByDiagnosticCode("001")).thenReturn(List.of(code));
        doThrow(failure).when(dao).merge(code);

        assertThatThrownBy(() -> persister.updateDescription("001", "Acute infection")).isSameAs(failure);
    }
}
