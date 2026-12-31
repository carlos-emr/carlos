/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

@Tag("unit")
@Tag("admin")
@DisplayName("What Help opens for the clinic")
class HelpLinkServiceUnitTest {

    private final UserPropertyDAO properties = mock(UserPropertyDAO.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final HelpLinkService service = new HelpLinkService(properties, transactions);

    private UserProperty stored(String name, String value) {
        UserProperty property = new UserProperty();
        property.setName(name);
        property.setValue(value);
        when(properties.getProp(name)).thenReturn(property);
        return property;
    }

    @Test
    void shouldReplaceTheOtherSetting_inOneSerializableTransaction() {
        UserProperty details = stored("resource_helpHtml", "<p>FAKE</p>");

        service.saveWebsite("https://help.example/");

        ArgumentCaptor<TransactionDefinition> transaction = ArgumentCaptor.captor();
        var order = inOrder(transactions, properties);
        order.verify(transactions).getTransaction(transaction.capture());
        order.verify(properties).saveProp("resource_baseurl", "https://help.example/");
        order.verify(properties).delete(details);
        order.verify(transactions).commit(any());
        assertThat(transaction.getValue().getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_SERIALIZABLE);
    }

    @Test
    void shouldKeepBothSettings_whenOneOfTheWritesFails() {
        UserProperty website = stored("resource_baseurl", "https://help.example/");
        doThrow(new IllegalStateException("synthetic")).when(properties).delete(website);

        assertThatThrownBy(() -> service.saveDetails("<p>FAKE</p>")).isInstanceOf(IllegalStateException.class);

        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
    }

    @Test
    void shouldPreferTheWebsite_whenBothAreStored() {
        stored("resource_helpHtml", "<p>FAKE</p>");
        assertThat(service.details()).isEqualTo("<p>FAKE</p>");

        stored("resource_baseurl", "https://help.example/");
        assertThat(service.details()).isNull();
        assertThat(service.website()).isEqualTo("https://help.example/");
    }
}
