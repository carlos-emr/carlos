/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const SCRIPT_PATH = path.resolve(
    __dirname,
    "../../main/webapp/hospitalReportManager/hrmActions.js"
);
const SCRIPT_SOURCE = fs.readFileSync(SCRIPT_PATH, "utf8");

function makeEl(tag, id, extra = {}) {
    const attrs = Object.assign({}, extra.attrs || {});
    const el = {
        tagName: tag.toUpperCase(),
        id: id || "",
        value: extra.value ?? "",
        textContent: extra.textContent ?? "",
        disabled: Boolean(extra.disabled),
        checked: extra.checked !== undefined ? Boolean(extra.checked) : false,
        style: Object.assign({}, extra.style || {}),
        children: [],
        listeners: {},
        options: extra.options || [],
        selectedIndex: extra.selectedIndex ?? 0,
        parentNode: null,
        getAttribute(name) {
            return Object.prototype.hasOwnProperty.call(attrs, name) ? attrs[name] : null;
        },
        setAttribute(name, val) {
            attrs[name] = String(val);
        },
        removeAttribute(name) {
            delete attrs[name];
        },
        appendChild(child) {
            child.parentNode = this;
            this.children.push(child);
            return child;
        },
        addEventListener(evt, fn) {
            this.listeners[evt] = fn;
        },
        closest() {
            return null;
        },
        submit() {
            this.submitted = true;
        },
        focus() {
            this.focused = true;
        }
    };
    return el;
}

function createHarness(opts = {}) {
    const elements = new Map();
    const ajaxCalls = [];
    const broadcasts = [];
    const createdForms = [];

    function register(el) {
        if (el.id) {
            elements.set(el.id, el);
        }
        return el;
    }

    const body = makeEl("body", "");
    body.appendChild = function (child) {
        createdForms.push(child);
        this.children.push(child);
        return child;
    };
    body.removeChild = function (child) {
        const idx = this.children.indexOf(child);
        if (idx >= 0) {
            this.children.splice(idx, 1);
        }
        return child;
    };

    const doc = {
        body,
        getElementById(id) {
            return elements.get(id) || null;
        },
        createElement(tag) {
            return makeEl(tag, "");
        },
        createTextNode(text) {
            return { nodeType: 3, textContent: String(text) };
        },
        querySelectorAll(selector) {
            if (selector === 'meta[name="csrf-token"]') {
                return [];
            }
            return [];
        }
    };

    let autoCompleteConfig = null;
    const jQueryFn = function (selector) {
        const target = typeof selector === "string" && selector.startsWith("#")
            ? elements.get(selector.slice(1))
            : null;
        return {
            length: target ? 1 : 0,
            autocomplete(cfg) {
                autoCompleteConfig = cfg;
                return this;
            }
        };
    };
    jQueryFn.ajax = function (config) {
        ajaxCalls.push(config);
        if (opts.onAjax) {
            opts.onAjax(config);
        }
    };

    class FakeBroadcastChannel {
        constructor(name) {
            this.name = name;
        }
        postMessage(msg) {
            broadcasts.push({ channel: this.name, msg });
        }
        close() {
            this.closed = true;
        }
    }

    const win = {
        document: doc,
        contextpath: "/carlos",
        jQuery: jQueryFn,
        BroadcastChannel: opts.disableBroadcast ? undefined : FakeBroadcastChannel,
        opener: opts.opener || null,
        parent: opts.parent || null,
        closed: false,
        closeCalls: 0,
        close() {
            this.closeCalls++;
        },
        location: {
            reloads: 0,
            reload() {
                this.reloads++;
            }
        }
    };
    win.window = win;
    if (!win.parent) {
        win.parent = win;
    }

    const ctx = vm.createContext(win);
    vm.runInContext(SCRIPT_SOURCE, ctx);
    return { win, register, elements, ajaxCalls, broadcasts, createdForms, getAutoCompleteConfig: () => autoCompleteConfig };
}

test("hrmActions.js uses zero innerHTML and is safe to include twice", () => {
    assert.equal(SCRIPT_SOURCE.includes("innerHTML"), false);
    const h = createHarness();
    vm.runInContext(SCRIPT_SOURCE, h.win);
    for (const name of [
        "doSignOff", "signOffHrm", "revokeSignOffHrm",
        "addProvToHrm", "removeProvFromHrm", "updateHrmProviderAssignments",
        "addDemoToHrm", "removeDemoFromHrm",
        "makeActiveSubClass", "makeIndependent",
        "addComment", "deleteComment",
        "setDescription", "editCategory", "updateCategory",
        "printHrm", "setupHrmDemoAutoCompletion"
    ]) {
        assert.equal(typeof h.win[name], "function", `missing global handler ${name}`);
    }
});

