/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import io.github.carlos_emr.CarlosProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * The readers that do not split their file with {@code Utilities.separateMessages} keep accented
 * letters and signs too. {@code UtilitiesUploadUnitTest} covers the choice of the character set.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("lab")
class LabFileCharacterSetUnitTest {
    private static final String REPORT = "MSH|^~\\&|LAB|FAKELAB|CARLOS|TEST|20260310||ORU^R01|1|P|2.3||||||8859/1\r"
            + "PID|1||||FAKEH\u00c9BERT\rOBX|1|NM|CREA||80|\u00b5mol/L";
    private static final Charset WINDOWS = Charset.forName("windows-1252");

    @Test
    void shouldKeepAccentsAndSigns_forMeditechReports() throws Exception {
        for (Charset written : new Charset[] {WINDOWS, StandardCharsets.UTF_8}) {
            assertThat(new MEDITECHHandler().parse(new ByteArrayInputStream(REPORT.getBytes(written))))
                    .as(written.name()).containsExactly(REPORT);
        }
    }

    @Test
    void shouldKeepAccentsAndSigns_forInteriorHealthReports() throws Exception {
        for (Charset written : new Charset[] {WINDOWS, StandardCharsets.UTF_8}) {
            assertThat(new IHAPOIHandler().parse(new ByteArrayInputStream(REPORT.getBytes(written))).values())
                    .as(written.name()).containsExactly(REPORT);
        }
    }

    /** An XML file names its own character set, which its parser follows. MSH-18 says nothing about it. */
    @Test
    void shouldKeepAccentsAndSigns_forInteriorHealthXmlFiles() throws Exception {
        String report = REPORT.replace("8859/1", "BIG-5").replace('\r', '\n');
        for (Charset written : new Charset[] {WINDOWS, StandardCharsets.UTF_8}) {
            String file = "<?xml version=\"1.0\" encoding=\"" + written.name() + "\"?><messageSpec><messages>"
                    + "<message msgId=\"FAKE-A\">" + report.replace("&", "&amp;") + "</message></messages></messageSpec>";
            assertThat(new IHAPOIHandler().parse(new ByteArrayInputStream(file.getBytes(written))).values())
                    .as(written.name()).containsExactly(report);
        }
    }

    @Test
    void shouldRefuseAnInteriorHealthReport_whenItsCharacterSetIsNotSupported() {
        byte[] content = REPORT.replace("8859/1", "BIG-5").getBytes(WINDOWS);

        assertThatThrownBy(() -> new IHAPOIHandler().parse(new ByteArrayInputStream(content)))
                .isInstanceOf(IOException.class).hasMessageContaining("character set");
    }

    /** Some interfaces save a message with the start and end characters of its transmission. */
    @Test
    void shouldFindTheCharacterSet_whenAStartCharacterComesBeforeTheMessage() throws Exception {
        String report = REPORT.replace("8859/1", "8859/2").replace("FAKEH\u00c9BERT", "FAKE\u0158EHO\u0158")
                .replace("\u00b5mol/L", "mmol/L");
        byte[] content = ("\u000b" + report + "\r\u001c\r").getBytes(Charset.forName("ISO-8859-2"));

        assertThat(new MEDITECHHandler().parse(new ByteArrayInputStream(content))).containsExactly(report);
        assertThat(new IHAPOIHandler().parse(new ByteArrayInputStream(content)).values()).containsExactly(report);
    }

    @Test
    void shouldKeepAccentsAndSigns_forTextFiles(@TempDir Path documentDir) throws Exception {
        Path file = Files.writeString(documentDir.resolve("report.hl7"), REPORT, WINDOWS);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);

            assertThat(new DefaultHandler().readTextFile(file.toString())).isEqualTo(REPORT);
        }
    }
}
