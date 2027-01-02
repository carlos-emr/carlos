/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * Keeps the API and message keys of The DHTML Calendar (jscalendar) by Mihai Bazon
 * and its translators, which was published under the GNU Lesser General Public License.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/**
 * jscalendar Calendar.setup() → Flatpickr compatibility shim.
 *
 * Translates legacy Calendar.setup({ inputField, ifFormat, button, ... })
 * calls into flatpickr() initialisations. This file is loaded AFTER
 * calendar.js (which provides the Calendar global and auto-loads flatpickr)
 * and the lang file (which may set Calendar._FD / Calendar._flatpickrLocale).
 *
 * Supported jscalendar params → flatpickr mapping:
 *   inputField  → target element (by ID)
 *   ifFormat    → dateFormat (converted from strftime to flatpickr tokens)
 *   showsTime   → enableTime + time_24hr (uses timeFormat param if present)
 *   button      → external trigger via toggle button click handler
 *   onUpdate    → onChange callback
 *   onClose     → onClose callback
 *   singleClick → (always true in flatpickr — dates are selected on click)
 *   firstDay    → locale.firstDayOfWeek (falls back to Calendar._FD)
 *   range       → minDate / maxDate
 *
 * Text typed into the box that is no date in its format stays as typed, is
 * marked, and stops the form from being saved (see Calendar._refuseUnreadableText).
 * A page whose server accepts a year or a year and month passes partialDates: true.
 *
 * @see https://github.com/carlos-emr/carlos/issues/1355
 * @since 2026-04-08
 */

/* ── Format conversion ──────────────────────────────────────────────────── */

/**
 * Convert a jscalendar / strftime format string to Flatpickr tokens.
 *
 * Only the tokens actually used across the 562 Calendar.setup() calls in the
 * codebase are mapped. Unmapped tokens pass through as literal text.
 *
 * @param {string} fmt  strftime-style format, e.g. "%Y-%m-%d" or "%d/%m/%Y"
 * @returns {string} Flatpickr format, e.g. "Y-m-d" or "d/m/Y"
 */
Calendar._convertFormat = function (fmt) {
    if (!fmt) return "Y-m-d";
    return fmt
        .replace(/%Y/g, "Y")     // 4-digit year
        .replace(/%y/g, "y")     // 2-digit year
        .replace(/%m/g, "m")     // month 01-12
        .replace(/%d/g, "d")     // day 01-31
        .replace(/%e/g, "j")     // day 1-31 (no leading zero)
        .replace(/%H/g, "H")     // hour 00-23
        .replace(/%I/g, "h")     // hour 01-12
        .replace(/%M/g, "i")     // minute 00-59
        .replace(/%S/g, "S")     // second 00-59
        .replace(/%P/g, "K")     // AM/PM
        .replace(/%p/g, "K")     // am/pm → K in flatpickr
        .replace(/%a/g, "D")     // abbreviated weekday name
        .replace(/%A/g, "l")     // full weekday name
        .replace(/%b/g, "M")     // abbreviated month name
        .replace(/%B/g, "F");    // full month name
};

/**
 * Format a Date object using jscalendar strftime tokens.
 *
 * Provides the legacy Date.print(fmt) behaviour that jscalendar patched onto
 * Date.prototype. Used by the onClose shim to give callbacks a compatible
 * cal.multiple[n].print() method (e.g. billingShortcutPg1.jsp).
 *
 * @param {Date}   date  the date to format
 * @param {string} fmt   strftime-style format string
 * @returns {string} formatted date string
 * @private
 */
