/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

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
                .isEqualTo(DocumentBrowserController.class);
        assertThat(PageRoutes.of("/documentManager/DocumentDelete").pages())
                .contains("/WEB-INF/jsp/common/closenreload.jsp");
    }

    @Test
    void shouldPostTheDeleteOutsideTheView_whenThePopupOffersDeletion() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp"));
        String js = Files.readString(Path.of("src/main/webapp/js/documentManager/multiPageDocDisplay.js"));
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/documentManager/MultiPageDocDisplayViewModelAssembler.java"));
        assertThat(jsp)
                .doesNotContain("EDocUtil.deleteDocument", "getParameter(\"delDocumentNo\")")
                .containsSubsequence("<c:if test=\"${page.showDelete()}\">", "value=\"Delete\"");
        assertThat(js)
                .containsSubsequence("function checkDelete(", "form.method = 'post'",
                        "/documentManager/DocumentDelete", "source.value = 'popup'", "appendCsrfToken(form)", "form.submit()");
        assertThat(assembler)
                .contains("IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(")
                .contains("showDelete = false");
    }
}
