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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.CarlosProperties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** What the mailbox reads from the settings: the outbox (ONEDT_OUTBOX) and the billing numbers. */
@Tag("unit")
@Tag("fast")
class ActionUtilsUnitTest {

    @TempDir
    Path outbox;

    private final CarlosProperties settings = mock(CarlosProperties.class);
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void configure() {
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(settings);
    }

    @AfterEach
    void restore() {
        properties.close();
    }

    @Test
    void shouldReturnEmptyUploadList_whenOnedtOutboxIsBlank() {
        when(settings.getProperty("ONEDT_OUTBOX", "")).thenReturn("");

        assertThat(ActionUtils.getUploadList()).isEmpty();
    }

    @Test
    void shouldSkipOutboxDirectoryCreation_whenOnedtOutboxIsBlank() {
        when(settings.getProperty("ONEDT_OUTBOX", "")).thenReturn("");

        assertThatCode(ActionUtils::createOnEDTOutboxDir).doesNotThrowAnyException();
    }

    @Test
    void shouldReturnUploadList_whenOnedtOutboxConfigured() throws Exception {
        Files.createFile(outbox.resolve("claim.txt"));
        when(settings.getProperty("ONEDT_OUTBOX", "")).thenReturn(outbox.toString());

        assertThat(ActionUtils.getUploadList()).extracting(File::getName).containsExactly("claim.txt");
    }

    @Test
    void shouldListEachBillingNumberOnce_whenTheSettingsRepeatIt() {
        when(settings.getProperty("mcedt.service.id")).thenReturn("000123");
        when(settings.getProperty("mcedt.service.designated.ids")).thenReturn(null, "", " 000456,000123,000456 ");

        assertThat(ActionUtils.getServiceIds()).containsExactly("000123");
        assertThat(ActionUtils.getServiceIds()).containsExactly("000123");
        assertThat(ActionUtils.getServiceIds()).containsExactly("000123", "000456");
    }
}
