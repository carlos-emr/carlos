/**
 *  Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved. *
 *  This software is published under the GPL GNU General Public License.
 *  This program is free software; you can redistribute it and/or
 *  modify it under the terms of the GNU General Public License
 *  as published by the Free Software Foundation; either version 3
 *  of the License, or (at your option) any later version. *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 *  GNU General Public License for more details. * * You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
 *
 *
 *  This software was written for the
 *  Department of Family Medicine
 *  McMaster University
 *  Hamilton
 *  Ontario, Canada   Creates a new instance of CommonLabResultData
 *
 *  Refactored to remove prototype.js dependencies and use native JS/fetch API
 */


/************init global data methods*****************/

// Shared by standalone lab displays and inline inbox/queue hosts. COOP may sever
// the matching popup's opener, but same-origin BroadcastChannel still reaches both.
if (typeof BroadcastChannel !== 'undefined' && typeof contextpath === 'string') {
    try {
        const matchChannel = new BroadcastChannel('lab-patient-match-' + contextpath);
        matchChannel.onmessage = function(event) {
            const match = event.data;
            if (match && match.type === 'patient-matched' && match.labType === 'HL7'
                    && typeof match.labNo === 'string' && /^\d+$/.test(match.labNo)) {
                const patientPanel = document.getElementById('DemoTable' + match.labNo);
                if (patientPanel) return refreshMatchedLabPanel(match.labNo, patientPanel);
            }
        };
    } catch (e) {
        console.warn('Live lab refresh notifications are unavailable; reload the lab view after matching.');
    }
}

/**
 * Refreshes patient-dependent report markup without discarding unsaved acknowledgment fields.
 * Only the matching patient table and next-appointment label are replaced; the response comes
 * from the same application's authorized lab view.
 * @param {string} labNo confirmed HL7 report identifier
 * @param {HTMLElement} patientPanel currently displayed patient table
 * @returns {Promise<void>} completion of the best-effort display refresh
 */
async function refreshMatchedLabPanel(labNo, patientPanel) {
    patientPanel.style.backgroundColor = '#FFF';
    try {
        const standalone = window.location.pathname.endsWith('/lab/CA/ALL/ViewLabDisplay');
        const provider = typeof providerNo === 'string' ? providerNo : '';
        const searchProvider = patientPanel.getAttribute('data-search-provider-no');
        const url = standalone
            ? contextpath + '/lab/CA/ALL/ViewLabDisplay' + window.location.search
            : contextpath + '/lab/CA/ALL/ViewLabDisplayAjax?segmentID=' + encodeURIComponent(labNo)
                + '&providerNo=' + encodeURIComponent(provider)
                + (searchProvider === null ? '' : '&searchProviderNo=' + encodeURIComponent(searchProvider));
        const response = await fetch(url, { credentials: 'same-origin', cache: 'no-store' });
        if (!response.ok) throw new Error('Lab view refresh failed');
        const parsed = new DOMParser().parseFromString(await response.text(), 'text/html');
        const replacement = parsed.getElementById('DemoTable' + labNo);
        if (!replacement) throw new Error('Lab view did not return its patient panel');
        if (document.getElementById('DemoTable' + labNo) !== patientPanel) return;
        // In inline views the next-appointment label is outside the patient table.
        const nextAppointment = document.getElementById('labNextAppointment' + labNo);
        const refreshedAppointment = parsed.getElementById('labNextAppointment' + labNo);
        if (nextAppointment && refreshedAppointment && !patientPanel.contains(nextAppointment)) {
            nextAppointment.replaceWith(document.importNode(refreshedAppointment, true));
        }
        replacement.style.backgroundColor = '#FFF';
        patientPanel.replaceWith(document.importNode(replacement, true));
    } catch (e) {
        console.warn('Patient match saved; reload the lab view to refresh its patient details.');
    }
}

/**
 * Helper function to show an element
 * @param {HTMLElement|string} el - Element or element ID
 */
function showElement(el) {
    const element = typeof el === 'string' ? document.getElementById(el) : el;
    if (element) element.style.display = '';
}

/**
 * Helper function to hide an element
 * @param {HTMLElement|string} el - Element or element ID
 */
function hideElement(el) {
    const element = typeof el === 'string' ? document.getElementById(el) : el;
    if (element) element.style.display = 'none';
}

/**
 * Helper function to escape HTML special characters for safe interpolation
 * into HTML strings. Prevents XSS when building HTML via string concatenation.
 * @param {string} str - The string to escape
 * @returns {string} The escaped string safe for HTML body and quoted attribute contexts
 */
function escapeHtml(str) {
    if (str == null) return '';
    return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
}

/**
 * Sanitize HTML with DOMPurify while preserving same-origin event handlers.
 *
 * DOMPurify strips event handler attributes (onclick, etc.) by default, which
 * is the correct security posture. However, AJAX-loaded same-origin JSP content
 * uses inline handlers for UI functionality. This function registers a DOMPurify
 * 'uponSanitizeAttribute' hook to capture event handler values during sanitization,
 * before DOMPurify strips them. After sanitization completes, it re-attaches the
 * captured handlers only to elements that survived DOMPurify's structural checks.
 *
 * Security model: server-side OWASP encoding is the primary XSS defense. DOMPurify
 * provides defense-in-depth for HTML structure. Inline scripts from the AJAX response
 * are handled separately by callers (extracted from a DOMPurify-sanitized copy that
 * preserves script tags) — this function only sanitizes the non-script HTML structure.
 *
 * IMPORTANT SECURITY TRADE-OFF: This function intentionally bypasses DOMPurify's
 * event handler protection. DOMPurify would normally strip onclick/ondblclick/onchange
 * attributes, but we re-attach them because same-origin JSP content relies on inline
 * handlers for UI functionality. This means DOMPurify provides NO defense-in-depth
 * against XSS via inline event handlers — server-side OWASP encoding is the SOLE
 * defense for handler content. DOMPurify still strips all event handler attributes
 * except the three explicitly re-attached above (onclick, ondblclick, onchange).
 * Adding more event attributes to EVENT_ATTRS weakens this protection.
 *
 * @param {string} html - Raw HTML string from same-origin AJAX response
 * @param {Object} config - DOMPurify configuration (ADD_TAGS, ADD_ATTR, etc.)
 * @returns {DocumentFragment} Sanitized DOM fragment with handlers re-attached
 */
function sanitizeWithHandlers(html, config) {
    if (typeof DOMPurify === 'undefined') {
        console.error('DOMPurify is required but not loaded. Returning empty fragment.');
        return document.createDocumentFragment();
    }

    // These event attributes are intentionally re-attached after DOMPurify sanitization.
    // Server-side OWASP encoding is the sole XSS defense for these handler values.
    var EVENT_ATTRS = ['onclick', 'ondblclick', 'onchange'];
    var handlerStore = [];

    // Hook: capture event handler values during DOMPurify processing, before it strips them.
    DOMPurify.addHook('uponSanitizeAttribute', function(node, data) {
        if (EVENT_ATTRS.indexOf(data.attrName) !== -1) {
            if (!node.__dpHandlers) {
                node.__dpHandlers = {};
                handlerStore.push(node);
            }
            node.__dpHandlers[data.attrName] = data.attrValue;
        }
    });

    var fragment;
    try {
        fragment = DOMPurify.sanitize(html,
            Object.assign({}, config, { RETURN_DOM_FRAGMENT: true }));
    } catch (e) {
        console.error('DOMPurify.sanitize() threw an error:', e);
        fragment = document.createDocumentFragment();
    } finally {
        DOMPurify.removeAllHooks();
    }

    // Re-attach event handlers to elements that survived sanitization.
    handlerStore.forEach(function(node) {
        if (node.__dpHandlers && fragment.contains(node)) {
            Object.keys(node.__dpHandlers).forEach(function(attr) {
                node.setAttribute(attr, node.__dpHandlers[attr]);
            });
        }
        delete node.__dpHandlers;
    });

    return fragment;
}

/**
 * Helper function to serialize form data to URL-encoded string
 * @param {HTMLFormElement|string} form - Form element or form ID
 * @returns {string}
 */
function serializeForm(form) {
    const formElement = typeof form === 'string' ? document.getElementById(form) : form;
    if (!formElement) return '';
    const formData = new FormData(formElement);
    return new URLSearchParams(formData).toString();
}

/**
 * Helper function to serialize form data to object
 * @param {HTMLFormElement|string} form - Form element or form ID
 * @returns {Object}
 */
function serializeFormToObject(form) {
    const formElement = typeof form === 'string' ? document.getElementById(form) : form;
    if (!formElement) return {};
    const formData = new FormData(formElement);
    const obj = {};
    formData.forEach((value, key) => {
        if (obj.hasOwnProperty(key)) {
            if (!Array.isArray(obj[key])) {
                obj[key] = [obj[key]];
            }
            obj[key].push(value);
        } else {
            obj[key] = value;
        }
    });
    return obj;
}

/**
 * Returns the CSRF token value injected by csrfguard.js into the page.
 * CSRFGuard (as of 4.5) auto-patches XMLHttpRequest but NOT fetch(), so
 * fetch-based POST requests must include the token manually.
 * Requires a <form> element on the page (csrfguard.js injects the hidden
 * input into forms).
 * @returns {string} the CSRF-TOKEN value, or empty string if not found
 */
function getCsrfToken() {
    var el = document.querySelector('input[name="CSRF-TOKEN"]');
    if (!el) {
        console.warn('CSRF-TOKEN hidden input not found in DOM. '
            + 'POST requests will be rejected by the server. '
            + 'Ensure csrfguard.js is loaded and the page contains a <form> element.');
        return '';
    }
    return el.value;
}

/**
 * Helper function to make a POST request with form-urlencoded data.
 * Centralizes fetch boilerplate for form submissions.
 * Automatically includes the CSRF-TOKEN as an HTTP header (if a CSRF
 * token input exists in the DOM) required by CSRFGuard.
 * @param {string} url - The URL to POST to
 * @param {string|Object|URLSearchParams} data - Form data as a URL-encoded string, a key-value object, or URLSearchParams instance
 * @param {string} [pinnedCsrfToken] - Explicit token for an immutable queued operation
 * @returns {Promise<Response>}
 */
function postForm(url, data, pinnedCsrfToken) {
    var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
    var csrfToken = pinnedCsrfToken === undefined ? (csrfEl ? csrfEl.value : '') : pinnedCsrfToken;
    return fetch(url, {
        method: 'POST',
        credentials: 'same-origin',
        headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': csrfToken
        },
        body: typeof data === 'string' ? data : new URLSearchParams(data).toString()
    });
}

/**
 * Helper function to make a GET request.
 * @param {string} url - The URL to fetch
 * @returns {Promise<Response>}
 */
function fetchGet(url) {
    return fetch(url, { method: 'GET', credentials: 'same-origin', headers: { 'X-Requested-With': 'XMLHttpRequest' } });
}

/**
 * Helper function to append same-origin AJAX HTML and re-execute its scripts.
 * Browsers don't execute scripts inserted via innerHTML/insertAdjacentHTML.
 * This function sanitizes the HTML body with DOMPurify, inserts the safe HTML,
 * then re-executes both inline and same-origin external scripts.
 *
 * Security model (defense-in-depth):
 * 1. Server-side OWASP encoding is the primary XSS defense for all user data.
 * 2. Scripts are extracted from DOMPurify-sanitized HTML (with WHOLE_DOCUMENT
 *    and ADD_TAGS:['script']), which neutralizes mXSS and DOM-confusion attacks
 *    that could create phantom script elements via parser inconsistencies.
 * 3. External scripts are restricted to same-origin src attributes only.
 * 4. The visible DOM is sanitized separately (scripts stripped, event handlers
 *    re-attached only for onclick/ondblclick/onchange).
 *
 * Remaining risk: directly injected {@code <script>} tags survive the
 * script-preserving sanitization pass. Server-side OWASP encoding (#1) is the
 * defense against this vector. A future CSP nonce approach would close it fully.
 *
 * WARNING: This function executes scripts from the HTML response. Only use with
 * trusted, same-origin server-rendered content (e.g., JSP AJAX responses). Never
 * call with user-provided or cross-origin HTML.
 *
 * @param {HTMLElement} container - The container element to append HTML to
 * @param {string} html - Same-origin server-rendered HTML that may contain script tags.
 *     Must NOT contain user-provided HTML — server-side OWASP encoding is required.
 */