Calendar._formatDate = function (date, fmt) {
    var y  = date.getFullYear();
    var mo = date.getMonth();
    var d  = date.getDate();
    var h  = date.getHours();
    var mi = date.getMinutes();
    var s  = date.getSeconds();
    var dow = date.getDay();
    return fmt
        .replace(/%Y/g, y)
        .replace(/%y/g, String(y).slice(-2))
        .replace(/%m/g, ("0" + (mo + 1)).slice(-2))
        .replace(/%d/g, ("0" + d).slice(-2))
        .replace(/%e/g, d)
        .replace(/%H/g, ("0" + h).slice(-2))
        .replace(/%I/g, ("0" + ((h % 12) || 12)).slice(-2))
        .replace(/%M/g, ("0" + mi).slice(-2))
        .replace(/%S/g, ("0" + s).slice(-2))
        .replace(/%P/g, (h < 12 ? "AM" : "PM"))
        .replace(/%p/g, (h < 12 ? "am" : "pm"))
        .replace(/%a/g, (Calendar._SDN[dow] || ""))
        .replace(/%A/g, (Calendar._DN[dow]  || ""))
        .replace(/%b/g, (Calendar._SMN[mo]  || ""))
        .replace(/%B/g, (Calendar._MN[mo]   || ""));
};

/* ── Typed text ─────────────────────────────────────────────────────────── */

/**
 * Build the reader of the text typed into a date box.
 *
 * Flatpickr's own parser starts from 1 January of this year and applies whatever
 * pieces of the format it finds in the text, so "19800512" was read as 1984-03-02
 * and "2026-02-31" as 3 March. This one reads real dates in the box's format and
 * nothing else. As before, "-", "/", "." and a space separate parts alike, a
 * leading zero may be missing, and a box with a time accepts the date alone.
 *
 * @param {string}  format   the Flatpickr format of the box
 * @param {Object}  l10n     the Flatpickr locale, for the names of months and AM/PM
 * @param {boolean} partial  whether a year, or a year and month, stands for its first day
 * @returns {function(string): (Date|undefined)|null} the reader, or null for a format
 *     with tokens it does not know, which stays with Flatpickr's parser
 * @private
 */
Calendar._dateReader = function (format, l10n, partial) {
    var numbers = { Y: "(\\d{4})", y: "(\\d{2})", i: "(\\d{2})", S: "(\\d{2})" };
    var names = { M: l10n.months.shorthand, F: l10n.months.longhand, K: l10n.amPM, D: null, l: null };
    var tokens = [], groups = 0, separator = "", pattern = "", timed = false;
    for (var at = 0; at < format.length; at++) {
        var token = format.charAt(at);
        if (/[-\/. ]/.test(token)) {
            separator += "[-/. ]";
        } else if (/[^A-Za-z\\]/.test(token)) {
            separator += token.replace(/[\\$()*+?[\]^{|}]/g, "\\$&");
        } else {
            if (!/[YyMFmdjHhiSKDl]/.test(token) || tokens.indexOf(token) !== -1) return null;
            // The time may be left out after a date, and the seconds at the end of a time.
            var optional = (/[HhiSK]/.test(token) && !timed && tokens.length > 0)
                || (token === "S" && at === format.length - 1);
            timed = timed || /[HhiSK]/.test(token);
            if (optional) { pattern += "(?:"; groups++; }
            // Without a separator beside it only two digits tell where a number ends.
            var packed = /[A-Za-z]/.test(format.charAt(at - 1) + format.charAt(at + 1));
            pattern += separator + (token in names ? "([^\\s\\d,/:-]+)" : numbers[token] || (packed ? "(\\d{2})" : "(\\d{1,2})"));
            separator = "";
            tokens.push(token);
        }
    }
    var whole = new RegExp("^" + pattern + separator + new Array(groups + 1).join(")?") + "$");
    var nameIndex = function (list, text) {
        for (var n = 0; n < list.length; n++) {
            if (list[n].toLowerCase().replace(/\.$/, "") === text.toLowerCase().replace(/\.$/, "")) return n;
        }
        return -1;
    };
    return function (text) {
        text = text.trim();
        var part = partial && /^(\d{4})(?:[-/. ](\d{1,2}))?$/.exec(text);
        var match = part ? null : whole.exec(text);
        if (!part && !match) return undefined;
        var year = part ? +part[1] : new Date().getFullYear();
        var month = part && part[2] ? +part[2] : 1;
        var day = 1, hour = 0, minute = 0, second = 0, half = -1;
        for (var t = 0; match && t < tokens.length; t++) {
            var found = match[t + 1];
            if (found === undefined) continue;
            switch (tokens[t]) {
                case "Y": year = +found; break;
                case "y": year = 2000 + +found; break;
                case "m": month = +found; break;
                case "M": case "F": month = nameIndex(names[tokens[t]], found) + 1; break;
                case "d": case "j": day = +found; break;
                case "H": case "h": hour = +found; break;
                case "i": minute = +found; break;
                case "S": second = +found; break;
                case "K": half = nameIndex(names.K, found); if (half === -1) return undefined; break;
            }
        }
        if (half !== -1) {
            if (hour < 1 || hour > 12) return undefined;
            hour = hour % 12 + half * 12;
        }
        if (year < 1 || month < 1 || month > 12 || hour > 23 || minute > 59 || second > 59) return undefined;
        var date = new Date(2000, 0, 1, hour, minute, second);
        date.setFullYear(year, month - 1, day);
        return date.getMonth() === month - 1 && date.getDate() === day ? date : undefined;
    };
};

