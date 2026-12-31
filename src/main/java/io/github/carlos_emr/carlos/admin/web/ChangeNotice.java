/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

/**
 * What a change did, for the page that the browser opens after it. It waits in the session until that page takes it: a link
 * cannot make a page report a change that never happened, and loading the page again does not repeat the report.
 *
 * @param code  a short word that the page knows
 * @param names what was changed, as the text of the page needs it
 */
record ChangeNotice(String code, List<String> names) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** @param reader the controller whose page reports the change */
    static void leave(HttpServletRequest request, Class<?> reader, String code, String... names) {
        request.getSession().setAttribute(place(reader), new ChangeNotice(code, List.of(names)));
    }

    static Optional<ChangeNotice> take(HttpServletRequest request, Class<?> reader) {
        Object waiting = request.getSession().getAttribute(place(reader));
        request.getSession().removeAttribute(place(reader));
        return waiting instanceof ChangeNotice notice ? Optional.of(notice) : Optional.empty();
    }

    private static String place(Class<?> reader) {
        return ChangeNotice.class.getName() + "." + reader.getSimpleName();
    }
}
