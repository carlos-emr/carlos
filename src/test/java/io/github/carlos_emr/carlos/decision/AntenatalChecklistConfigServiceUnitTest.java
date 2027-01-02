/*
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
package io.github.carlos_emr.carlos.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("decision")
@DisplayName("Antenatal checklist of the clinic")
class AntenatalChecklistConfigServiceUnitTest {

    @TempDir
    Path documents;
    private String previousDocuments;
    private Path stored;
    private final AntenatalChecklistConfigService service = new AntenatalChecklistConfigService();

    @BeforeEach
    void useDocumentDirectory() {
        previousDocuments = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documents.toString());
        stored = documents.resolve(AntenatalConfigLocation.CHECKLIST_FILE_NAME);
    }

    @AfterEach
    void restoreDocumentDirectory() {
        if (previousDocuments == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocuments);
        }
    }

    private static String drawn(String location) {
        Properties pregnancy = new Properties();
        pregnancy.setProperty("finalEDB", "2026-10-08");
        return new DesAntenatalPlannerChecklist_99_12().doStuff(location, pregnancy);
    }

    @Test
    void shouldDrawTheSamePlanner_afterTheShippedListWasStored() throws Exception {
        Path shipped = Path.of("src/main/webapp/decision/antenatal", AntenatalConfigLocation.CHECKLIST_FILE_NAME);

        service.save(Files.readString(shipped));

        assertThat(drawn(stored.toUri().toString())).contains("Week 12").isEqualTo(drawn(shipped.toUri().toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<checklist>", "<riskFactors/>", "<checklist><week/></checklist>",
            "<checklist><week number=\"twelve\"/></checklist>", "<checklist><week number=\"99999999999\"/></checklist>",
            "<!DOCTYPE checklist SYSTEM \"file:///etc/hostname\"><checklist/>"})
    void shouldKeepTheListInUse_whenThePlannerCouldNotDrawTheNewOne(String xml) throws Exception {
        service.save("<checklist><week number=\"12\"/></checklist>");
        String before = Files.readString(stored);

        assertThatThrownBy(() -> service.save(xml)).isInstanceOf(InvalidConfigurationException.class);

        assertThat(Files.readString(stored)).isEqualTo(before);
    }
}