/** The date boxes that hold text no date could be read from. */
Calendar._unreadable = [];

/**
 * Keep typed text that is no date, instead of the date Flatpickr makes of it.
 *
 * Flatpickr hands the text to its own setDate when the box loses the focus, on
 * Enter and on a press outside an open calendar, and writes the result into the
 * box. Text the reader refuses does not get that far: it stays in the box, a
 * message says how to write the date, and the form is not saved until the text
 * is corrected or removed. Text other than what the user last typed is the page's
 * (a stored value, an eForm's own spelling): it is neither changed nor refused.
 *
 * @param {Object}      fp       the flatpickr instance
 * @param {HTMLElement} inputEl  its text box
 * @param {Object}      params   the Calendar.setup configuration
 * @returns {function(): void} the close hook, which puts back text that Flatpickr
 *     replaced while closing
 * @private
 */
Calendar._refuseUnreadableText = function (fp, inputEl, params) {
    var read = Calendar._dateReader(fp.config.dateFormat, fp.l10n, params.partialDates === true);
    if (!read) return function () {};
    var example = fp.formatDate(new Date(2026, 11, 31, 14, 30), fp.config.dateFormat);
    var message = ((Calendar._TT && Calendar._TT["INVALID_DATE"])
        || "This date cannot be read. Write it like {0}, or pick it from the calendar.").replace("{0}", example);
    var note = null, outline = "", typed = "", kept = null, told = false;

    /** The date of the text, unless it lies outside the years the page allows. */
    var dateOf = function (text) {
        var date = read(text);
        return date && fp.isEnabled(date, false) ? date : undefined;
    };
    /** Whether the box holds what the user typed, and that is no date. */
    var refused = function () {
        var text = inputEl.value.trim();
        return text !== "" && text === typed && !dateOf(text);
    };
    var visible = function () { return inputEl.getClientRects().length > 0; };
    // The browser cannot point at a box that is out of sight, so its own message never appears.
    var tell = function () {
        if (told || visible()) return;
        told = true;
        setTimeout(function () { told = false; }, 0);
        window.alert('"' + inputEl.value + '": ' + message);
    };
    var box = {
        input: inputEl,
        /** Take the mark away once the user's unreadable text is gone, whoever replaced it. */
        recheck: function () {
            if (!note || refused()) return;
            Calendar._unreadable.splice(Calendar._unreadable.indexOf(box), 1);
            inputEl.setCustomValidity("");
            inputEl.removeAttribute("aria-invalid");
            inputEl.style.outline = outline;
            var described = (inputEl.getAttribute("aria-describedby") || "").split(/\s+/)
                .filter(function (id) { return id && id !== note.id; }).join(" ");
            if (described) inputEl.setAttribute("aria-describedby", described);
            else inputEl.removeAttribute("aria-describedby");
            if (note.parentNode) note.parentNode.removeChild(note);
            note = null;
        },
        /** Hide the message while it lies over the control in use; the outline stays. */
        uncover: function (control) {
            var over = note.getBoundingClientRect(), used = control.getBoundingClientRect();
            var covers = control !== inputEl && used.left < over.right && used.right > over.left
                && used.top < over.bottom && used.bottom > over.top;
            note.style.visibility = covers ? "hidden" : "";
        },
        report: function () {
            inputEl.setCustomValidity(message);
            if (visible()) inputEl.reportValidity();
            else tell();
        }
    };
    var mark = function () {
        inputEl.setCustomValidity(message);
        if (note) return;
        Calendar._unreadable.push(box);
        Calendar._stopUnreadableSaves();
        inputEl.setAttribute("aria-invalid", "true");
        outline = inputEl.style.outline;
        inputEl.style.outline = "2px solid #b02a37";
        note = document.createElement("div");
        note.id = "calendarDateError" + (Calendar._notes = (Calendar._notes || 0) + 1);
        // eForms and forms print as they are shown; these classes keep the message off the paper.
        note.className = "DoNotPrint d-print-none";
        note.setAttribute("role", "alert");
        // Placed below the box without moving anything, since forms and eForms have fixed layouts, and
        // without taking the clicks meant for what lies under it.
        note.style.cssText = "position:absolute;left:0;top:0;z-index:1000;pointer-events:none;max-width:24em;padding:2px 6px;"
            + "border:1px solid #b02a37;background:#fff;color:#b02a37;font:12px/1.4 sans-serif;text-align:left;white-space:normal";
        note.textContent = message;
        inputEl.setAttribute("aria-describedby", ((inputEl.getAttribute("aria-describedby") || "") + " " + note.id).trim());
        inputEl.parentNode.insertBefore(note, inputEl.nextSibling);
        var under = inputEl.getBoundingClientRect(), from = note.getBoundingClientRect();
        note.style.left = (under.left - from.left) + "px";
        note.style.top = (under.bottom - from.top) + "px";
    };

    var setDate = fp.setDate;
    fp.setDate = function (date, triggerChange, format) {
        // Only the box's own text; "today" is a word Flatpickr knows.
        if (typeof date !== "string" || date !== inputEl.value || date.trim() === "" || date.trim() === "today"
            || (format && format !== fp.config.dateFormat)) {
            return setDate.apply(fp, arguments);
        }
        var parsed = dateOf(date);
        if (parsed) return setDate.call(fp, parsed, triggerChange, format);
        // A press outside an open calendar with a time writes the box once more, then closes it.
        if (!triggerChange) {
            kept = date;
            setTimeout(function () { kept = null; }, 0);
        }
        if (refused()) mark();
    };
    // Captured, to see the user's text before a handler of the page rewrites it.
    inputEl.addEventListener("input", function (event) {
        // Flatpickr and page scripts send this event too, untrusted, for text they wrote.
        if (event.isTrusted) typed = inputEl.value.trim();
        box.recheck();
    }, true);
    inputEl.addEventListener("invalid", function () { if (note) tell(); });
    return function () {
        if (kept !== null) inputEl.value = kept;
        kept = null;
    };
};

