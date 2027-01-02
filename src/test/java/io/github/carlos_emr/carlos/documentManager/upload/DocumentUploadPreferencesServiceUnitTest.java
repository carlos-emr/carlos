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
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.same;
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

        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        InOrder order = inOrder(properties);
        order.verify(properties).lockProviderPreferences(USER);
        order.verify(properties).getPropUncached(USER, UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        order.verify(properties).saveProp(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo(USER);
        assertThat(saved.getValue().getName()).isEqualTo(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        assertThat(saved.getValue().getValue()).isEqualTo(UserProperty.INCOMINGDOCS);
        verify(properties, never()).getProp(anyString(), anyString());
    }

    @Test
    void shouldUpdateExistingRow_whenUncachedChoiceDiffers() {
        when(properties.lockProviderPreferences(USER)).thenReturn(true);
        UserProperty existing = new UserProperty();
        existing.setId(77);
        existing.setProviderNo(USER);
        existing.setName(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        existing.setValue(UserProperty.PENDINGDOCS);
        when(properties.getPropUncached(USER, UserProperty.UPLOAD_DOCUMENT_DESTINATION)).thenReturn(existing);

        service.chooseDestination(USER, UserProperty.INCOMINGDOCS);

        verify(properties).saveProp(same(existing));
        assertThat(existing.getId()).isEqualTo(77);
        assertThat(existing.getValue()).isEqualTo(UserProperty.INCOMINGDOCS);
        verify(properties, never()).getProp(anyString(), anyString());
    }

    @Test
    void shouldStoreNothing_forTheSameChoice() {
        when(properties.lockProviderPreferences(USER)).thenReturn(true);
        UserProperty property = new UserProperty();
        property.setValue("Fax");
        when(properties.getPropUncached(USER, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER)).thenReturn(property);

        service.chooseIncomingFolder(USER, "Fax");

        verify(properties, never()).saveProp(any(UserProperty.class));
        verify(properties, never()).saveProp(anyString(), anyString(), any());
    }

    @Test
    void shouldRefuseUnknownProvider_withoutReadingOrSaving() {
        when(properties.lockProviderPreferences(USER)).thenReturn(false);

        assertThatThrownBy(() -> service.chooseDestination(USER, UserProperty.INCOMINGDOCS))
                .isInstanceOf(SecurityException.class);
        verify(properties, never()).getPropUncached(anyString(), anyString());
        verify(properties, never()).saveProp(any(UserProperty.class));
    }

    @Test
    void shouldRefuseAValue_whenThePageDoesNotOfferIt() {
        assertThatThrownBy(() -> service.chooseDestination(USER, "elsewhere")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.chooseIncomingFolder(USER, "../etc")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(properties);
    }
}
