/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummaryService;
import io.github.carlos_emr.carlos.clinical.summary.SavedSummaryWithdrawalListener.Reason;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.OutboundEmailArchiveDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.lang.reflect.Field;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Deleting a document withdraws its saved AI summaries (S2), and the delete itself never fails because of them.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@Tag("document")
class EDocUtilSavedSummaryWithdrawalUnitTest extends CarlosUnitTestBase {
    private final DocumentDao documents = mock(DocumentDao.class);
    private final CtlDocumentDao links = mock(CtlDocumentDao.class);
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);
    private Object cachedDocumentDao;

    @BeforeEach
    void setUp() throws Exception {
        registerMock(OutboundEmailArchiveDao.class, mock(OutboundEmailArchiveDao.class));
        registerMock(CtlDocumentDao.class, links);
        registerMock(SavedDocumentSummaryService.class, saved);
        // EDocUtil caches its DocumentDao in a static field; point it at this test's mock and put it back after.
        cachedDocumentDao = documentDaoField().get(null);
        documentDaoField().set(null, documents);
        Document document = new Document(42);
        document.setStatus('A');
        // EDocUtil passes an Integer, so it reaches find(Object), not find(int).
        when(documents.find((Object) Integer.valueOf(42))).thenReturn(document);
    }

    @AfterEach
    void restore() throws Exception {
        documentDaoField().set(null, cachedDocumentDao);
    }

    private static Field documentDaoField() throws NoSuchFieldException {
        Field field = EDocUtil.class.getDeclaredField("documentDao");
        field.setAccessible(true);
        return field;
    }

    private void linkedTo(String module, int owner) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK(module, owner, 42));
        when(links.getCtrlDocument(42)).thenReturn(link);
    }

    @Test
    void shouldWithdrawTheOwnersSavedSummaries_whenAPatientDocumentIsDeleted() {
        linkedTo("demographic", 3001);
        EDocUtil.deleteDocument("42");
        verify(documents).merge(any(Document.class));
        verify(saved).withdrawDocumentIfEnabled(42, 3001, Reason.DOCUMENT_DELETED);
    }

    @Test
    void shouldWithdrawNothing_whenTheDocumentBelongsToAProvider() {
        linkedTo("provider", 999998);
        EDocUtil.deleteDocument("42");
        verify(documents).merge(any(Document.class));
        verify(saved, never()).withdrawDocumentIfEnabled(anyInt(), anyInt(), any());
    }

    @Test
    void shouldStillDeleteTheDocument_whenTheWithdrawalFails() {
        linkedTo("demographic", 3001);
        when(saved.withdrawDocumentIfEnabled(anyInt(), anyInt(), any())).thenThrow(new IllegalStateException("FAKE table missing"));
        EDocUtil.deleteDocument("42");
        verify(documents).merge(any(Document.class));
        assertThat(documents.find((Object) Integer.valueOf(42)).getStatus()).isEqualTo('D');
    }
}
