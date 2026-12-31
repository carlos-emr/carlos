/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;
import java.util.Optional;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** Sends a form of a rendered page the way a browser does when one of its buttons is pressed. */
final class PressedButton {

    private PressedButton() {
    }

    /**
     * Sends the fields of the form to the address of the button, or of the form if the button names none.
     *
     * @param button a button of a page of this server; a field that is not ticked has no {@code checked}
     * @param request what else the request needs, for example a session
     */
    static JspRenderServer.RenderedPage press(JspRenderServer server, Element button,
                                              JspRenderServer.RequestSetup request) throws Exception {
        FormElement form = formOf(button).orElseThrow();
        String address = button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        JspRenderServer.Request sent = server.open(address.substring(JspRenderServer.CONTEXT_PATH.length())).post();
        for (Element field : button.ownerDocument().select("input[name], textarea[name], select[name]")) {
            if (formOf(field).filter(form::equals).isPresent()) {
                add(sent, field, button);
            }
        }
        return sent.render(request);
    }

    /**
     * The form that sends a field. A page that leaves a DIV of its first form open has all other forms inside that one;
     * their fields still belong to the inner form.
     */
    private static Optional<FormElement> formOf(Element field) {
        List<FormElement> forms = field.ownerDocument().forms();
        String named = field.attr("form");
        return forms.stream().filter(form -> named.isEmpty() ? form.elements().contains(field) : named.equals(form.id()))
                .reduce((outer, inner) -> inner);
    }

    private static void add(JspRenderServer.Request sent, Element field, Element button) {
        switch (field.normalName().equals("input") ? field.attr("type").toLowerCase() : field.normalName()) {
            case "checkbox", "radio" -> {
                if (field.hasAttr("checked")) {
                    sent.parameter(field.attr("name"), field.hasAttr("value") ? field.val() : "on");
                }
            }
            case "submit", "button" -> {
                if (field == button) {
                    sent.parameter(field.attr("name"), field.val());
                }
            }
            case "select" -> {
                Element selected = field.selectFirst("option[selected]");
                Element chosen = selected != null ? selected : field.selectFirst("option");
                if (chosen != null) {
                    sent.parameter(field.attr("name"), chosen.val());
                }
            }
            default -> sent.parameter(field.attr("name"), field.val());
        }
    }
}
