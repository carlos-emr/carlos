/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * What the scripts of the pages have in common: how a control finds its function, how a part of a page
 * starts its script, how a part is loaded later, how data goes to the server and comes from it, and how a
 * window talks to the one that opened it. The rules and examples are in docs/architecture/pages.md.
 */
(function () {
    'use strict';

    // A part of a page can bring this file along with it. The first one stays.
    if (window.carlosPage) return;

    /** Event name -> action name -> function. */
    const actions = new Map();
    /** Name of a part -> function. */
    const starters = new Map();
    /** Element -> the names it has been started for. */
    const started = new WeakMap();
    /** Element -> the number of its last load. */
    const loads = new WeakMap();
    /** Address of a script file -> the promise of its load. */
    const files = new Map();

    /** These events happen at one element and do not travel up from it. */
    const LOCAL = new Set(['focus', 'blur', 'load', 'error', 'scroll', 'invalid', 'toggle', 'beforetoggle', 'close', 'cancel',
        'mouseenter', 'mouseleave', 'pointerenter', 'pointerleave']);

    /** Where the server sends every request when the session has ended. Before it there is only the path of the application. */
    const SIGNED_OUT = /^(\/[^/]+)?\/(logoutPage|index|login)$/;

    /** The editor of the messages finds the elements of its own preview by these. */
    const EDITOR_DATA = ['data-nodeid', 'data-task', 'data-task-checked', 'data-language', 'data-backticks'];
    /** Fields and buttons belong to the form around them, a label presses its button, and a style is for the whole page. */
    const CONTROLS = ['form', 'input', 'button', 'select', 'textarea', 'label', 'style'];

    /** Scripts with defer run before this is true. After it every name of the page is known. */
    let isRead = document.readyState === 'complete'
        || performance.getEntriesByType('navigation')[0]?.domContentLoadedEventStart > 0;

    /**
     * Says which function belongs to which action.
     *
     *   <button type="button" data-on-click="notes.sign" data-note="17">
     *
     *   carlosPage.on('click', {'notes.sign': (control, event) => sign(control.dataset.note)});
     *
     * One listener on the document serves every control, also one that is inserted later. The browser's own
     * reaction stays unless the function calls event.preventDefault(); what the function returns has no meaning.
     */
    function on(type, functions) {
        if (!actions.has(type)) {
            actions.set(type, new Map());
            // Nothing travels up to the document for the local ones, so they are caught on the way down.
            document.addEventListener(type, run, LOCAL.has(type));
        }
        const known = actions.get(type);
        for (const [name, action] of Object.entries(functions)) {
            if (typeof action !== 'function') throw new TypeError('The action ' + name + ' is not a function');
            keep(known, name, action, 'an action for ' + type);
        }
    }

    /**
     * Some panels fetch their parts with jQuery's load(), which runs the script files of a part each time. The
     * functions of the last run count then. Another function under a name that is taken is a mistake.
     */
    function keep(known, name, added, what) {
        if (known.has(name) && String(known.get(name)) !== String(added)) {
            throw new Error('Two scripts have ' + what + ' with the name ' + name);
        }
        known.set(name, added);
    }

    function run(event) {
        const attribute = 'data-on-' + event.type;
        const path = LOCAL.has(event.type) ? [event.target] : event.composedPath();
        for (const control of path) {
            if (event.cancelBubble) return;
            if (!(control instanceof Element) || !control.hasAttribute(attribute)) continue;
            const action = actionOf(event.type, control.getAttribute(attribute));
            if (action) action(control, event);
        }
    }

    function actionOf(type, name) {
        const action = actions.get(type)?.get(name);
        if (!action) console.error('No script has the action ' + name + ' for ' + type);
        return action;
    }

    /** A control without its function does nothing. The console says so before somebody needs it. */
    function reportUnknown(root) {
        for (const element of [root, ...root.querySelectorAll('*')]) {
            for (const {name, value} of element.attributes ?? []) {
                if (name.startsWith('data-on-')) actionOf(name.slice('data-on-'.length), value);
                else if (name === 'data-start' && !starters.has(value)) console.error('No script has the start ' + value);
            }
        }
    }

    /**
     * Says how a part of a page starts.
     *
     *   <div data-start="lab.list" data-settings="${carlos:forJsonAttribute(page.settings)}">
     *
     *   carlosPage.start('lab.list', (list) => { const settings = JSON.parse(list.dataset.settings); ... });
     *
     * The function runs once for each such element: for those of the page when all its script files have run, and
     * for those of a part that insert() or load() brings when it is in its place.
     */
    function start(name, starter) {
        keep(starters, name, starter, 'a start');
        if (isRead) startIn(document);
    }

    /** Starts what is new below an element. Only for a script that puts HTML into the page without insert(). */
    function begin(root) {
        startIn(root);
        reportUnknown(root);
    }

    function startIn(root) {
        const parts = [...root.querySelectorAll('[data-start]')];
        if (root instanceof Element && root.hasAttribute('data-start')) parts.unshift(root);
        for (const part of parts) {
            const name = part.dataset.start;
            const done = started.get(part) || new Set();
            if (!starters.has(name) || done.has(name)) continue;
            started.set(part, done.add(name));
            try {
                starters.get(name)(part);
            } catch (failure) {
                // Shown like an error that nobody has caught. The other parts can still be used.
                reportError(failure);
            }
        }
    }

    /**
     * Replaces the content of an element with HTML that CARLOS has drawn, and starts it. The script files that
     * the HTML names are loaded first, each once for the whole page and with its integrity value.
     */
    async function insert(target, html) {
        await place(target, () => html);
    }

    /** Fetches a part of the page and inserts it. An answer that is none throws an error with its status, see send(). */
    async function load(target, address) {
        await place(target, async () => (await get(address)).text());
    }

    /** Of several parts for one element the last one counts. How the others end, nobody needs to know. */
    async function place(target, read) {
        const turn = (loads.get(target) || 0) + 1;
        loads.set(target, turn);
        const isLast = () => loads.get(target) === turn;
        try {
            const template = document.createElement('template');
            template.innerHTML = await read();
            // A script that arrives this way does not run by itself.
            for (const script of template.content.querySelectorAll('script')) {
                script.remove();
                if (script.hasAttribute('src')) await file(script);
                else if (!/json/.test(script.type)) console.error('A part of a page has an inline script, which does not run');
            }
            if (!isLast()) return;
            target.replaceChildren(template.content);
            begin(target);
        } catch (failure) {
            if (isLast()) throw failure;
        }
    }

    /**
     * Sends data with a POST and gives the answer of the server, a Response:
     *
     *   const {signed} = await (await carlosPage.send(button.dataset.address, {review: 17})).json();
     *
     * The data are an object, in which a list stands for several values of one name, or pairs of name and value, the
     * FormData of a form, or a Blob, for example with JSON. An answer that is none throws an error with its status, 401
     * when the session has ended. The page links share/javascript/carlosCsrfForm.js, which knows the token.
     * With {keepalive: true} the data arrive also when the page is closed at once.
     */
    async function send(address, data = {}, {keepalive = false} = {}) {
        if (!window.CarlosCsrf) throw new Error('A page that sends data links /share/javascript/carlosCsrfForm.js');
        const token = await window.CarlosCsrf.token();
        return ask(address, {method: 'POST', headers: {'CSRF-TOKEN': token}, body: bodyOf(data), keepalive});
    }

    /** Reads data: const rows = await (await carlosPage.get(list.dataset.address)).json(). Its errors are those of send(). */
    async function get(address) {
        return ask(address);
    }

    /** As a form sends it: only with a file it has to be in parts. */
    function bodyOf(data) {
        if (data instanceof Blob) return data;
        const pairs = Symbol.iterator in data ? [...data] : Object.entries(data);
        if (data instanceof FormData && pairs.some(([, value]) => value instanceof File)) return data;
        return new URLSearchParams(pairs.flatMap(([name, value]) => [value].flat().map((one) => [name, one ?? ''])));
    }

    async function ask(address, {headers, ...options} = {}) {
        const answer = await fetch(address, {...options, headers: {...headers, 'X-Requested-With': 'XMLHttpRequest'}});
        const isSignedOut = answer.redirected && SIGNED_OUT.test(new URL(answer.url).pathname);
        const status = isSignedOut ? 401 : answer.status;
        if (isSignedOut || !answer.ok) throw Object.assign(new Error('The answer has the status ' + status), {status});
        return answer;
    }

    /** Without the version: a page that is not finished links the same file without it. */
    function pathOf(address) {
        const {origin, pathname} = new URL(address, document.baseURI);
        return origin + pathname;
    }

    function file(found) {
        const address = pathOf(found.getAttribute('src'));
        const isHere = [...document.scripts].some((script) => script.src && pathOf(script.src) === address);
        if (!files.has(address)) {
            files.set(address, isHere ? Promise.resolve() : new Promise((resolve, reject) => {
                const script = document.createElement('script');
                for (const {name, value} of found.attributes) script.setAttribute(name, value);
                script.async = false;
                script.onload = resolve;
                script.onerror = () => {
                    // Another try is possible.
                    files.delete(address);
                    script.remove();
                    reject(new Error('A script file could not be loaded: ' + found.getAttribute('src')));
                };
                document.head.append(script);
            }));
        }
        return files.get(address);
    }

    /**
     * Makes HTML that people have written safe to show, for example a message. The page links DOMPurify before.
     *
     * The writer must not work the page. So no data- attribute and no control stays, except for the names that the
     * caller gives because its script needs them: carlosPage.clean(html, ['button', 'data-step']).
     */
    function clean(html, kept = []) {
        const names = [...EDITOR_DATA, ...kept];
        return window.DOMPurify.sanitize(html, {
            ALLOW_DATA_ATTR: false, ADD_ATTR: names, ADD_URI_SAFE_ATTR: names,
            FORBID_TAGS: CONTROLS.filter((name) => !kept.includes(name))
        });
    }

    /**
     * The window that opened this one, for a page in a frame the page around it. Null if there is none, it is closed or it
     * shows another site by now.
     */
    function opener() {
        try {
            const from = window.opener ?? (window.parent === window ? null : window.parent);
            return from && !from.closed && from.location.origin === window.location.origin ? from : null;
        } catch {
            return null;
        }
    }

    /**
     * Tells the page behind this window or around this frame what has happened. That page listens with
     * window.addEventListener('carlos:note-signed', (event) => ... event.detail ...). True if there was one to tell.
     */
    function tell(name, detail) {
        const from = opener();
        if (!from) return false;
        // This window can close at once, so the other one gets values of its own.
        const own = detail === undefined ? null : from.JSON.parse(JSON.stringify(detail));
        from.dispatchEvent(new from.CustomEvent(name, {detail: own}));
        return true;
    }

    function closeAndRefresh(control) {
        const from = opener();
        if (from) {
            try {
                if (control.dataset.openerAction === 'reload') {
                    from.location.reload();
                } else if (typeof from.refresh === 'function') {
                    from.refresh();
                }
            } catch {
                // Opener may be unavailable or cross-origin.
            }
        }
        window.close();
    }

    on('click', {
        'close-window': () => window.close(),
        'print-page': () => window.print(),
        'go-back': () => window.history.back(),
        'confirm-click': (control, event) => {
            const message = control.dataset.confirm;
            if (message && !window.confirm(message)) {
                event.preventDefault();
            }
        },
        'navigate': (control, event) => {
            if (event.defaultPrevented) return;
            const target = (control.dataset.href || control.dataset.url || '').trim();
            if (!target || target.startsWith('//')) return;
            let url;
            try {
                url = new URL(target, window.location.origin);
            } catch {
                return;
            }
            if (url.origin !== window.location.origin || (url.protocol !== 'http:' && url.protocol !== 'https:')) {
                return;
            }
            event.preventDefault();
            window.location.assign(url.href);
        },
        'close-and-refresh': (control) => closeAndRefresh(control),
        // <a href="..." data-on-click="open-window" data-window="labs" data-window-size="900x700">: width x height. With
        // rel="noopener" the window gets no hold of this page.
        'open-window': (link, event) => {
            // With another button or such a key the browser opens the link where the user wants it.
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
            event.preventDefault();
            const [width, height] = (link.dataset.windowSize || '900x700').split('x');
            const opened = window.open(link.href, link.dataset.window || '_blank', 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0'
                + (link.relList.contains('noopener') ? ',noopener' : ''));
            if (opened) opened.focus();
        }
    });

    on('submit', {
        'confirm-submit': (form, event) => {
            const message = form.dataset.confirm;
            if (message && !window.confirm(message)) {
                event.preventDefault();
            }
        }
    });

    on('change', {
        'submit-form': (control) => {
            if (!control.form) return;
            if (control.dataset.requireValue === 'true' && !control.value) return;
            control.form.submit();
        }
    });

    // <input data-start="focus">: the field that the user fills in first.
    start('focus', (field) => field.focus());
    start('focus-and-select', (field) => {
        field.focus();
        field.select();
    });
    start('auto-close', (element) => {
        const delay = element.dataset.delayMs;
        if (delay !== undefined && /^\d+$/.test(delay)) {
            window.setTimeout(() => {
                window.focus();
                window.close();
            }, Number.parseInt(delay, 10));
        } else {
            window.focus();
            window.close();
        }
    });
    start('auto-print', () => window.print());
    start('auto-back', () => window.history.back());
    start('auto-close-and-refresh', (element) => closeAndRefresh(element));
    start('window-focus', () => window.focus());

    if (!isRead) {
        document.addEventListener('DOMContentLoaded', () => {
            isRead = true;
            startIn(document);
            // Another script can wait for the same event before it gives its names.
            setTimeout(reportUnknown, 0, document);
        });
    }

    window.carlosPage = Object.freeze({on, start, begin, insert, load, send, get, clean, opener, tell});
}());