function appendHtmlWithScripts(container, html) {
    if (!container || !html) return;

    // Fail closed: if DOMPurify is not loaded, show error to prevent XSS.
    if (typeof DOMPurify === 'undefined') {
        console.error('DOMPurify is required but not loaded. Content blocked to prevent XSS.');
        var errorMsg = document.createElement('p');
        errorMsg.textContent = 'Unable to display content safely. Please reload the page.';
        errorMsg.style.color = 'red';
        container.appendChild(errorMsg);
        return;
    }

    // Extract scripts from DOMPurify-sanitized HTML to prevent mXSS bypass.
    // WHOLE_DOCUMENT preserves <head> scripts; ADD_TAGS keeps <script> elements
    // so they can be extracted. DOMPurify's mXSS protection (serialize + re-parse)
    // neutralizes DOM-confusion attacks that could create phantom script elements.
    var scriptSafeHtml = DOMPurify.sanitize(html, {
        ADD_TAGS: ['script'],
        WHOLE_DOCUMENT: true
    });
    var parser = new DOMParser();
    var doc = parser.parseFromString(scriptSafeHtml, 'text/html');
    var scripts = Array.from(doc.querySelectorAll('script'));

    // Sanitize the HTML and re-attach same-origin event handlers to surviving elements.
    var fragment = sanitizeWithHandlers(html, {
        ADD_TAGS: ['input', 'select', 'option', 'textarea'],
        ADD_ATTR: ['value', 'selected', 'checked', 'target']
    });
    container.appendChild(fragment);

    // Re-execute scripts extracted from the sanitized response.
    // External: only same-origin src. Inline: re-executed (trusted server content).
    scripts.forEach(function(script) {
        var newScript = document.createElement('script');
        var src = script.getAttribute('src');
        if (src) {
            if ((src.startsWith('/') && !src.startsWith('//')) || src.startsWith(location.origin + '/')) {
                newScript.src = src;
            } else {
                return; // skip cross-origin external scripts
            }
        } else if (script.textContent) {
            newScript.textContent = script.textContent;
        } else {
            return;
        }
        document.head.appendChild(newScript).parentNode.removeChild(newScript);
    });
}

function saveNext(docid) {
    updateDocumentAndNext('forms_' + docid);
}

function initPatientIds(s) {
    const r = [];
    const t = s.split(',');
    for (let i = 0; i < t.length; i++) {
        const e = t[i];
        e.replace(/\s/g, '');
        if (e.length > 0) {
            r.push(e);
        }
    }
    return r;
}

function initTypeDocLab(s) {
    return initHashtableWithList(s);
}

function initPatientDocs(s) {
    return initHashtableWithList(s);
}

function initDocStatus(s) {
    return initHashtableWithString(s);
}

function initDocType(s) {
    return initHashtableWithString(s);
}

function initNormals(s) {
    return initList(s);
}

function initAbnormals(s) {
    return initList(s);
}

function initPatientIdNames(s) {//;1=abc,def;2=dksi,skal;3=dks,eiw
    const ar = s.split(';');
    const r = new Object();
    for (let i = 0; i < ar.length; i++) {
        const e = ar[i];
        if (e.length > 0) {
            const ear = e.split('=');
            if (ear && ear != null && ear.length > 1) {
                const k = ear[0];
                const v = ear[1];
                r[k] = v;
            }
        }
    }
    return r;
}

function initHashtableWithList(s) {//for typeDocLab,patientDocs
    s = s.replace('{', '');
    s = s.replace('}', '');
    if (s.length > 0) {
        const sar = s.split('],');
        const r = new Object();
        for (let i = 0; i < sar.length; i++) {
            let ele = sar[i];
            ele = ele.replace(/\s/g, '');
            const elear = ele.split('=');
            const key = elear[0];
            let val = elear[1];
            val = val.replace('[', '');
            val = val.replace(']', '');
            val = val.replace(/\s/g, '');
            //console.log(key);
            //console.log(val);
            const valar = val.split(',');
            r[key] = valar;
        }
        return r;
    } else {
        return new Object();
    }

}

function initHashtableWithString(s) {//for docStatus,docType
    s = s.replace('{', '');
    s = s.replace('}', '');
    s = s.replace(/\s/g, '');
    const sar = s.split(',');
    const r = new Object();
    for (let i = 0; i < sar.length; i++) {
        const ele = sar[i];
        if (ele.length > 0) {
            const ear = ele.split('=');
            if (ear.length > 0) {
                const key = ear[0];
                const val = ear[1];
                r[key] = val;
            }
        }
    }
    return r;
}

function initList(s) {//normals,abnormals
    s = s.replace('[', '');
    s = s.replace(']', '');
    s = s.replace(/\s/g, '');
    if (s.length > 0) {
        const sar = s.split(',');
        return sar;
    } else {
        const re = [];
        return re;
    }
}

/********************global data util methods *****************************/
function getDocLabFromCat(cat) {
    if (cat.length > 0) {
        return typeDocLab[cat];
    }
}

function removeIdFromDocStatus(doclabid) {
    delete docStatus[doclabid];
}

function removeIdFromDocType(doclabid) {
    if (doclabid && doclabid != null) {
        delete docType[doclabid];
    }
}

function removeIdFromTypeDocLab(doclabid) {
    for (let j = 0; j < types.length; j++) {
        const cat = types[j];
        const a = typeDocLab[cat];
        if (a && a != null) {
            if (a.length > 0) {
                const i = a.indexOf(doclabid);
                if (i != -1) {
                    a.splice(i, 1);
                    typeDocLab[cat] = a;
                }
            } else {
                delete typeDocLab[cat];
            }
        }
    }
}

function removeNormal(doclabid) {
    const index = normals.indexOf(doclabid);
    if (index != -1) {
        normals.splice(index, 1);
    }
}

function removeAbnormal(doclabid) {
    const index = abnormals.indexOf(doclabid);
    if (index != -1) {
        abnormals.splice(index, 1);
    }
}

function removePatientId(pid) {
    if (pid) {
        const i = patientIds.indexOf(pid);
        //console.log('i='+i+'patientIds='+patientIds);
        if (i != -1) {
            patientIds.splice(i, 1);
        }
        //console.log(patientIds);
    }
}

function removeEmptyPairFromPatientDocs() {
    const notUsedPid = [];
    for (let i = 0; i < patientIds.length; i++) {
        const pid = patientIds[i];
        const e = patientDocs[pid];

        if (!e) {
            notUsedPid.push(pid);
        } else if (e == null || e.length == 0) {
            delete patientDocs[pid];
        }
    }
    //console.log(notUsedPid);
    for (let i = 0; i < notUsedPid.length; i++) {
        removePatientId(notUsedPid[i]);//remove pid if it doesn't relate to any doclab
    }
}

function removeIdFromPatientDocs(doclabid) {
//	console.log('in removeidfrompatientdocs'+doclabid);
//console.log(patientIds);
//console.log(patientDocs);
    for (let i = 0; i < patientIds.length; i++) {
        const pid = patientIds[i];
        const a = patientDocs[pid];
        //console.log('a');
        //console.log(a);
        if (a && a.length > 0) {
            const f = a.indexOf(doclabid);
            //console.log('before splice');
            //console.log(patientDocs);
            if (f != -1) {
                a.splice(f, 1);
                patientDocs[pid] = a;
            }
            //console.log('after splice');
            //console.log(patientDocs);
        } else {
            delete patientDocs[pid];
            //console.log('after delete');
            //console.log(patientDocs);
        }
    }
//console.log('after remove');
//console.log(patientDocs);
}

function addIdToPatient(did, pid) {
    const a = patientDocs[pid];
    if (a && a != null) {
        a.push(did);
        patientDocs[pid] = a;
    } else {
        const ar = [did];
        patientDocs[pid] = ar;
    }
}

function addPatientId(pid) {
    patientIds.push(pid);
}

function addPatientIdName(pid, name) {
    const n = patientIdNames[pid];
    if (n || n == null) {
        patientIdNames[pid] = name;
    }

}

function sendMRP(ele) {
    let doclabid = ele.id;
    doclabid = doclabid.split('_')[1];
    const demofindEl = document.getElementById('demofind' + doclabid);
    const demoId = demofindEl ? demofindEl.value : '-1';
    if (demoId == '-1') {
        alert('Please enter a valid demographic');
        ele.checked = false;
    } else if (confirm('Send to Most Responsible Provider?')) {
        const type = checkType(doclabid);
        const url = contextpath + "/oscarMDS/SendMRP";
        const data = 'demoId=' + demoId + '&docLabType=' + type + '&docLabId=' + doclabid;

        postForm(url, data)
            .then(response => {
                if (response.ok) {
                    ele.disabled = true;
                    hideElement('mrp_fail_' + doclabid);
                } else {
                    throw new Error('Request failed');
                }
            })
            .catch(error => {
                ele.checked = false;
                showElement('mrp_fail_' + doclabid);
            });
    } else {
        ele.checked = false;
    }
}

const quickDocumentMutations = new Map();

const quickDocumentMutationRoutes = {
    rotate90: { path: '/documentManager/RotateDocument', extra: '&degrees=90' },
    rotate180: { path: '/documentManager/RotateDocument', extra: '&degrees=180' },
    removeFirstPage: { path: '/documentManager/RemoveFirstDocumentPage', extra: '' }
};

function quickDocumentMutation(id, method) {
    id = String(id);
    if (!/^[1-9][0-9]{0,9}$/.test(id) || Number(id) > 2147483647
            || !Object.prototype.hasOwnProperty.call(quickDocumentMutationRoutes, method)) return false;
    let entry = quickDocumentMutations.get(id);
    if (entry) entry.bind();
    if (entry && entry.controller.isLocked()) return false;
    if (method === 'removeFirstPage' && !confirm("!! This is a destructive action that can cause loss of document data !! \n Click OK to delete the first page of this document, or Cancel to abort.")) return false;
    if (!entry) {
        const buttons = ['rotate90btn_', 'rotate180btn_', 'removeFirstPagebtn_']
            .map(prefix => document.getElementById(prefix + id)).filter(Boolean);
        if (!buttons.length) return false;
        const messages = window.CarlosDocumentMutationMessages;
        const container = document.createElement('div');
        container.id = 'document-mutation-status-' + id;
        const status = document.createElement('span');
        status.setAttribute('role', 'status');
        status.setAttribute('aria-live', 'polite');
        const cancel = document.createElement('button');
        cancel.type = 'button';
        cancel.textContent = messages.cancel;
        cancel.hidden = true;
        container.appendChild(status);
        container.appendChild(cancel);
        buttons[0].parentNode.appendChild(container);
        entry = {buttons, baseline: [], controller: null, state: 'idle'};
        entry.bind = () => {
            const current = ['rotate90btn_', 'rotate180btn_', 'removeFirstPagebtn_']
                .map(prefix => document.getElementById(prefix + id)).filter(Boolean);
            if (current.length === entry.buttons.length && current.every((button, index) => button === entry.buttons[index])) return;
            // Inbox AJAX refreshes can replace a row while its operation is still
            // pending. Rebind the visible controls without discarding acceptance state.
            entry.buttons = current;
            entry.baseline = current.map(button => button.disabled);
            if (current.length) current[0].parentNode.appendChild(container);
            if (entry.state !== 'idle') current.forEach(button => {button.disabled = true;});
        };
        function message(key, alert) {
            status.textContent = messages[key];
            status.setAttribute('role', alert ? 'alert' : 'status');
        }
        entry.controller = window.CarlosDocumentMutation.create({
            beforeSend: () => {
                entry.localRefusal = null;
                if (typeof entry.csrfToken !== 'string' || !entry.csrfToken.length || getCsrfToken() !== entry.csrfToken) return false;
                const observed = document.getElementById('sourceRevision_' + id);
                if (!/^[0-9a-f]{64}$/.test(entry.sourceRevision || '') || !observed) {
                    entry.localRefusal = 'sourceUnavailable'; return false;
                }
                if (observed.value !== entry.sourceRevision) {
                    entry.localRefusal = 'sourceChanged'; return false;
                }
                return true;
            },
            send: async body => {
                const response = await postForm(contextpath + entry.endpoint, body, entry.csrfToken);
                const data = await response.json();
                return {status: response.status, data, retryAfter: response.headers.get('Retry-After')};
            },
            isSuccess: data => data.document === Number(id) && Number.isSafeInteger(data.pageCount) && data.pageCount > 0
                && typeof data.sourceRevision === 'string' && /^[0-9a-f]{64}$/.test(data.sourceRevision),
            onState: state => {
                entry.state = state;
                entry.bind();
                const locked = state !== 'idle';
                entry.buttons.forEach((button, index) => {button.disabled = locked || entry.baseline[index];});
                cancel.hidden = state !== 'waiting';
                if (state === 'pending') message('pending', false);
            },
            onWaiting: () => message('waiting', false),
            onCancelled: () => message('cancelled', false),
            onRejected: data => message(data && data.sourceChanged ? 'sourceChanged' : entry.localRefusal || 'rejected', true),
            onUncertain: () => message('uncertain', true),
            onSuccess: data => {
                const observed = document.getElementById('sourceRevision_' + id);
                // A replaced row may already describe a later edit by another
                // session. Do not overwrite its newer revision or page count.
                if (!observed || (observed.value !== entry.sourceRevision && observed.value !== data.sourceRevision)) {
                    message('sourceChanged', true);
                    return;
                }
                observed.value = data.sourceRevision;
                // Trust the committed server count, never a decrement based on stale tab state.
                const count = document.getElementById('numPages_' + id);
                if (count) {
                    count.textContent = String(data.pageCount);
                    if (data.pageCount <= 1) count.classList.remove('multiPage');
                }
                const total = document.getElementById('totalPage_' + id);
                const current = document.getElementById('curPage_' + id);
                const viewed = document.getElementById('viewedPage_' + id);
                if (total) total.value = String(data.pageCount);
                if (current) current.value = '1';
                if (viewed) viewed.textContent = '1';
                const remove = document.getElementById('removeFirstPagebtn_' + id);
                if (remove && data.pageCount <= 1) remove.remove();
                hidePrev(id);
                if (data.pageCount > 1) showNext(id); else hideNext(id);
                const display = document.getElementById('displayDocumentAs_' + id);
                if (display && display.value === 'PDF') showPDF(id, contextpath);
                else {
                    const image = document.getElementById('docImg_' + id);
                    if (image) CarlosDocumentImages.load(image, contextpath + '/documentManager/ManageDocumentViewPage?doc_no=' + id + '&curPage=1&rand=' + Date.now());
                }
                message('saved', false);
            }
        });
        cancel.addEventListener('click', () => entry.controller.cancelWaiting());
        window.addEventListener('pagehide', () => entry.controller.hide());
        window.addEventListener('pageshow', () => entry.controller.show());
        quickDocumentMutations.set(id, entry);
    }
    entry.baseline = entry.buttons.map(button => button.disabled);
    // Pin the page/session token once for the entire immutable operation. A later
    // AJAX refresh must not authorize the old intent under another logged-in user.
    const route = quickDocumentMutationRoutes[method];
    entry.endpoint = route.path;
    entry.csrfToken = getCsrfToken();
    entry.sourceRevision = document.getElementById('sourceRevision_' + id)?.value || '';
    entry.localRefusal = null;
    return entry.controller.start('document=' + id + route.extra + '&sourceRevision=' + encodeURIComponent(entry.sourceRevision));
}

