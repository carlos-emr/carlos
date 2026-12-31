/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("What the browser refuses in a page with the script policy")
class RefusedScriptsUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "<script>f()</script>", "<script type='text/javascript'>f()</script>", "<script type=module>f()</script>",
        "<script type=importmap>{}</script>", "<p onclick='f()'>x</p>", "<svg><g onload=f()></g></svg>", "<a href='javascript:f()'>x</a>",
        "<a href=' java&#10;script:f()'>x</a>", "<form action='JavaScript:f()'></form>", "<button formaction='javascript:f()'>x</button>",
        "<iframe src='javascript:f()'></iframe>", "<iframe srcdoc='&lt;p onclick=f()&gt;'></iframe>", "<template><p onclick='f()'></p></template>",
        "<script src='https://example.org/a.js'></script>", "<script src='//example.org/a.js'></script>", "<script src='data:text/javascript,f()'></script>"})
    void shouldNameTheScript_whenTheBrowserDoesNotRunIt(String html) {
        assertThat(RefusedScripts.of(html)).hasSize(1);
    }

    @Test
    void shouldFindNothing_whenAllScriptsAreFiles() {
        assertThat(RefusedScripts.of("""
                <script src="/carlos/js/a.js" defer></script><script type="application/json">{"onclick": "f()"}</script>
                <a href="/carlos/x?next=javascript:" data-on-click="open-window" title="javascript: is a word">onclick="f()"</a>
                <input name="onclick" value="javascript:f()">
                """)).isEmpty();
    }
}
