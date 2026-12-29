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
package io.github.carlos_emr.carlos.documentManager.data;

import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.tickler.dto.TicklerLinkDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the request contract between the attachment picker and the tickler controllers, and the
 * legacy viewer-code mapping the tickler list and REST clients still switch on.
 *
 * @since 2026-09-26
 */
@Tag("unit")
@Tag("fast")
@Tag("tickler")
@DisplayName("Tickler attachment request contract")
class TicklerAttachmentParametersUnitTest {

    @Test
    @DisplayName("should read every picker parameter, trimming and de-duplicating")
    void shouldReadAllTypes_fromRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("docNo", "11", " 11 ", "", "12");
        request.addParameter("labNo", "77");
        request.addParameter("attachmentsSubmitted", "1");

        Map<DocumentType, Set<String>> submitted = TicklerAttachmentParameters.read(request);

        assertThat(TicklerAttachmentParameters.isSubmitted(request)).isTrue();
        assertThat(submitted).containsOnlyKeys(DocumentType.values());
        assertThat(submitted.get(DocumentType.DOC)).containsExactly("11", "12");
        assertThat(submitted.get(DocumentType.LAB)).containsExactly("77");
        assertThat(submitted.get(DocumentType.EFORM)).isEmpty();
        assertThat(submitted.get(DocumentType.HRM)).isEmpty();
        assertThat(submitted.get(DocumentType.FORM)).isEmpty();
    }

    @Test
    @DisplayName("should not treat a submission without the marker as authoritative")
    void shouldReportNotSubmitted_whenMarkerMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("docNo", "11");

        assertThat(TicklerAttachmentParameters.isSubmitted(request)).isFalse();
    }

    @Test
    @DisplayName("should read the rendered stored attachments per type when the rendered marker is present")
    void shouldReadRenderedAttachments_whenRenderedMarkerPresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("attachmentsRendered", "1");
        request.addParameter("renderedDocNo", "11", " 11 ", "");
        request.addParameter("renderedLabNo", "HL7:77");
        request.addParameter("docNo", "99");

        Map<DocumentType, Set<String>> rendered = TicklerAttachmentParameters.readRendered(request);

        assertThat(rendered).containsOnlyKeys(DocumentType.values());
        assertThat(rendered.get(DocumentType.DOC)).containsExactly("11");
        assertThat(rendered.get(DocumentType.LAB)).containsExactly("HL7:77");
        assertThat(rendered.get(DocumentType.EFORM)).isEmpty();
        assertThat(TicklerAttachmentParameters.renderedParameterName(DocumentType.EFORM)).isEqualTo("renderedEFormNo");
        assertThat(TicklerAttachmentParameters.renderedParameterName(DocumentType.HRM)).isEqualTo("renderedHrmNo");
        assertThat(TicklerAttachmentParameters.renderedParameterName(DocumentType.FORM)).isEqualTo("renderedFormNo");
    }

    @Test
    @DisplayName("should return no rendered list for a page that predates it")
    void shouldReturnNullRendered_whenRenderedMarkerMissing() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("renderedDocNo", "11");

        assertThat(TicklerAttachmentParameters.readRendered(request)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"DOC,DOC", "doc,DOC", "HRM,HRM", "HL7,LAB", "MDS,LAB", "CML,LAB", "BCP,LAB"})
    @DisplayName("should map legacy forward-from-document codes to attachment types")
    void shouldMapLegacyDocType_toDocumentType(String legacy, DocumentType expected) {
        assertThat(TicklerAttachmentParameters.fromLegacyDocType(legacy)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should not guess an attachment type for blank or unknown legacy codes")
    void shouldReturnNull_forUnknownLegacyDocType() {
        assertThat(TicklerAttachmentParameters.fromLegacyDocType(null)).isNull();
        assertThat(TicklerAttachmentParameters.fromLegacyDocType("  ")).isNull();
        assertThat(TicklerAttachmentParameters.fromLegacyDocType("XYZ")).isNull();
    }

    @Test
    @DisplayName("should qualify lab ids with their source and read a bare id as HL7")
    void shouldRoundTripLabValue_withSource() {
        assertThat(TicklerAttachmentParameters.labValue("MDS", "77")).isEqualTo("MDS:77");
        assertThat(TicklerAttachmentParameters.labValue(null, "77")).isEqualTo("HL7:77");
        assertThat(TicklerAttachmentParameters.labValue(" ", "77")).isEqualTo("HL7:77");
        assertThat(TicklerAttachmentParameters.parseLabValue("MDS:77")).containsExactly("MDS", "77");
        assertThat(TicklerAttachmentParameters.parseLabValue(" CML : 5 ")).containsExactly("CML", "5");
        assertThat(TicklerAttachmentParameters.parseLabValue("77")).containsExactly("HL7", "77");
    }

    @ParameterizedTest
    @CsvSource({"HL7,HL7", "hl7,HL7", "MDS,MDS", "cml,CML", "bcp,BCP"})
    @DisplayName("should resolve legacy lab codes to the canonical source constant")
    void shouldResolveLegacyLabSource_toCanonicalCode(String legacy, String expected) {
        assertThat(TicklerAttachmentParameters.legacyLabSource(legacy)).isEqualTo(expected);
        assertThat(TicklerAttachmentParameters.legacyLabSource("DOC")).isNull();
        assertThat(TicklerAttachmentParameters.legacyLabSource(null)).isNull();
    }

    @Test
    @DisplayName("should reject blank or half-empty lab values")
    void shouldRejectLabValue_whenMalformed() {
        assertThatThrownBy(() -> TicklerAttachmentParameters.parseLabValue(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TicklerAttachmentParameters.parseLabValue("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TicklerAttachmentParameters.parseLabValue(":77")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TicklerAttachmentParameters.parseLabValue("MDS:")).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"DOC:5", "HRM:5", "XYZ:5", "EFORM:5"})
    @DisplayName("should refuse a lab value whose source is not a lab source")
    void shouldRejectLabValue_whenSourceIsNotALabSource(String value) {
        // patientLabRouting also holds DOC rows; a document id must not pass as a lab.
        assertThatThrownBy(() -> TicklerAttachmentParameters.parseLabValue(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("malformed lab attachment id");
    }

    @Test
    @DisplayName("should canonicalise the lab source spelling")
    void shouldCanonicaliseLabSource_whenParsingLabValue() {
        assertThat(TicklerAttachmentParameters.parseLabValue("mds:77")).containsExactly("MDS", "77");
        assertThat(TicklerAttachmentParameters.parseLabValue("Bcp:9")).containsExactly("BCP", "9");
    }

    @Test
    @DisplayName("should map ticklerdocs rows back to the legacy viewer codes")
    void shouldMapDocType_toLegacyTableName() {
        assertThat(TicklerLinkDTO.legacyTableName(row("D", null))).isEqualTo("DOC");
        assertThat(TicklerLinkDTO.legacyTableName(row("H", null))).isEqualTo("HRM");
        assertThat(TicklerLinkDTO.legacyTableName(row("E", null))).isEqualTo("EFORM");
        assertThat(TicklerLinkDTO.legacyTableName(row("F", null))).isEqualTo("FORM");
        assertThat(TicklerLinkDTO.legacyTableName(row("L", "MDS"))).isEqualTo("MDS");
        // A lab row without a recorded source defaults to the HL7 viewer.
        assertThat(TicklerLinkDTO.legacyTableName(row("L", null))).isEqualTo("HL7");
    }

    @Test
    @DisplayName("should carry id, tickler, type and lab source into the list DTO")
    void shouldBuildLinkDto_fromTicklerDocs() {
        TicklerDocs stored = row("L", "CML");
        stored.setId(9);

        TicklerLinkDTO dto = TicklerLinkDTO.fromTicklerDocs(stored);

        assertThat(dto.getId()).isEqualTo(9);
        assertThat(dto.getTicklerNo()).isEqualTo(42);
        assertThat(dto.getTableName()).isEqualTo("CML");
        assertThat(dto.getTableId()).isEqualTo(77L);
        assertThat(dto.getDocType()).isEqualTo("L");
        assertThat(dto.getLabType()).isEqualTo("CML");
    }

    private static TicklerDocs row(String docType, String labType) {
        TicklerDocs row = new TicklerDocs(42, 77, docType, "999998");
        row.setLabType(labType);
        return row;
    }
}