function rotate180(id) { return quickDocumentMutation(id, 'rotate180'); }
function rotate90(id) { return quickDocumentMutation(id, 'rotate90'); }
function removeFirstPage(id) { return quickDocumentMutation(id, 'removeFirstPage'); }

function split(id) {
    const loc = contextpath + "/oscarMDS/ViewSplit?document=" + id;
    popupStart(1400, 1400, loc, "Splitter");
}

function hideTopBtn() {
    hideElement('topFRBtn');
    hideElement('topFBtn');
    hideElement('topFileBtn');
}

function showTopBtn() {
    showElement('topFRBtn');
    showElement('topFBtn');
    showElement('topFileBtn');
}

function popupStart(vheight, vwidth, varpage, windowname) {
    //console.log("in popupstart 4 args");
    //console.log(vheight+"--"+ vwidth+"--"+ varpage+"--"+ windowname);
    if (!windowname)
        windowname = "helpwindow";
    //console.log(vheight+"--"+ vwidth+"--"+ varpage+"--"+ windowname);
    const page = varpage;
    const windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
    const popup = window.open(varpage, windowname, windowprops);
}

/**
 * Makes a report URL safe to open without re-encoding it. The inbox links pass {@code this.href}, which
 * already carries escapes such as %27 or %25; {@code encodeURI} would turn those into %2527 and %2525, so
 * the servlet would receive the escape text instead of the stored character. URL parsing keeps existing
 * escapes and still encodes raw characters (spaces, quotes) from callers that build the URL by hand.
 */
function normalizeReportUrl(page) {
    try {
        return new URL(page, document.baseURI).href;
    } catch (e) {
        return page;
    }
}

function reportWindow(page, height, width) {
    //console.log(page);
    let windowprops;
    if (height && width) {
        windowprops = "height=" + height + ", width=" + width + ", location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
    } else {
        windowprops = "height=660, width=960, location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
    }
    const popup = window.open(normalizeReportUrl(page), "labreport", windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
        popup.focus();
    }
}

function FileSelectedRows(files, searchProviderNo, status) {
    const filelabs = {"flaggedLabs": "{\"files\" : " + JSON.stringify(files) + "}"};
    const url = ctx + "/oscarMDS/FileLabs";
    bulkInboxAction(url, filelabs);
}

function submitFile(searchProviderNo, status) {
    let files = [];
    jQuery("input[name='flaggedLabs']:checkbox:checked").each(function (key, value) {
        files[key] = value.value;
    })
    if (files.length === 0) {
        alert("Select documents to be filed.");
        return;
    }
    console.log("File lab from: oscarMDSIndex.js Status: " + status + " Provider: " + searchProviderNo + " Files: " + files);
    FileSelectedRows(files, searchProviderNo, status);
}

function submitForward(searchProviderNo, status) {
    const files = [];
    jQuery("input[name='flaggedLabs']:checkbox:checked").each(function (key, value) {
        files[key] = value.value;
    })
    if (files.length === 0) {
        alert("Select documents to be forwarded");
        return;
    }

    ForwardSelectedRows(files, searchProviderNo, status);
}

// Inboxhub uses type-qualified ids. Keep old inbox pages working through the legacy
// selector, but never interpolate unchecked ids or pick arbitrarily among duplicates.
function labDocumentRows(segmentId, labType) {
    if (typeof inboxhubItemElement === 'function') return inboxhubItemElement(segmentId, labType);
    if (!/^[A-Za-z0-9_-]+$/.test(String(segmentId || ''))) return jQuery();
    const rows = jQuery('[id="labdoc_' + segmentId + '"]');
    if (labType !== null && labType !== undefined) {
        if (!/^[A-Za-z0-9_-]+$/.test(String(labType))) return jQuery();
        const typed = rows.filter(function () {
            return jQuery(this).attr('data-lab-type') === labType
                    || jQuery(this).find('input[name="flaggedLabs"]').val() === segmentId + ':' + labType;
        });
        if (typed.length) return typed.length === 1 ? typed : jQuery();
        if (rows.attr('data-lab-type') || String(rows.find('input[name="flaggedLabs"]').val() || '').includes(':')) {
            return jQuery();
        }
    }
    return rows.length === 1 ? rows : jQuery();
}

function bulkInboxAction(url, filelabs) {

    jQuery.ajax({
        type: "POST",
        url: url,
        data: filelabs,
        success: function (data) {
            if (data.success) {
                let files = data.files;
                let file;
                let fileId;
                for (let i = 0; i < files.length; i++) {
                    // remove the filed lab from the DOM
                    file = files[i];
                    fileId = file.split(":")[0];
                    const row = labDocumentRows(fileId, file.split(":")[1]);
                    row.find("input[name='flaggedLabs']").prop("checked", false);

                    if (url.includes("FileLabs")) {
                        row.remove();
                    }
                }

                jQuery("input[name='checkA']").prop("checked", false);

                if (jQuery("input[name='isListView']").length) {
                    updateCategoryList();
                } else if (jQuery("#btnViewMode").length) {
                    globalThis.inboxhubPatients?.invalidate();
                    fetchInboxhubData();
                } else {
                    location.reload();
                }

                // The list of a patient's reports has no dialog, and does not load its script.
                const dialog = jQuery("#dialog");
                if (dialog.length) {
                    dialog.dialog("close");
                }
            }
        },
        error: function (xhr) {
            // Nothing left the list. Say so: a refused File or Forward used to look like a
            // click that did nothing (issue #6990).
            alert(bulkInboxFailureMessage(url, xhr));
        }
    });
}

// What to tell the user when a bulk File or Forward was refused or failed. The filing route
// answers "accepted" when part of the selection may already be filed; that must not be retried
// without looking at the list again.
//
// "Were not filed" is only said when the application said so: in its own JSON answer, or with a
// 4xx, which it gives before it writes anything. No answer at all (a dropped connection, a
// timeout) and an error page from the server or something in front of it say nothing about
// whether the work was done, so the user is sent to look at the inbox first.
//
// A 403 is about the user's rights only when the controller itself gave it. An ended session, an
// expired security token and a proxy answer 403 as well, and a refresh is what helps there.
function bulkInboxFailureMessage(url, xhr) {
    const done = url.includes("FileLabs") ? "filed" : "forwarded";
    const reply = xhr && xhr.responseJSON ? xhr.responseJSON : null;
    if (reply && reply.accepted === true) {
        return "Some of the selected items may have been " + done + ". Refresh the inbox before trying again.";
    }
    if (xhr && xhr.status === 403) {
        if (!reply || reply.success !== false) {
            return "The selected items were not " + done + ". Refresh the inbox and try again.";
        }
        return "The selected items were not " + done + ". Your account does not have access to one or more of them."
            + " Hospital reports need HRM write access.";
    }
    const refused = reply !== null || (xhr && xhr.status >= 400 && xhr.status < 500);
    if (!refused) {
        return "It could not be confirmed whether the selected items were " + done
            + ". Refresh the inbox before trying again.";
    }
    return "The selected items were not " + done + ". Please try again.";
}

function isRowShown(rowid) {
    const el = document.getElementById(rowid);
    if (el && el.style.display == 'none')
        return false;
    else
        return true;
}

function checkAllLabs(formId) {
    const val = document.getElementsByName("checkA")[0].checked;
    const labs = document.getElementsByName("flaggedLabs");
    for (let i = 0; i < labs.length; i++) {
        if (labs[i].disabled === false) {
            labs[i].checked = val;
        }
    }
}

function wrapUp() {
    if (opener.callRefreshTabAlerts) {
        opener.callRefreshTabAlerts("oscar_new_lab");
        setTimeout(() => window.close(), 100);
    } else {
        window.close();
    }
}

function showDocLab(childId, docNo, providerNo, searchProviderNo, status, demoName, showhide) {//showhide is 0 = document currently hidden, 1=currently shown
    //create child element in docViews
    docNo = docNo.replace(' ', '');//trim
    const type = checkType(docNo);
    //oscarLog('type'+type);
    //var div=childId;

    //var div=window.frames[0].document.getElementById(childId);
    const div = document.getElementById(childId);
    //alert(div);
    let url = '';
    if (type == 'DOC')
        url = "../documentManager/ViewShowDocument";
    else if (type == 'MDS')
        url = "";
    else if (type == 'HL7')
        url = "../lab/CA/ALL/ViewLabDisplayAjax";
    else if (type == 'CML')
        url = "";
    else
        url = "";

    docNo = docNo.replace('d', '');
    //oscarLog('url='+url);
    // A patient name may hold "&", "%" or "#": unencoded, the rest of the address is lost or refused.
    const data = "segmentID=" + encodeURIComponent(docNo) + "&providerNo=" + encodeURIComponent(providerNo)
        + "&searchProviderNo=" + encodeURIComponent(searchProviderNo) + "&status=" + encodeURIComponent(status)
        + "&demoName=" + encodeURIComponent(demoName == null ? "" : demoName);
    //oscarLog('url='+url+'+-+ \n data='+data);

    fetchGet(url + '?' + data)
        .then(response => response.text())
        .then(html => {
            appendHtmlWithScripts(div, html);
            focusFirstDocLab();
        })
        .catch(error => console.error('Error loading document:', error));
}

function createNewElement(parent, child) {
    //oscarLog('11 create new leme');
    const newdiv = document.createElement('div');
    //oscarLog('22 after create new leme');
    newdiv.setAttribute('id', child);
    const parentdiv = document.getElementById(parent);
    parentdiv.appendChild(newdiv);
    //oscarLog('55 after create new leme');
}

function clearDocView() {
    const docview = document.getElementById('docViews');
    //var docview=window.frames[0].document.getElementById('docViews');
    if (docview) docview.textContent = '';
}

function showhideSubCat(plus_minus, patientId) {
    if (plus_minus == 'plus') {
        hideElement('plus' + patientId);
        showElement('minus' + patientId);
        showElement('labdoc' + patientId + 'showSublist');
    } else {
        hideElement('minus' + patientId);
        showElement('plus' + patientId);
        hideElement('labdoc' + patientId + 'showSublist');
    }
}

function un_bold(ele) {
    //oscarLog('currentbold='+currentBold+'---ele.id='+ele.id);
    if (ele == null || currentBold == ele.id) {
        ;
    } else {
        const currentBoldEl = document.getElementById(currentBold);
        if (currentBold && currentBoldEl != null) {
            currentBoldEl.style.fontWeight = '';
        }
        ele.style.fontWeight = 'bold';
        currentBold = ele.id;
    }
    //oscarLog('currentbold='+currentBold+'---ele.id='+ele.id);
}

function re_bold(id) {
    if (!id) {
        return;
    }
    const ele = document.getElementById(id);
    if (ele) {
        ele.style.fontWeight = 'bold';
    }
}

function showPageNumber(page) {
    const totalNoRowEl = document.getElementById('totalNumberRow');
    const totalNoRow = totalNoRowEl ? totalNoRowEl.value : 0;
    const newStartIndex = number_of_row_per_page * (parseInt(page) - 1);
    let newEndIndex = parseInt(newStartIndex) + 19;
    let isLastPage = false;
    if (newEndIndex > totalNoRow) {
        newEndIndex = totalNoRow;
        isLastPage = true;
    }
    //oscarLog("new start="+newStartIndex+";new end="+newEndIndex);
    for (let i = 0; i < totalNoRow; i++) {
        const rowEl = document.getElementById('row' + i);
        if (rowEl && parseInt(newStartIndex) <= i && i <= parseInt(newEndIndex)) {
            //oscarLog("show row-"+i);
            showElement(rowEl);
        } else if (rowEl) {
            //oscarLog("hide row-"+i);
            hideElement(rowEl);
        }
    }
    //update current page
    const currentPageNumEl = document.getElementById('currentPageNum');
    if (currentPageNumEl) currentPageNumEl.textContent = page;
    if (page == 1) {
        const msgPreviousEl = document.getElementById('msgPrevious');
        if (msgPreviousEl) hideElement(msgPreviousEl);
    } else if (page > 1) {
        const msgPreviousEl = document.getElementById('msgPrevious');
        if (msgPreviousEl) showElement(msgPreviousEl);
    }
    if (isLastPage) {
        const msgNextEl = document.getElementById('msgNext');
        if (msgNextEl) hideElement(msgNextEl);
    } else {
        const msgNextEl = document.getElementById('msgNext');
        if (msgNextEl) showElement(msgNextEl);
    }
}

