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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCodeStyleService;
import io.github.carlos_emr.carlos.commn.model.CssStyle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("The styles of the service codes")
@Tag("unit")
@Tag("billing")
class BillingCodeStyleControllerUnitTest {

    private static final String PAGE = "admin/manageCSSStyles";

    private final BillingCodeStyleService styles = mock(BillingCodeStyleService.class);
    private final BillingCodeStyleController controller = new BillingCodeStyleController(styles);
    private final Model model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messageKeys();

    @Test
    void shouldNeedTheRightToWrite_onlyForAChange() {
        DeclaredRights.assertNeeds(controller, "show", "r", "_admin");
        DeclaredRights.assertNeeds(controller, "save", "w", "_admin");
        DeclaredRights.assertNeeds(controller, "delete", "w", "_admin");
    }

    @Test
    void shouldShowTheStyles_withAnEmptyEditor() {
        List<CssStyle> all = List.of(new CssStyle());
        when(styles.all()).thenReturn(all);

        assertThat(controller.show(model)).isEqualTo(PAGE);

        assertThat(model.asMap()).containsEntry("styles", all).containsEntry("selectedStyle", "-1")
                .containsEntry("styleName", "").containsEntry("styleText", "").doesNotContainKey("success");
    }

    @Test
    @DisplayName("should store the declarations as they were typed and empty the editor")
    void shouldAddAStyle_asItWasTyped() throws Exception {
        String typed = " color:ReBeccaPurple; background-color:#abc; text-decoration:underline ";

        assertThat(save(new BillingCodeStyleForm("-1", "Owned style", typed))).isEqualTo(PAGE);

        verify(styles).add("Owned style", typed);
        assertThat(model.asMap()).containsEntry("success", "true").containsEntry("styleText", "").containsEntry("styleName", "");
    }

    @Test
    void shouldChangeTheChosenStyle_byItsId() throws Exception {
        when(styles.change(28, "Owned style", "color:blue;")).thenReturn(true);

        assertThat(save(new BillingCodeStyleForm("28", "Owned style", "color:blue;"))).isEqualTo(PAGE);

        assertThat(model.asMap()).containsEntry("success", "true").containsEntry("selectedStyle", "-1");
        verify(styles, never()).add(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"color:red;position:fixed;", "color:not-a-colour;", "background-color:url(https://example.invalid);",
            "font-weight:expression(alert(1));", "font-size:huge;", "color:#12345;", "color:red;broken", ""})
    void shouldChangeNothing_whenADeclarationIsNotSupported(String typed) throws Exception {
        for (String style : List.of("-1", "28")) {
            assertThat(save(new BillingCodeStyleForm(style, "Owned style", typed))).isEqualTo(PAGE);
        }

        assertThat(messages.errors()).containsExactly(
                "admin.manageCodeStyles.invalidDeclarations:", "admin.manageCodeStyles.invalidDeclarations:");
        assertThat(model.asMap()).containsEntry("styleText", typed).containsEntry("selectedStyle", "28").doesNotContainKey("success");
        verify(styles, never()).add(any(), any());
        verify(styles, never()).change(any(), any(), any());
    }

    @Test
    void shouldChangeNothing_whenTheNameIsMissingOrTooLong() throws Exception {
        for (String name : new String[] {null, "  ", "x".repeat(256)}) {
            save(new BillingCodeStyleForm("-1", name, "color:red;"));
        }

        assertThat(messages.fieldErrors().get("styleName")).containsExactly(
                "admin.manageCodeStyles.invalidName:styleName", "admin.manageCodeStyles.invalidName:styleName",
                "admin.manageCodeStyles.invalidName:styleName,255,0");
        verify(styles, never()).add(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"color:red;", "-2", "27 OR 1=1", "missing", "", "99999999999"})
    void shouldSayThatThereIsNoSuchStyle_forWhatIsNoId(String identity) throws Exception {
        save(new BillingCodeStyleForm(identity, "Owned style", "color:blue;"));
        controller.delete(identity, "", "", model, messages);

        assertThat(messages.errors()).containsExactly("CSS style not found.", "CSS style not found.");
        assertThat(model.asMap()).doesNotContainKey("success");
        verify(styles, never()).add(any(), any());
        verify(styles).change(null, "Owned style", "color:blue;");
        verify(styles).delete(null);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "-1")
    void shouldBeANewStyle_whenNoneIsChosen(String identity) {
        assertThat(new BillingCodeStyleForm(identity, "", "").isNew()).isTrue();
    }

    @Test
    void shouldDeleteTheChosenStyle_byItsId() {
        when(styles.delete(28)).thenReturn(true);

        assertThat(controller.delete("28", "", "", model, messages)).isEqualTo(PAGE);

        assertThat(messages.errors()).isEmpty();
        assertThat(model.asMap()).containsEntry("success", "true");
    }

    /** As the page servlet does it: the rules of the form are checked before the handler runs. */
    private String save(BillingCodeStyleForm typed) throws Exception {
        return PageRequests.call(controller, "save", new MockHttpServletRequest(), new MockHttpServletResponse(), typed,
                messages, model);
    }
}
