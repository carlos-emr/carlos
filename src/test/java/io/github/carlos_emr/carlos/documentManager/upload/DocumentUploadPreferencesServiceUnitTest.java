/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class DocumentUploadPreferencesServiceUnitTest {
    private static final String USER = "999998";

    @Mock
    private UserPropertyDAO properties;
    @InjectMocks
    private DocumentUploadPreferencesService service;

    private void chosen(String name, String value) {
        UserProperty property = new UserProperty();
        property.setValue(value);
        when(properties.getProp(USER, name)).thenReturn(property);
    }

    @ParameterizedTest
    @CsvSource({"incomingDocs, incomingDocs, Fax, Fax", "pendingDocs, pendingDocs, Refile, Refile",
            "elsewhere, pendingDocs, ../etc, Mail", ", pendingDocs, , Mail"})
    void shouldOfferTheUsualPlace_forAChoiceThatIsNone(String destination, String shown, String folder, String shownFolder) {
        chosen(UserProperty.UPLOAD_DOCUMENT_DESTINATION, destination);
        chosen(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER, folder);

        assertThat(service.destinationOf(USER)).isEqualTo(shown);
        assertThat(service.incomingFolderOf(USER)).isEqualTo(shownFolder);
    }

    @Test
    void shouldLockTheProvider_beforeItLooksForAnEarlierChoice() {
        when(properties.lockProviderPreferences(USER)).thenReturn(true);

        service.chooseDestination(USER, UserProperty.INCOMINGDOCS);

        InOrder order = inOrder(properties);
        order.verify(properties).lockProviderPreferences(USER);
        order.verify(properties).getProp(USER, UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        order.verify(properties).saveProp(USER, UserProperty.UPLOAD_DOCUMENT_DESTINATION, UserProperty.INCOMINGDOCS);
    }

    @Test
    void shouldStoreNothing_forTheSameChoice() {
        when(properties.lockProviderPreferences(USER)).thenReturn(true);
        chosen(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER, "Fax");

        service.chooseIncomingFolder(USER, "Fax");

        verify(properties, never()).saveProp(anyString(), anyString(), any());
    }

    @Test
    void shouldRefuseAValue_whenThePageDoesNotOfferIt() {
        assertThatThrownBy(() -> service.chooseDestination(USER, "elsewhere")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.chooseIncomingFolder(USER, "../etc")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(properties);
    }
}