/**
 * Stop the save of a form with an unreadable date. The browser does that itself
 * for a submit button; most legacy pages call form.submit(), which skips its
 * checks, and some forms turn them off. Installed with the first such text.
 * @private
 */
Calendar._stopUnreadableSaves = function () {
    if (Calendar._stoppingSaves) return;
    Calendar._stoppingSaves = true;
    var recheck = function () {
        Calendar._unreadable.slice().forEach(function (box) { box.recheck(); });
    };
    var stops = function (form) {
        recheck();
        var boxes = Calendar._unreadable.filter(function (box) { return box.input.form === form && !box.input.disabled; });
        if (boxes.length) boxes[0].report();
        return boxes.length > 0;
    };
    // The page may have put a date in the box itself (a "Today" link, Reset). Look before and after
    // each click, so that the browser does not refuse the form for text that is gone.
    document.addEventListener("click", function () {
        recheck();
        setTimeout(recheck, 0);
    }, true);
    document.addEventListener("focusin", function (event) {
        Calendar._unreadable.forEach(function (box) { box.uncover(event.target); });
    });
    window.addEventListener("submit", function (event) {
        if ((event.submitter && event.submitter.formNoValidate) || !stops(event.target)) return;
        event.preventDefault();
        event.stopImmediatePropagation();
    }, true);
    var submit = HTMLFormElement.prototype.submit;
    HTMLFormElement.prototype.submit = function () {
        if (!stops(this)) return submit.apply(this, arguments);
    };
};

