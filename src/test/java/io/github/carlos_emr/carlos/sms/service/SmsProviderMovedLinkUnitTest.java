/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.sms.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.sms.SmsProviderType;
import io.github.carlos_emr.carlos.sms.SmsStatus;
import io.github.carlos_emr.carlos.sms.dto.SmsProviderSendResultDto;
import io.github.carlos_emr.carlos.sms.model.SmsTransaction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The reminder status follows a text moved to another provider through the id its closed row names in its
 * message. The writer ({@code movedResult}) and the reader ({@code movedToTransactionId}) must agree for every
 * provider, or a moved reminder is read as still queued for good.
 */
@Tag("unit")
@Tag("service")
@DisplayName("The link a moved text row keeps to the row that replaced it")
class SmsProviderMovedLinkUnitTest {

    @ParameterizedTest
    @EnumSource(SmsProviderType.class)
    void shouldReadBackTheMovedToId_forEveryProvider(SmsProviderType provider) {
        SmsProviderSendResultDto moved = SmsProviderRetirementService.movedResult(provider, 4711L);

        assertThat(SmsProviderRetirementService.movedToTransactionId(closedRow(moved))).isEqualTo(4711L);
    }

    @Test
    void shouldReadBackNothing_whenTheMessageNamesNoRowOrADifferentCode() {
        SmsProviderSendResultDto moved = SmsProviderRetirementService.movedResult(SmsProviderType.VOIPMS, 4711L);
        SmsTransaction otherCode = closedRow(moved);
        ReflectionTestUtils.setField(otherCode, "errorCode", "QUEUE_EXPIRED");
        SmsTransaction noMessage = closedRow(moved);
        ReflectionTestUtils.setField(noMessage, "errorMessage", null);
        SmsTransaction reworded = closedRow(moved);
        ReflectionTestUtils.setField(reworded, "errorMessage", "Sent again as text 4711.");

        assertThat(SmsProviderRetirementService.movedToTransactionId(otherCode)).isNull();
        assertThat(SmsProviderRetirementService.movedToTransactionId(noMessage)).isNull();
        assertThat(SmsProviderRetirementService.movedToTransactionId(reworded)).isNull();
    }

    private static SmsTransaction closedRow(SmsProviderSendResultDto result) {
        SmsTransaction row = new SmsTransaction();
        ReflectionTestUtils.setField(row, "status", SmsStatus.FAILED);
        ReflectionTestUtils.setField(row, "errorCode", result.errorCode());
        ReflectionTestUtils.setField(row, "errorMessage", result.errorMessage());
        return row;
    }
}
