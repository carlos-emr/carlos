/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prescription")
class SigInterpretationUnitTest {

    @Test
    void shouldMapOriginalOffsets_whenAccentsAndWhitespaceCollapse() {
        String phrase = "Arre\u0302ter\t  aujourd’hui";
        String written = "Prendre 1 comprime\u0301 par jour pendant 4 semaines.\r\n  " + phrase + ".";
        SigTokens tokens = SigLexer.read(SigText.of(written));
        SigText.Span span = tokens.span(tokens.size() - 3, tokens.size() - 1);
        assertThat(span.start()).isEqualTo(written.indexOf(phrase));
        assertThat(span.end()).isEqualTo(written.length() - 1);
        assertThat(SigParser.parse(written, ProductContext.EMPTY).unreadText()).isEqualTo(phrase);
    }
}
