/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 10b verifying OSCAR 19
 * historical OLIS storage/routing contracts and consultation lab-attachment invariants.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("Track 2 Batch 10b — OLIS Storage, Routing & Attachment Contracts")
class Batch10bCharacterizationTest {

    @Test
    void shouldDefineOlisHl7LabType_forHl7TextMessageStorage() {
        assertThat(LabType.OLIS_HL7.name()).isEqualTo("OLIS_HL7");
    }

    @Test
    void shouldRouteOlisLabsUnderHl7LabType_forProviderRoutingAndConsultAttachment() {
        assertThat(ProviderLabRoutingDao.LAB_TYPE.HL7.name()).isEqualTo("HL7");

        LabAttachmentReference ref = LabAttachmentReference.stored("HL7", 12345);
        assertThat(ref.key()).isEqualTo("HL7:12345");

        assertThatThrownBy(() -> LabAttachmentReference.stored("OLIS_HL7", 12345))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRecognizeStandardAbnormalFlags_inMessageHandlerContract() {
        assertThat(MessageHandler.isAbnormalFlag("A")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("AA")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("H")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("HH")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("L")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("LL")).isTrue();
        assertThat(MessageHandler.isAbnormalFlag("N")).isFalse();
    }
}
