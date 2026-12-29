/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;

/**
 * Open editors of a session. A token means nothing in another session or for another account, and it conveys no permission:
 * every request checks access again.
 *
 * <p>The editors live in the session and hold answers, so they are never written to disk. After a restart the clinician
 * gets a clear refusal and the browser keeps the answers.
 */
@Service
public class Editors {
    /** Forms that one session keeps. Not every browser tells when a page was closed, so more can have been opened than are open. */
    static final int WINDOWS = 64;
    private static final int REMEMBERED = 512;
    private static final String ATTRIBUTE = Editors.class.getName();
    private static final Object CREATION = new Object();
    private static final SecureRandom RANDOM = new SecureRandom();
    private final MessageComposer messages;

    public Editors(MessageComposer messages) {
        this.messages = messages;
    }

    /** A window is one opened form through all its saves. It keeps the editor that was saved last for a repeated request. */
    private static final class Window {
        private Editor current;
        private String previous;
        private Editor saved;
        /** Held while a request changes something, so that two tabs or a double click follow each other. */
        private final ReentrantLock busy = new ReentrantLock();
    }

    interface Use<T> {
        T with(Editor editor) throws FormRefusal;
    }

    /**
     * What the session itself holds. A server can write its sessions to disk when it stops: nothing of the editors is written,
     * and what it reads again has none.
     */
    private static final class Holder implements Serializable {
        private static final long serialVersionUID = 1L;
        private final transient Opened opened = new Opened();
    }

    /** Of one session. Every access is synchronized on it. */
    private static final class Opened {
        /** Least recently used first. */
        private final Map<String, Window> windows = new LinkedHashMap<>(16, 0.75f, true);
        private final Map<String, String> windowOf = new HashMap<>();
        /** Names of windows whose page was left and not used since. */
        private final Set<String> left = new LinkedHashSet<>();
        /** Tokens of windows that had to make room. */
        private final Set<String> closed = new LinkedHashSet<>();
    }

    String open(HttpSession session, LoggedInInfo user, Opening opening) {
        Opened opened = opened(session);
        synchronized (opened) {
            var window = new Window();
            window.current = editor(user, opening);
            String name = window.current.token();
            opened.windows.put(name, window);
            opened.windowOf.put(name, name);
            if (opened.windows.size() > WINDOWS) close(opened, victim(opened));
            return name;
        }
    }

    /** Prefers left unlocked windows, then least-recently-used unlocked windows, so an in-flight save is not evicted. */
    private static String victim(Opened opened) {
        for (String name : opened.left) {
            Window candidate = opened.windows.get(name);
            if (candidate != null && !candidate.busy.isLocked()) return name;
        }
        for (var entry : opened.windows.entrySet()) {
            if (!entry.getValue().busy.isLocked()) return entry.getKey();
        }
        return (opened.left.isEmpty() ? opened.windows.keySet() : opened.left).iterator().next();
    }

    /** @throws FormRefusal when the token is unknown in this session; the message says why */
    Editor find(HttpSession session, LoggedInInfo user, String token) throws FormRefusal {
        Opened opened = opened(session);
        synchronized (opened) {
            return editor(opened, window(opened, token), user, token);
        }
    }

    /** The page is gone as far as the browser can tell. Any later use of its token takes this back. */
    void leave(HttpSession session, String token) {
        Opened opened = opened(session);
        synchronized (opened) {
            if (window(opened, token) != null) opened.left.add(opened.windowOf.get(token));
        }
    }

    boolean isOpen(HttpSession session, LoggedInInfo user, String token) {
        try {
            find(session, user, token);
            return true;
        } catch (FormRefusal _) {
            return false;
        }
    }

    /** Runs one request alone in its window. The editor is what the request before it left. */
    <T> T alone(HttpSession session, LoggedInInfo user, String token, Use<T> use) throws FormRefusal {
        Opened opened = opened(session);
        ReentrantLock busy;
        synchronized (opened) {
            Window window = window(opened, token);
            editor(opened, window, user, token);
            busy = window.busy;
        }
        busy.lock();
        try {
            return use.with(find(session, user, token));
        } finally {
            busy.unlock();
        }
    }

