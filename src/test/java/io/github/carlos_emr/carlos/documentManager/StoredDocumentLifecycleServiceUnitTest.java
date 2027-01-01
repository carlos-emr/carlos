/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit tests for {@link StoredDocumentLifecycleService}. */
@Tag("unit")
@Tag("documentManager")
class StoredDocumentLifecycleServiceUnitTest {

    private final DocumentDao documents = mock(DocumentDao.class);
    private final CtlDocumentDao controls = mock(CtlDocumentDao.class);
    private final StoredDocumentLifecycleService service = new StoredDocumentLifecycleService(documents, controls);

    @Test
    void shouldMarkDocumentDeleted_whenDocumentExists() {
        Document document = new Document();
        document.setStatus('A');
        when(documents.find(42)).thenReturn(document);

        service.deleteDocument(42);

        assertThat(document.getStatus()).isEqualTo('D');
        verify(documents).merge(document);
    }

    @Test
    void shouldDoNothing_whenDeletingMissingDocument() {
        service.deleteDocument(99);

        verify(documents, never()).merge(any());
    }

    @Test
    void shouldRestoreStatusFromControlRow_whenControlStatusIsPresent() {
        Document document = new Document();
        document.setStatus('D');
        CtlDocument control = new CtlDocument();
        control.setStatus("A");
        when(controls.getCtrlDocument(42)).thenReturn(control);
        when(documents.find(42)).thenReturn(document);

        service.undeleteDocument(42);

        assertThat(document.getStatus()).isEqualTo('A');
        verify(documents).merge(document);
    }

    @Test
    void shouldLeaveDocumentUntouched_whenControlStatusIsMissingOrBlank() {
        Document document = new Document();
        document.setStatus('D');
        when(documents.find(42)).thenReturn(document);

        service.undeleteDocument(42);

        CtlDocument blank = new CtlDocument();
        blank.setStatus("");
        when(controls.getCtrlDocument(42)).thenReturn(blank);
        service.undeleteDocument(42);

        assertThat(document.getStatus()).isEqualTo('D');
        verify(documents, never()).merge(any());
    }
}