/* ── Calendar.setup() — public entry point ──────────────────────────────── */

/**
 * Drop-in replacement for the jscalendar Calendar.setup() helper.
 *
 * If flatpickr is not yet loaded (async injection still pending), the call
 * is queued and replayed automatically once the library is available.
 *
 * @param {Object} params  jscalendar-style configuration object
 */
Calendar.setup = function (params) {
    if (!params) return;

    if (!Calendar._flatpickrReady) {
        Calendar._pendingSetups.push(params);
        return null;
    }

    /* If a locale file is still pending (lang shim set _pendingLocaleUrl after
     * _ensureFlatpickr already ran because flatpickr was cached), load the
     * locale now and queue this call + any future calls until it arrives. */
    if (Calendar._pendingLocaleUrl) {
        Calendar._pendingSetups.push(params);
        var url = Calendar._pendingLocaleUrl;
        Calendar._pendingLocaleUrl = null;
        var js = Calendar._localeScript(url);
        js.onload = function () { Calendar._flushPending(); };
        js.onerror = function () {
            if (typeof console !== "undefined") {
                console.warn("Calendar shim: failed to load flatpickr locale");
            }
            Calendar._flushPending();
        };
        document.head.appendChild(js);
        return null;
    }

    return Calendar._doSetup(params);
};

/* ── Calendar._doSetup() — internal implementation ──────────────────────── */

/**
 * Actually initialise a flatpickr instance from jscalendar-style params.
 * Called directly when flatpickr is loaded, or deferred via the pending queue.
 *
 * @param {Object} params  jscalendar-style configuration object
 * @private
 */
