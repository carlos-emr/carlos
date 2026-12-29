/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.providers.gate;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Proves the removal of the unlinked {@code provider/ViewObarRiskEdit} and
 * {@code provider/ViewObarChecklistEdit} routes is complete (commit ae9da405e99a, #6318 / #3438; part of the
 * #6336 gap tests). They served stale copies of the antenatal editors with the pre-hardening scriptlet writer.
 * The Struts mappings, the two gate classes and the two {@code provider/obar*edit_99_12.jsp} views must stay
 * gone, while the maintained {@code decision/antenatal/obar*edit_99_12} routes stay mapped to JSPs that exist.
 */
@Tag("unit")
@Tag("provider")
@DisplayName("Retired provider/ViewObar* routes")
class RetiredObarProviderRoutesUnitTest {

    private static final Path JSP_DIR = Path.of("src/main/webapp/WEB-INF/jsp");
    private static final Path JAVA_DIR =
            Path.of("src/main/java/io/github/carlos_emr/carlos/providers/gate");

    @Test
    @DisplayName("should not answer provider/ViewObarRiskEdit or provider/ViewObarChecklistEdit")
    void shouldNotMapRetiredRoutes_toAnyPage() {
        assertThat(PageRoutes.has("/provider/ViewObarRiskEdit")).isFalse();
        assertThat(PageRoutes.has("/provider/ViewObarChecklistEdit")).isFalse();
    }

    @Test
    @DisplayName("should have removed the two gate classes and the two stale provider JSPs")
    void shouldHaveRemovedGateClassesAndJsps_forRetiredRoutes() {
        // Removed in ae9da405e99a (#6318 / #3438).
        assertThat(JAVA_DIR.resolve("ViewObarRiskEdit2Action.java")).doesNotExist();
        assertThat(JAVA_DIR.resolve("ViewObarChecklistEdit2Action.java")).doesNotExist();
        assertThat(JSP_DIR.resolve("provider/obarriskedit_99_12.jsp")).doesNotExist();
        assertThat(JSP_DIR.resolve("provider/obarchecklistedit_99_12.jsp")).doesNotExist();

        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        for (String name : new String[] {"ViewObarRiskEdit2Action", "ViewObarChecklistEdit2Action"}) {
            assertThat(loader.getResource("io/github/carlos_emr/carlos/providers/gate/" + name + ".class"))
                    .as(name).isNull();
        }
    }

    @Test
    @DisplayName("should keep the maintained decision/antenatal obar editors mapped to existing JSPs")
    void shouldKeepAntenatalObarEditors_mappedToExistingJsps() {
        for (String editor : new String[] {"obarriskedit_99_12", "obarchecklistedit_99_12"}) {
            String route = "/decision/antenatal/" + editor;
            String target = PageRoutes.of(route).page("success");
            assertThat(target).as(route).isEqualTo("/WEB-INF/jsp/decision/antenatal/" + editor + ".jsp");
            assertThat(Path.of("src/main/webapp" + target)).as(route).isRegularFile();
        }
    }

    private static final Pattern MARKUP_COMMENT = Pattern.compile("<!--.*?-->|<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");
    private static final Pattern RETIRED_REFERENCE = Pattern.compile(
            "ViewObarRiskEdit|ViewObarChecklistEdit|provider/obarriskedit_99_12|provider/obarchecklistedit_99_12");

    /** Source text with markup comments (and, for code files, Java/JS comments) removed. */
    private static String withoutComments(String name, String text) {
        String stripped = MARKUP_COMMENT.matcher(text).replaceAll("");
        if (name.endsWith(".java") || name.endsWith(".js") || name.endsWith(".jsp") || name.endsWith(".jspf")
                || name.endsWith(".tag")) {
            stripped = BLOCK_COMMENT.matcher(stripped).replaceAll("");
            stripped = LINE_COMMENT.matcher(stripped).replaceAll("");
        }
        return stripped;
    }

    @Test
    @DisplayName("should leave no live reference to the retired routes, gate classes or JSPs")
    void shouldLeaveNoLiveReference_toRetiredRoutes() throws Exception {
        List<String> offenders = new ArrayList<>();
        int scanned = 0;
        for (String root : new String[] {"src/main/java", "src/main/webapp"}) {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(Path.of(root))) {
                files = walk.filter(Files::isRegularFile).filter(p -> {
                    String n = p.getFileName().toString();
                    return n.endsWith(".java") || n.endsWith(".jsp") || n.endsWith(".jspf") || n.endsWith(".tag")
                            || n.endsWith(".js") || n.endsWith(".html") || n.endsWith(".xml");
                }).toList();
            }
            for (Path file : files) {
                scanned++;
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (RETIRED_REFERENCE.matcher(withoutComments(file.getFileName().toString(), text)).find()) {
                    offenders.add(file.toString());
                }
            }
        }
        assertThat(scanned).isGreaterThan(1000);
        assertThat(offenders).as("sources still linking or mapping the retired provider/ViewObar* routes").isEmpty();
    }
}
