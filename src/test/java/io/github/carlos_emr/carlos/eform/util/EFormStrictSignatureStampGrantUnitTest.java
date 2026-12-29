/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImageController;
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
        EFormValue signer = new EFormValue();
        signer.setVarName("current_user_id");
        signer.setVarValue(SIGNER);
        EFormRenderTokenService tokens = EFormRenderTokenService.getInstance();
        EFormRenderTokenService.RenderToken token = tokens.issue(77, LAST_AUTHOR);

        try (var files = mockStatic(DisplayImageController.class)) {
            files.when(() -> DisplayImageController.getImageFile("consult_sig_" + SIGNER + ".png"))
                    .thenReturn(images.resolve("consult_sig_" + SIGNER + ".png").toFile());
            files.when(() -> DisplayImageController.getImageFile("consult_sig_" + LAST_AUTHOR + ".png"))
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
}
