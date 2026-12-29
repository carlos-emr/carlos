/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao.DocumentType;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link DocumentBlockLoader}: the legacy Documents box's rows, order and viewers.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("DocumentBlockLoader")
class DocumentBlockLoaderUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private LoggedInInfo info;
    private List<EDoc> stored;
    private AtomicInteger reads;
    private DocumentBlockLoader loader;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        stored = new ArrayList<>();
        reads = new AtomicInteger();
        loader = new DocumentBlockLoader(security, (who, demographicNo) -> {
            reads.incrementAndGet();
            assertThat(demographicNo).isEqualTo(2);
            return stored;
        }, Set.of("12")::contains);
        when(security.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("2"))).thenReturn(true);
        // The module gate of the eConsult box: no row hides it.
        when(createAndRegisterMock(SecObjPrivilegeDao.class).findByObjectNames(any())).thenReturn(List.of());
    }

    /** Gives the reader the eConsult box, which lists the eConsult reports itself. */
    private void showEconsultBox() {
        when(security.isAllowedAccessToPatientRecord(info, 2)).thenReturn(true);
        when(security.hasPrivilege(info, "_con", "r", "2")).thenReturn(true);
        for (String object : List.of("_con", "_edoc", "_newCasemgmt.documents")) {
            when(security.hasPrivilege(info, object, "r", null)).thenReturn(true);
        }
    }

    private static EDoc document(String id, String description, String type, String date, String contentType) {
        EDoc document = new EDoc();
        document.setDocId(id);
        document.setDescription(description);
        document.setType(type);
        document.setObservationDate(date);
        document.setContentType(contentType);
        return document;
    }

    @Test
    @DisplayName("should answer NO_ACCESS without listing documents when _edoc read is missing")
    void shouldReturnNoAccess_whenEdocReadMissing() {
        when(security.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("2"))).thenReturn(false);

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        assertThat(reads).hasValue(0);
    }

    @Test
    @DisplayName("should list newest first, undated last, and leave eConsult documents to their own box")
    void shouldListNewestFirst_withoutEconsults() {
        showEconsultBox();
        stored.add(document("10", "FAKE old x-ray", "radiology", "2020-01-01", "application/pdf"));
        stored.add(document("11", "FAKE undated", "", "", "text/html"));
        stored.add(document("12", "FAKE recent consult", "consult", "2025-06-01", "application/pdf"));
        stored.add(document("13", "FAKE eConsult", DocumentType.ECONSULT.getName(), "2025-07-01", "application/pdf"));

        RowBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.OK);
        assertThat(dto.items()).extracting(RowBlockDto.Row::title)
                .containsExactly("FAKE recent consult", "FAKE old x-ray", "FAKE undated");
        assertThat(dto.items().get(0).date()).isEqualTo("2025-06-01");
        assertThat(dto.items().get(0).details()).as("the document type is a labelled detail")
                .contains(new RowBlockDto.Detail("type", "consult"));
        assertThat(dto.items().get(0).path()).isEqualTo("/documentManager/ViewShowDocument?inWindow=true&segmentID=12");
        assertThat(dto.items().get(2).date()).isEmpty();
    }

    @Test
    @DisplayName("should carry the urgent and abnormal flags")
    void shouldCarryFlags_forUrgentAndAbnormalDocuments() {
        EDoc abnormal = document("10", "FAKE abnormal", "lab", "2025-01-01", "application/pdf");
        abnormal.setAbnormal("true");
        stored.add(abnormal);
        stored.add(document("12", "FAKE urgent", "lab", "2024-01-01", "application/pdf"));

        List<RowBlockDto.Row> items = loader.load(info, 2).items();

        assertThat(items.get(0).flags()).containsExactly(RowFlag.ABNORMAL);
        assertThat(items.get(1).flags()).containsExactly(RowFlag.URGENT);
    }

    @Test
    @DisplayName("should open a PDF in the PDF viewer and anything else in the document display, ids encoded")
    void shouldBuildLegacyViewerPaths_byContentType() {
        assertThat(DocumentBlockLoader.viewerPath(document("10", "d", "", "", "application/pdf"), "999998"))
                .isEqualTo("/documentManager/ViewShowDocument?inWindow=true&segmentID=10");
        assertThat(DocumentBlockLoader.viewerPath(document("1&x=2", "d", "", "", "text/html"), "999998"))
                .isEqualTo("/documentManager/ManageDocument?method=display&doc_no=1%26x%3D2&providerNo=999998");
    }

    @Test
    @DisplayName("should answer EMPTY when only eConsult documents are on file")
    void shouldReturnEmpty_whenOnlyEconsults() {
        showEconsultBox();
        stored.add(document("13", "FAKE eConsult", DocumentType.ECONSULT.getName(), "2025-07-01", "application/pdf"));

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
    }

    @Test
    @DisplayName("should list eConsult documents here for a reader who does not get the eConsult box")
    void shouldListEconsults_whenTheReaderHasNoEconsultBox() {
        stored.add(document("10", "FAKE x-ray", "radiology", "2020-01-01", "application/pdf"));
        stored.add(document("13", "FAKE eConsult", DocumentType.ECONSULT.getName(), "2025-07-01", "application/pdf"));

        assertThat(loader.load(info, 2).items()).extracting(RowBlockDto.Row::title)
                .containsExactly("FAKE eConsult", "FAKE x-ray");
    }
}
