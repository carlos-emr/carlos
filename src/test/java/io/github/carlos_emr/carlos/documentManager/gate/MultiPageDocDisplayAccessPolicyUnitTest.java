/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.gate;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class MultiPageDocDisplayAccessPolicyUnitTest {

    @Test
    void shouldUseStoredDocumentReadGate_forTheDirectPopupRoute() throws Exception {
        String config = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-document.xml"));
        assertThat(config).contains(
                "name=\"documentManager/ViewMultiPageDocDisplay\" class=\"" + ViewStoredDocumentRead2Action.class.getName() + "\"",
                "<result name=\"closePopup\">/WEB-INF/jsp/common/closenreload.jsp</result>");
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
