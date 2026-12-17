/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.common;

import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.util.WebUtils;

/** Session-local lifetimes of signed chart editors. The editor forms remain under their original keys. */
public final class ChartEditorForms implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final String ATTRIBUTE = ChartEditorForms.class.getName();
    private static final long IDLE_MILLIS = Duration.ofMinutes(30).toMillis();
    private record Page(String id, long lastUse) implements Serializable { }
    private final Map<String, Page> pages = new HashMap<>();

    private ChartEditorForms() { }

    /** Bind the draft editor's UUID to this rendering, so a late pagehide cannot close a reload. */
    public static String openPage(HttpServletRequest request, String patient) {
        String id = UUID.randomUUID().toString();
        if (ChartProgramContext.token(request) == null) return id;
        String key = ChartProgramContext.formKey(request, patient);
        HttpSession session = request.getSession(false);
        synchronized (WebUtils.getSessionMutex(session)) {
            var editors = registry(session);
            long now = System.currentTimeMillis();
            editors.pages.put(key, new Page(id, now));
            editors.retireIdle(session, now);
        }
        return id;
    }

    /** Track an edit even when the response is lost before the page can register itself. */
    public static void opened(HttpServletRequest request, String patient) {
        if (ChartProgramContext.token(request) == null) return;
        String key = ChartProgramContext.formKey(request, patient);
        var session = request.getSession(false);
        synchronized (WebUtils.getSessionMutex(session)) {
            var editors = registry(session);
            long now = System.currentTimeMillis();
            editors.pages.putIfAbsent(key, new Page(null, now));
            editors.retireIdle(session, now);
        }
    }

    private static ChartEditorForms registry(HttpSession session) {
        if (session.getAttribute(ATTRIBUTE) instanceof ChartEditorForms editors) return editors;
        var editors = new ChartEditorForms();
        session.setAttribute(ATTRIBUTE, editors);
        return editors;
    }

    static void touch(HttpSession session, String key) {
        synchronized (WebUtils.getSessionMutex(session)) {
            if (session.getAttribute(ATTRIBUTE) instanceof ChartEditorForms editors) {
                editors.pages.computeIfPresent(key, (name, page) -> new Page(page.id(), System.currentTimeMillis()));
            }
        }
    }

    /** Remove only the closing window's form. Patient-wide state and saved draft rows are independent. */
    public static void closePage(HttpServletRequest request, String patient) {
        if (!"POST".equals(request.getMethod()) || ChartProgramContext.token(request) == null) return;
        String key = ChartProgramContext.formKey(request, patient);
        String editor = request.getParameter("encounterDraftEditor");
        if (editor == null || !editor.matches("[0-9a-f-]{36}(?:[.][0-9]{1,10})?")) return;
        var session = request.getSession(false);
        synchronized (WebUtils.getSessionMutex(session)) {
            if (!(session.getAttribute(ATTRIBUTE) instanceof ChartEditorForms editors)) return;
            Page page = editors.pages.get(key);
            if (page != null && editor.substring(0, 36).equals(page.id())) {
                session.removeAttribute(key);
                editors.pages.remove(key);
            }
        }
    }

    // A close beacon is best effort. Only discard idle, empty editors when it never arrives.
    void retireIdle(HttpSession session, long now) {
        synchronized (WebUtils.getSessionMutex(session)) {
            pages.entrySet().removeIf(entry -> {
                if (now - entry.getValue().lastUse() < IDLE_MILLIS) return false;
                Object value = session.getAttribute(entry.getKey());
                if (value == null) return true;
                if (!(value instanceof CaseManagementEntryFormBean form) || form.isGroupNote()
                        || form.isRestoredDraftPending() || form.selectedDraftId() != null) return false;
                var note = form.getCaseNote();
                if (note != null && note.getNote() != null && !note.getNote().isBlank()) return false;
                session.removeAttribute(entry.getKey());
                return true;
            });
        }
    }
}
