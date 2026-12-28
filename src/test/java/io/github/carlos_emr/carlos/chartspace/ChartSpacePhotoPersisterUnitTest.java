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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * Unit tests for {@link ChartSpacePhotoPersister}: which bytes are accepted as a photo, and the
 * document a photo is filed as.
 */
@Tag("unit")
@DisplayName("ChartSpacePhotoPersister")
class ChartSpacePhotoPersisterUnitTest {

    static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0, 0x10, 'J', 'F', 'I', 'F', 0, 1};
    /** A PNG's signature and the start of its first chunk: recognised, but not a whole image. */
    static final byte[] PNG_HEADER_ONLY = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0x0d};
    /** A whole PNG with no metadata (IHDR and IEND only, fake CRCs): stored byte for byte. */
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a,
        0, 0, 0, 0x0d, 'I', 'H', 'D', 'R', 0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0, 1, 2, 3, 4,
        0, 0, 0, 0, 'I', 'E', 'N', 'D', 5, 6, 7, 8};
    static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

    private DocumentManager documents;
    private LoggedInInfo info;
    private ChartSpacePhotoPersister persister;
    private DemographicManager demographics;

    @BeforeEach
    void setUp() throws Exception {
        documents = mock(DocumentManager.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(documents.createDocument(eq(info), any(Document.class), eq(2), isNull(), any(byte[].class)))
                .thenAnswer(call -> {
                    Document document = call.getArgument(1);
                    document.setDocumentNo(77);
                    return document;
                });
        demographics = mock(DemographicManager.class);
        persister = new ChartSpacePhotoPersister(documents, demographics);
    }

    @Test
    @DisplayName("should recognise JPEG, PNG and WebP by their first bytes, and nothing else")
    void shouldRecogniseImages_byTheirFirstBytes() {
        assertThat(ChartSpacePhotoPersister.kindOf(JPEG)).contains(ChartSpacePhotoPersister.ImageKind.JPEG);
        assertThat(ChartSpacePhotoPersister.kindOf(PNG)).contains(ChartSpacePhotoPersister.ImageKind.PNG);
        assertThat(ChartSpacePhotoPersister.kindOf(PNG_HEADER_ONLY)).contains(ChartSpacePhotoPersister.ImageKind.PNG);
        assertThat(ChartSpacePhotoPersister.kindOf(WEBP)).contains(ChartSpacePhotoPersister.ImageKind.WEBP);
        assertThat(ChartSpacePhotoPersister.kindOf("<svg xmlns='x'></svg>".getBytes())).isEmpty();
        assertThat(ChartSpacePhotoPersister.kindOf("%PDF-1.7 0000".getBytes())).isEmpty();
        assertThat(ChartSpacePhotoPersister.kindOf(new byte[] {(byte) 0xff, (byte) 0xd8})).isEmpty();
        assertThat(ChartSpacePhotoPersister.kindOf(null)).isEmpty();
    }

    @Test
    @DisplayName("should file a photo as an unrouted photo document with a made-up name")
    void shouldFilePhoto_asPhotoDocument() throws Exception {
        var receipt = persister.save(info, 2, PNG).orElseThrow();
        assertThat(receipt.id()).isEqualTo(77);

        ArgumentCaptor<Document> saved = ArgumentCaptor.forClass(Document.class);
        verify(documents).createDocument(eq(info), saved.capture(), eq(2), isNull(), eq(PNG));
        Document document = saved.getValue();
        assertThat(document.getDoctype()).isEqualTo("photo");
        assertThat(document.getContenttype()).isEqualTo("image/png");
        assertThat(document.getDocfilename()).matches("photo-\\d{8}-\\d{6}\\.png");
        assertThat(receipt.description()).isEqualTo(document.getDocdesc());
        assertThat(document.getDocdesc()).startsWith("Photo ");
        assertThat(document.getSource()).isEqualTo("ChartSpace");
        assertThat(document.getResponsible()).isEqualTo("999998");
        assertThat(document.getStatus()).isEqualTo(Document.STATUS_ACTIVE);
    }

    @Test
    @DisplayName("should store nothing for bytes that are not an image, or too many")
    void shouldStoreNothing_forNonImageOrTooLarge() throws Exception {
        assertThat(persister.save(info, 2, "<svg/> padding".getBytes())).isEmpty();
        byte[] huge = Arrays.copyOf(JPEG, ChartSpacePhotoPersister.MAX_BYTES + 1);
        assertThat(persister.save(info, 2, huge)).isEmpty();
        verifyNoInteractions(documents);
    }

    @Test
    @DisplayName("should refuse, storing nothing, a photo whose metadata cannot be removed")
    void shouldStoreNothing_whenMetadataCannotBeRemoved() {
        byte[] gpsBehindBadSegment = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe1, 0x7f, (byte) 0xff,
            'E', 'x', 'i', 'f', 0, 0, 'F', 'A', 'K', 'E', '-', 'g', 'p', 's'};

        for (byte[] unreadable : new byte[][] {JPEG, gpsBehindBadSegment, PNG_HEADER_ONLY, WEBP}) {
            assertThatThrownBy(() -> persister.save(info, 2, unreadable))
                    .isInstanceOf(ChartSpacePhotoPersister.MetadataNotRemovedException.class);
        }
        verifyNoInteractions(documents);
    }

    @Test
    @DisplayName("should say whether the patient exists")
    void shouldTellPatientExists_byTheDemographicRecord() {
        when(demographics.getDemographic(info, 2)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Demographic());

        assertThat(persister.patientExists(info, 2)).isTrue();
        assertThat(persister.patientExists(info, 3)).isFalse();
    }
}
