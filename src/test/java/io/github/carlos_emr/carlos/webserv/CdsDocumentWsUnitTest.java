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
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real local Metro SOAP fault/serialization boundary, including refusal before any report file read. */
@Tag("unit")
class CdsDocumentWsUnitTest extends CarlosSoapTestBase {
    @Mock private DocumentManager documents;
    private io.github.carlos_emr.carlos.commn.dao.DocumentDao metadata;

    @Override
    protected Object getServiceBean() {
        metadata = unfiledDocumentFixtures();
        var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilege(
                        any(LoggedInInfo.class), eq("_edoc"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        when(security.hasPrivilegeReadOnlyOrThrow(
                        any(LoggedInInfo.class), eq("_edoc"), eq("r"), nullable(String.class)))
                .thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class, security);
        registerMock(io.github.carlos_emr.carlos.managers.ProgramManager2.class,
                mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class));
        var service = new DocumentWs();
        injectDependency(service, "documentManager", documents);
        injectDependency(service, "securityInfoManager", security);
        return service;
    }

    @Override
    protected Class<?> getServiceInterface() {
        return DocumentWs.class;
    }

    private Document storedDocument(int id) {
        Document document = spy(new Document(id));
        when(metadata.find(id)).thenReturn(document);
        return document;
    }

    @Test
    void shouldFaultBeforeBinaryFileLoading_whenImportedReportUsesTheSingleDocumentEndpoint()
            throws Exception {
        Document imported = storedDocument(123);
        imported.setCdsContentPrecision("UNKNOWN");
        when(documents.getDocument(any(LoggedInInfo.class), eq(123))).thenReturn(imported);
        assertThatThrownBy(() -> createClient(DocumentWs.class).getDocument(123))
                .hasMessageContaining("legacy export cannot represent");
        verify(imported, never()).getDocumentFileContentsAsBytes();
    }

    @Test
    void shouldFaultBeforeLoadingAnySelectedBinary_whenAnIncrementalPageContainsAnImportedReport()
            throws Exception {
        Document ordinary = storedDocument(1);
        Document imported = storedDocument(2);
        imported.setCdsContentPrecision("YEAR");
        when(documents.getDocumentsUpdateAfterDateForSync(
                        any(LoggedInInfo.class), any(Date.class), eq(10), any()))
                .thenAnswer(call -> call.<Function<List<Document>, List<Document>>>getArgument(3).apply(List.of(ordinary, imported)));
        assertThatThrownBy(
                        () ->
                                createClient(DocumentWs.class)
                                        .getDocumentsUpdateAfterDate(new Date(), 10))
                .hasMessageContaining("legacy export cannot represent");
        verify(ordinary, never()).getDocumentFileContentsAsBytes();
        verify(imported, never()).getDocumentFileContentsAsBytes();
    }

    @Test
    void shouldReturnAnOrdinaryNativeDocument_whenTheSourcePrecisionMarkerIsAbsent()
            throws Exception {
        Document ordinary = storedDocument(123);
        ordinary.setContentdatetime(new Date(123000));
        doReturn(new byte[] {1, 2, 3}).when(ordinary).getDocumentFileContentsAsBytes();
        when(documents.getDocument(any(LoggedInInfo.class), eq(123))).thenReturn(ordinary);
        DocumentTransfer transfer = createClient(DocumentWs.class).getDocument(123);
        assertThat(transfer.getDocumentNo()).isEqualTo(123);
        assertThat(transfer.getFileContents()).containsExactly(1, 2, 3);
        assertThat(transfer.getCdsContentPrecision()).isNull();
        assertThat(transfer.getContentdatetime()).isEqualTo(new Date(123000));
    }
}
