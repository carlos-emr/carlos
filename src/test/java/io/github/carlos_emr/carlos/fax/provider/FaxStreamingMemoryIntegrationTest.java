/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Published under the GNU Affero General Public License, version 3 or later.
 */
package io.github.carlos_emr.carlos.fax.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
@Tag("fax")
class FaxStreamingMemoryIntegrationTest {
    @TempDir
    Path directory;

    @Test
    @Timeout(240)
    void shouldTransferLargeFaxes_withHeapSmallerThanDocuments() throws Exception {
        Path log = directory.resolve("memory-profile.log");
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx48m", "-XX:+ExitOnOutOfMemoryError", "-Djava.awt.headless=true",
                "-Djava.io.tmpdir=" + directory, "-cp", System.getProperty("java.class.path"),
                FaxStreamingMemoryProbe.class.getName(), directory.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(process.waitFor(220, TimeUnit.SECONDS)).as("bounded memory probe completed").isTrue();
            String output = Files.readString(log);
            System.out.print(output);
            assertThat(process.exitValue()).as(output).isZero();
            assertThat(output.lines().filter(line -> line.startsWith("STREAMING_HEAP")).toList())
                    .hasSize(4)
                    .allSatisfy(line -> assertThat(line).endsWith("maxHeapMiB=48"))
                    .extracting(line -> line.substring(0, line.indexOf(" peakUsedMiB=")))
                    .containsExactlyInAnyOrder(
                            "STREAMING_HEAP srfax inbound sizeMiB=8",
                            "STREAMING_HEAP srfax outbound sizeMiB=8",
                            "STREAMING_HEAP srfax inbound sizeMiB=256",
                            "STREAMING_HEAP srfax outbound sizeMiB=256");
        } finally {
            process.destroyForcibly();
        }
    }
}