function showTypePageNumber(page, type) {
    let eles;
    const numberPerPage = 20;
    if (type == 'D') {
        eles = document.getElementsByName('scannedDoc');
        const length = eles.length;
        const startindex = (parseInt(page) - 1) * numberPerPage;
        let endindex = startindex + numberPerPage - 1;
        if (endindex > length - 1) {
            endindex = length - 1;
        }
        //only display current page
        for (let i = startindex; i < endindex + 1; i++) {
            const ele = eles[i];
            ele.style.display = 'table-row';
        }
        //hide previous page
        for (let i = 0; i < startindex; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
        //hide later page
        for (let i = endindex; i < length; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
        //hide all labs
        eles = document.getElementsByName('HL7lab');
        for (let i = 0; i < eles.length; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
    } else if (type == 'H') {
        eles = document.getElementsByName('HL7lab');
        const length = eles.length;
        const startindex = (parseInt(page) - 1) * numberPerPage;
        let endindex = startindex + numberPerPage - 1;
        if (endindex > length - 1) {
            endindex = length - 1;
        }
        //only display current page
        for (let i = startindex; i < endindex + 1; i++) {
            const ele = eles[i];
            ele.style.display = 'table-row';
        }
        //hide previous page
        for (let i = 0; i < startindex; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
        //hide later page
        for (let i = endindex; i < length; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
        //hide all labs
        eles = document.getElementsByName('scannedDoc');
        for (let i = 0; i < eles.length; i++) {
            const ele = eles[i];
            ele.style.display = 'none';
        }
    } else if (type == 'N') {
        const eles1 = document.getElementsByClassName('NormalRes');
        const length = eles1.length;
        const startindex = (parseInt(page) - 1) * numberPerPage;
        let endindex = startindex + numberPerPage - 1;
        if (endindex > length - 1) {
            endindex = length - 1;
        }

        for (let i = startindex; i < endindex + 1; i++) {
            const ele = eles1[i];
            ele.style.display = 'table-row';
        }
        //hide previous page
        for (let i = 0; i < startindex; i++) {
            const ele = eles1[i];
            ele.style.display = 'none';
        }
        //hide later page
        for (let i = endindex; i < length; i++) {
            const ele = eles1[i];
            ele.style.display = 'none';
        }
        //hide all abnormals
        const eles2 = document.getElementsByClassName('AbnormalRes');
        for (let i = 0; i < eles2.length; i++) {
            const ele = eles2[i];
            ele.style.display = 'none';
        }
    } else if (type == 'AB') {
        const eles1 = document.getElementsByClassName('AbnormalRes');
        const length = eles1.length;
        const startindex = (parseInt(page) - 1) * numberPerPage;
        let endindex = startindex + numberPerPage - 1;
        if (endindex > length - 1) {
            endindex = length - 1;
        }
        for (let i = startindex; i < endindex + 1; i++) {
            const ele = eles1[i];
            ele.style.display = 'table-row';
        }
        //hide previous page
        for (let i = 0; i < startindex; i++) {
            const ele = eles1[i];
            ele.style.display = 'none';
        }
        //hide later page
        for (let i = endindex; i < length; i++) {
            const ele = eles1[i];
            ele.style.display = 'none';
        }
        //hide all normals
        const eles2 = document.getElementsByClassName('NormalRes');
        for (let i = 0; i < eles2.length; i++) {
            const ele = eles2[i];
            ele.style.display = 'none';
        }
    }
}

function setTotalRows() {
    const ds = document.getElementsByName('scannedDoc');
    const ls = document.getElementsByName('HL7lab');
    for (let i = 0; i < ds.length; i++) {
        const ele = ds[i];
        total_rows.push(ele.id);
    }
    for (let i = 0; i < ls.length; i++) {
        const ele = ls[i];
        total_rows.push(ele.id);
    }
    total_rows = sortRowId(uniqueArray(total_rows));
    current_category = [];
    current_category[0] = document.getElementsByName('scannedDoc');
    current_category[1] = document.getElementsByName('HL7lab');
    current_category[2] = document.getElementsByClassName('NormalRes');
    current_category[3] = document.getElementsByClassName('AbnormalRes');
}

function checkBox() {
    let view = "all";
    const documentCB = document.getElementById('documentCB');
    const hl7CB = document.getElementById('hl7CB');
    const normalCB = document.getElementById('normalCB');
    const abnormalCB = document.getElementById('abnormalCB');
    const unassignedCB = document.getElementById('unassignedCB');

    if (documentCB && documentCB.checked == 1) {
        view = "documents";
    } else if (hl7CB && hl7CB.checked == 1) {
        view = "labs";
    } else if (normalCB && normalCB.checked == 1) {
        checkedArray.push('normal');
        view = "normal";
    } else if (abnormalCB && abnormalCB.checked == 1) {
        view = "abnormal";
    } else if (unassignedCB && unassignedCB.checked == 1) {
        view = "unassigned";
    }
    window.location.search = replaceQueryString(window.location.search, "view", view);

}

function displayCategoryPage(page) {
    //oscarLog('in displaycategorypage, page='+page);
    //write all row ids to an array
    let displayrowids = [];
    for (let p = 0; p < current_category.length; p++) {
        let elements = [];
        elements = current_category[p];
        //oscarLog("elements.lenght="+elements.length);
        for (let j = 0; j < elements.length; j++) {
            const e = elements[j];
            const rowid = e.id;
            displayrowids.push(rowid);
        }
    }
    //make array unique
    displayrowids = uniqueArray(displayrowids);
    displayrowids = sortRowId(displayrowids);
    //oscarLog('sort and unique displaywords='+displayrowids);

    const numOfRows = displayrowids.length;
    //oscarLog(numOfRows);
    current_numberofpages = Math.ceil(numOfRows / number_of_row_per_page);
    //oscarLog(current_numberofpages);
    const startIndex = (parseInt(page) - 1) * number_of_row_per_page;
    let endIndex = startIndex + (number_of_row_per_page - 1);
    if (endIndex > displayrowids.length - 1) {
        endIndex = displayrowids.length - 1;
    }
    //set current displaying rows
    current_rows = [];
    for (let i = startIndex; i < endIndex + 1; i++) {
        if (document.getElementById(displayrowids[i])) {
            current_rows.push(displayrowids[i]);
        }
    }
    //loop through every thing,if it's in displayrowids, show it , if it's not hide it.
    for (let i = 0; i < total_rows.length; i++) {
        const rowid = total_rows[i];
        if (a_contain_b(current_rows, rowid)) {
            showElement(rowid);
        } else
            hideElement(rowid);
    }
}

function initializeNavigation() {
    const currentPageNumEl = document.getElementById('currentPageNum');
    if (currentPageNumEl) currentPageNumEl.textContent = 1;
    //update the page number shown and update previous and next words
    const msgNextEl = document.getElementById('msgNext');
    const msgPreviousEl = document.getElementById('msgPrevious');
    if (current_numberofpages > 1) {
        if (msgNextEl != null) showElement(msgNextEl);
        if (msgPreviousEl != null) hideElement(msgPreviousEl);
    } else if (current_numberofpages < 1) {
        if (msgNextEl != null) hideElement(msgNextEl);
        if (msgPreviousEl != null) hideElement(msgPreviousEl);
    } else if (current_numberofpages == 1) {
        if (msgNextEl != null) hideElement(msgNextEl);
        if (msgPreviousEl != null) hideElement(msgPreviousEl);
    }
    //oscarLog("current_numberofpages "+current_numberofpages);
    const currentIndividualPagesEl = document.getElementById('current_individual_pages');
    if (currentIndividualPagesEl != null) {
        currentIndividualPagesEl.textContent = "";
        if (current_numberofpages > 1) {
            for (let i = 1; i <= current_numberofpages; i++) {
                const link = document.createElement('a');
                link.style.textDecoration = 'none';
                link.href = '#';
                link.setAttribute('data-page', i);
                link.textContent = ' [ ' + i + ' ] ';
                link.addEventListener('click', function(event) {
                    event.preventDefault();
                    navigatePage(parseInt(this.getAttribute('data-page'), 10));
                });
                currentIndividualPagesEl.appendChild(link);
            }
        }
    }
}

function sortRowId(a) {
    const numArray = [];
    //sort array
    for (let i = 0; i < a.length; i++) {
        const id = a[i];
        const n = id.replace('row', '');
        numArray.push(parseInt(n));
    }
    numArray.sort(function (a, b) {
        return a - b;
    });
    a = [];
    for (let i = 0; i < numArray.length; i++) {
        a.push('row' + numArray[i]);
    }
    return a;
}

function a_contain_b(a, b) {//a is an array, b maybe an element in a.
    for (let i = 0; i < a.length; i++) {
        if (a[i] == b) {
            return true;
        }
    }
    return false;
}

function uniqueArray(a) {
    const r = [];
    o:for (let i = 0, n = a.length; i < n; i++) {
        for (let x = 0, y = r.length; x < y; x++) {
            if (r[x] == a[i]) continue o;
        }
        r[r.length] = a[i];
    }
    return r;
}

function navigatePage(p) {
    const currentPageNumEl = document.getElementById('currentPageNum');
    const pagenum = parseInt(currentPageNumEl ? currentPageNumEl.textContent : 1);
    if (p == 'Previous') {
        navigatePage(pagenum - 1);
    } else if (p == 'Next') {
        navigatePage(pagenum + 1);
    } else if (parseInt(p) > 0) {
        window.location.search = replaceQueryString(window.location.search, "page", parseInt(p));
    }
}

// TODO: Remove unused function.
function changeNavigationBar() {
    const currentPageNumEl = document.getElementById('currentPageNum');
    const pagenum = parseInt(currentPageNumEl ? currentPageNumEl.textContent : 1);
    const msgNextEl = document.getElementById('msgNext');
    const msgPreviousEl = document.getElementById('msgPrevious');
    if (current_numberofpages == 1) {
        hideElement(msgNextEl);
        hideElement(msgPreviousEl);
    } else if (current_numberofpages > 1 && current_numberofpages == pagenum) {
        hideElement(msgNextEl);
        showElement(msgPreviousEl);
    } else if (current_numberofpages > 1 && pagenum == 1) {
        showElement(msgNextEl);
        hideElement(msgPreviousEl);
    } else if (pagenum < current_numberofpages && pagenum > 1) {
        showElement(msgNextEl);
        showElement(msgPreviousEl);
    }
}

function syncCB(ele) {
    const id = ele.id;
    if (id == 'documentCB') {
        const cb2 = document.getElementById('documentCB2');
        if (cb2) cb2.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'documentCB2') {
        const cb = document.getElementById('documentCB');
        if (cb) cb.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'hl7CB') {
        const cb2 = document.getElementById('hl7CB2');
        if (cb2) cb2.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'hl7CB2') {
        const cb = document.getElementById('hl7CB');
        if (cb) cb.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'normalCB') {
        const cb2 = document.getElementById('normalCB2');
        if (cb2) cb2.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'normalCB2') {
        const cb = document.getElementById('normalCB');
        if (cb) cb.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'abnormalCB') {
        const cb2 = document.getElementById('abnormalCB2');
        if (cb2) cb2.checked = ele.checked == 1 ? 1 : 0;
    } else if (id == 'abnormalCB2') {
        const cb = document.getElementById('abnormalCB');
        if (cb) cb.checked = ele.checked == 1 ? 1 : 0;
    }
}

function showAb_Normal(ab_normal) {

    let ids = [];
    if (ab_normal == 'normal') {
        ids = normals;
    } else if (ab_normal == 'abnormal') {
        ids = abnormals;
    }
    let childId;
    if (ab_normal == 'normal') {
        childId = 'normals';
    } else if (ab_normal == 'abnormal') {
        childId = 'abnormals';
    }
    //oscarLog(childId);
    if (childId != null && childId.length > 0) {
        clearDocView();
        createNewElement('docViews', childId);
        for (let i = 0; i < ids.length; i++) {
            const docLabId = ids[i].replace(/\s/g, '');
            const ackStatus = getAckStatusFromDocLabId(docLabId);
            const patientId = getPatientIdFromDocLabId(docLabId);
            const patientName = getPatientNameFromPatientId(patientId);
            if (current_first_doclab == 0) current_first_doclab = docLabId;
            showDocLab(childId, docLabId, providerNo, searchProviderNo, ackStatus, patientName, ab_normal + 'show');
        }
    }
}

function showSubType(patientId, subType) {
    const labdocsArr = getLabDocFromPatientId(patientId);
    if (labdocsArr && labdocsArr != null) {
        const childId = 'subType' + subType + patientId;
        if (labdocsArr.length > 0) {
            //if(toggleElement(childId));
            // else{
            clearDocView();
            createNewElement('docViews', childId);
            for (let i = 0; i < labdocsArr.length; i++) {
                let labdoc = labdocsArr[i];
                labdoc = labdoc.replace(' ', '');
                //oscarLog('check type input='+labdoc);
                const type = checkType(labdoc);
                const ackStatus = getAckStatusFromDocLabId(labdoc);
                const patientName = getPatientNameFromPatientId(patientId);
                if (current_first_doclab == 0) current_first_doclab = labdoc;
                //oscarLog("type="+type+"--subType="+subType);
                if (type == subType)
                    showDocLab(childId, labdoc, providerNo, searchProviderNo, ackStatus, patientName, 'subtype' + subType + patientId + 'show');
                else ;
            }
            //toggleMarker('subtype'+subType+patientId+'show');
            //}
        }
    }
}

function getPatientNameFromPatientId(patientId) {
    const pn = patientIdNames[patientId];
    if (pn && pn != null) {
        return pn;
    } else {
        const url = contextpath + "/documentManager/PatientName";
        const data = 'demo_no=' + patientId;

        postForm(url, data)
            .then(response => response.json())
            .then(json => {
                if (json != null) {
                    const pn = json.demoName;//get name from id
                    addPatientIdName(patientId, pn);
                    addPatientId(patientId);
                    return pn;
                }
            })
            .catch(error => console.error('Error:', error));
    }
}

function getAckStatusFromDocLabId(docLabId) {
    return docStatus[docLabId];
}

function showAllDocLabs() {

    clearDocView();
    for (let i = 0; i < patientIds.length; i++) {
        const id = patientIds[i];
        //oscarLog("ids in showalldoclabs="+id);
        if (id.length > 0) {
            showThisPatientDocs(id, true);

        }
    }

}

function showCategory(cat) {
    if (cat.length > 0) {
        const sA = getDocLabFromCat(cat);
        if (sA && sA.length > 0) {
            //oscarLog("sA="+sA);
            const childId = "category" + cat;
            //if(toggleElement(childId));
            // else{
            clearDocView();
            createNewElement('docViews', childId);
            for (let i = 0; i < sA.length; i++) {
                let docLabId = sA[i];
                docLabId = docLabId.replace(/\s/g, "");
                //oscarLog("docLabId="+docLabId);
                const patientId = getPatientIdFromDocLabId(docLabId);
                //oscarLog("patientId="+patientId);
                const patientName = getPatientNameFromPatientId(patientId);
                const ackStatus = getAckStatusFromDocLabId(docLabId);
                //oscarLog("patientName="+patientName);
                //oscarLog("ackStatus="+ackStatus);

                if (patientName != null) {
                    if (current_first_doclab == 0) current_first_doclab = docLabId;
                    showDocLab(childId, docLabId, providerNo, searchProviderNo, ackStatus, patientName, cat + 'show');
                }
            }

        }
    }
}

function getPatientIdFromDocLabId(docLabId) {
    //console.log('in getpatientidfromdoclabid='+docLabId);
    //console.log(patientIds);
    //console.log(patientDocs);
    const notUsedPid = [];
    for (let i = 0; i < patientIds.length; i++) {

        const pid = patientIds[i];
        const e = patientDocs[pid];
        //console.log('e'+e);
        if (!e) {
            //console.log('if');
            notUsedPid.push(pid);
        } else {
            //console.log('in else='+docLabId);
            if (e.indexOf(docLabId) > -1) {
                return pid;
            }
        }
    }
    //console.log(notUsedPid);
    for (let i = 0; i < notUsedPid.length; i++) {

        removePatientId(notUsedPid[i]);
    }
}

function getLabDocFromPatientId(patientId) {//return array of doc ids and lab ids from patient id.
    //console.log(patientId+"--");
    //console.log(patientDocs);
    return patientDocs[patientId];
}

function showThisPatientDocs(patientId, keepPrevious) {
    //oscarLog("patientId in show this patientdocs="+patientId);
    const labDocsArr = getLabDocFromPatientId(patientId);
    const patientName = getPatientNameFromPatientId(patientId);
    if (patientName != null && patientName.length > 0 && labDocsArr != null && labDocsArr.length > 0) {
        //oscarLog(patientName);
        const childId = 'patient' + patientId;
        //if(toggleElement(childId));
        //else{
        if (keepPrevious) ;
        else clearDocView();
        createNewElement('docViews', childId);
        for (let i = 0; i < labDocsArr.length; i++) {
            const docId = labDocsArr[i].replace(' ', '');
            if (current_first_doclab == 0) current_first_doclab = docId;
            const ackStatus = getAckStatusFromDocLabId(docId);
            //oscarLog('childId='+childId+',docId='+docId+',ackStatus='+ackStatus);
            showDocLab(childId, docId, providerNo, searchProviderNo, ackStatus, patientName, 'labdoc' + patientId + 'show');
        }
    }
}

function popupConsultation(segmentId) {
    // A received referral is an HL7 message, not a consultation of this clinic: only the HL7 viewer shows it.
    const page = contextpath + '/lab/CA/ALL/ViewLabDisplay?segmentID=' + encodeURIComponent(segmentId);
    const windowprops = "height=960,width=700,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
    // msgConsReq was never defined here, so this threw before the window opened.
    const popup = window.open(page, 'consultationRequest', windowprops);
    if (popup != null) {
        if (popup.opener == null) {
            popup.opener = self;
        }
    }
}

function checkType(docNo) {
    return typeof docType !== 'undefined' && docType ? docType[docNo] : undefined;
}

function ForwardSelectedRows(files, searchProviderNo, status) {
    const isListView = jQuery("input[name=isListView]").val();
    const url = ctx + "/oscarMDS/ViewSelectProvider";

    // not sure why this is a parameter, but, just in case...
    const data = {
        "isListView": isListView,
        "forwardList": files + ""
    };
    let dialogContainer = jQuery("#dialog");
    if (!dialogContainer.length) {
        dialogContainer = drawDialogContainer();
    }
    jQuery.ajax({
        url: url,
        method: "POST",
        data: data
    }).then(async function (html) {
        // The provider search puts its menu into the dialog around it, so the dialog is there first, and is shown when
        // its content is.
        dialogContainer.empty().dialog({
            autoOpen: false,
            modal: true,
            width: 685,
            height: 355,
            draggable: false,
            title: "Forward Documents",
            buttons: {
                "Forward": function () {
                    // workaround for JQuery bug with multiselect items that are not "selected"
                    const fwdProviders = jQuery(this).find("select[multiple]#fwdProviders option").map(function (i, e) {
                        return jQuery(e).val();
                    }).toArray();

                    const fwdFavorites = jQuery(this).find("select[multiple]#favorites option").map(function (i, e) {
                        return jQuery(e).val();
                    }).toArray();

                    if (fwdProviders.length === 0) {
                        jQuery(this).find("select[multiple]#fwdProviders").addClass("input-error");
                        return;
                    }

                    forwardLabs(files, fwdProviders, fwdFavorites);
                },
                Cancel: function () {
                    jQuery(this).dialog("close");
                }
            },
            open: function () {
                // Applies Bootstrap 5 card styles if Bootstrap is included; otherwise, it will render as a normal jQuery dialog box.
                styleDialogAsCard();
            },
            close: function () {
                jQuery(this).find("select[multiple]#fwdProviders").val('');
                jQuery(this).find("select[multiple]#fwdFavorites").val('');
            }
        });
        await carlosPage.insert(dialogContainer[0], html);
        dialogContainer.dialog("open");
    }).catch(function (failure, status = 'error', error = failure.message) {
        console.error('Forward dialog request failed:', status, error);
        dialogContainer.html('<p style="color:red">Failed to load the forwarding dialog. Please reload the page and try again.</p>');
        dialogContainer.dialog({ autoOpen: true, modal: true, title: "Error", buttons: { "Close": function() { jQuery(this).dialog("close"); } } });
    });
}

function drawDialogContainer() {
    const $div = jQuery('<div />').appendTo('body');
    $div.attr('id', 'dialog');
    return $div;
}

function styleDialogAsCard() {
	// Add Bootstrap card classes
	jQuery(".ui-dialog").addClass("card shadow-lg border-0 rounded");
	jQuery(".ui-dialog-titlebar").addClass("card-header bg-transparent mx-2 mt-3 border-0");
	jQuery(".ui-dialog-title").addClass("h5 mb-0 ms-2");
	jQuery(".ui-dialog-titlebar-close").addClass("btn-close");

	// Style the content area as card body
	jQuery(".ui-dialog-content").addClass("card-body mx-3 mt-3");

	// Style buttons like card footer
	jQuery(".ui-dialog-buttonpane").addClass("card-footer bg-light border-top-0 d-flex justify-content-end rounded");
	jQuery(".ui-dialog-buttonset button").addClass("btn btn-primary btn-sm");

	// Change 'Cancel' button to a secondary button
	jQuery(".ui-dialog-buttonset button:contains('Cancel')").removeClass("btn-primary").addClass("btn-secondary btn-sm");
}

function forwardLabs(files, providers, favorites) {
    const url = ctx + "/oscarMDS/ReportReassign";

        const filesArray = Array.isArray(files) ? files : [files];

        const filelabs = {
            "flaggedLabs": JSON.stringify({ "files": filesArray }),
            "selectedProviders": JSON.stringify({ "providers": providers }),
            "selectedFavorites": JSON.stringify({ "favorites": favorites }),
            "searchProviderNo": jQuery("input[name='searchProviderNo']").val(),
            "ajax": "yes"
        };
        bulkInboxAction(url, filelabs);
}

function updateDocLabData(doclabid) {//remove doclabid from global variables
    if (typeof docType === 'undefined' || !docType) {
        refreshClassicInbox();
        return;
    }
    const doclabidNum = doclabid;
    if (checkType(doclabid + "d") == "DOC") {
        doclabid += "d";
    }
    doclabid = doclabid.replace(/\s/g, '');
    updateSideNav(doclabid);
    hideRowUsingId(doclabidNum);
    removeIdFromTypeDocLab(doclabid);
    removeIdFromDocType(doclabid);
    removeIdFromPatientDocs(doclabid);
    removeEmptyPairFromPatientDocs();
    removeIdFromDocStatus(doclabid);
    removeNormal(doclabid);
    removeAbnormal(doclabid);
}

function checkAb_normal(doclabid) {
    if (normals.indexOf(doclabid) != -1)
        return 'normal';
    else if (abnormals.indexOf(doclabid) != -1)
        return 'abnormal';
}

function updateSideNav(doclabid) {
    //oscarLog('in updatesidenav');
    const totalNumDocsEl = document.getElementById('totalNumDocs');
    let n = totalNumDocsEl ? totalNumDocsEl.textContent : '0';
    n = parseInt(n);
    if (n > 0) {
        n = n - 1;
        if (totalNumDocsEl) totalNumDocsEl.textContent = n;
    }
    const type = checkType(doclabid);
    //oscarLog('type='+type);
    if (type == 'DOC') {
        const totalDocsNumEl = document.getElementById('totalDocsNum');
        n = totalDocsNumEl ? totalDocsNumEl.textContent : '0';
        //oscarLog('n='+n);
        n = parseInt(n);
        if (n > 0) {
            n = n - 1;
            if (totalDocsNumEl) totalDocsNumEl.textContent = n;
        }
    } else if (type == 'HL7') {
        const totalHL7NumEl = document.getElementById('totalHL7Num');
        n = totalHL7NumEl ? totalHL7NumEl.textContent : '0';
        n = parseInt(n);
        if (n > 0) {
            n = n - 1;
            if (totalHL7NumEl) totalHL7NumEl.textContent = n;
        }
    }
    const ab_normal = checkAb_normal(doclabid);
    //oscarLog('normal or abnormal?'+ab_normal);
    if (ab_normal == 'normal') {
        const normalNumEl = document.getElementById('normalNum');
        n = normalNumEl ? normalNumEl.textContent : '0';
        //oscarLog('normal inner='+n);
        n = parseInt(n);
        if (n > 0) {
            n = n - 1;
            if (normalNumEl) normalNumEl.textContent = n;
        }
    } else if (ab_normal == 'abnormal') {
        const abnormalNumEl = document.getElementById('abnormalNum');
        n = abnormalNumEl ? abnormalNumEl.textContent : '0';
        n = parseInt(n);
        if (n > 0) {
            n = n - 1;
            if (abnormalNumEl) abnormalNumEl.textContent = n;
        }
    }

    //update patient and patient's subtype
    const patientId = getPatientIdFromDocLabId(doclabid);
    //oscarLog('xx '+patientId+'--'+n);
    const patientNumDocsEl = document.getElementById('patientNumDocs' + patientId);
    n = patientNumDocsEl ? patientNumDocsEl.textContent : '0';
    //oscarLog('xx xx '+patientId+'--'+n);
    n = parseInt(n);
    if (n > 0) {
        if (patientNumDocsEl) patientNumDocsEl.textContent = n - 1;
    }

    if (type == 'DOC') {
        const pDocNumEl = document.getElementById('pDocNum_' + patientId);
        n = pDocNumEl ? pDocNumEl.textContent : '0';
        n = parseInt(n);
        if (n > 0) {
            if (pDocNumEl) pDocNumEl.textContent = n - 1;
        }
    } else if (type == 'HL7') {
        const pLabNumEl = document.getElementById('pLabNum_' + patientId);
        n = pLabNumEl ? pLabNumEl.textContent : '0';
        n = parseInt(n);
        if (n > 0) {
            if (pLabNumEl) pLabNumEl.textContent = n - 1;
        }
    }
}

function getRowIdFromDocLabId(doclabid) {
    let rowid;
    for (let i = 0; i < doclabid_seq.length; i++) {
        if (doclabid == doclabid_seq[i]) {
            rowid = 'row' + i;
            break;
        }
    }
    return rowid;
}

function hideRowUsingId(doclabid) {
    if (doclabid != null) {
        let rowid;
        doclabid = doclabid.replace(' ', '');
        rowid = getRowIdFromDocLabId(doclabid);
        const rowEl = document.getElementById(rowid);
        if (rowEl) rowEl.remove();
    }
}

function resetCurrentFirstDocLab() {
    current_first_doclab = 0;
}

function focusFirstDocLab() {
    if (current_first_doclab > 0) {
        const doc_lab = checkType(current_first_doclab);
        if (doc_lab == 'DOC') {
            //oscarLog('docDesc_'+current_first_doclab);
            const docDescEl = document.getElementById('docDesc_' + current_first_doclab);
            if (docDescEl) docDescEl.focus();
        } else if (doc_lab == 'HL7') {
            //do nothing
        }
    }
}

function updateGlobalDataAndSideNav(doclabid, patientId) {
    const trimmedId = doclabid == null ? '' : String(doclabid).replace(/\s/g, '');
    // The paged reader refreshes the sidebar from the server and has no local patient map.
    if (!trimmedId || typeof patientDocs === 'undefined' || !patientDocs) {
        return false;
    }
    const unmatched = patientDocs['-1'];
    if (Array.isArray(unmatched)) {
        const idx = unmatched.indexOf(trimmedId);
        if (idx !== -1) {
            unmatched.splice(idx, 1);
        }
    }
    if (patientId !== null && patientId !== undefined && typeof addIdToPatient === 'function') {
        addIdToPatient(trimmedId, patientId);
    }
    return true;
}

function updatePatientDocLabNav(num, patientId) {
    //oscarLog(num+';;'+patientId);
    if (num && patientId) {
        let changed = false;
        const type = checkType(num);
        //oscarLog($('patient'+patientId+'all'));
        if (document.getElementById('patient' + patientId + 'all')) {
            //oscarLog('if');
            //case 1,patientName exists
            //check the type of doclab,
            //check if the type is present, if yes, increase by 1; if not, create and set to 1.

            if (type == 'DOC') {
                if (document.getElementById('patient' + patientId + 'docs')) {
                    increaseCount('pDocNum_' + patientId);
                    changed = true;
                } else {
                    const newEle = createNewDocEle(patientId);
                    //oscarLog($('labdoc'+patientId+'showSublist'));
                    const sublistEl = document.getElementById('labdoc' + patientId + 'showSublist');
                    if (sublistEl && newEle) sublistEl.appendChild(newEle);
                    changed = true;
                }
            } else if (type == 'HL7') {
                if (document.getElementById('patient' + patientId + 'hl7s')) {
                    increaseCount('pLabNum_' + patientId);
                    changed = true;
                } else {
                    const newEle = createNewHL7Ele(patientId);
                    const sublistEl = document.getElementById('labdoc' + patientId + 'showSublist');
                    if (sublistEl && newEle) sublistEl.appendChild(newEle);
                    changed = true;
                }
            }
            if (changed) {
                increaseCount('patientNumDocs' + patientId);
            }
        } else {
            //oscarLog('else');
            //case 2, patientname doesn't exists in nav bar at all
            //create patientname, check if labdoc is a lab or a doc.
            //create lab/doc nav
            const ele = createPatientDocLabEle(patientId, num);
            changed = true;
        }
        if (changed) {//decrease Not,Assigned by 1
            decreaseCount('patientNumDocs-1');
            if (type == 'DOC') {
                decreaseCount('pDocNum_-1');
            } else if (type == 'HL7') {
                decreaseCount('pLabNum_-1');
            }
            return true;
        }
    }
}

function createPatientDocLabEle(patientId, doclabid) {
    const url = ctx + "/documentManager/PatientName";
    var safeId = parseInt(patientId, 10);
    if (isNaN(safeId)) {
        console.error('Invalid patientId passed to createPatientDocLabEle:', patientId);
        return;
    }
    const data = 'demo_no=' + safeId;

    postForm(url, data)
        .then(response => response.json())
        .then(json => {
        //oscarLog(json);
        if (json != null) {
            const patientName = json.demoName;//get name from id
            const rawName = patientName == null ? '' : String(patientName);
            const idStr = String(safeId);
            addPatientId(safeId);
            addPatientIdName(safeId, patientName);
            const type = checkType(doclabid);
            let subEle;
            if (type == 'DOC') {
                subEle = createNewDocEle(safeId);
            } else if (type == 'HL7') {
                subEle = createNewHL7Ele(safeId);
            } else {
                return null;
            }
            const dt = document.createElement('dt');

            const plusImg = document.createElement('img');
            plusImg.id = 'plus' + idStr;
            plusImg.alt = 'plus';
            plusImg.src = ctx + '/images/plus.png';
            plusImg.addEventListener('click', () => showhideSubCat('plus', idStr));
            dt.appendChild(plusImg);

            const minusImg = document.createElement('img');
            minusImg.id = 'minus' + idStr;
            minusImg.alt = 'minus';
            minusImg.style.display = 'none';
            minusImg.src = ctx + '/images/minus.png';
            minusImg.addEventListener('click', () => showhideSubCat('minus', idStr));
            dt.appendChild(minusImg);

            const patientLink = document.createElement('a');
            patientLink.id = 'patient' + idStr + 'all';
            patientLink.href = '#';
            patientLink.setAttribute('title', rawName);
            patientLink.appendChild(document.createTextNode(rawName + ' ('));
            const patientCount = document.createElement('span');
            patientCount.id = 'patientNumDocs' + idStr;
            patientCount.textContent = '1';
            patientLink.appendChild(patientCount);
            patientLink.appendChild(document.createTextNode(')'));
            patientLink.addEventListener('click', function(event) {
                event.preventDefault();
                resetCurrentFirstDocLab();
                showThisPatientDocs(idStr);
                un_bold(this);
            });
            dt.appendChild(patientLink);

            const sublist = document.createElement('dl');
            sublist.id = 'labdoc' + idStr + 'showSublist';
            sublist.style.display = 'none';
            if (subEle) sublist.appendChild(subEle);
            dt.appendChild(sublist);

            const patientsdoclabsEl = document.getElementById('patientsdoclabs');
            if (patientsdoclabsEl) patientsdoclabsEl.appendChild(dt);
            return dt;
        }
    })
    .catch(error => console.error('Error:', error));

}

function createNewDocEle(patientId) {
    var safeId = parseInt(patientId, 10);
    if (isNaN(safeId)) {
        console.error('Invalid patientId passed to createNewDocEle:', patientId);
        return null;
    }
    const idStr = String(safeId);
    const dt = document.createElement('dt');
    const link = document.createElement('a');
    link.id = 'patient' + idStr + 'docs';
    link.href = '#';
    link.setAttribute('title', 'Documents');
    link.appendChild(document.createTextNode('Documents('));
    const countSpan = document.createElement('span');
    countSpan.id = 'pDocNum_' + idStr;
    countSpan.textContent = '1';
    link.appendChild(countSpan);
    link.appendChild(document.createTextNode(')'));
    link.addEventListener('click', function(event) {
        event.preventDefault();
        resetCurrentFirstDocLab();
        showSubType(idStr, 'DOC');
        un_bold(this);
    });
    dt.appendChild(link);
    return dt;
}

function createNewHL7Ele(patientId) {
    var safeId = parseInt(patientId, 10);
    if (isNaN(safeId)) {
        console.error('Invalid patientId passed to createNewHL7Ele:', patientId);
        return null;
    }
    const idStr = String(safeId);
    const dt = document.createElement('dt');
    const link = document.createElement('a');
    link.id = 'patient' + idStr + 'hl7s';
    link.href = '#';
    link.setAttribute('title', 'HL7s');
    link.appendChild(document.createTextNode('HL7s('));
    const countSpan = document.createElement('span');
    countSpan.id = 'pLabNum_' + idStr;
    countSpan.textContent = '1';
    link.appendChild(countSpan);
    link.appendChild(document.createTextNode(')'));
    link.addEventListener('click', function(event) {
        event.preventDefault();
        resetCurrentFirstDocLab();
        showSubType(idStr, 'HL7');
        un_bold(this);
    });
    dt.appendChild(link);
    return dt;
}

function increaseCount(eleId) {
    const el = document.getElementById(eleId);
    if (el) {
        let n = el.textContent;
        if (n.length > 0) {
            n = parseInt(n);
            n++;
            el.textContent = n;
        }
    }
}

function decreaseCount(eleId) {
    const el = document.getElementById(eleId);
    if (el) {
        let n = el.textContent;
        if (n.length > 0) {
            n = parseInt(n);
            if (n > 0) {
                n--;
            } else {
                n = 0;
            }
            el.textContent = n;
        }
    }
}

function confirmedDocumentMetadata(json, num, next) {
    const patientId = json.patientId;
    const filedPatient = document.getElementById('forms_' + num)?.elements.filedPatient;
    const inWindow = typeof _in_window !== 'undefined' && _in_window;
    if (inWindow) {
        try {
            if (self.opener && typeof self.opener.removeReport === 'function') self.opener.removeReport(num, 'DOC');
        } catch {
            // The opener may have navigated away while this document was being saved.
            console.warn('The document was saved, but its originating inbox could not be refreshed.');
        }
    }
    if (!next && filedPatient && patientId !== null && filedPatient.value !== String(patientId)) {
        // The viewer's chart actions, notes and ticklers were rendered for the prior patient.
        window.location.reload();
        return;
    }
    const msgBtn = document.getElementById('msgBtn_' + num);
    if (msgBtn && patientId !== null) msgBtn.onclick = function () {
        popup(700, 960, contextpath + '/messenger/SendDemoMessage?demographic_no=' + patientId, 'msg');
    };
    if (inWindow) {
        if (next) window.close();
    } else {
        if (next) labDocumentRows(num, 'DOC').slideUp();
        if (patientId !== null && updateGlobalDataAndSideNav(num, patientId) && updatePatientDocLabNav(num, patientId)) {
            const input = document.getElementById('autocompletedemo' + num);
            if (input) input.disabled = true;
        }
        refreshClassicInbox();
    }
}

function updateDocumentAndNext(eleId) {
    if (!checkObservationDate(eleId)) return false;
    return window.CarlosDocumentMetadata.save(eleId, (json, num) => confirmedDocumentMetadata(json, num, true), true);
}

function updateDocument(eleId) {
    if (!checkObservationDate(eleId)) return false;
    return window.CarlosDocumentMetadata.save(eleId, (json, num) => confirmedDocumentMetadata(json, num, false));
}

function checkObservationDate(formid) {
    // regular expression to match required date format
    const re = /^\d{4}\-\d{1,2}\-\d{1,2}$/;
    const re2 = /^\d{4}\/\d{1,2}\/\d{1,2}$/;

    const form = document.getElementById(formid);
    if (form.elements["observationDate"].value == "") {
        alert("Blank Date: " + form.elements["observationDate"].value);
        form.elements["observationDate"].focus();
        return false;
    }

    if (!form.elements["observationDate"].value.match(re)) {
        if (!form.elements["observationDate"].value.match(re2)) {
            alert("Invalid date format: " + form.elements["observationDate"].value);
            form.elements["observationDate"].focus();
            return false;
        } else if (form.elements["observationDate"].value.match(re2)) {
            form.elements["observationDate"].value = form.elements["observationDate"].value.replace("/", "-");
            form.elements["observationDate"].value = form.elements["observationDate"].value.replace("/", "-");
        }
    }
    const regs = form.elements["observationDate"].value.split("-");
    // day value between 1 and 31
    if (regs[2] < 1 || regs[2] > 31) {
        alert("Invalid value for day: " + regs[2]);
        form.elements["observationDate"].focus();
        return false;
    }
    // month value between 1 and 12
    if (regs[1] < 1 || regs[1] > 12) {
        alert("Invalid value for month: " + regs[1]);
        form.elements["observationDate"].focus();
        return false;
    }
    // year value between 1902 and 2015
    if (regs[0] < 1902 || regs[0] > (new Date()).getFullYear()) {
        alert("Invalid value for year: " + regs[0] + " - must be between 1902 and " + (new Date()).getFullYear());
        form.elements["observationDate"].focus();
        return false;
    }
    // Date() carries a day past the end of the month into the next month
    if (new Date(regs[0], regs[1] - 1, regs[2]).getDate() !== Number(regs[2])) {
        alert("Invalid value for day: " + regs[2]);
        form.elements["observationDate"].focus();
        return false;
    }
    return true;
}

/**
 * Notifies the Inboxhub that one inbox item has been acknowledged.
 *
 * BroadcastChannel rather than window.opener, because opener access cannot be relied on:
 * a deployment that sends Cross-Origin-Opener-Policy severs it, and the lab can also be
 * open in an iframe with no opener at all. Nothing in this repository sets that header, and
 * on the packaged install measured for this change window.opener was in fact reachable —
 * so treat a live opener as likely but never as guaranteed. BroadcastChannel is same-origin
 * messaging that survives either case.
 *
 * The acknowledged id travels with the message because the Inboxhub's refresh re-fetches
 * only the result LIST: its Documents/Labs/HRMs counters come from the surrounding form
 * page and would otherwise keep counting the acknowledged item until a full page reload.
 *
 * The report type travels with it because segment ids are NOT unique across types —
 * documents, HRM reports and HL7 labs have independent key sequences, and all render as
 * id="labdoc_<id>" — so an id alone can name another type's row and decrement its total.
 *
 * The cleared-row count travels with it because those counters count ROUTING rows, one per
 * lab VERSION, while the list collapses a version chain to a single row. Acknowledging a
 * two-version lab therefore removes one row but clears two of the rows the badge counts.
 *
 * @param {string} doclabid segment id of the acknowledged lab or document
 * @param {string} labType report type of that item, e.g. 'HL7' or 'DOC'
 * @param {number} clearedCount routing rows the acknowledgement cleared; omit for items with
 *                 no version chain (documents, HRM reports), which always clear one
 */
function notifyInboxhubAcknowledged(doclabid, labType, clearedCount, chain) {
    try {
        const bc = new BroadcastChannel('inboxhub-refresh');
        bc.postMessage({
            action: 'refresh',
            segmentID: String(doclabid),
            labType: labType,
            clearedCount: clearedCount,
            retainedVersionIds: chain ? [] : undefined,
            affectedVersionIds: chain?.affectedVersionIds
        });
        bc.close();
    } catch (e) {
        try {
        const inbox = self.opener || (window.parent !== window ? window.parent : null);
        if (inbox && typeof inbox.dropAcknowledgedInboxhubItem === 'function') {
            const handled = inbox.dropAcknowledgedInboxhubItem(String(doclabid), labType, clearedCount,
                chain ? [] : undefined, chain?.affectedVersionIds);
            if (!handled && typeof inbox.fetchInboxhubData === 'function') inbox.fetchInboxhubData();
        } else if (inbox && typeof inbox.refreshView === 'function') inbox.refreshView();
        } catch (unreachableInbox) {
            if (!unreachableInbox || unreachableInbox.name !== 'SecurityError') throw unreachableInbox;
        }
    }
}

/**
 * Legacy non-CML fallback when the server does not provide the affected version IDs.
 *
 * Used for ROW REMOVAL ONLY. The count comes from the server, because this chain is the one
 * the page was rendered with: the server ignores it for HL7 and re-derives the chain from the
 * accession number, so a page left open while a new version arrived carries a stale list here,
 * and it says nothing about which of those versions were still NEW. Removing a row that is
 * already gone is a no-op; counting from a stale chain is a wrong badge.
 *
 * Never use this fallback to infer CML coverage from a posted chain. For legacy sources,
 * doclabid is absent from the chain — then only doclabid itself is affected, rather than the
 * whole chain. Non-numeric tokens are dropped, as LabVersionChain.parse drops them.
 *
 * @param {string} multiID comma-separated version chain, oldest first
 * @param {string} doclabid the acknowledged version
 * @return {Array<string>} ids whose rows should go, in chain order
 */
function acknowledgedVersionIds(multiID, doclabid) {
    const target = String(doclabid);
    const chain = String(multiID || '').split(',')
        .map(function (id) { return id.trim(); })
        .filter(function (id) { return /^\d+$/.test(id); });
    const at = chain.indexOf(target);
    return at < 0 ? [target] : chain.slice(0, at + 1);
}

/**
 * Drops one inbox row through window.opener, without counting it.
 *
 * The Inboxhub exposes removeInboxhubRow, which removes without touching a counter — the
 * counters are moved by the broadcast, which is the only party carrying the server's cleared
 * count. removeReport is the fallback for an opener that predates that API, so a row is never
 * left behind merely because the newer function was missing.
 *
 * @param {string} segmentId segment id of the acknowledged item
 * @param {string} labType its report type
 */
function removeOpenerInboxRow(segmentId, labType) {
    if (!self.opener) { return; }
    if (typeof self.opener.removeInboxhubRow === 'function') {
        self.opener.removeInboxhubRow(segmentId, labType);
    } else if (typeof self.opener.removeReport === 'function') {
        self.opener.removeReport(segmentId, labType);
    }
}

/**
 * Reads the cleared-routing-row count out of an acknowledge response, or null if it has none.
 *
 * Deliberately forgiving: this runs after the status change has already been persisted, so a
 * body that is not the JSON expected must not turn a successful acknowledgement into an error.
 * Returning null means the inbox falls back to assuming one row, which the next page load
 * corrects.
 *
 * @param {string|Object} responseBody the acknowledge response
 * @return {number|null} routing rows the server cleared, or null when it did not say
 */
function serverClearedCount(responseBody) {
    try {
        const parsed = (typeof responseBody === 'string') ? JSON.parse(responseBody) : responseBody;
        const count = parsed ? parseInt(parsed.clearedCount, 10) : NaN;
        return isNaN(count) ? null : count;
    } catch (e) {
        return null;
    }
}

/** Use only the server-confirmed filing set, never the form's stale multiID. */
function serverAcknowledgedVersions(responseBody) {
    try {
        const parsed = typeof responseBody === 'string' ? JSON.parse(responseBody) : responseBody;
        const valid = ids => Array.isArray(ids) && ids.every(id => /^[1-9]\d*$/.test(String(id)) && Number(id) <= 2147483647);
        return parsed && valid(parsed.affectedVersionIds)
            ? {affectedVersionIds: parsed.affectedVersionIds.map(String)} : null;
    } catch (error) { return null; }
}

function confirmedLabAcknowledgement(responseBody) {
    try {
        const parsed = typeof responseBody === 'string' ? JSON.parse(responseBody) : responseBody;
        return !!parsed && Number.isInteger(parsed.clearedCount) && parsed.clearedCount >= 0;
    } catch (error) {
        return false;
    }
}

// An item handled in a preview of the classic inbox changes its counts and the pages still to be
// loaded. The other pages that use this file have no such function.
function refreshClassicInbox() {
    if (typeof refreshCategoryList === 'function') refreshCategoryList();
}

function updateStatus(formid, requireConfirmation) {//acknowledge
    const num = formid.split("_");
    const doclabid = num[1];
    if (doclabid) {

        let demoId = "0";
        let saved = true
        if (jQuery('#demofind' + doclabid).length) {
            demoId = jQuery('#demofind' + doclabid).val();
        }
        if (jQuery('#saved' + doclabid).length) {
            saved = jQuery('#saved' + doclabid).val();
        }

        if (demoId === '-1' || saved === false || saved === 'false') {
            alert('Document is not assigned and saved to a patient,please file it');
        } else {
            const url = contextpath + "/oscarMDS/UpdateStatus";
            const formEl = document.getElementById(formid);
            const data = serializeFormToObject(formEl);
            // Every caller here posts by XHR and throws away any page that comes back,
            // so ask for the AJAX response shape whether or not the form declares it — that is
            // what carries the cleared-routing-row count back. Some acknowledge forms already
            // have the hidden field (showDocument, MultiPageDocDisplay, labDisplayAjax); the
            // lab display's does not, and its acknowledgement is the multi-version case.
            data.ajaxcall = 'yes';

            function acknowledged(responseBody) {
				// How many routing rows the server took out of NEW. Only it knows: it derives
				// the HL7 version chain itself rather than trusting the posted multiID, and it
				// alone can see which of those rows were still NEW. Absent — an older server,
				// or a body that is not JSON — means "fall back to one", which is what the
				// inbox assumes when no count travels with the message.
				const clearedCount = serverClearedCount(responseBody);
                const chain = serverAcknowledgedVersions(responseBody);
				if (window.frameElement) {
					// Hide the parent <div> of the iframe only for new inbox previews loaded in an iframe
					jQuery(window.frameElement).closest('.document-card.card').slideUp();
					// The card is hidden, but the surrounding inbox still counts this item in its
					// Documents/Labs/HRMs totals until it is told the item is gone — and it
					// counts one row per lab version, not one per card.
					notifyInboxhubAcknowledged(doclabid, data.labType, clearedCount, chain);
				} else if (typeof _in_window !== 'undefined' && _in_window) {
					/**
					 * Acknowledging any lab version also files away the versions older than it,
					 * so every one of them has to leave the inbox. Normally only the newest has
					 * a row — the inbox collapses a version chain — but removing a row that is
					 * not there is a no-op, and this covers a view that did render one.
					 * Removal only: the broadcast below carries the count.
					 */
                    const affected = chain ? chain.affectedVersionIds : data.labType === 'HL7'
                        ? [String(doclabid)] : acknowledgedVersionIds(data.multiID, doclabid);
                    // Numeric ID order is not clinical order. Remove the reviewed row
                    // last so the opener remembers its neighbour for Rapid Review.
                    for (const id of affected) {
                        if (id !== doclabid) removeOpenerInboxRow(id, data.labType);
                    }
                    if (affected.includes(doclabid)) removeOpenerInboxRow(doclabid, data.labType);
                    notifyInboxhubAcknowledged(doclabid, data.labType, clearedCount, chain);
                    window.close();
                } else {
                    //Hide document
                    labDocumentRows(doclabid, data.labType).slideUp();
                    if (data.labType === 'HL7' && !chain) refreshView();
                    else {
                        updateGlobalDataAndSideNav(doclabid, null);
                        refreshClassicInbox();
                    }
                }
            }
            if (data.labType === 'DOC') return window.CarlosDocumentMetadata.acknowledge(formid, acknowledged);
            return jQuery.post(url, data).then(function (responseBody) {
                // Combined filing must not advertise success for an error page or the legacy
                // HTTP-200 failure response. Other callers retain the older count fallback.
                if ((requireConfirmation === true && !confirmedLabAcknowledgement(responseBody))
                        || (typeof responseBody === 'string' && responseBody.trim() === 'failure')) {
                    throw new Error('Lab acknowledgement was not confirmed');
                }
                acknowledged(responseBody);
                return true;
            });
        }
    }
}

function fileDoc(docId) {
    docId = String(docId).trim();
    const demographic = document.getElementById('demofind' + docId);
    if ((!demographic || demographic.value === '-1') && !confirm('Document is not assigned to any patient, do you still want to file it?')) return false;
    return window.CarlosDocumentMetadata.file(docId, function () {
        if (typeof _in_window !== 'undefined' && _in_window) {
            if (self.opener && typeof self.opener.removeReport === 'function') self.opener.removeReport(docId, 'DOC');
            window.close();
        } else {
            labDocumentRows(docId, 'DOC').slideUp();
            refreshClassicInbox();
        }
    });
}

function handleQueueListChange(queueListSelectElement, refileBtnElement) {
	var selectedQueue = queueListSelectElement.options[queueListSelectElement.selectedIndex];
	refileBtnElement.disabled = !selectedQueue
		|| selectedQueue.getAttribute("data-already-refiled") === "true";
}

function refileDoc(id) {
    const queueListEl = document.getElementById('queueList_' + id);
    const queueId = queueListEl.options[queueListEl.selectedIndex].value;
    const url = contextpath + "/documentManager/ManageDocumentRefile";
    const data = 'documentId=' + id + "&queueId=" + queueId;

    postForm(url, data)
        .then(response => {
            if (!response.ok) {
                throw new Error('Unable to refile document (HTTP ' + response.status + ')');
            }
            return response.text();
        })
        .then(responseText => {
            fileDoc(id);
        })
        .catch(error => {
            console.error('Error:', error);
            alert('Unable to refile document. Please try again.');
        });
}

function addDocToList(provNo, provName, docId) {
    const container = document.getElementById('providerList' + docId);
    if (!container) {
        return;
    }
    const row = document.createElement('div');
    row.appendChild(document.createTextNode(String(provName == null ? '' : provName) + ' '));

    const hiddenInput = document.createElement('input');
    hiddenInput.type = 'hidden';
    hiddenInput.name = 'flagproviders';
    hiddenInput.value = String(provNo == null ? '' : provNo);
    row.appendChild(hiddenInput);

    const removeAnchor = document.createElement('a');
    removeAnchor.href = '#';
    removeAnchor.onclick = function (event) {
        if (event && typeof event.preventDefault === 'function') {
            event.preventDefault();
        }
        removeProv(this);
        return false;
    };
    removeAnchor.appendChild(document.createTextNode('Remove'));
    row.appendChild(removeAnchor);

    container.appendChild(row);
}

function removeLink(docType, docId, providerNo, e) {
    return window.CarlosDocumentMetadata.unlink(docType, docId, providerNo, e, function (result) {
        // The classic reader replays pages without replacing previews that may have unsaved edits.
        // Remove only the document that no longer has an active route matching the current filter.
        const inbox = window.carlosInboxState;
        if (inbox && docType === 'DOC' && typeof window.removeReport === 'function') {
            const stillShown = inbox.searchProviderNo === '-1'
                ? result.linkedProviders.some(link => !inbox.status || inbox.status === '-1' || inbox.status === link.status)
                : inbox.searchProviderNo !== String(providerNo);
            if (!stillShown) {
                window.removeReport(docId, docType);
                return;
            }
        }
        updateDocLabData(docId);
    });
}

function replaceQueryString(url, param, value) {
    const source = String(url == null ? '' : url);
    const escaped = String(param).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const pattern = new RegExp('([?&])' + escaped + '=[^&#]*');
    if (pattern.test(source)) {
        return source.replace(pattern, function (_, sep) {
            return sep + param + '=' + value;
        });
    }
    const hashIndex = source.indexOf('#');
    const base = hashIndex >= 0 ? source.slice(0, hashIndex) : source;
    const hash = hashIndex >= 0 ? source.slice(hashIndex) : '';
    return base + '&' + param + '=' + value + hash;
}

function refreshView() {
    const summaryEl = document.getElementById('summaryView');
    let isSummaryVisible = false;
    if (summaryEl) {
        const computed = typeof window !== 'undefined' && typeof window.getComputedStyle === 'function'
            ? window.getComputedStyle(summaryEl)
            : null;
        const display = computed && computed.display ? computed.display : (summaryEl.style ? summaryEl.style.display : '');
        isSummaryVisible = display !== 'none';
    }
    if (isSummaryVisible) {
        location.reload();
        return;
    }
    let category = null;
    if (typeof window !== 'undefined' && window.carlosInboxState && window.carlosInboxState.category != null) {
        category = window.carlosInboxState.category;
    } else if (typeof URLSearchParams === 'function' && location && typeof location.search === 'string') {
        category = new URLSearchParams(location.search).get('selectedCategory');
    }
    let nextUrl = String(location.href || '');
    if (category !== null && category !== '') {
        nextUrl = replaceQueryString(nextUrl, 'selectedCategory', category);
    }
    nextUrl = replaceQueryString(nextUrl, 'inPreview', '1');
    location.href = nextUrl;
}

function getWidth() {
    let myWidth = 0;
    if (typeof (window.innerWidth) == 'number') {
        //Non-IE
        myWidth = window.innerWidth;
    } else if (document.documentElement && document.documentElement.clientWidth) {
        //IE 6+ in 'standards compliant mode'
        myWidth = document.documentElement.clientWidth;
    } else if (document.body && document.body.clientHeight) {
        //IE 4 compatible
        myWidth = document.body.clientWidth;
    }
    return myWidth;
}


function getHeight() {
    let myHeight = 0;
    if (typeof (window.innerHeight) == 'number') {
        //Non-IE
        myHeight = window.innerHeight;
    } else if (document.documentElement && document.documentElement.clientHeight) {
        //IE 6+ in 'standards compliant mode'
        myHeight = document.documentElement.clientHeight;
    } else if (document.body && (document.body.clientHeight)) {
        //IE 4 compatible
        myHeight = document.body.clientHeight;
    }
    return myHeight;
}

function showPDF(docid, cp) {

    // var height=700;
    // if(getHeight()>750) {
    //     height=getHeight()-50;
    // }

    // var width=700;
    // if(getWidth()>1350)
    // {
    //     width=getWidth()-650;
    // }

    const url = cp + '/documentManager/ManageDocumentDisplay?doc_no=' + encodeURIComponent(docid) + '&rand=' + Math.random() + '#view=fitV&page=1';

    const container = document.getElementById('docDispPDF_' + docid);
    if (container) {
        container.textContent = '';
        // A frame, not an <object>: every page's baseline Content-Security-Policy carries
        // object-src 'none' (#6903), which refuses an <object> without telling the user and
        // leaves the preview blank. That policy leaves frames to the same-origin rules
        // (X-Frame-Options SAMEORIGIN), and the display route already makes framing safe: it
        // shows stored HTML in its sandboxed viewer, sends script-capable types as downloads
        // under a sandbox policy, and sets nosniff.
        const pdfFrame = document.createElement('iframe');
        pdfFrame.style.width = '100%';
        pdfFrame.style.height = '92vh';
        pdfFrame.style.border = '0';
        pdfFrame.style.display = 'block';
        pdfFrame.title = 'Document preview';
        pdfFrame.src = url;
        pdfFrame.id = 'docPDF_' + docid;
        container.appendChild(pdfFrame);
    }
}

function showPageImg(docid, pn, cp) {
    const displayDocumentAsEl = document.getElementById('displayDocumentAs_' + docid);
    const displayDocumentAs = displayDocumentAsEl ? displayDocumentAsEl.value : '';
    if (displayDocumentAs == "PDF") {
        showPDF(docid, cp);
    } else if (docid && pn && cp) {
        const e = document.getElementById('docImg_' + docid);
        const url = cp + '/documentManager/ManageDocumentViewPage?doc_no=' + docid + '&curPage=' + pn;
        if (e) CarlosDocumentImages.load(e, url);
    }
}

function nextPage(docid, cp) {
    const curPageEl = document.getElementById('curPage_' + docid);
    const totalPageEl = document.getElementById('totalPage_' + docid);
    let curPage = curPageEl ? parseInt(curPageEl.value) : 1;
    const totalPage = totalPageEl ? parseInt(totalPageEl.value) : 1;
    curPage++;
    if (curPage > totalPage) {
        curPage = totalPage;
        hideNext(docid);
        showPrev(docid);
    }
    if (curPageEl) curPageEl.value = curPage;
    const viewedPageEl = document.getElementById('viewedPage_' + docid);
    if (viewedPageEl) viewedPageEl.textContent = curPage;

    showPageImg(docid, curPage, cp);
    if (curPage + 1 > totalPage) {
        hideNext(docid);
        showPrev(docid);
    } else {
        showNext(docid);
        showPrev(docid);
    }
}

function prevPage(docid, cp) {
    const curPageEl = document.getElementById('curPage_' + docid);
    let curPage = curPageEl ? parseInt(curPageEl.value) : 1;
    curPage--;
    if (curPage < 1) {
        curPage = 1;
        hidePrev(docid);
        showNext(docid);
    }
    if (curPageEl) curPageEl.value = curPage;
    const viewedPageEl = document.getElementById('viewedPage_' + docid);
    if (viewedPageEl) viewedPageEl.textContent = curPage;

    showPageImg(docid, curPage, cp);
    if (curPage == 1) {
        hidePrev(docid);
        showNext(docid);
    } else {
        showPrev(docid);
        showNext(docid);
    }

}

function firstPage(docid, cp) {
    const curPageEl = document.getElementById('curPage_' + docid);
    if (curPageEl) curPageEl.value = 1;
    const viewedPageEl = document.getElementById('viewedPage_' + docid);
    if (viewedPageEl) viewedPageEl.textContent = 1;
    showPageImg(docid, 1, cp);
    hidePrev(docid);
    showNext(docid);
}

function lastPage(docid, cp) {
    const totalPageEl = document.getElementById('totalPage_' + docid);
    const totalPage = totalPageEl ? parseInt(totalPageEl.value) : 1;

    const curPageEl = document.getElementById('curPage_' + docid);
    if (curPageEl) curPageEl.value = totalPage;
    const viewedPageEl = document.getElementById('viewedPage_' + docid);
    if (viewedPageEl) viewedPageEl.textContent = totalPage;
    showPageImg(docid, totalPage, cp);
    hideNext(docid);
    showPrev(docid);
}

function hidePrev(docid) {
    //disable previous link
    const prevP = document.getElementById("prevP_" + docid);
    const firstP = document.getElementById("firstP_" + docid);
    const prevP2 = document.getElementById("prevP2_" + docid);
    const firstP2 = document.getElementById("firstP2_" + docid);
    if (prevP) prevP.style.display = 'none';
    if (firstP) firstP.style.display = 'none';
    if (prevP2) prevP2.style.display = 'none';
    if (firstP2) firstP2.style.display = 'none';
}

function hideNext(docid) {
    //disable next link
    const nextP = document.getElementById("nextP_" + docid);
    const lastP = document.getElementById("lastP_" + docid);
    const nextP2 = document.getElementById("nextP2_" + docid);
    const lastP2 = document.getElementById("lastP2_" + docid);
    if (nextP) nextP.style.display = 'none';
    if (lastP) lastP.style.display = 'none';
    if (nextP2) nextP2.style.display = 'none';
    if (lastP2) lastP2.style.display = 'none';
}

function showPrev(docid) {
    //disable previous link
    const prevP = document.getElementById("prevP_" + docid);
    const firstP = document.getElementById("firstP_" + docid);
    const prevP2 = document.getElementById("prevP2_" + docid);
    const firstP2 = document.getElementById("firstP2_" + docid);
    if (prevP) prevP.style.display = 'inline';
    if (firstP) firstP.style.display = 'inline';
    if (prevP2) prevP2.style.display = 'inline';
    if (firstP2) firstP2.style.display = 'inline';
}

function showNext(docid) {
    //disable next link
    const nextP = document.getElementById("nextP_" + docid);
    const lastP = document.getElementById("lastP_" + docid);
    const nextP2 = document.getElementById("nextP2_" + docid);
    const lastP2 = document.getElementById("lastP2_" + docid);
    if (nextP) nextP.style.display = 'inline';
    if (lastP) lastP.style.display = 'inline';
    if (nextP2) nextP2.style.display = 'inline';
    if (lastP2) lastP2.style.display = 'inline';
}

function handleDocSave(docid, action) {
    const url = contextpath + "/documentManager/InboxManageDocumentPatient";
    const data = 'docId=' + encodeURIComponent(docid);

    postForm(url, data)
    .then(response => response.json())
    .then(json => {
        if (json != null) {
            const success = json.isLinkedToDemographic;
            let demoid = '';

            if (success) {
                if (action == 'addTickler') {
                    demoid = json.demoId;
                    if (demoid != null && demoid.length > 0)
                        popupStart(450, 600, contextpath + '/tickler/ForwardDemographicTickler?docType=DOC&docId=' + docid + '&demographic_no=' + demoid, 'tickler')
                }
            } else {
                alert("Make sure demographic is linked and document changes saved!");
            }
        }
    })
    .catch(error => console.error('Error:', error));
}


/**
 * The reviewing provider's own saved comment on a document, from the acknowledge form's hidden field
 * (showDocument.jsp fills it from that provider's routing row). The visible comment is not used: for a
 * document with no comment it shows the translated "No comment" placeholder, which would otherwise
 * become the prompt's text and, on OK, the saved comment.
 */
function storedDocComment(docId) {
    const input = document.getElementById("comment_" + docId);
    return input ? input.value : "";
}

function addDocComment(docId, providerNo) {
    const comment = storedDocComment(docId);
    const commentVal = prompt("Please enter a comment (max. 255 characters)", comment);

    if (commentVal == null) {
        return;
    }

    const submittedComment = commentVal.length > 0 ? commentVal : comment;
    const url = ctx + "/oscarMDS/AddReportComment";
    const formid = "acknowledgeForm_" + docId;
    const data = new URLSearchParams(serializeForm(formid));
    data.set("comment", submittedComment);
    data.set("status", "N");

    // Keep the form's saved comment and acknowledgement status until the server confirms
    // the write. Otherwise a refused request becomes the next prompt's "saved" default.
    return postForm(url, data.toString())
    .then(response => {
        if (!response.ok) throw new Error("Comment save refused");
        return response.json();
    })
    .then(json => {
        if (!json || typeof json.date !== "string" || !json.date) throw new Error("Comment save not confirmed");
        const timestampEl = document.getElementById("timestamp_" + docId + "_" + providerNo);
        if (timestampEl) timestampEl.textContent = json.date;
        const commentDisplayEl = document.getElementById("comment_" + docId + "_" + providerNo);
        const commentInputEl = document.getElementById("comment_" + docId);
        // The hidden field keeps the saved comment: it is what the next Comment or Acknowledge offers.
        if (commentInputEl) commentInputEl.value = submittedComment;
        if (commentDisplayEl) commentDisplayEl.textContent = submittedComment;
    })
    .catch(() => alert("The comment could not be saved. Please try again."));
}

function getDocComment(docId, providerNo, inQueueB) {

    let ret = true;
    const comment = storedDocComment(docId);
    const commentVal = prompt("Please enter a comment (max. 255 characters)", comment);

    if (commentVal == null) {
        ret = false;
    } else if (commentVal != null && commentVal.length > 0)
        jQuery("#" + "comment_" + docId).val(commentVal);
    else
        jQuery("#" + "comment_" + docId).val(comment);

    if (ret) {
        updateStatus("acknowledgeForm_" + docId, inQueueB);
    }

}
