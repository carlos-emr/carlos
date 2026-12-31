/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.provider.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("provider")
class ProviderTextSignatureServiceUnitTest extends CarlosUnitTestBase {

    private final ProviderExtDao dao = mock(ProviderExtDao.class);
    private final ProviderTextSignatureService signatures = new ProviderTextSignatureService(dao);

    private ProviderExt stored(String signature) {
        ProviderExt existing = new ProviderExt();
        existing.setProviderNo("999998");
        existing.setSignature(signature);
        when(dao.find("999998")).thenReturn(existing);
        return existing;
    }

    @Test
    void shouldUpdateTheExistingRow_whenItsSignatureIsNull() {
        ProviderExt existing = stored(null);

        signatures.save("999998", "FAKE Signature");

        assertThat(existing.getSignature()).isEqualTo("FAKE Signature");
        verify(dao).merge(existing);
        verify(dao, never()).persist(any());
    }

    @Test
    void shouldCreateARow_forTheFirstSignature() {
        signatures.save("999998", "FAKE Signature");

        verify(dao).persist(ArgumentMatchers.<ProviderExt>argThat(created ->
                "999998".equals(created.getProviderNo()) && "FAKE Signature".equals(created.getSignature())));
        verify(dao, never()).merge(any());
    }

    @Test
    void shouldStoreNothing_ofATextThatIsTooLong() {
        assertThatThrownBy(() -> signatures.save("999998", "s".repeat(256))).isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(dao);
    }

    /** An empty signature is a choice; without a signature the pages print the name of the provider. */
    @Test
    void shouldTellAnEmptySignature_fromNoSignature() {
        assertThat(signatures.find("999998")).isNull();
        stored(null);
        assertThat(signatures.find("999998")).isNull();
        stored("");
        assertThat(signatures.find("999998")).isEmpty();
    }
}