    private Editor editor(Opened opened, Window window, LoggedInInfo user, String token) throws FormRefusal {
        Editor editor = window == null ? null : window.current.token().equals(token) ? window.current : window.saved;
        if (editor == null || editor.securityNo() != account(user) || !editor.providerNo().equals(user.getLoggedInProviderNo())) {
            String language = user.getLocale() == null ? "en" : user.getLocale().toLanguageTag();
            boolean closed = token != null && opened.closed.contains(token);
            throw new FormRefusal(Code.INVALID, messages.engine(language, closed ? "refusal.editorClosed" : "refusal.editorExpired", WINDOWS));
        }
        return editor;
    }

    /**
     * The editor that continues after a save.
     *
     * @param next null when the record cannot be edited any more
     * @return token, null when {@code next} is null
     */
    String advance(HttpSession session, LoggedInInfo user, Editor saved, Opening next) {
        Opened opened = opened(session);
        synchronized (opened) {
            Window window = window(opened, saved.token());
            // The first answer to this request has made the next editor already. The page now shows what the repeated one has read.
            if (window != null && !window.current.token().equals(saved.token())) {
                Editor now = window.current;
                if (next != null) window.current = new Editor(now.token(), now.securityNo(), now.providerNo(), now.opening().learning(next), now.superseded());
                return now.token();
            }
            if (next == null) {
                if (window != null) window.current = new Editor(saved.token(), saved.securityNo(), saved.providerNo(), saved.opening(), true);
                return null;
            }
            if (window == null) return open(session, user, next);
            if (window.previous != null) opened.windowOf.remove(window.previous);
            window.previous = saved.token();
            window.saved = new Editor(saved.token(), saved.securityNo(), saved.providerNo(), saved.opening(), true);
            // A lookup that finished during the save belongs to the next editor.
            Opening now = window.current.opening();
            window.current = editor(user, now == saved.opening() ? next : next.joining(now));
            opened.windowOf.put(window.current.token(), opened.windowOf.get(saved.token()));
            return window.current.token();
        }
    }

    /**
     * Changes what the window knows without a new token, only while {@code token} is still the window's current editor.
     *
     * @return what it knows now, null when the window is no longer open or has already advanced to a newer token
     */
    Opening update(HttpSession session, String token, UnaryOperator<Opening> change) {
        Opened opened = opened(session);
        synchronized (opened) {
            Window window = window(opened, token);
            if (window == null || !window.current.token().equals(token)) return null;
            Editor now = window.current;
            window.current = new Editor(now.token(), now.securityNo(), now.providerNo(), change.apply(now.opening()), now.superseded());
            return window.current.opening();
        }
    }

    static int account(LoggedInInfo user) {
        var account = user == null ? null : user.getLoggedInSecurity();
        if (account == null || account.getSecurityNo() == null || account.getSecurityNo() <= 0 || user.getLoggedInProviderNo() == null
                || user.getLoggedInProviderNo().isBlank()) {
            throw new SecurityException("missing required sec object (_form)");
        }
        return account.getSecurityNo();
    }

    private static Window window(Opened opened, String token) {
        String name = token == null ? null : opened.windowOf.get(token);
        if (name == null) return null;
        opened.left.remove(name);
        return opened.windows.get(name);
    }

    private static void close(Opened opened, String name) {
        opened.windows.remove(name);
        opened.left.remove(name);
        opened.windowOf.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(name)) return false;
            opened.closed.add(entry.getKey());
            return true;
        });
        while (opened.closed.size() > REMEMBERED) opened.closed.remove(opened.closed.iterator().next());
    }

    private static Opened opened(HttpSession session) {
        if (session.getAttribute(ATTRIBUTE) instanceof Holder known && known.opened != null) return known.opened;
        // Two first requests of a session must not make two registries.
        synchronized (CREATION) {
            if (session.getAttribute(ATTRIBUTE) instanceof Holder known && known.opened != null) return known.opened;
            var created = new Holder();
            session.setAttribute(ATTRIBUTE, created);
            return created.opened;
        }
    }

    private static Editor editor(LoggedInInfo user, Opening opening) {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return new Editor(Base64.getUrlEncoder().withoutPadding().encodeToString(random), account(user), user.getLoggedInProviderNo(), opening, false);
    }
}
