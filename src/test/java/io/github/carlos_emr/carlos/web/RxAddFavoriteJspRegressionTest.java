/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Source checks for the write-script page's Add to Favorites control.
 *
 * <p>It passes the card's brand or custom drug name to {@code addFavorite}, which offers it as the favourite's
 * name. A {@code javascript:} link is percent-decoded before it runs, so encoding inside it does not hold.
 * The control is a button styled like a link, with the name encoded for the JavaScript attribute.
 *
 * @since 2026-10-15
 */
@DisplayName("Rx write-script Add to Favorites JSP")
@Tag("unit")
@Tag("prescription")
class RxAddFavoriteJspRegressionTest {

    private static final Path JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "rx", "WriteScript.jsp");

    @Test
    @DisplayName("should add a favourite from a button that passes the drug name intact")
    void shouldAddFavorite_fromButtonWithIntactName() throws IOException {
        String jsp = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .doesNotContain("href=\"javascript:addFavorite(")
                .contains("<button type=\"button\" class=\"link-button\" onclick=\"addFavorite('${rx2.randomId}', "
                        + "'<carlos:encode value='<%= (String)pageContext.getAttribute(\"drugNameForFavorite\") %>' "
                        + "context=\"javaScriptAttribute\"/>');\">")
                .contains(".link-button { background: none; border: 0;");
    }
}
