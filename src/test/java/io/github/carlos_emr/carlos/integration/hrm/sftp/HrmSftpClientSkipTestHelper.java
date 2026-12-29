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
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import com.jcraft.jsch.ChannelSftp;
import java.util.List;
import java.util.Set;

/**
 * Package-private test bridge for {@link JschHrmSftpClient#collectListedFiles}.
 *
 * @since 2026-12-20
 */
public final class HrmSftpClientSkipTestHelper {

    private HrmSftpClientSkipTestHelper() {
    }

    public static List<HrmRemoteFile> collect(
            Iterable<ChannelSftp.LsEntry> entries, int cap, Set<String> skipHashes) {
        return JschHrmSftpClient.collectListedFiles(
                entries, cap, file -> skipHashes.contains(HrmRemoteFilenameValidator.sha256Hex(file.filename())));
    }
}
