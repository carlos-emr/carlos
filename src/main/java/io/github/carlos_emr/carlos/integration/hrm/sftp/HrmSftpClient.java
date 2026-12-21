/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import java.util.List;
import java.util.Set;

/**
 * Transport abstraction for OntarioMD HRM SFTP polling operations.
 *
 * <p>Allows production code to use {@link JschHrmSftpClient} with strict host-key pinning
 * while unit and offline integration tests inject deterministic in-memory or loopback mock
 * implementations without external network dependencies.</p>
 *
 * @since 2026-12-20
 */
public interface HrmSftpClient extends AutoCloseable {

    /**
     * Connects and authenticates to the remote SFTP endpoint enforcing strict host-key pinning.
     *
     * @param spec HrmSftpConnectionSpec connection parameters and in-memory key material
     * @throws HrmSftpException on host-key mismatch, authentication failure, or network error
     */
    void connect(HrmSftpConnectionSpec spec) throws HrmSftpException;

    /**
     * Enumerates regular files inside {@code remoteDirectory}, ignoring dot entries,
     * subdirectories, and symbolic links, up to {@code maxFiles}.
     *
     * @param remoteDirectory String remote inbox directory
     * @param maxFiles        int positive upper bound on files returned per poll
     * @return List of deterministically ordered {@link HrmRemoteFile} descriptors
     * @throws HrmSftpException if listing or directory navigation fails
     */
    List<HrmRemoteFile> listFiles(String remoteDirectory, int maxFiles) throws HrmSftpException;

    /**
     * Enumerates regular files inside {@code remoteDirectory}, advancing past already-processed
     * retained remote filenames whose UTF-8 SHA-256 hex digest appears in {@code skipFilenameSha256s}
     * before applying the {@code maxFiles} cap.
     *
     * @param remoteDirectory     String remote inbox directory
     * @param maxFiles            int positive upper bound on files returned per poll
     * @param skipFilenameSha256s Set of SHA-256 filename hashes to deprioritize/skip when advancing
     * @return List of deterministically ordered {@link HrmRemoteFile} descriptors
     * @throws HrmSftpException if listing or directory navigation fails
     */
    default List<HrmRemoteFile> listFiles(
            String remoteDirectory, int maxFiles, Set<String> skipFilenameSha256s) throws HrmSftpException {
        return listFiles(remoteDirectory, maxFiles);
    }

    /**
     * Downloads the encrypted payload of {@code filename} from {@code remoteDirectory},
     * aborting immediately if the payload exceeds {@code maxFileSizeBytes}.
     *
     * @param remoteDirectory  String remote inbox directory
     * @param filename         String validated single-segment remote filename
     * @param maxFileSizeBytes int maximum permitted payload length in bytes
     * @return byte[] raw downloaded encrypted bytes
     * @throws HrmSftpException on invalid filename, oversized file, or transfer error
     */
    byte[] downloadFile(String remoteDirectory, String filename, int maxFileSizeBytes) throws HrmSftpException;

    /**
     * Deletes {@code filename} from {@code remoteDirectory}. Callers MUST invoke this
     * strictly AFTER local decryption, validation, durable file write, and DB commit succeed.
     *
     * @param remoteDirectory String remote inbox directory
     * @param filename        String validated single-segment remote filename
     * @throws HrmSftpException on invalid filename or remote deletion error
     */
    void deleteFile(String remoteDirectory, String filename) throws HrmSftpException;

    @Override
    void close();
}
