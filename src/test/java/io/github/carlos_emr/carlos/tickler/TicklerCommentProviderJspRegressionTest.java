/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.tickler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The optional author lookup preserves a legacy comment whose provider row is gone. Its provider is null.
 * The tickler view-model assemblers must guard orphaned comment authors, and Edit Tickler must look up
 * creator and assignee by provider number rather than lazy entity references.
 */
@DisplayName("Tickler comment provider rendering regressions")
@Tag("unit")
@Tag("tickler")
class TicklerCommentProviderJspRegressionTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerDemoMainViewModelAssembler.java",
            "src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerEditViewModelAssembler.java"})
    @DisplayName("should guard a missing comment provider before rendering its name")
    void shouldGuardCommentProvider_forProviderlessLegacyComment(String assembler) throws IOException {
        String source = Files.readString(Path.of(assembler), StandardCharsets.UTF_8);

        assertThat(source)
                .doesNotContain("comment.getProvider().")
                .doesNotContain("tc.getProvider().")
                .contains("Provider commentProvider = comment.getProvider();")
                .containsPattern("commentProvider [!=]= null");
    }

    @Test
    @DisplayName("should look the creator and assignee up by number on Edit Tickler")
    void shouldLookProvidersUpByNumber_forTheCreatorAndAssignee() throws IOException {
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerEditViewModelAssembler.java"),
                StandardCharsets.UTF_8);
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerEdit.jsp"), StandardCharsets.UTF_8);

        assertThat(assembler)
                .doesNotContain("tickler.getProvider()")
                .doesNotContain("tickler.getAssignee()")
                .contains("providerDao.getProvider(creatorNo)")
                .contains("providerDao.getProvider(assignedNo)")
                .contains("creator == null ? StringUtils.defaultString(creatorNo)")
                .contains("if (assignee == null)");
        assertThat(jsp)
                .contains("<carlos:encode value=\"${page.creatorName}\"/>")
                .contains("<carlos:encode value=\"${assignee.label}\"/>");
    }
}