test("doSignOff handles popup BroadcastChannel, COOP close, fallback direct notify, legacy inline, cached reload, failure, and parsererror", () => {
    // 1. COOP popup (opener == null, data-inbox-window="true") -> BroadcastChannel + window.close()
    const coop = createHarness({
        onAjax(cfg) {
            assert.equal(cfg.url, "/carlos/hospitalReportManager/Modify");
            assert.equal(cfg.headers["X-Requested-With"], "XMLHttpRequest");
            cfg.success({ success: true, message: "Success", clearedCount: 1 });
        }
    });
    coop.register(makeEl("section", "hrmdoc_7", {
        attrs: { "data-inbox-window": "true", "data-inbox-inline": "false" }
    }));
    coop.register(makeEl("input", "signoff7", { value: "Sign-Off" }));
    coop.register(makeEl("span", "signoffstatus7"));

    coop.win.signOffHrm(7);
    assert.equal(coop.broadcasts.length, 1);
    assert.equal(coop.broadcasts[0].channel, "inboxhub-refresh");
    assert.deepEqual(JSON.parse(JSON.stringify(coop.broadcasts[0].msg)), {
        action: "refresh",
        segmentID: "7",
        labType: "HRM",
        clearedCount: 1
    });
    assert.equal(coop.win.closeCalls, 1);

    // 2. Fallback (no BroadcastChannel) calls opener.dropAcknowledgedInboxhubItem directly
    let droppedArgs = null;
    const openerWin = {
        closed: false,
        document: { getElementById: () => ({}) },
        dropAcknowledgedInboxhubItem(seg, type, cleared) {
            droppedArgs = [seg, type, cleared];
        }
    };
    const fallback = createHarness({
        disableBroadcast: true,
        opener: openerWin,
        onAjax(cfg) {
            cfg.success({ success: true, message: "Success", clearedCount: 2 });
        }
    });
    fallback.register(makeEl("section", "hrmdoc_7", {
        attrs: { "data-inbox-window": "true", "data-inbox-inline": "false" }
    }));
    fallback.register(makeEl("input", "signoff7", { value: "Sign-Off" }));
    fallback.win.doSignOff(7, true);
    assert.deepEqual(droppedArgs, ["7", "HRM", 2]);
    assert.equal(fallback.win.closeCalls, 1);

    // 3. Cached older Inboxhub without refreshInboxhubAfterHrmRevoke reloads directly on revoke without BroadcastChannel
    let cachedReloads = 0;
    const cachedOpener = {
        closed: false,
        document: { getElementById: (id) => (id === "inboxSearchForm" ? {} : null) },
        location: { reload() { cachedReloads++; } }
    };
    const cached = createHarness({
        opener: cachedOpener,
        onAjax(cfg) {
            cfg.success({ success: true, message: "Success", clearedCount: 0 });
        }
    });
    cached.register(makeEl("section", "hrmdoc_7", {
        attrs: { "data-inbox-window": "false", "data-inbox-inline": "false" }
    }));
    const cachedBtn = cached.register(makeEl("input", "signoff7", { value: "Revoke Sign-Off" }));
    cached.win.revokeSignOffHrm(7);
    assert.equal(cachedReloads, 1);
    assert.equal(cached.broadcasts.length, 0);
    assert.equal(cachedBtn.value, "Sign-Off");
    assert.equal(cached.win.closeCalls, 0);

    // 4. Legacy inline hides ONLY #hrmdoc_7 and invokes refreshCategoryList()
    let refreshedLegacy = false;
    const legacy = createHarness({
        onAjax(cfg) {
            cfg.success({ success: true, message: "Success", clearedCount: 1 });
        }
    });
    legacy.win.refreshCategoryList = () => { refreshedLegacy = true; };
    const hrmSection = legacy.register(makeEl("section", "hrmdoc_7", {
        attrs: { "data-inbox-window": "false", "data-inbox-inline": "true" }
    }));
    legacy.register(makeEl("input", "signoff7", { value: "Sign-Off" }));
    legacy.win.doSignOff(7, true);
    assert.equal(hrmSection.style.display, "none");
    assert.equal(refreshedLegacy, true);

    // 5. Failure keeps button unchanged and prints server message; 2xx parsererror shows reconciliation warning
    const failing = createHarness({
        onAjax(cfg) {
            cfg.success({ success: false, message: "Locked report" });
        }
    });
    const failBtn = failing.register(makeEl("input", "signoff7", { value: "Sign-Off" }));
    const failStatus = failing.register(makeEl("span", "signoffstatus7"));
    failing.win.doSignOff(7, true);
    assert.equal(failBtn.value, "Sign-Off");
    assert.equal(failStatus.textContent, "Locked report");

    const parseErr = createHarness({
        onAjax(cfg) {
            cfg.error({ status: 200, responseText: "<html>not json</html>" }, "parsererror");
        }
    });
    const parseStatus = parseErr.register(makeEl("span", "signoffstatus7"));
    parseErr.win.doSignOff(7, true);
    assert.match(parseStatus.textContent, /may have been saved/i);
});

