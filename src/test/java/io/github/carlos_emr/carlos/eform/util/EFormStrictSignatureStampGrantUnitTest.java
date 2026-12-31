/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.eform.EFormStampSigner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The eForm Generator saves the signer of a "Strict User Signatures" form as {@code current_user_id}.
 * The PDF has to show that provider's stamp, also when somebody else saved the form afterwards.
 */
@Tag("unit")
@Tag("eform")
@DisplayName("Signature stamp of a strict eForm in the PDF")
class EFormStrictSignatureStampGrantUnitTest extends CarlosUnitTestBase {
    private static final String SIGNER = "900001";
    private static final String LAST_AUTHOR = "900002";

    @TempDir
    Path images;

    @Test
    @DisplayName("should allow the signer's stamp and not the last author's")
    void shouldAllowTheSignersStamp_whenSomebodyElseSavedTheForm() throws Exception {
        for (String provider : List.of(SIGNER, LAST_AUTHOR)) {
            Files.write(images.resolve("consult_sig_" + provider + ".png"), new byte[]{1});
        }
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn(LAST_AUTHOR);
        when(form.getStampSigner()).thenReturn(SIGNER);
        EFormValue signer = new EFormValue();
        signer.setVarName("current_user_id");
        signer.setVarValue(SIGNER);
        EFormRenderTokenService tokens = EFormRenderTokenService.getInstance();
        EFormRenderTokenService.RenderToken token = tokens.issue(77, LAST_AUTHOR);

        try (var files = mockStatic(DisplayImage2Action.class)) {
            files.when(() -> DisplayImage2Action.getImageFile("consult_sig_" + SIGNER + ".png"))
                    .thenReturn(images.resolve("consult_sig_" + SIGNER + ".png").toFile());
            files.when(() -> DisplayImage2Action.getImageFile("consult_sig_" + LAST_AUTHOR + ".png"))
                    .thenReturn(images.resolve("consult_sig_" + LAST_AUTHOR + ".png").toFile());
            EFormPdfRenderGrantScanner.populateRenderGrants(
                    "<html><body><script>var s = 'consult_sig_' + n + '.png';</script></body></html>",
                    form, List.of(signer), token);

            assertThat(tokens.peek(token).allowsAsset("consult_sig_" + SIGNER + ".png")).isTrue();
            assertThat(tokens.peek(token).allowsAsset("consult_sig_" + LAST_AUTHOR + ".png")).isFalse();
        } finally {
            tokens.invalidate(token);
        }
    }

    @Test
    void shouldRejectForgedSigner_whenCreatingOrRevisingForm() {
        assertThatThrownBy(() -> EFormStampSigner.verify(SIGNER, LAST_AUTHOR, null, null))
                .isInstanceOf(SecurityException.class);
        EFormData prior = new EFormData();
        prior.setProviderNo(LAST_AUTHOR);
        // A copy from before signers were recorded can be saved again, without a signer: its stamp stays off the PDF.
        assertThat(EFormStampSigner.verify(SIGNER, LAST_AUTHOR, prior, SIGNER)).isNull();
        prior.setStampSigner(EFormStampSigner.verify(SIGNER, SIGNER, null, null));
        assertThat(EFormStampSigner.verify(SIGNER, LAST_AUTHOR, prior, SIGNER)).isEqualTo(SIGNER);
        assertThatThrownBy(() -> EFormStampSigner.verify("900003", LAST_AUTHOR, prior, SIGNER))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldDenyUnverifiedStamp_whenLegacySignerDiffersFromAuthor() throws Exception {
        String name = "consult_sig_" + SIGNER + ".png";
        Files.write(images.resolve(name), new byte[]{1});
        EForm form = mock(EForm.class);
        when(form.getProviderNo()).thenReturn(LAST_AUTHOR);
        EFormValue forged = new EFormValue();
        forged.setVarName("current_user_id");
        forged.setVarValue(SIGNER);
        EFormRenderTokenService tokens = EFormRenderTokenService.getInstance();
        var token = tokens.issue(77, LAST_AUTHOR);
        try (var files = mockStatic(DisplayImage2Action.class)) {
            files.when(() -> DisplayImage2Action.getImageFile(name)).thenReturn(images.resolve(name).toFile());
            EFormPdfRenderGrantScanner.populateRenderGrants(
                    "<script>var s = 'consult_sig_' + n + '.png';</script>", form, List.of(forged), token);
            assertThat(tokens.peek(token).allowsAsset(name)).isFalse();
        } finally {
            tokens.invalidate(token);
        }
    }
}