Calendar._doSetup = function (params) {
    /* ── Resolve element IDs to DOM nodes ────────────────────────────── */
    var inputEl = (typeof params.inputField === "string")
        ? document.getElementById(params.inputField)
        : params.inputField;

    var buttonEl = (typeof params.button === "string")
        ? document.getElementById(params.button)
        : params.button;

    if (!inputEl && !buttonEl) {
        if (typeof console !== "undefined") {
            console.warn("Calendar.setup shim: no inputField or button found – skipping.");
        }
        return;
    }

    /* ── Build flatpickr options ─────────────────────────────────────── */
    var fpOpts = {
        allowInput: true,
        // Forms with their own input shortcut can reserve opening for the calendar button.
        clickOpens: params.clickOpens !== false,
        dateFormat: Calendar._convertFormat(params.ifFormat || null)
    };

    /* Time support */
    if (params.showsTime) {
        fpOpts.enableTime = true;
        fpOpts.time_24hr = (params.timeFormat !== "12");
        if (fpOpts.dateFormat.indexOf("H") === -1 &&
            fpOpts.dateFormat.indexOf("h") === -1) {
            fpOpts.dateFormat += " H:i";
        }
    }

    /* Year range */
    if (params.range && params.range.length === 2) {
        // As dates: Flatpickr would read text in the format of the box.
        fpOpts.minDate = new Date(+params.range[0], 0, 1);
        fpOpts.maxDate = new Date(+params.range[1], 11, 31, 23, 59);
    }

    /* Multiple date selection (used by billingShortcutPg1.jsp) */
    if (params.multiple) {
        fpOpts.mode = "multiple";
        var initDates = [];
        if (Array.isArray(params.multiple)) {
            for (var mi = 0; mi < params.multiple.length; mi++) {
                if (params.multiple[mi]) initDates.push(params.multiple[mi]);
            }
        }
        if (initDates.length) {
            fpOpts.defaultDate = initDates;
        }
    }

    /* First day of week (from lang file or explicit param) */
    var firstDay = (typeof params.firstDay === "number")
        ? params.firstDay
        : Calendar._FD;
    var localeObj = {};
    if (Calendar._flatpickrLocale && typeof flatpickr !== "undefined" &&
        flatpickr.l10ns && flatpickr.l10ns[Calendar._flatpickrLocale]) {
        localeObj = flatpickr.l10ns[Calendar._flatpickrLocale];
    }
    if (firstDay != null) {
        fpOpts.locale = Object.assign({}, localeObj, { firstDayOfWeek: firstDay });
    } else if (Calendar._flatpickrLocale) {
        fpOpts.locale = Calendar._flatpickrLocale;
    }

    /* onUpdate → flatpickr onChange */
    if (typeof params.onUpdate === "function") {
        fpOpts.onChange = function () { params.onUpdate(); };
    }

    /* onClose hooks: the page's own (below), then the keyboard focus return.
     * Flatpickr accepts a list of hooks. */
    var closeHooks = [];
    fpOpts.onClose = closeHooks;

    /* onClose → flatpickr onClose with legacy cal shim.
     * jscalendar passed the calendar instance to onClose(cal), where cal had
     * .multiple (hash of Date objects with .print(fmt)), .hide(), .date, and
     * .params. billingShortcutPg1.jsp relies on cal.multiple and cal.hide(). */
    if (typeof params.onClose === "function") {
        closeHooks.push(function (selectedDates, dateStr, instance) {
            var calShim = {
                // jscalendar's onClose handlers end with cal.hide(). Flatpickr's
                // close() has no re-entry guard and fires onClose again, so a hide()
                // made while closing recursed until the stack overflowed (#5055).
                // It clears isOpen before firing onClose, which is what this tests.
                hide: function () { if (instance.isOpen) instance.close(); },
                multiple: {},
                date: selectedDates[0] || new Date(),
                params: params
            };
            for (var ci = 0; ci < selectedDates.length; ci++) {
                var wrapped = new Date(selectedDates[ci].getTime());
                wrapped.print = function (fmt) {
                    return Calendar._formatDate(this, fmt);
                };
                calShim.multiple[ci] = wrapped;
            }
            params.onClose(calShim);
        });
    }

    /* Focus back to the trigger once the calendar closes, when it was opened from
     * the trigger with the keyboard (returnFocusTo, set below), unless the user
     * has already moved focus somewhere else (another field). Registered before
     * flatpickr() runs: Flatpickr copies its hook lists when it starts. */
    var returnFocusTo = null;
    closeHooks.push(function (selectedDates, dateStr, instance) {
        var back = returnFocusTo;
        returnFocusTo = null;
        if (!back) return;
        var active = document.activeElement;
        if (!active || active === document.body || active === inputEl || active === back
            || (instance.calendarContainer && instance.calendarContainer.contains(active))) {
            back.focus();
        }
    });

    /* ── Initialise flatpickr on the input element ───────────────────── */
    var target = inputEl || buttonEl;
    // A page that names its field by `name` only has no inputField element, and
    // reads the dates in its own onClose (billingShortcutPg1.jsp's billDate
    // textarea, #5055). Flatpickr bound to the trigger itself opened on the same
    // click the trigger handler below toggles, so the calendar never appeared, and
    // its key and blur handlers read a .value a link does not have. Give it a
    // hidden stand-in field beside the trigger, placed at the trigger, instead.
    // Hidden by style, not type="hidden": Flatpickr turns its field into a text box.
    // Only for a page that takes the dates in its own hook: with no field and no
    // hook, a calendar that opened would have nowhere to put the pick.
    var pageTakesDates = typeof params.onClose === "function" || typeof params.onUpdate === "function";
    if (!inputEl && buttonEl && buttonEl.parentNode && pageTakesDates) {
        target = document.createElement("input");
        target.type = "text";
        target.style.display = "none";
        target.tabIndex = -1;
        target.setAttribute("aria-hidden", "true");
        buttonEl.parentNode.insertBefore(target, buttonEl.nextSibling);
        fpOpts.positionElement = buttonEl;
        // A press on the trigger is then outside Flatpickr's field: without this the
        // press closed an open calendar and the click reopened it at once.
        fpOpts.ignoredFocusElements = [buttonEl];
    }
    // Legacy Calendar.setup did not rewrite the field before the form's onload
    // handler. eForms often receive an ISO date and format it themselves there.
    var initialValue = inputEl ? inputEl.value : null;
    if (!params.multiple && /^\d{4}-\d{2}-\d{2}$/.test(initialValue || "")) {
        fpOpts.defaultDate = flatpickr.parseDate(initialValue, "Y-m-d");
    }
    /* carlosPage registers delegated handlers via data-on-change, data-on-open, etc.
     * Flatpickr copies element.dataset straight into its config and calls .bind() on
     * any hook name it finds, so default unset hook keys to [] before starting. */
    var fpHookKeys = [
        "onChange", "onClose", "onDayCreate", "onDestroy", "onKeyDown", "onMonthChange",
        "onOpen", "onParseConfig", "onPreCalendarPosition", "onReady", "onValueUpdate", "onYearChange"
    ];
    for (var hi = 0; hi < fpHookKeys.length; hi++) {
        if (!Object.prototype.hasOwnProperty.call(fpOpts, fpHookKeys[hi])) {
            fpOpts[fpHookKeys[hi]] = [];
        }
    }
    // Flatpickr copies its hooks when it starts, so this one looks up its work when it runs.
    var keepTypedText = null;
    closeHooks.unshift(function () { if (keepTypedText) keepTypedText(); });
    var fp = flatpickr(target, fpOpts);
    if (inputEl && !params.multiple) {
        inputEl.value = initialValue;
        if (fp && inputEl === fp.input && /^input$/i.test(inputEl.tagName)) {
            keepTypedText = Calendar._refuseUnreadableText(fp, inputEl, params);
        }
    }

    /* ── Button trigger ──────────────────────────────────────────────── */
    // returnFocusTo is the trigger only when the calendar was opened from it with
    // the keyboard; a mouse user's focus is left exactly where Flatpickr leaves it.
    if (buttonEl && buttonEl !== inputEl) {
        var openFromTrigger = function () {
            fp.toggle();
            // Hand keyboard activation to a selectable day so arrow keys and Enter
            // work even when allowInput prevents Flatpickr's input-key navigation.
            if (fp.isOpen && Calendar._focusDay(fp)) returnFocusTo = buttonEl;
        };
        buttonEl.addEventListener("click", function (e) {
            e.preventDefault();
            e.stopPropagation();
            // A click with no pointer behind it (detail 0) is a real button or link
            // activated from the keyboard; a mouse click only toggles, as before.
            if (e.detail === 0) openFromTrigger();
            else fp.toggle();
        });
        // Most triggers are an <img> or an <a> with no href, which Tab never reaches
        // and Enter never activates: make them a focusable button.
        if (Calendar._makeKeyboardTrigger(buttonEl)) {
            buttonEl.addEventListener("keydown", function (e) {
                if (e.key !== "Enter" && e.key !== " " && e.key !== "Spacebar") return;
                e.preventDefault();
                e.stopPropagation();
                openFromTrigger();
            });
        }
    }

    /* ── Keyboard from the date box ──────────────────────────────────── */
    // With allowInput the arrow keys stay in the box for typing. Alt+ArrowDown
    // (or ArrowDown in an empty box) moves focus into the calendar instead, and
    // Escape closes it; focus then stays in the box.
    if (inputEl && fp && inputEl === fp.input) {
        inputEl.addEventListener("keydown", function (e) {
            if (e.key === "Escape" || e.key === "Esc") {
                if (!fp.isOpen) return;
                e.preventDefault();
                returnFocusTo = null;
                fp.close();
                return;
            }
            if ((e.key !== "ArrowDown" && e.key !== "Down") || e.ctrlKey || e.metaKey || e.shiftKey) return;
            if (!e.altKey && inputEl.value !== "") return;
            // A page that reserves opening for its button keeps that: the box only moves into a calendar already open.
            if (!fp.isOpen && e.altKey && params.clickOpens !== false) fp.open();
            if (fp.isOpen && Calendar._focusDay(fp)) {
                e.preventDefault();
                returnFocusTo = null;
            }
        });
    }

    return fp;
};

