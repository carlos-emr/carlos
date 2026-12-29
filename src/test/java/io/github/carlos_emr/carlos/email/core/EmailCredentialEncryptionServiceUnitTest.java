/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.email.core;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EmailConfigDao;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.support.GenericApplicationContext;

@Tag("unit")
@Tag("email")
@DisplayName("Encryption of email account credentials at startup")
class EmailCredentialEncryptionServiceUnitTest {
    private final EmailConfigDao dao = mock(EmailConfigDao.class);
    private final EmailCredentialEncryptionService service = new EmailCredentialEncryptionService(dao);
    private final GenericApplicationContext application = new GenericApplicationContext();

    @Test
    @DisplayName("should encrypt every account, also one that sends no email any more")
    void shouldEncryptEveryAccount_whenCarlosStarts() {
        when(dao.findAllIds()).thenReturn(List.of(3, 7));

        service.onStart(new ContextRefreshedEvent(application));

        verify(dao).encryptCredentials(3);
        verify(dao).encryptCredentials(7);
    }

    @Test
    @DisplayName("should let CARLOS start when an account cannot be encrypted")
    void shouldLetCarlosStart_whenAnAccountCannotBeEncrypted() {
        when(dao.findAllIds()).thenReturn(List.of(3));
        doThrow(new IllegalStateException("FAKE")).when(dao).encryptCredentials(3);

        assertThatCode(() -> service.onStart(new ContextRefreshedEvent(application))).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should run once, not again for a context inside the application")
    void shouldDoNothing_forAnInnerContext() {
        service.onStart(new ContextRefreshedEvent(new GenericApplicationContext(application)));

        verifyNoInteractions(dao);
    }
}
