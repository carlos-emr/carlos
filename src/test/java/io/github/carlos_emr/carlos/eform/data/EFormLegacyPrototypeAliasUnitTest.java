/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.eform.data;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the Prototype.js alias for legacy eForms.
 *
 * <p>CARLOS no longer ships Prototype.js. Legacy OSCAR eForms that load
 * {@code ../share/javascript/prototype.js} (the OSCAR 19 Rourke Baby Record among them) are
 * re-pointed at CARLOS's own {@code prototype-compat.js} shim when the form is displayed, so saved
 * instances, which keep their original script tags, work too.</p>
 */
@DisplayName("EForm legacy Prototype.js alias")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormLegacyPrototypeAliasUnitTest {

    private static final String SHIM = "/carlos/share/javascript/prototype-compat.js?legacyEform=1";
    private static final String SHIM_SRC = "src=\"/carlos/share/javascript/prototype-compat.js?legacyEform=1\"";
    private static final String SHIM_SRC_SINGLE_QUOTED = "src='/carlos/share/javascript/prototype-compat.js?legacyEform=1'";

    private static String normalized(String headHtml) {
        EForm eform = new EForm();
        eform.setFormHtml("<html><head>" + headHtml + "</head><body></body></html>");
        eform.setContextPath("/carlos");
        return eform.getFormHtml();
    }

    @Test
    @DisplayName("should alias the relative Prototype.js reference to the compat shim")
    void shouldAliasRelativePrototypeReference_toCompatShim() {
        String html = normalized(
                "<script type=\"text/javascript\" src=\"../share/javascript/prototype.js\"></script>");

        assertThat(html).contains(SHIM_SRC).doesNotContain("javascript/prototype.js");
    }

    @Test
    @DisplayName("should alias single-quoted and context-path spellings to the compat shim")
    void shouldAliasAlternateSpellings_toCompatShim() {
        assertThat(normalized("<script src='../share/javascript/prototype.js'></script>"))
                .contains(SHIM_SRC_SINGLE_QUOTED);
        assertThat(normalized("<script src=\"/carlos/share/javascript/prototype.js\"></script>"))
                .contains(SHIM_SRC);
    }

    @Test
    @DisplayName("should leave an unrecognised Prototype copy untouched")
    void shouldLeaveUnrecognisedPrototypeCopy_untouched() {
        String html = normalized("<script src=\"../js/prototype-1.6.0.js\"></script>");

        assertThat(html).contains("../js/prototype-1.6.0.js").doesNotContain(SHIM);
    }

    @Test
    @DisplayName("should not touch Prototype paths that only appear outside a src attribute")
    void shouldLeaveNonSrcMentions_untouched() {
        String html = normalized(
                "<!-- loads ../share/javascript/prototype.js --><p>../share/javascript/prototype.js</p>");

        assertThat(html).doesNotContain(SHIM);
    }

    @Test
    @DisplayName("should drop subresource integrity from a re-pointed Prototype script")
    void shouldDropSubresourceIntegrity_whenAliasingPrototype() {
        String html = normalized("<script src=\"../share/javascript/prototype.js\" integrity=\"sha256-old\""
                + " crossorigin=\"anonymous\"></script>");

        assertThat(html).contains(SHIM_SRC).doesNotContain("sha256-old");
    }
}
