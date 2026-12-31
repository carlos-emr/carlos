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
package io.github.carlos_emr.carlos.documentManager;

import java.lang.reflect.Field;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Issue #4817: replacing a document's file from its Edit popup. {@link EDocUtil#editDocumentSQL} copied
 * the new file's name, content type and content date to the document row, but not its page count, so
 * the inbox view, the document display and Split kept showing the old file's pages.
 *
 * @since 2026-10-17
 */
@Tag("unit")
@Tag("document")
@DisplayName("EDocUtil.editDocumentSQL page count on a file replacement (#4817)")
class EDocUtilEditDocumentPageCountUnitTest extends CarlosUnitTestBase {

    private static final int DOCUMENT_NO = 7;

    private final DocumentDao documentDao = mock(DocumentDao.class);
    private final Document stored = new Document();
    private Field cachedDocumentDao;
    private Object previousDocumentDao;

    @BeforeEach
    void setUp() throws Exception {
        // EDocUtil caches its DAO in a static field the first time any caller asks, so an earlier test's
        // DAO may be there already. Put this test's mock in and restore the previous one afterwards.
        cachedDocumentDao = EDocUtil.class.getDeclaredField("documentDao");
        cachedDocumentDao.setAccessible(true);
        previousDocumentDao = cachedDocumentDao.get(null);
        cachedDocumentDao.set(null, documentDao);

        stored.setDocumentNo(DOCUMENT_NO);
        stored.setDocfilename("20261016120000FAKE-original.pdf");
        stored.setContenttype("application/pdf");
        stored.setNumberofpages(1);
        // editDocumentSQL looks the row up with an Integer, which is the find(Object) overload.
        when(documentDao.find((Object) Integer.valueOf(DOCUMENT_NO))).thenReturn(stored);
    }

    @AfterEach
    void tearDown() throws Exception {
        cachedDocumentDao.set(null, previousDocumentDao);
    }

    /** The document as the Edit popup's save builds it, with a file name only when a file was chosen. */
    private static EDoc edited(String fileName) {
        EDoc edoc = new EDoc("FAKE-document", "others", fileName, "", "999998", "999998", "", 'A',
                "2026-10-17", "", "", "demographic", "1");
        edoc.setDocId(String.valueOf(DOCUMENT_NO));
        edoc.setReceivedDate("2026-10-17");
        return edoc;
    }

    private Document merged() {
        ArgumentCaptor<Document> captor = ArgumentCaptor.forClass(Document.class);
        verify(documentDao).merge(captor.capture());
        return captor.getValue();
    }

    @Test
    void shouldKeepUploadTime_whenDescriptionChangesTheNextDay() {
        stored.setContentdatetime(java.sql.Timestamp.valueOf("2026-10-16 10:30:00"));
        var edit = edited("");
        edit.setDescription("FAKE revised description");
        edit.setDateTimeStampAsDate(java.sql.Timestamp.valueOf("2026-10-17 14:00:00"));

        EDocUtil.editDocumentSQL(edit, false);

        Document saved = merged();
        assertThat(saved.getDocdesc()).isEqualTo("FAKE revised description");
        assertThat(saved.getUpdatedatetime()).isEqualTo(edit.getDateTimeStampAsDate());
        assertThat(saved.getContentdatetime()).isEqualTo(java.sql.Timestamp.valueOf("2026-10-16 10:30:00"));
    }

    @Test
    void shouldKeepPartialReportTiming_whenAReplacementHasAnUploadTimeAndReceiptDate() {
        stored.setCdsContentPrecision("MONTH");
        EDocUtil.editDocumentSQL(edited("FAKE-R.pdf"), false);

        Document saved = merged();
        assertThat(saved.getReceivedDate()).isNotNull();
        assertThat(saved.getCdsContentPrecision()).isEqualTo("MONTH");
        assertThat(saved.getContentdatetime()).isNull();
    }

    @Test
    @DisplayName("should store the replacement's page count when a new file is chosen")
    void shouldStoreReplacementPageCount_whenFileIsReplaced() {
        EDoc edoc = edited("FAKE-R.pdf");
        edoc.setContentType("application/pdf");
        edoc.setNumberOfPages(3);
        edoc.setContentDateTime(java.sql.Timestamp.valueOf("2026-10-17 09:15:00"));

        EDocUtil.editDocumentSQL(edoc, false);

        Document saved = merged();
        assertThat(saved.getDocfilename()).isEqualTo(edoc.getFileName());
        assertThat(saved.getNumberofpages()).isEqualTo(3);
        assertThat(saved.getContentdatetime()).isEqualTo(edoc.getContentDateTime());
    }

    @Test
    @DisplayName("should keep the stored page count when no new file is chosen")
    void shouldKeepPageCount_whenNoFileIsChosen() {
        EDocUtil.editDocumentSQL(edited(""), false);

        Document saved = merged();
        assertThat(saved.getDocfilename()).isEqualTo("20261016120000FAKE-original.pdf");
        assertThat(saved.getNumberofpages()).isEqualTo(1);
    }

    @Test
    void shouldPersistEditedObservationDate_whenReviewingDocument() {
        var edit = edited("");
        edit.setObservationDate("2026-10-12");
        edit.setReviewerId("999998");
        edit.setReviewDateTime("2026-10-18 09:30:00");
        EDocUtil.editDocumentSQL(edit, true);

        Document saved = merged();
        assertThat(saved.getObservationdate()).isEqualTo(java.sql.Date.valueOf("2026-10-12"));
        assertThat(saved.getReviewer()).isEqualTo("999998");
        assertThat(saved.getReviewdatetime()).isEqualTo("2026-10-18T09:30:00");
    }
}
