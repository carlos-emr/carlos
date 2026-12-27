/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks per-poll client isolation without opening a connection. */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM SFTP factory lifecycle")
class JschHrmSftpClientFactoryUnitTest {

    @Test
    void shouldReturnDistinctDisconnectedClients_whenCreatingSuccessivePolls() {
        HrmSftpClientFactory factory = new JschHrmSftpClientFactory();
        try (HrmSftpClient first = factory.create(); HrmSftpClient second = factory.create()) {
            assertThat(first).isInstanceOf(JschHrmSftpClient.class).isNotSameAs(second);
            assertThat(second).isInstanceOf(JschHrmSftpClient.class);
            assertDisconnected(first);
            assertDisconnected(second);
        }
    }

    @Test
    void shouldSkipRetainedFilesBeforeApplyingTheLimit_whenAnOlderClientUsesTheDefaultListingMethod()
            throws HrmSftpException {
        var legacy = mock(HrmSftpClient.class, CALLS_REAL_METHODS);
        var retained = new HrmRemoteFile("retained.enc", 24, 999);
        var entry = new HrmRemoteFile("synthetic.enc", 25, 1000);
        var later = new HrmRemoteFile("later.enc", 26, 1001);
        when(legacy.listFiles("/synthetic", Integer.MAX_VALUE)).thenReturn(List.of(retained, entry, later));

        assertThat(legacy.listFiles("/synthetic", 1, retained::equals)).containsExactly(entry);
        verify(legacy).listFiles("/synthetic", Integer.MAX_VALUE);
    }

    private static void assertDisconnected(HrmSftpClient client) {
        HrmSftpException failure = assertThrows(HrmSftpException.class, () -> client.listFiles("/synthetic", 1));
        assertThat(failure.getCategory()).isEqualTo(HrmSftpException.Category.CONNECTION_FAILED);
    }
}
