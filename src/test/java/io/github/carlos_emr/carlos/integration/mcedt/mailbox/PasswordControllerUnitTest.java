/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The page that changes the password with which CARLOS signs in to MCEDT.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("mcedt")
class PasswordControllerUnitTest extends CarlosUnitTestBase {

    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();
    private UserPropertyDAO properties;
    private DelegateFactory factory;

    @BeforeEach
    void createDao() {
        properties = createAndRegisterMock(UserPropertyDAO.class);
        factory = mock(DelegateFactory.class);
    }

    @Test
    void shouldStoreTheEncryptedPassword_andSignInWithItFromNowOn() throws Exception {
        try (var encryption = mockStatic(EncryptionUtils.class)) {
            encryption.when(() -> EncryptionUtils.encrypt("FAKE-secret ")).thenReturn("FAKE-encrypted");

            change("FAKE-secret ", "FAKE-secret ");

            verify(properties).replaceMcedtPassword(UserProperty.MCEDT_PASSWORD_PREFIX + "FAKE-encrypted");
            verify(factory).refreshDelegates();
        }
        assertThat(messages.errors()).isEmpty();
        assertThat(((PasswordViewModel) model.get("page")).passwordChanged()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({", FAKE-secret, Password is required.", "'', '', Password is required.",
            "'  ', '  ', Password is required.",
            "FAKE-secret, , Your new password does not match the confirmed password. Please try again.",
            "FAKE-secret, FAKE-Secret, Your new password does not match the confirmed password. Please try again."})
    void shouldKeepTheOldPassword_whenTheNewOneIsMissingOrNotConfirmed(String password, String confirmation,
            String reason) throws Exception {
        change(password, confirmation);

        verifyNoInteractions(properties);
        assertThat(messages.errors()).containsExactly(reason);
        assertThat(((PasswordViewModel) model.get("page")).passwordChanged()).isFalse();
    }

    private void change(String password, String confirmation) throws Exception {
        assertThat(new PasswordController(new McedtPasswordService(properties), factory).change(password, confirmation, model, messages))
                .isEqualTo("mcedt/mailbox/changepass");
    }
}
