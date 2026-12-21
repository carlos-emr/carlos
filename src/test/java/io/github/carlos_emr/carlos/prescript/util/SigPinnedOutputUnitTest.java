/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.prescript.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins what the SIG parser answers for a fixed set of inputs, as the first eight hex characters of a
 * SHA-256 over each {@link SigOutputFormat#describe} line. A change to an answer fails this test and
 * lists the first inputs that moved; an intended change regenerates the digests with
 * {@code -Dcarlos.sig.writePinned=true}.
 *
 * <p>{@code -Dcarlos.sig.dumpTo=<path>} writes {@code input<TAB>=><TAB>line} for every input and
 * skips the assertion, for comparing two parsers line by line.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Pinned SIG parser outputs")
class SigPinnedOutputUnitTest {

    private static final String DIGESTS_RESOURCE = "/prescript/sig/pinned/output-digests.txt";
    private static final Path DIGESTS_FILE =
            Paths.get("src/test/resources/prescript/sig/pinned/output-digests.txt");

    @Test
    void shouldMatchPinnedDigest_forEveryPinnedInput() throws IOException {
        List<SigOutputFormat.Case> cases = SigPinnedInputs.all();

        String dumpTo = System.getProperty("carlos.sig.dumpTo");
        if (dumpTo != null && !dumpTo.isBlank()) {
            dump(cases, Paths.get(dumpTo));
            return;
        }
        if (Boolean.getBoolean("carlos.sig.writePinned")) {
            List<String> digests = new ArrayList<>(cases.size());
            for (SigOutputFormat.Case c : cases) {
                digests.add(digest(SigOutputFormat.describe(c)));
            }
            Files.write(DIGESTS_FILE, digests, StandardCharsets.UTF_8);
            return;
        }

        List<String> pinned = readDigests();
        assertThat(pinned).hasSameSizeAs(cases);
        List<String> changed = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            String line = SigOutputFormat.describe(cases.get(i));
            if (!digest(line).equals(pinned.get(i))) {
                changed.add(i + "\t" + cases.get(i) + "\t" + line);
            }
        }
        assertThat(changed.stream().limit(20).toList())
                .as("%d outputs changed; first 20 shown", changed.size()).isEmpty();
    }

    @Test
    void shouldProduceTheSameInputs_forEveryCall() {
        assertThat(SigPinnedInputs.all()).isEqualTo(SigPinnedInputs.all()).hasSizeGreaterThan(30_000);
    }

    private static List<String> readDigests() throws IOException {
        try (InputStream in = SigPinnedOutputUnitTest.class.getResourceAsStream(DIGESTS_RESOURCE)) {
            assertThat(in).as("Pinned digests %s must exist; generate with -Dcarlos.sig.writePinned=true",
                    DIGESTS_RESOURCE).isNotNull();
            List<String> digests = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n", -1)) {
                if (!line.isEmpty()) {
                    digests.add(line);
                }
            }
            return digests;
        }
    }

    private static void dump(List<SigOutputFormat.Case> cases, Path target) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            for (SigOutputFormat.Case c : cases) {
                String input = String.join("\t", c.sig(), c.form(), c.dosage(), c.unit(), c.unitName(),
                        c.quantity(), c.route(), c.customNote() ? "1" : "");
                out.write(input.replace("\n", "\\n").replace("\r", "\\r")
                        + "\t=>\t" + SigOutputFormat.describe(c) + "\n");
            }
        }
    }

    private static String digest(String line) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(line.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
