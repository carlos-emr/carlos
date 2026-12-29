/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.gate;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class MultiPageDocDisplayAccessPolicyUnitTest {

    @Test
    void shouldUseStoredDocumentReadGate_forTheDirectPopupRoute() {
        assertThat(PageRoutes.of("/documentManager/ViewMultiPageDocDisplay").controllerType())
                .isEqualTo(ViewStoredDocumentReadController.class);
        assertThat(PageRoutes.of("/documentManager/DocumentDelete").page("closePopup"))
                .isEqualTo("/WEB-INF/jsp/common/closenreload.jsp");
    }

    @Test
    void shouldPostTheDeleteOutsideTheView_whenThePopupOffersDeletion() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp"));
        assertThat(jsp)
                .doesNotContain("EDocUtil.deleteDocument", "getParameter(\"delDocumentNo\")")
                .containsSubsequence("function checkDelete(", "form.method = 'post'",
                        "/documentManager/DocumentDelete", "source.value = 'popup'", "appendCsrfToken(form)", "form.submit()")
                .containsSubsequence("getAttribute(\"segmentID\")", "getParameter(\"segmentID\")")
                .containsSubsequence("IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(",
                        "showDelete = false", "if (showDelete)", "value=\"Delete\"");
    }
}
