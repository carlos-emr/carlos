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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import java.io.StringReader;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.apache.xmlbeans.XmlOptions;
import org.apache.xmlbeans.impl.xb.xsdschema.FormChoice;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercise the retained clinical schema against XMLBeans without the retired export bindings. */
@Tag("integration")
@Tag("demographic")
class LegacyXmlBeansCompatibilityIntegrationTest {
    @TempDir
    Path directory;

    @Test
    void shouldRetainExamCodeAndDate_whenClinicalXmlIsSavedAndParsed() throws Exception {
        var document = clinicalDocument();
        var options = new XmlOptions().setSavePrettyPrint().setSavePrettyPrintIndent(3)
                .setSaveAggressiveNamespaces();
        var parsed = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type,
                document.xmlText(options), options);
        assertClinicalValues(parsed);
    }

    @Test
    void shouldUseTheClinicalSchema_whenParsingAReaderOrFile() throws Exception {
        String xml = clinicalDocument().xmlText();
        var fromReader = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type,
                new StringReader(xml));
        Path file = directory.resolve("synthetic-flowsheet.xml");
        Files.writeString(file, xml);
        var fromFile = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type,
                file.toFile(), new XmlOptions().setDocumentType(FlowsheetDocument.type));
        assertClinicalValues(fromReader);
        assertClinicalValues(fromFile);
    }

    @Test
    void shouldPreserveEnumAliases_whenLegacyBindingsSetACodedValue() {
        // The flowsheet has no enum, so exercise the adapter with XMLBeans' own schema.
        var holder = new LegacyXmlStringEnumerationHolder(FormChoice.type, false);
        holder.set(FormChoice.QUALIFIED);
        assertThat(holder.enumValue()).isEqualTo(FormChoice.QUALIFIED);
        assertThat(holder.getStringValue()).isEqualTo("qualified");
        holder.set(FormChoice.UNQUALIFIED);
        assertThat(holder.enumValue()).isEqualTo(FormChoice.UNQUALIFIED);
        assertThat(holder.getStringValue()).isEqualTo("unqualified");
    }

    @Test
    void shouldPreserveNamesAndIdentifiers_whenFlowsheetXmlIsWrittenAndRead() throws Exception {
        var document = clinicalDocument();
        var sheet = document.getFlowsheet();
        sheet.setName("12345678901234567");
        sheet.setDisplayName("Synthetic Élodie 李");
        var item = sheet.addNewHeader().addNewItem();
        item.setMeasurementType("00123");
        item.setDisplayName("Example");
        var copy = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, document.xmlText());
        assertClinicalValues(copy);
        var restored = copy.getFlowsheet();
        assertThat(restored.getName()).isEqualTo("12345678901234567");
        assertThat(restored.getDisplayName()).isEqualTo("Synthetic Élodie 李");
        var restoredItem = restored.getHeaderArray(0).getItemArray(0);
        assertThat(restoredItem.getMeasurementType()).isEqualTo("00123");
        assertThat(restoredItem.getDisplayName()).isEqualTo("Example");
    }

    @Test
    void shouldPreserveClinicalScoreBounds_whenFlowsheetXmlIsWrittenAndRead() throws Exception {
        var document = clinicalDocument();
        var measurement = document.getFlowsheet().addNewMeasurement();
        measurement.setType("score");
        var bounds = measurement.addNewValidationRule();
        bounds.setMaxValue("7");
        bounds.setMinValue("1");
        var copy = LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, document.xmlText());
        assertClinicalValues(copy);
        var restored = copy.getFlowsheet().getMeasurementArray(0).getValidationRule();
        assertThat(Integer.parseInt(restored.getMaxValue())).isEqualTo(7);
        assertThat(new BigInteger(restored.getMinValue())).isEqualTo(BigInteger.ONE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cds/OmdCdsDocument.class", "cdshrm/OmdCdsDocument.class", "cdsrourke/PatientDocument.class"})
    void shouldExcludeRetiredExportSchemas_fromTheApplicationClasspath(String binding) {
        assertThat(FlowsheetDocument.class.getClassLoader().getResource(binding)).isNull();
    }

    private static FlowsheetDocument clinicalDocument() {
        var document = LegacyXmlBeans.newInstance(FlowsheetDocument.class, FlowsheetDocument.type);
        var exam = document.addNewFlowsheet().addNewIndicator();
        exam.setKey("67536-3");
        exam.setStringValue("2026-08-31");
        return document;
    }

    private static void assertClinicalValues(FlowsheetDocument document) {
        assertThat(document.schemaType()).isEqualTo(FlowsheetDocument.type);
        assertThat(document.validate()).isTrue();
        var exam = document.getFlowsheet().getIndicatorArray(0);
        assertThat(exam.getKey()).isEqualTo("67536-3");
        assertThat(LocalDate.parse(exam.getStringValue())).isEqualTo(LocalDate.of(2026, 8, 31));
    }
}
