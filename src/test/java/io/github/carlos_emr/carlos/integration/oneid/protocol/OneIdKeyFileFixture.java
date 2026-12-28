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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Makes real PKCS#12 key files with the JDK of the test run. Nothing in them is secret.
 *
 * @since 2026-12-25
 */
public final class OneIdKeyFileFixture {

    /** Passphrase of every file made here. */
    public static final String STORE_PASSWORD = "FAKE-store";

    private OneIdKeyFileFixture() {
    }

    /**
     * Adds an RSA key with its own certificate to a key file, which is created when it does not exist.
     *
     * @param file     Path key file
     * @param alias    String key name
     * @param validity String... keytool options that say when the certificate is valid
     * @throws Exception when keytool cannot be run
     */
    public static void addKey(Path file, String alias, String... validity) throws Exception {
        Path keytool = Paths.get(System.getProperty("java.home"), "bin", "keytool");
        List<String> command = new ArrayList<>(List.of(
                Files.isExecutable(keytool) ? keytool.toString() : "keytool", "-genkeypair",
                "-alias", alias, "-keyalg", "RSA", "-keysize", "2048", "-storetype", "PKCS12",
                "-keystore", file.toString(), "-storepass", STORE_PASSWORD, "-dname", "CN=FAKE " + alias));
        command.addAll(List.of(validity));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
    }

    /** Adds an RSA key whose certificate ran out in January 2020. */
    public static void addExpiredKey(Path file, String alias) throws Exception {
        addKey(file, alias, "-startdate", "2020/01/01 00:00:00", "-validity", "30");
    }
}