/* ── Keyboard helpers ───────────────────────────────────────────────────── */

/**
 * Move focus into an open calendar: to the selected day, else today, else the
 * first day that can be chosen. Flatpickr's own keys (arrows, Enter, Escape)
 * work from there.
 *
 * @param {Object} fp  the flatpickr instance
 * @returns {boolean} whether a day took focus
 * @private
 */
Calendar._focusDay = function (fp) {
    if (!fp || !fp.isOpen || !fp.calendarContainer) return false;
    var day = fp.calendarContainer.querySelector(".flatpickr-day.selected:not(.flatpickr-disabled)")
        || fp.calendarContainer.querySelector(".flatpickr-day.today:not(.flatpickr-disabled)")
        || fp.calendarContainer.querySelector(".flatpickr-day:not(.flatpickr-disabled):not(.hidden)");
    if (!day) return false;
    day.focus();
    return true;
};

/**
 * Make a calendar trigger reachable with Tab and named for a screen reader. A
 * control the keyboard already activates (a button, a link with an href, a
 * button-type input) only gets a name when it has none (an icon-only button).
 * Anything else (an <img>, an <a> with no href, a <span>) also becomes a
 * focusable button. A form field used as the trigger, or one the page took out
 * of the tab order (tabindex="-1"), is left as it is.
 *
 * @param {Element} el  the trigger element
 * @returns {boolean} true when the caller must wire Enter and Space itself
 * @private
 */
