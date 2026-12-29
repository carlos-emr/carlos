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
package io.github.carlos_emr.carlos.lab.ca.all.util;

import io.github.carlos_emr.CarlosProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Exercises real lab upload file writes and cleanup inside configured directories.
 * @since 2026-09-20
 */
@Tag("unit")
@Tag("lab")
class UtilitiesUploadUnitTest {
    @TempDir Path documentDir;
    private MockedStatic<CarlosProperties> configuration;

    @BeforeEach
    void setUpConfiguration() {
        CarlosProperties properties = mock(CarlosProperties.class);
        configuration = mockStatic(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        when(properties.getProperty("OMD_hrm")).thenReturn(documentDir.toString());
    }

    @AfterEach
    void closeConfiguration() {
        configuration.close();
    }

    @Test
    void shouldWriteLabContentAndCloseStream_whenSaveFileSucceeds() {
        TrackedStream input = new TrackedStream("MSH|fixture".getBytes(StandardCharsets.UTF_8));

        String saved = Utilities.saveFile(input, "lab.hl7.enc");

        assertThat(saved).isNotNull();
        assertThat(Path.of(saved).getFileName().toString()).matches("LabUpload\\.lab\\.hl7\\.[0-9]+");
        assertThat(Path.of(saved)).hasBinaryContent("MSH|fixture".getBytes(StandardCharsets.UTF_8));
        assertThat(input.closed).isTrue();
    }

    @Test
    // Belt and braces: if the injected failure is ever swallowed again, fail fast instead of
    // writing an endless stream into @TempDir.
    @Timeout(30)
    void shouldDeletePartialLabUploadAndCloseStream_whenReadFails() throws Exception {
        AtomicBoolean closed = new AtomicBoolean();
        InputStream input = new InputStream() {
            private int reads;
            @Override public int read() throws IOException {
                // Fail on every read from the fourth onwards, not just once: a buffered caller reads
                // through InputStream.read(byte[],int,int), which swallows an IOException thrown after
                // the first byte of a bulk read. A one-shot failure was therefore lost and this stream
                // returned 'A' forever, filling the CI runner's disk until the runner died.
                if (reads++ >= 3) throw new IOException("injected read failure");
                return 'A';
            }
            @Override public void close() { closed.set(true); }
        };

        assertThat(Utilities.saveFile(input, "partial.hl7")).isNull();
        assertThat(closed.get()).isTrue();

        try (var children = Files.list(documentDir)) {
            assertThat(children.toList()).isEmpty();
        }
    }

    @Test
    void shouldWritePdfAndCloseStream_whenSavePdfSucceeds() {
        TrackedStream input = new TrackedStream("%PDF-1.4".getBytes(StandardCharsets.UTF_8));

        String saved = Utilities.savePdfFile(input, "report.pdf");

        assertThat(saved).isNotNull();
        assertThat(Path.of(saved).getFileName().toString()).matches("DocUpload\\.report\\.[0-9]+\\.pdf");
        assertThat(Path.of(saved)).hasBinaryContent("%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        assertThat(input.closed).isTrue();
    }

    @Test
    void shouldCloseStreamWithoutWriting_whenPdfNameIsBlank() throws Exception {
        TrackedStream input = new TrackedStream(new byte[]{1, 2, 3});

        assertThat(Utilities.savePdfFile(input, " ")).isNull();

        assertThat(input.closed).isTrue();
        try (var children = Files.list(documentDir)) {
            assertThat(children.toList()).isEmpty();
        }
    }

    @Test
    void shouldWriteHrmAndCloseStream_whenSaveHrmSucceeds() {
        TrackedStream input = new TrackedStream("MSH|HRM".getBytes(StandardCharsets.UTF_8));

        String saved = Utilities.saveHRMFile(input, "hrm.hl7");

        assertThat(saved).isNotNull();
        assertThat(Path.of(saved).getFileName().toString()).matches("KeyUpload\\.hrm\\.hl7\\.[0-9]+");
        assertThat(Path.of(saved)).hasBinaryContent("MSH|HRM".getBytes(StandardCharsets.UTF_8));
        assertThat(input.closed).isTrue();
    }

    @Test
    void shouldSeparateMessages_whenFileContainsTwoHl7Headers() throws Exception {
        Path source = Files.writeString(documentDir.resolve("messages.hl7"),
                "MSH|^~\\&|A\nPID|1|A\nOBX|A\nMSH|^~\\&|B\nPID|1|B\nOBX|B\n");

        List<String> messages = Utilities.separateMessages(source.toString());

        assertThat(messages).hasSize(2);
        assertThat(messages.get(0)).contains("MSH|^~\\&|A", "PID|1|A").doesNotContain("PID|1|B");
        assertThat(messages.get(1)).contains("MSH|^~\\&|B", "PID|1|B").doesNotContain("PID|1|A");
    }

    /** A report whose MSH-18 names {@code declared}. */
    private static String report(String declared, String text) {
        return "MSH|^~\\&|LAB|FAKELAB|CARLOS|TEST|20260310||ORU^R01|1|P|2.3||||||" + declared + "\r\n"
                + "PID|1||||FAKE" + text + "\r\nNTE|1||" + text + "\r\n";
    }

    private List<String> separate(byte[] content) throws Exception {
        return Utilities.separateMessages(Files.write(documentDir.resolve("messages.hl7"), content).toString());
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            8859/1,               windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            8859/1~UNICODE UTF-8, windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            ISO-8859-1,           windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            '',                   windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            ASCII,                windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            UNICODE UTF-8,        windows-1252, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            8859/2,               ISO-8859-2,   '\u0158EHO\u0158'
            8859/15,              ISO-8859-15,  '\u0152UVRE'
            8859/1,               UTF-8,        'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            '',                   UTF-8,        'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            BIG-5,                UTF-8,        'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin'
            '',                   windows-1252, 'DENSIT\u00c9\u00a0: 80 \u00b5mol/L'
            UNICODE UTF-8,        windows-1252, 'DENSIT\u00c9\u00a0: 80 \u00b5mol/L'
            8859/1,               windows-1252, '\u00ab\u00a0positivit\u00e9\u00a0\u00bb 5\u00a0\u00d7\u00a010\u00b3'
            8859/5,               ISO-8859-5,   '\u042f\u041d\u0410'
            """)
    void shouldKeepEveryLetter_forTheCharacterSetTheFileWasWrittenIn(String declared, String written, String text)
            throws Exception {
        String report = report(declared, text);

        assertThat(separate(report.getBytes(Charset.forName(written)))).containsExactly(report);
    }

    /** A field of fixed width can cut the last character of its text in half. {@code #} marks where. */
    @ParameterizedTest
    @CsvSource(textBlock = """
            UNICODE UTF-8, 'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin #', '\u00c3'
            '',            'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin #', '\u00c3'
            ASCII,         'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin #', '\u00c3'
            8859/1,        'H\u00c9BERT 80 \u00b5mol/L, 37 \u00b0C \u2013 fin #', '\u00c3'
            UNICODE UTF-8, 'H\u00c9BERT #',                                     '\u00c3'
            '',            'H\u00c9BERT #',                                     '\u00c3'
            '',            'H\u00c9BERT #',                                     '\u00e2\u0080'
            UNICODE UTF-8, '\u674e\u5c0f\u9f8d #',                              '\u00e6\u009d'
            """)
    void shouldLoseOnlyTheDamagedCharacter_whenAUtf8TextWasCut(String declared, String text, String cut) throws Exception {
        String report = report(declared, text);
        byte[] content = new String(report.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1)
                .replace("#", cut).getBytes(StandardCharsets.ISO_8859_1);

        assertThat(separate(content)).containsExactly(report.replace("#", "\ufffd"));
    }

    @Test
    void shouldReadEachMessageInItsOwnCharacterSet_whenTheyDiffer() throws Exception {
        String french = report("8859/1", "H\u00c9BERT");
        String czech = report("8859/2", "\u0158EHO\u0158");
        byte[] first = french.getBytes(StandardCharsets.ISO_8859_1);
        byte[] second = czech.getBytes(Charset.forName("ISO-8859-2"));
        byte[] file = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, file, first.length, second.length);

        assertThat(separate(file)).containsExactly(french, czech);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BIG-5", "ISO IR87", "UNICODE UTF-16", "FAKE"})
    void shouldRefuseTheFile_whenItsCharacterSetIsNotSupported(String declared) {
        byte[] content = report(declared, "H\u00c9BERT").getBytes(StandardCharsets.ISO_8859_1);

        assertThatThrownBy(() -> separate(content)).isInstanceOf(IOException.class)
                .hasMessageContaining("character set").hasMessageNotContaining("BERT");
    }

    private static final class TrackedStream extends ByteArrayInputStream {
        private boolean closed;

        private TrackedStream(byte[] content) {
            super(content);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
