/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;

import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.service.FormXmlImportService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

@Tag("unit")
@DisplayName("JDBC XML utilities")
class JDBCUtilUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldPropagateInvalidEntry_insteadOfReportingSuccess() {
        registerMock(FormXmlImportService.class, new FormXmlImportService(mock(EncounterFormDao.class), mock(OriginalFormTable.class)));
        var input = new ByteArrayInputStream("<Results/>".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> JDBCUtil.toDataBase(input, "invalid.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class)
                .hasMessage("Invalid form XML import entry name");
    }

    @Test
    @DisplayName("should leave result set closing to the caller")
    void shouldLeaveResultSetClosing_toCaller() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        ResultSetMetaData metadata = mock(ResultSetMetaData.class);

        when(rs.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(1);
        when(metadata.getColumnName(1)).thenReturn("name");
        when(rs.next()).thenReturn(true, false);
        when(rs.getString(1)).thenReturn("Alice");

        Document document = JDBCUtil.toDocument(rs);

        assertThat(document.getElementsByTagName("name").item(0).getTextContent()).isEqualTo("Alice");
        verify(rs, never()).close();
    }

    @Test
    void shouldRoundTripVascularTrackerColumns_whenTheirNamesStartWithDigits() throws Exception {
        var forms = mock(EncounterFormDao.class);
        when(forms.findByFormTable("formVTForm")).thenReturn(List.of(new EncounterForm()));
        registerMock(EncounterFormDao.class, forms);
        var rs = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(rs.getMetaData()).thenReturn(metadata);
        when(rs.next()).thenReturn(true, false);
        var columns = List.of("ID", "demographic_no", "formEdited", "24UAValue", "24UADate", "24UAComments", "notes", "legacy:name", "free text");
        var values = List.of("1", "999", "2026-01-02", "0", "2026-01-01", " FAKE <5 & >2 ", " Côté & <É> ", "one", "two");
        when(metadata.getColumnCount()).thenReturn(columns.size());
        for (int i = 0; i < columns.size(); i++) {
            when(metadata.getColumnName(i + 1)).thenReturn(columns.get(i));
            when(rs.getString(i + 1)).thenReturn(values.get(i));
        }

        Document document = JDBCUtil.toDocument(rs);
        var projected = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < columns.size(); i++) projected.put(columns.get(i), values.get(i));
        assertThat(JDBCUtil.formDocument(projected).isEqualNode(document)).isTrue();
        assertThat(document.getElementsByTagName("notes").getLength()).isOne();
        // Pin the existing ordered, length-prefixed UTF-8 archive format independently of the reader.
        var row = (org.w3c.dom.Element) document.getElementsByTagName("Row").item(0);
        assertThat(row.getAttribute("sourceSha256"))
                .isEqualTo("3cd5be4eb8c7be2f2148b36242430976f03c0ccfb0ac9149017c038295db838a");
        var output = new ByteArrayOutputStream();
        XmlUtils.createSecureTransformerFactory().newTransformer()
                .transform(new DOMSource(document), new StreamResult(output));
        var request = JDBCUtil.readImportRequest(new ByteArrayInputStream(output.toByteArray()),
                "formVTForm_123_20260102112233.xml");
        assertThat(request).hasToString("FormImportRequest[redacted]");
        assertThat(request.target().demographicNo()).isEqualTo("123");
        assertThat(request.values()).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                "24UAValue", "0", "24UADate", "2026-01-01", "24UAComments", " FAKE <5 & >2 ",
                "notes", " Côté & <É> ", "legacy:name", "one", "free text", "two"));
    }

    @Test
    void shouldKeepAnOrdinaryColumnElement_andReportAnImportFailure() throws Exception {
        var forms = mock(EncounterFormDao.class);
        registerMock(FormXmlImportService.class, new FormXmlImportService(forms, mock(OriginalFormTable.class)));
        String file = "form_123_20260102112233.xml";
        byte[] input = """
                <Results><Row><Column name="ID">ordinary</Column></Row></Results>
                """.getBytes(StandardCharsets.UTF_8);
        var fields = java.util.Map.of("Column", "ordinary");
        long epoch = java.time.LocalDateTime.of(2026, java.time.Month.JANUARY, 2, 11, 22, 33)
                .atZone(java.time.ZoneId.systemDefault()).toEpochSecond();
        when(forms.matchesImportedRow("form", "123", "20260102112233", fields, false, epoch))
                .thenReturn(false, true, false);
        when(forms.insertImportedRow("form", "123", "20260102112233", fields))
                .thenReturn(1L).thenThrow(new IllegalStateException("Database unavailable"));

        JDBCUtil.toDataBase(new ByteArrayInputStream(input), file);
        verify(forms).insertImportedRow("form", "123", "20260102112233", fields);
        assertThatThrownBy(() -> JDBCUtil.toDataBase(new ByteArrayInputStream(input), file))
                .isInstanceOf(JDBCUtil.XmlImportException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("should parse valid XML import file names")
    void shouldParseValidXmlImportFileNames() throws Exception {
        JDBCUtil.FormImportTarget target = JDBCUtil.parseImportFileName("formFoo_123_20260520145500.xml");

        assertThat(target.formName()).isEqualTo("formFoo");
        assertThat(target.demographicNo()).isEqualTo("123");
        assertThat(target.timeStamp()).isEqualTo("20260520145500");

        JDBCUtil.FormImportTarget underscoredTarget =
                JDBCUtil.parseImportFileName("formGrowth0_36_456_2026-05-20T14:55:00.xml");

        assertThat(underscoredTarget.formName()).isEqualTo("formGrowth0_36");
        assertThat(underscoredTarget.demographicNo()).isEqualTo("456");
        assertThat(underscoredTarget.timeStamp()).isEqualTo("2026-05-20T14:55:00");
    }

    @Test
    @DisplayName("should reject XML import entries with path components")
    void shouldRejectXmlImportEntries_withPathComponents() {
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("../formFoo_123_20260520145500.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("nested/formFoo_123_20260520145500.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
    }

    @Test
    @DisplayName("should reject XML import entries that do not match archived form naming")
    void shouldRejectXmlImportEntries_withUnexpectedShape() {
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("formFoo_abc_20260520145500.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("formFoo_123_20260520145500.txt"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("1formFoo_123_20260520145500.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("formFoo_123_.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
        assertThatThrownBy(() -> JDBCUtil.parseImportFileName("formFoo_123_2026.05.20.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
    }

    @Test
    @DisplayName("should allow registered encounter form tables")
    void shouldAllowRegisteredEncounterFormTables() throws Exception {
        EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
        EncounterForm encounterForm = new EncounterForm();
        encounterForm.setFormTable("formFoo");
        registerMock(EncounterFormDao.class, encounterFormDao);
        when(encounterFormDao.findByFormTable("formFoo")).thenReturn(List.of(encounterForm));

        assertThat(JDBCUtil.validateImportFormTable("formFoo")).isEqualTo("formFoo");
    }

    @Test
    @DisplayName("should reject unregistered encounter form tables")
    void shouldRejectUnregisteredEncounterFormTables() {
        EncounterFormDao encounterFormDao = mock(EncounterFormDao.class);
        registerMock(EncounterFormDao.class, encounterFormDao);
        when(encounterFormDao.findByFormTable("provider")).thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> JDBCUtil.validateImportFormTable("provider"))
                .isInstanceOf(JDBCUtil.XmlImportException.class);
    }

    @Test
    @DisplayName("should take XML import patient identity from archive entry name")
    void shouldTakeXmlImportPatientIdentity_fromArchiveEntryName() throws Exception {
        var forms = mock(EncounterFormDao.class);
        var registration = new EncounterForm();
        when(forms.findByFormTable("formFoo")).thenReturn(List.of(registration));
        registerMock(EncounterFormDao.class, forms);
        var input = new ByteArrayInputStream("""
                <Results><Row><ID>99</ID><demographic_no>999</demographic_no>
                <formEdited>untrusted</formEdited><notes>trusted body field</notes></Row></Results>
                """.getBytes(StandardCharsets.UTF_8));
        var request = JDBCUtil.readImportRequest(input, "formFoo_123_20260520145500.xml");
        assertThat(request).hasToString("FormImportRequest[redacted]");
        assertThat(request.target().demographicNo()).isEqualTo("123");
        assertThat(request.target().timeStamp()).isEqualTo("20260520145500");
        assertThat(request.values()).containsExactlyEntriesOf(java.util.Map.of("notes", "trusted body field"));
    }
    @Test
    void shouldRejectMissingReadbackAfterInsert() {
        var service = new FormXmlImportService(mock(EncounterFormDao.class), mock(OriginalFormTable.class));
        byte[] data = "<Results><Row><notes>temporary</notes></Row></Results>".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> service.importEntry(new ByteArrayInputStream(data), "formInvoice_111_20260102112233.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class).hasMessageContaining("verified");
    }

    @Test
    void shouldRejectMissingPhysicalColumnNames() throws Exception {
        for (String column : new String[]{null, ""}) {
            var rows = mock(ResultSet.class);
            var metadata = mock(ResultSetMetaData.class);
            when(rows.getMetaData()).thenReturn(metadata);
            when(metadata.getColumnCount()).thenReturn(1);
            when(metadata.getColumnName(1)).thenReturn(column);
            when(rows.next()).thenReturn(true, false);
            assertThatThrownBy(() -> JDBCUtil.toDocument(rows)).isInstanceOf(java.sql.SQLException.class);
        }
    }

    @Test
    void shouldRejectAnEmptyGrowthSnapshotBeforeImport() {
        var empty = new ByteArrayInputStream("<Results/>".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> JDBCUtil.readImportRequest(empty, "formGrowth0_36_123_20260102112233.xml"))
                .isInstanceOf(JDBCUtil.XmlImportException.class).hasMessage("Missing native form XML row");
    }

    @Test
    void shouldHandleAnOrdinaryColumnAndRetainLegacyStructuralCase() throws Exception {
        var data = "<results>\n  <row><Column>ordinary</Column></row>\n</results>".getBytes(StandardCharsets.UTF_8);
        var request = JDBCUtil.readImportRequest(new ByteArrayInputStream(data), "formInvoice_123_20260102112233.xml");
        assertThat(request.values()).containsExactlyEntriesOf(java.util.Map.of("Column", "ordinary"));
        assertThat(new JDBCUtil.FormImportRequest(request.target(), request.values())).isEqualTo(request);
    }

    @Test
    void shouldClassifyEveryBmpCharacter_asTodayForColumnNames() throws Exception {
        Method requiresColumnWrapper = JDBCUtil.class.getDeclaredMethod("requiresColumnWrapper", String.class);
        requiresColumnWrapper.setAccessible(true);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (int c = 0; c <= 0xFFFF; c++) {
            boolean first = !(boolean) requiresColumnWrapper.invoke(null, String.valueOf((char) c));
            boolean later = !(boolean) requiresColumnWrapper.invoke(null, "a" + (char) c);
            md.update((byte) ((first ? 1 : 0) | (later ? 2 : 0)));
        }
        assertThat(HexFormat.of().formatHex(md.digest()))
                .isEqualTo("786261546e331ffadf6606fb83c371af34d016cb6e6fd929c9cef1c71338af5f");
    }
}