Calendar._makeKeyboardTrigger = function (el) {
    var tag = String(el.tagName || "").toUpperCase();
    var type = String(el.getAttribute("type") || "").toLowerCase();
    var formField = tag === "SELECT" || tag === "TEXTAREA"
        || (tag === "INPUT" && !/^(button|submit|reset|image)$/.test(type));
    if (formField) return false;
    // The compatibility stylesheet hides unused legacy *_cal icons. A configured,
    // keyboard-reachable control must stay visible, including native buttons/links.
    if (el.getAttribute("tabindex") !== "-1") el.setAttribute("data-calendar-trigger", "true");
    var native = tag === "BUTTON" || tag === "INPUT" || (tag === "A" && el.hasAttribute("href"));
    if (!native && el.getAttribute("tabindex") === "-1") return false;
    // A link around an <img alt="..."> is named by the image (the prevention report's calendar).
    var image = el.querySelector ? el.querySelector("img[alt]:not([alt='']), img[title]:not([title=''])") : null;
    var named = el.getAttribute("aria-label") || el.getAttribute("aria-labelledby") || el.getAttribute("title")
        || String(el.getAttribute("alt") || "").trim() || String(el.getAttribute("value") || "").trim()
        || String(el.textContent || "").trim() || image;
    if (!named) el.setAttribute("aria-label", (Calendar._TT && Calendar._TT["CHOOSE_DATE"]) || "Choose a date");
    if (native) return false;
    if (!el.hasAttribute("tabindex")) el.setAttribute("tabindex", "0");
    if (!el.hasAttribute("role")) el.setAttribute("role", "button");
    return true;
};