test("setDescription enforces 255 Unicode code points and ignores stale older responses via monotonic attempt counter", () => {
    const callbacks = [];
    const h = createHarness({
        onAjax(cfg) {
            callbacks.push(cfg);
        }
    });
    const field = h.register(makeEl("input", "descriptionField_55_hrm", {
        value: "\uD83D\uDE00".repeat(256),
        attrs: { "data-max-code-points": "255", "data-too-long-message": "Too long!" }
    }));
    const status = h.register(makeEl("span", "descriptionstatus55"));

    // 256 supplementary emojis -> rejected locally with zero AJAX calls
    h.win.setDescription(55);
    assert.equal(h.ajaxCalls.length, 0);
    assert.equal(status.textContent, "Too long!");

    // 255 supplementary emojis (510 UTF-16 code units) -> allowed
    field.value = "\uD83D\uDE00".repeat(255);
    h.win.setDescription(55);
    field.value = "Updated description";
    h.win.setDescription(55);
    assert.equal(callbacks.length, 2);

    // Second request finishes first, then stale first request returns error -> stale error ignored
    callbacks[1].success({ success: true, message: "Success" });
    assert.equal(status.textContent, "Success");
    callbacks[0].error({ status: 500 }, "error");
    assert.equal(status.textContent, "Success");
});

test("addDemoToHrm, removeDemoFromHrm, updateHrmProviderAssignments, makeIndependent, and updateCategory preserve invariants", () => {
    let nextResult = { success: false, message: "Failed" };
    const h = createHarness({
        onAjax(cfg) {
            cfg.success(nextResult);
        }
    });
    const btnIds = ["msgBtn_55", "mainTickler_55", "mainEchart_55", "mainMaster_55", "mainApptHistory_55"];
    const buttons = btnIds.map(id => h.register(makeEl("input", id, { disabled: false })));
    const demoFind = h.register(makeEl("input", "demofind55hrm", { value: "4242" }));
    const demoAuto = h.register(makeEl("input", "autocompletedemo55hrm", { value: "FAKE, Patient", style: { display: "none" } }));
    const demoStatus = h.register(makeEl("div", "demostatus55", { textContent: "FAKE, Patient" }));
    const provStatus = h.register(makeEl("span", "provstatus55"));
    const provBox = h.register(makeEl("div", "assignedProviders55"));
    const similarBox = h.register(makeEl("div", "similarNotice55", { textContent: "Related reports" }));
    const similarStatus = h.register(makeEl("span", "similarstatus55"));

    // removeDemoFromHrm failure preserves patient link & enabled buttons
    h.win.removeDemoFromHrm(55);
    assert.equal(demoFind.value, "4242");
    assert.equal(buttons.every(b => b.disabled === false), true);

    // removeDemoFromHrm success clears demofind, shows autocomplete, disables all 5 buttons
    nextResult = {
        success: true,
        message: "Success",
        providers: [{ id: 10, providerNo: "999998", providerName: "Doctor <script>FAKE</script>", signedOff: true, signedOffTimestamp: "2026-10-15" }]
    };
    h.win.removeDemoFromHrm(55);
    assert.equal(demoFind.value, "");
    assert.equal(demoAuto.style.display, "");
    assert.equal(buttons.every(b => b.disabled === true), true);
    assert.equal(provBox.children.length, 1);

    // addDemoToHrm success re-enables all 5 buttons and appends (remove) link + MRP notice in inline mode
    h.register(makeEl("section", "hrmdoc_55", { attrs: { "data-inbox-inline": "true" } }));
    demoFind.value = "4243";
    demoAuto.value = "FAKE, Second";
    nextResult = { success: true, message: "Success", mrpRouted: true };
    h.win.addDemoToHrm(55);
    assert.equal(buttons.every(b => b.disabled === false), true);
    assert.equal(demoAuto.style.display, "none");
    assert.equal(demoStatus.children.some(c => c.textContent === "(remove)"), true);
    assert.equal(demoStatus.children.some(c => /Routed to MRP/i.test(c.textContent)), true);

    // makeIndependent failure preserves #similarNotice55
    nextResult = { success: false, message: "Cannot detach" };
    h.win.makeIndependent(55);
    assert.notEqual(similarBox.style.display, "none");
    assert.equal(similarStatus.textContent, "Cannot detach");

    // updateCategory updates label only without disabling patient buttons
    const chooseCat = h.register(makeEl("div", "chooseCategory_55", { style: { display: "" } }));
    const showCat = h.register(makeEl("div", "showCategory_55", { style: { display: "none" } }));
    const catLabel = h.register(makeEl("span", "hrmCategory_55"));
    h.register(makeEl("select", "selectedCategory_55", {
        value: "2",
        options: [{ value: "2", text: "Radiology" }],
        selectedIndex: 0
    }));
    nextResult = { success: true, message: "Success" };
    h.win.updateCategory(55);
    assert.equal(catLabel.textContent, "Radiology");
    assert.equal(chooseCat.style.display, "none");
    assert.equal(showCat.style.display, "");
    assert.equal(buttons.every(b => b.disabled === false), true);
});
