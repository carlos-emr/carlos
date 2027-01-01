document.addEventListener("DOMContentLoaded", function(){


    /**
     * Trigger these functions every time this page loads.
     */
    hideElements();
    nameTicklerWeeksBox();
    superviseGeneratorTickler();
    addNavElement();
    disableTextareaResize();
    moveSubjectReverse();
    hideAdminPreviewSaveButton();

    // Add eForm attachments
    addEFormAttachments();
    installLetterAttachments();

    // If download EForm
    const isDownload = document.getElementById("isDownloadEForm") ? document.getElementById("isDownloadEForm").value : "false";
    if (isDownload && isDownload === "true") {
        downloadEForm();
        showRenderAdvisory();
    }

    // Handle EForm errors
    const error = document.getElementById("error") ? document.getElementById("error").value : "false";
    const errorMessage = document.getElementById("errorMessage") ? document.getElementById("errorMessage").value : "";
    if (error === "true") {
        showError(errorMessage);
    }

		// add listener to the subject element
		if(document.forms[0].elements["subject"]) {
			document.forms[0].elements["subject"].addEventListener("input", moveSubjectReverse);
			document.forms[0].elements["subject"].addEventListener("click", moveSubjectReverse);
		}

	const isSuccessAndAutoclose = document.getElementById("isSuccess_Autoclose") &&
		document.getElementById("isSuccess_Autoclose").value === 'true';
    const warningMessage = document.getElementById("warningMessage") ? document.getElementById("warningMessage").value : "";
    if (warningMessage) {
        showWarningAlert(warningMessage.replaceAll(String.raw`\n`, "\n"), isSuccessAndAutoclose ? remoteClose : undefined);
    } else if (isSuccessAndAutoclose) {
		showSuccessAlert(remoteClose);
	}
	});

window.onerror = function uncaughtExceptionHandler(message, source, lineNumber, colno, error) {
    // return alert('This eForm contains source code errors that will cause a failure of functionality or loss of data.\n\n' +
    // 	'Please go to OSCARGalaxy.org for an updated version of this eForm, or  if a new version is not available, contact info@oscarbc.ca to request a repair.\n\n' +
    // 	'E-forms are a community project managed by OSCAR BC; eForm collections are hosted on OSCAR Galaxy for download and import.\n\n' +
    // 	'Error Message:' + message);
    let eform = {};
    eform.formId = document.getElementById("fid").value;
    eform.error = message;
    let context = document.getElementById("context").value;
    jQuery.post(context + "/eform/logEformError", eform);
}

/**
 * True when this eForm is open without a patient: the eForm manager's preview, which
 * efmshowform_data.jsp renders with demographic "-1" precisely because it cannot be submitted.
 * There is no chart to save into, so Print must not offer or attempt a chart save.
 */
function isAdminPreview() {
    const demographicNo = document.getElementById("demographicNo");
    return demographicNo?.value === "-1";
}

function hideAdminPreviewSaveButton() {
    if (!isAdminPreview()) {
        return;
    }

    const savePdfButton = document.getElementById("remoteSavePdfButton");
    if (savePdfButton) savePdfButton.hidden = true;
    const remoteSubmitButton = document.getElementById("remoteSubmitButton");
    if (remoteSubmitButton) {
        remoteSubmitButton.style.display = "none";
    }
}

function getEForm() {
	let ef = document.forms['saveEForm'];
	if (!ef) {
		ef = [...document.forms].find(f => f.action?.includes('addEForm'));
	}
	return ef;
}

// Guard the actual submission, after template validation has had a chance to cancel it.
// Do not disable the template's submitter: its name/value may be part of the clinical form.
(function () {
    const submittingEForms = new WeakSet();
    const pendingEFormSubmits = new WeakMap();
    function markEFormSubmitting(form, submitting) {
        if (submitting) submittingEForms.add(form);
        else {
            submittingEForms.delete(form);
            pendingEFormSubmits.delete(form);
            HideSpin();
        }
        const button = document.getElementById("remoteSubmitButton");
        if (button) button.disabled = submitting;
    }

    function isGuardedEForm(form) {
        return form instanceof HTMLFormElement && !!form.querySelector('input[name="carlosEformSubmission"]');
    }

    // Only a submission that replaces this page is guarded. One aimed at another window (the
    // OSCAR 19 Rourke form's growth charts post the whole form to target="_blank") leaves this page
    // in place, so no navigation ever releases the guard: marking it locked the form until a reload,
    // and the next chart, the form's own Save Draft and the toolbar's Save did nothing. Repeated
    // saves are still refused by the server's single-use carlosEformSubmission token.
    //
    // The form's target is read as the ATTRIBUTE, through the prototype: a template control named
    // "target" (OSCAR-era forms use the name for a target date or value) replaces the form's target
    // property with that element, which read as some other window's name and dropped the guard. A
    // submitter's formTarget is the button's own property, which no form control can shadow.
    function replacesThisPage(form, submitter) {
        const formTarget = HTMLFormElement.prototype.getAttribute.call(form, "target");
        const target = String((submitter && submitter.formTarget) || formTarget || "").trim();
        const keyword = target.toLowerCase();
        if (target === "" || keyword === "_self" || keyword === "_parent" || keyword === "_top") return true;
        return keyword !== "_blank" && target === window.name;
    }

    const eformNativeSubmit = HTMLFormElement.prototype.submit;
    HTMLFormElement.prototype.submit = function () {
        if (!isGuardedEForm(this) || !replacesThisPage(this, null)) return eformNativeSubmit.apply(this, arguments);
        if (submittingEForms.has(this)) {
            const pending = pendingEFormSubmits.get(this);
            if (!pending) return;
            // A later submit handler can take over with form.submit(). Cancel the native
            // default, then allow that one explicit navigation without reopening the guard.
            pending.preventDefault();
            pendingEFormSubmits.delete(this);
        }
        markEFormSubmitting(this, true);
        try {
            return eformNativeSubmit.apply(this, arguments);
        } catch (error) {
            markEFormSubmitting(this, false);
            throw error;
        }
    };

    window.addEventListener("submit", function (event) {
        const form = event.target;
        if (!isGuardedEForm(form) || !replacesThisPage(form, event.submitter)) return;
        if (submittingEForms.has(form)) {
            event.preventDefault();
            return;
        }
        pendingEFormSubmits.set(form, event);
        markEFormSubmitting(form, true);
        // Browsers can run microtasks between event listeners. Wait for the next task so
        // every later listener has had a chance to cancel or take over the submission.
        setTimeout(function () {
            if (pendingEFormSubmits.get(form) !== event) return;
            pendingEFormSubmits.delete(form);
            if (event.defaultPrevented) markEFormSubmitting(form, false);
        }, 0);
    });

    window.addEventListener("pageshow", function (event) {
        if (event.persisted) {
            const form = getEForm();
            if (form) markEFormSubmitting(form, false);
        }
    });

    // A canceled beforeunload prompt produces navigateerror without a POST. Unlike a
    // timer alone, this also keeps an accepted, slow navigation guarded.
    if (window.navigation && typeof window.navigation.addEventListener === "function") {
        window.navigation.addEventListener("navigateerror", function () {
            const form = getEForm();
            if (form) markEFormSubmitting(form, false);
        });
    } else {
        // Older browsers expose no navigation decision event. Recover from a requested
        // unload prompt on the next task; the server identity still rejects any replay.
        window.addEventListener("beforeunload", function (event) {
            setTimeout(function () {
                // S1874: the compatibility path must recognize older handlers that only set returnValue.
                if (event.defaultPrevented || event.returnValue) { // NOSONAR -- deliberate legacy beforeunload compatibility
                    const form = getEForm();
                    if (form) markEFormSubmitting(form, false);
                }
            }, 0);
        });
    }

    window.__carlosEformSubmissionGuard = {
        isSubmitting: function (form) { return submittingEForms.has(form); }
    };
})();

/*
 * The server adds a hidden newForm=true fallback (data-carlos-newform-fallback) when the
 * template, as rendered, has no control that submits newForm. Its controls can change after load
 * (a checkbox checked, a list-box option selected, a disabled field enabled, the template's own
 * newForm submit button used or disabled by an onsubmit handler), so whether the fallback is
 * needed is decided once, at serialization, against what the browser actually submits:
 *
 * - The fallback itself is never submitted. It is disabled, not removed, so template scripts still
 *   find it by id or name and can read or change its value.
 * - A capture formdata listener, which runs while the entry list is built for every submission
 *   (requestSubmit, a native click, the toolbar's form.submit()) after all submit handlers,
 *   appends the fallback's current value only when the entry list has no newForm at all.
 *
 * Browsers without the formdata event (Safari before 15) keep the fallback enabled and submit it.
 * There the one case that matters is a template's own newForm submit button: it would post its
 * value beside the fallback, and for a button associated with the form from outside it the
 * fallback comes first, so the server would read true. The fallback is therefore set aside for a
 * native submission whose submitter is an enabled newForm submit button (not an image button, which
 * posts newForm.x/newForm.y rather than newForm; see below). The form-level default
 * (data-carlos-newform-default) is supplied there by a temporary input, for native submissions and
 * for direct form.submit() calls (the toolbar's save, printControl.js, template scripts). A template newForm
 * checkbox or list box that starts contributing after load still posts beside the fallback there.
 */
const eformFormDataEventSupported = typeof window.FormDataEvent === "function";

function disableNewFormFallbacks() {
    if (!eformFormDataEventSupported) return;
    document.querySelectorAll("input[data-carlos-newform-fallback]").forEach(input => { input.disabled = true; });
}
// The server places the fallback inside the form, which is parsed before this body-end script.
disableNewFormFallbacks();

/**
 * Without the formdata event: supplies the form's data-carlos-newform-default for one submission
 * when nothing else would submit newForm (the template's control disabled, say), through a
 * temporary hidden input removed on the next tick. {@code submitter} is the submit button, if any.
 */
function supplyLegacyNewFormDefault(form, submitter) {
    if (eformFormDataEventSupported || !form.hasAttribute("data-carlos-newform-default")) {
        return;
    }
    const submitterContributes = submitter && submitter.name === "newForm" && submitter.type !== "image"
        && !submitter.matches(":disabled") && submitter.form === form;
    if (submitterContributes || new FormData(form).getAll("newForm").length > 0) {
        return;
    }
    const input = document.createElement("input");
    input.type = "hidden";
    input.name = "newForm";
    input.value = form.getAttribute("data-carlos-newform-default");
    form.appendChild(input);
    setTimeout(function () { input.remove(); }, 0);
}

if (!eformFormDataEventSupported) {
    // HTMLFormElement.submit() fires no submit event, and the toolbar, printControl.js and template
    // scripts all submit that way; wrap it (in this mode only) so the form default still applies.
    // The helper adds nothing when the submission already carries newForm, so no value doubles.
    const nativeFormSubmit = HTMLFormElement.prototype.submit;
    HTMLFormElement.prototype.submit = function () {
        supplyLegacyNewFormDefault(this, null);
        return nativeFormSubmit.apply(this, arguments);
    };
    // These browsers also lack SubmitEvent.submitter, so the submitter is taken from the click that
    // starts a native submission (implicit Enter submission dispatches that click too).
    let pendingSubmitter = null;
    document.addEventListener("click", function (event) {
        // Not "instanceof Element": an old Prototype.js in the form puts a function of its own there.
        const control = event.target.closest?.("button, input[type=submit], input[type=image]");
        if (!control || (control.type !== "submit" && control.type !== "image")) {
            return;
        }
        pendingSubmitter = control;
        setTimeout(function () { pendingSubmitter = null; }, 0);
    }, true);
    // Bubble phase on document: runs after the template's own submit handlers, which may cancel the
    // submission or disable the button (directly or through its fieldset, hence :disabled). Only an enabled newForm submit button still posts its value,
    // and only then is the fallback set aside -- for this submission alone, so a cancelled or later
    // save still has it. An image button posts newForm.x/newForm.y, never newForm, so it keeps the
    // fallback.
    document.addEventListener("submit", function (event) {
        const form = event.target;
        if (event.defaultPrevented || !(form instanceof HTMLFormElement)) {
            return;
        }
        const submitter = event.submitter || pendingSubmitter;
        supplyLegacyNewFormDefault(form, submitter);
        if (!submitter || submitter.name !== "newForm" || submitter.type === "image"
            || submitter.matches(":disabled") || submitter.form !== form) {
            return;
        }
        const fallbacks = Array.from(form.querySelectorAll("input[data-carlos-newform-fallback]"))
            .filter(function (input) { return !input.disabled; });
        fallbacks.forEach(function (input) { input.disabled = true; });
        setTimeout(function () { fallbacks.forEach(function (input) { input.disabled = false; }); }, 0);
    });
}

document.addEventListener("formdata", function (event) {
    const form = event.target;
    // Only the formdata mode reconciles here; the compatibility path above owns it otherwise.
    if (!eformFormDataEventSupported || !(form instanceof HTMLFormElement) || !event.formData || event.formData.getAll("newForm").length > 0) {
        return;
    }
    const fallback = form.querySelector("input[data-carlos-newform-fallback]");
    if (fallback) {
        event.formData.append("newForm", fallback.value);
    } else if (form.hasAttribute("data-carlos-newform-default")) {
        // The template submits newForm itself (so there is no fallback input) but nothing did this
        // time, e.g. its script disabled the control: keep the server's default.
        event.formData.append("newForm", form.getAttribute("data-carlos-newform-default"));
    }
}, true);

/*
 * Signature and drawing data URIs (#3552). A signature pad keeps the drawn signature as a data URI
 * (data:image/png;base64,... from a canvas, or jSignature's data:image/jsignature;base30,...) in one
 * of the template's own fields. Those names are chosen by whoever wrote the eForm, so the front-door
 * WAF cannot name them, and the value matches the CRS attribute-XSS rules 941130/941170: without help
 * the save is refused with a 403, and excluding those rules for the whole save also stopped them
 * checking every other field.
 *
 * While the browser builds an eForm save, each such value moves into the fixed "carlos-data-uri"
 * argument (the only one the WAF excludes for this), and its field posts
 * "carlos-data-uri:<nonce>:<n>", n being the value's position among the carlos-data-uri values and
 * nonce a random value drawn for this submission and posted as "carlos-data-uri-nonce". The server
 * treats only values bearing that nonce as references, so a field whose own text happens to read
 * "carlos-data-uri:0" is stored as typed. AddEFormController, through EFormDataUriCarrier, puts every
 * value back before the eForm is stored. The page itself never changes: the fields keep their data
 * URIs.
 *
 * Only exactly what EFormDataUriCarrier accepts moves: lower-case PNG, JPEG, GIF or WebP Base64 data
 * URIs whose bytes start with that format's signature, and jSignature base30 strokes. Anything else
 * that looks like a data URI (SVG, text/html, a malformed payload) is posted where it is and stays
 * fully inspected. Keep the two sides identical: a value this sends that the server refuses fails
 * the whole save.
 *
 * Like newForm above, the formdata event covers every submission (requestSubmit, a native click, the
 * toolbar's form.submit()) after all submit handlers. Browsers without it (Safari before 15) get the
 * same request from temporary hidden inputs instead. The event also fires for a template script's
 * own new FormData(form) on the save form; it gets the same rewritten entries, which is what an
 * AJAX post of that form to addEForm needs.
 */
// <eform-data-uri-carrier>
// <eform-field-carrier>
/*
 * What is posted here must not depend on array methods that a form's own script may have replaced.
 * Prototype.js 1.5 and 1.6, which old forms bring along, give Array.from only one argument, make
 * filter, find and some fail on anything that is not an array, and give arrays a toJSON() that
 * returns text. So copy a collection or an iterator with [...items], and see toJson() below.
 */
/** 128 random bits as 32 lower-case hex digits: carrier nonce shape. */
function newEFormCarrierNonce() {
    let nonce = "";
    for (const byte of crypto.getRandomValues(new Uint8Array(16))) {
        nonce += (byte < 16 ? "0" : "") + byte.toString(16);
    }
    return nonce;
}

// A preflight FormData must expose the original values to validation, before either carrier rewrites them.
const eformPreflights = new WeakSet();

function appendEFormSelectEntries(entries, control) {
    const options = control.selectedOptions || control.options || [];
    for (const opt of options) {
        if (opt.selected && !opt.matches(":disabled")) {
            entries.push([control.name, opt.value]);
        }
    }
}

function appendEFormInputEntry(entries, control, submitter) {
    const type = String(control.type || "text").toLowerCase();
    if (type === "checkbox" || type === "radio") {
        if (control.checked) {
            entries.push([control.name, control.value]);
        }
        return;
    }
    if (type === "submit") {
        if (control === submitter) {
            entries.push([control.name, control.value]);
        }
        return;
    }
    if (!/^(?:button|file|image|reset)$/.test(type)) {
        entries.push([control.name, control.value]);
    }
}

/** Appends all successful [name, value] entries contributed by one enabled form control. */
function appendEFormControlEntries(entries, control, submitter) {
    const tag = control.tagName;
    if (tag === "TEXTAREA") {
        entries.push([control.name, control.value]);
    } else if (tag === "SELECT") {
        appendEFormSelectEntries(entries, control);
    } else if (tag === "BUTTON") {
        if (control === submitter) {
            entries.push([control.name, control.value]);
        }
    } else if (tag === "INPUT") {
        appendEFormInputEntry(entries, control, submitter);
    }
}

/** Collects all successful [name, value] entries that an eForm submission will post. */
function collectEFormSubmittableEntries(form, submitter) {
    const entries = [];
    for (const control of form.elements || []) {
        if (control.name && !(typeof control.matches === "function" && control.matches(":disabled"))) {
            appendEFormControlEntries(entries, control, submitter);
        }
    }
    return entries;
}

/** Collects enabled text/non-button controls and their [name, value] pairs from an eForm. */
function collectEFormCarrierControls(form) {
    const controls = [...(form.elements || [])].filter(function (control) {
        const tag = control.tagName;
        return control.name && !control.matches(":disabled")
            && (tag === "TEXTAREA" || (tag === "INPUT"
                && !/^(?:button|checkbox|file|image|radio|reset|submit)$/i.test(control.type)));
    });
    return {
        controls: controls,
        entries: controls.map(function (control) { return [control.name, control.value]; }),
    };
}

/**
 * Builds a client-side eForm field carrier that moves selected values into a fixed WAF-scoped
 * parameter before POSTing to /eform/addEForm and leaves "<referencePrefix><nonce>:<n>" in place.
 */
function createEFormFieldCarrier(options) {
    const PARAMETER = options.parameter;
    const NONCE_PARAMETER = options.nonceParameter;
    const REFERENCE_PREFIX = options.referencePrefix;
    const MAX_VALUES = options.maxValues;
    const shouldCarry = options.shouldCarry;
    const findLimitViolation = options.findLimitViolation;
    const onLimitViolation = options.onLimitViolation;

    /**
     * True when this submission is a same-origin POST to the eForm save route. A submit button's
     * formaction/formmethod override the form's own, so a button that posts elsewhere (or by GET)
     * is never rewritten for a destination that could not restore it. Read through the attributes:
     * a template field named "action" or "method" replaces form.action/form.method.
     */
    function postsToEFormSave(form, submitter) {
        if (!(form instanceof HTMLFormElement)) {
            return false;
        }
        const overrides = function (name) {
            return typeof submitter?.hasAttribute === "function" && submitter.hasAttribute(name);
        };
        const method = overrides("formmethod") ? submitter.getAttribute("formmethod") : form.getAttribute("method");
        if (String(method || "").toLowerCase() !== "post") {
            return false;
        }
        let action;
        try {
            action = new URL((overrides("formaction") ? submitter.getAttribute("formaction")
                : form.getAttribute("action")) || "", document.baseURI);
        } catch (e) {
            return false;
        }
        return action.origin === window.location.origin && /\/eform\/addEForm(?:;[^/]*)?$/.test(action.pathname);
    }

    // The submitter of the submission in progress, per form. A native submission fires submit, then
    // (in the same task, if not cancelled) builds its request; form.submit() fires no submit event
    // and has no submitter. Forgotten on the next task, so a cancelled click never applies to a later
    // form.submit().
    const submitters = new WeakMap();
    function rememberSubmitter(form, submitter) {
        if (!(form instanceof HTMLFormElement)) return;
        submitters.set(form, submitter || null);
        setTimeout(function () {
            if (submitters.get(form) === (submitter || null)) submitters.delete(form);
        }, 0);
    }

    /** Whether the submission of this form that is in progress goes to the save route. */
    function isSavingEForm(form) {
        return postsToEFormSave(form, submitters.get(form));
    }

    function checkEntriesLimit(entries) {
        if (typeof findLimitViolation !== "function") return null;
        const violation = findLimitViolation(entries);
        if (violation && typeof onLimitViolation === "function") {
            onLimitViolation(violation);
        }
        return violation;
    }

    function checkFormLimits(form, submitter) {
        if (typeof findLimitViolation !== "function") return null;
        return checkEntriesLimit(collectEFormSubmittableEntries(form, submitter));
    }

    // Let the browser apply textarea hard wrapping and template formdata listeners while
    // cancellation is still possible. Older FormData constructors ignore a second argument,
    // so include the active button separately.
    function checkSubmissionLimits(form, submitter) {
        if (typeof findLimitViolation !== "function") return null;
        if (typeof FormData !== "function") return checkFormLimits(form, submitter);
        eformPreflights.add(form);
        try {
            const entries = [...new FormData(form).entries()];
            if (submitter && submitter.form === form && submitter.name && !submitter.matches(":disabled")) {
                appendEFormControlEntries(entries, submitter, submitter);
            }
            return checkEntriesLimit(entries);
        } finally {
            eformPreflights.delete(form);
        }
    }

    /**
     * Plans one submission: for [name, value] entries in posting order, returns the replacement value
     * for each carried entry (by entry index), the carried values (an identical value carried once)
     * and the nonce the references bear.
     */
    function plan(entries, nonce) {
        const replacements = new Map();
        const carried = [];
        const positions = new Map();
        entries.forEach(function (entry, i) {
            const name = entry[0];
            const value = entry[1];
            if (!shouldCarry(name, value)) return;
            let position = positions.get(value);
            if (position === undefined) {
                if (carried.length >= MAX_VALUES) return;
                position = carried.length;
                positions.set(value, position);
                carried.push(value);
            }
            replacements.set(i, REFERENCE_PREFIX + nonce + ":" + position);
        });
        return {replacements: replacements, carried: carried, nonce: nonce};
    }

    /** Rewrites a FormData in place, keeping every entry's position. Returns the number carried. */
    function carryFormData(formData) {
        const entries = [...formData.entries()];
        const violation = checkEntriesLimit(entries);
        if (violation) {
            throw new RangeError("eForm carrier limit exceeded: " + violation);
        }
        if (formData.getAll(PARAMETER).length > 0) return 0;
        const result = plan(entries, newEFormCarrierNonce());
        if (result.carried.length === 0) return 0;
        new Set(entries.map(function (entry) { return entry[0]; })).forEach(function (name) {
            formData.delete(name);
        });
        entries.forEach(function (entry, i) {
            formData.append(entry[0], result.replacements.has(i) ? result.replacements.get(i) : entry[1]);
        });
        result.carried.forEach(function (value) { formData.append(PARAMETER, value); });
        formData.append(NONCE_PARAMETER, result.nonce);
        return result.carried.length;
    }

    /**
     * Without the formdata event: disables each carried control for this one submission and posts its
     * reference and the carried values from temporary hidden inputs, all undone on the next task (the
     * browser has built the request by then). A cancelled submission is undone the same way.
     */
    function carryControls(form, submitter) {
        if (checkFormLimits(form, submitter || null)) return -1;
        if (form.querySelector('input[name="' + PARAMETER + '"]:not(:disabled)')) return 0;
        const collected = collectEFormCarrierControls(form);
        const controls = collected.controls;
        const result = plan(collected.entries, newEFormCarrierNonce());
        if (result.carried.length === 0) return 0;
        const added = [];
        function addHidden(name, value, after) {
            const input = document.createElement("input");
            input.type = "hidden";
            input.name = name;
            input.value = value;
            if (after) {
                // Directly after the control it stands in for, so a repeated name keeps its value
                // order (the server stores a name's first value), and in the same form.
                if (after.hasAttribute("form")) input.setAttribute("form", after.getAttribute("form"));
                after.after(input);
            } else {
                form.appendChild(input);
            }
            added.push(input);
        }
        const disabled = [];
        result.replacements.forEach(function (reference, i) {
            const control = controls[i];
            control.disabled = true;
            disabled.push(control);
            addHidden(control.name, reference, control);
        });
        result.carried.forEach(function (value) { addHidden(PARAMETER, value); });
        addHidden(NONCE_PARAMETER, result.nonce);
        setTimeout(function () {
            added.forEach(function (input) { input.remove(); });
            disabled.forEach(function (control) { control.disabled = false; });
        }, 0);
        return result.carried.length;
    }

    const nativeSubmit = HTMLFormElement.prototype.submit;
    if (eformFormDataEventSupported) {
        document.addEventListener("submit", function (event) {
            rememberSubmitter(event.target, event.submitter);
        }, true);
        if (typeof findLimitViolation === "function") {
            document.addEventListener("submit", function (event) {
                const submitter = event.submitter || submitters.get(event.target) || null;
                if (!event.defaultPrevented
                        && postsToEFormSave(event.target, submitter)
                        && checkSubmissionLimits(event.target, submitter)) {
                    event.preventDefault();
                }
            });
        }
        // form.submit() never uses a submitter's overrides, even when a submit handler calls it
        // while the clicked button's submission is still being dispatched.
        HTMLFormElement.prototype.submit = function () {
            submitters.delete(this);
            if (postsToEFormSave(this, null) && checkSubmissionLimits(this, null)) {
                return undefined;
            }
            return nativeSubmit.apply(this, arguments);
        };
        document.addEventListener("formdata", function (event) {
            if (event.formData && !eformPreflights.has(event.target) && isSavingEForm(event.target)) {
                carryFormData(event.formData);
            }
        }, true);
    } else {
        HTMLFormElement.prototype.submit = function () {
            if (postsToEFormSave(this, null) && carryControls(this, null) < 0) {
                return undefined;
            }
            return nativeSubmit.apply(this, arguments);
        };
        // These browsers lack SubmitEvent.submitter too: take it from the click that starts a native
        // submission (implicit Enter submission dispatches that click as well).
        let clicked = null;
        document.addEventListener("click", function (event) {
            const control = event.target.closest?.("button, input[type=submit], input[type=image]");
            if (!control || (control.type !== "submit" && control.type !== "image")) return;
            clicked = control;
            setTimeout(function () { clicked = null; }, 0);
        }, true);
        // Bubble phase on document, after the template's own submit handlers have written the pads.
        document.addEventListener("submit", function (event) {
            const submitter = event.submitter || (clicked?.form === event.target ? clicked : null);
            rememberSubmitter(event.target, submitter);
            if (!event.defaultPrevented && postsToEFormSave(event.target, submitter)
                    && carryControls(event.target, submitter) < 0) {
                event.preventDefault();
            }
        });
    }

    return {plan: plan, carryFormData: carryFormData, carryControls: carryControls,
        checkFormLimits: checkFormLimits, postsToEFormSave: postsToEFormSave, isSavingEForm: isSavingEForm};
}
// </eform-field-carrier>
const eformDataUriCarrier = (function () {
    const PARAMETER = "carlos-data-uri";
    const NONCE_PARAMETER = "carlos-data-uri-nonce";
    const REFERENCE_PREFIX = "carlos-data-uri:";
    // EFormDataUriCarrier.MAX_VALUES and MAX_BASE64_CHARS (at most 5 MiB decoded).
    const MAX_VALUES = 256;
    const MAX_PAYLOAD_CHARS = 6990504;
    const RASTER = /^data:image\/(png|jpeg|gif|webp);base64,([A-Za-z0-9+/]+={0,2})$/;
    const JSIGNATURE = /^data:image\/jsignature;base30,(\w*)$/;
    const FILE_SIGNATURES = {
        png: [[0, [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]]],
        jpeg: [[0, [0xFF, 0xD8, 0xFF]]],
        gif: [[0, [0x47, 0x49, 0x46, 0x38]]],
        webp: [[0, [0x52, 0x49, 0x46, 0x46]], [8, [0x57, 0x45, 0x42, 0x50]]],
    };

    function startsLikeFormat(format, payload) {
        let head;
        try {
            // 16 Base64 characters are the first 12 bytes, enough for every signature above.
            head = atob(payload.slice(0, 16));
        } catch (e) {
            return false;
        }
        return FILE_SIGNATURES[format].every(function (part) {
            const offset = part[0];
            return part[1].every(function (byte, i) { return head.codePointAt(offset + i) === byte; });
        });
    }

    /** True when EFormDataUriCarrier will accept {@code value} as a carried image. */
    function isCarriable(value) {
        if (typeof value !== "string" || value.lastIndexOf("data:image/", 0) !== 0) {
            return false;
        }
        const raster = RASTER.exec(value);
        if (raster) {
            const payload = raster[2];
            return payload.length <= MAX_PAYLOAD_CHARS && payload.length % 4 === 0
                && startsLikeFormat(raster[1], payload);
        }
        const strokes = JSIGNATURE.exec(value);
        return !!strokes && strokes[1].length <= MAX_PAYLOAD_CHARS;
    }

    const carrier = createEFormFieldCarrier({
        parameter: PARAMETER,
        nonceParameter: NONCE_PARAMETER,
        referencePrefix: REFERENCE_PREFIX,
        maxValues: MAX_VALUES,
        shouldCarry: function (name, value) { return name !== PARAMETER && isCarriable(value); },
    });

    return {isCarriable: isCarriable, plan: carrier.plan, carryFormData: carrier.carryFormData,
        carryControls: carrier.carryControls, postsToEFormSave: carrier.postsToEFormSave};
})();
// </eform-data-uri-carrier>

/*
 * Clinical prose in author-named eForm fields (#7058). Author-defined field names cannot be listed
 * in ModSecurity rules, so ordinary clinical wording ("day 3 post op", "; find attached", "head CT",
 * "<?>", pasted internal IP links) in a clinic's own eForm fields triggers CRS PL1 rules and 403s
 * the save. Using the same carrier pattern as eformDataUriCarrier above, this moves non-structural
 * prose values into the fixed "carlos-eform-prose" argument (covered by rule 1168 for the six
 * clinical-prose families only; attack-xss stays enabled) and leaves "carlos-eform-prose:<nonce>:<n>"
 * in place for AddEFormController to restore through EFormProseCarrier.
 */
// <eform-prose-carrier>
const eformProseCarrier = (function () {
    const PARAMETER = "carlos-eform-prose";
    const NONCE_PARAMETER = "carlos-eform-prose-nonce";
    const REFERENCE_PREFIX = "carlos-eform-prose:";
    // Keep aligned with EFormProseCarrier.MAX_VALUES and MAX_VALUE_CHARS.
    const MAX_VALUES = 512;
    const MAX_VALUE_CHARS = 256 * 1024;
    const DATA_URI_REFERENCE_PREFIX = "carlos-data-uri:";
    const SAFE_NUMERIC_OR_DATE = /^[0-9./:\-+, ]+$/;
    const SAFE_SIMPLE_TOKEN = /^[A-Za-z0-9_-]{1,32}$/;
    const RESERVED = new Set([
        "efmfid",
        "efmdemographic_no",
        "efmprovider_no",
        "eform_link",
        "parentajaxid",
        "newform",
        "subject",
        "letter",
        "faxeform",
        "print",
        "skipsave",
        "saveasedoc",
        "saveanddownloadeform",
        "emaileform",
        "docno",
        "labno",
        "formno",
        "eformno",
        "hrmno",
        "recipient",
        "recipientfaxnumber",
        "letterheadfax",
        "csrf-token",
        "carloseformsubmission",
        "carlos-image-link",
        "carlos-data-uri",
        "carlos-data-uri-nonce",
        "carlos-choice-state",
        PARAMETER,
        NONCE_PARAMETER,
    ]);

    function isReservedName(name) {
        return typeof name !== "string" || name.length === 0 || RESERVED.has(name.toLowerCase());
    }

    function isProseCandidate(name, value) {
        if (isReservedName(name) || typeof value !== "string" || value.length === 0) {
            return false;
        }
        if (value.lastIndexOf(DATA_URI_REFERENCE_PREFIX, 0) === 0 || value.lastIndexOf("data:image/", 0) === 0) {
            return false;
        }
        return !(SAFE_NUMERIC_OR_DATE.test(value) || SAFE_SIMPLE_TOKEN.test(value));
    }

    /** True when this author-named field value should travel via carlos-eform-prose. */
    function isCarriable(name, value) {
        return isProseCandidate(name, value) && value.length <= MAX_VALUE_CHARS;
    }

    /** Returns a limit violation code when entries exceed prose carrier bounds, or null when within limits. */
    function findLimitViolation(entries) {
        const distinct = new Set();
        for (const entry of entries) {
            const name = entry[0];
            const value = entry[1];
            if (!isProseCandidate(name, value)) {
                continue;
            }
            // Native encoders expand lone line breaks to CRLF after the formdata event.
            if (value.length > MAX_VALUE_CHARS || (value.length > MAX_VALUE_CHARS / 2
                    && value.replace(/\r\n|[\r\n]/g, "\r\n").length > MAX_VALUE_CHARS)) {
                return "value-too-large";
            }
            distinct.add(value);
            if (distinct.size > MAX_VALUES) {
                return "too-many-values";
            }
        }
        return null;
    }

    function reportLimitViolation(violation) {
        if (typeof clearWorkflowFlags === "function") {
            clearWorkflowFlags();
        }
        if (typeof HideSpin === "function") {
            HideSpin();
        }
        const message = violation === "value-too-large"
            ? "This eForm cannot be saved because a text field exceeds the 256 KB limit. Shorten the text and try again."
            : "This eForm cannot be saved because more than 512 distinct text fields were entered. Reduce the number of filled fields and try again.";
        if (typeof alert === "function") {
            alert(message);
        }
    }

    const carrier = createEFormFieldCarrier({
        parameter: PARAMETER,
        nonceParameter: NONCE_PARAMETER,
        referencePrefix: REFERENCE_PREFIX,
        maxValues: MAX_VALUES,
        shouldCarry: isCarriable,
        findLimitViolation: findLimitViolation,
        onLimitViolation: reportLimitViolation,
    });

    return {isCarriable: isCarriable, isReservedName: isReservedName, findLimitViolation: findLimitViolation,
        checkFormLimits: carrier.checkFormLimits, plan: carrier.plan, carryFormData: carrier.carryFormData,
        carryControls: carrier.carryControls, postsToEFormSave: carrier.postsToEFormSave,
        isSavingEForm: carrier.isSavingEForm};
})();
// </eform-prose-carrier>

/*
 * What the checkboxes and multiple selects show. A browser posts only what is ticked or chosen, which
 * leaves the server guessing twice:
 *
 * - An unticked box posts nothing, exactly like one the template's script disabled or removed. The
 *   stored form is built from the template, so a box that starts ticked would come back ticked.
 * - Boxes that share a name and have no value of their own all post "on", whichever one is ticked.
 *
 * Each save therefore also posts one "carlos-choice-state" argument, read by EFormChoiceState:
 * {"boxes": {name: state}, "emptyLists": [name]}. A state has one character for each box of the name in
 * page order: "1" ticked, "0" unticked, "-" disabled, which the server leaves as the template has it.
 * "emptyLists" names the multiple selects that are enabled and have nothing chosen. A lone box that is
 * ticked or disabled is left out: what the form posts already says so.
 *
 * It is one argument, not one per box, because the WAF limits how many a request may have, and it is
 * base64url text because it repeats field names the template's author chose, which the WAF would scan.
 */
// <eform-choice-state>
const eformChoiceState = (function () {
    const PARAMETER = "carlos-choice-state";

    function boxState(box) {
        if (box.matches(":disabled")) return "-";
        return box.checked ? "1" : "0";
    }

    function isEmptyList(select) {
        return !select.matches(":disabled") && ![...select.options].some(function (option) {
            return option.selected && !option.matches(":disabled");
        });
    }

    /** The state to post, or null when the form's own entries say everything. */
    function describe(form) {
        const controlsByName = new Map();
        for (const control of form.elements || []) {
            if (!control.name) continue;
            if (!controlsByName.has(control.name)) controlsByName.set(control.name, []);
            controlsByName.get(control.name).push(control);
        }
        const boxes = Object.create(null); // a field may be named "constructor" or "__proto__"
        const emptyLists = [];
        controlsByName.forEach(function (controls, name) {
            const state = controls.filter(function (control) { return control.type === "checkbox"; }).map(boxState).join("");
            if (state === "0" || (state && controls.length > 1)) {
                boxes[name] = state;
            }
            const lists = controls.filter(function (control) { return control.type === "select-multiple"; });
            if (lists.length > 0 && lists.every(isEmptyList)) {
                emptyLists.push(name);
            }
        });
        return Object.keys(boxes).length + emptyLists.length > 0 ? {boxes: boxes, emptyLists: emptyLists} : null;
    }

    /** The text of JSON.stringify(state), written so that a form's own toJSON() for arrays has no part in it. */
    function toJson(state) {
        const boxes = Object.keys(state.boxes).map(function (name) {
            return JSON.stringify(name) + ":" + JSON.stringify(state.boxes[name]);
        });
        const emptyLists = state.emptyLists.map(function (name) { return JSON.stringify(name); });
        return '{"boxes":{' + boxes.join(",") + '},"emptyLists":[' + emptyLists.join(",") + "]}";
    }

    /** JSON as base64url text without padding: letters, digits, "-" and "_" only. */
    function encode(state) {
        let bytes = "";
        new TextEncoder().encode(toJson(state)).forEach(function (byte) { bytes += String.fromCodePoint(byte); });
        return btoa(bytes).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
    }

    /** Reports through a hidden input that is gone on the next task, for a save that fires no formdata event. */
    function addTemporaryInput(form) {
        const state = describe(form);
        if (!state) return;
        const earlier = form.querySelector('input[name="' + PARAMETER + '"]');
        if (earlier) earlier.remove(); // the server takes one report
        const input = document.createElement("input");
        input.type = "hidden";
        input.name = PARAMETER;
        input.value = encode(state);
        form.appendChild(input);
        setTimeout(function () { input.remove(); }, 0);
    }

    if (eformFormDataEventSupported) {
        document.addEventListener("formdata", function (event) {
            if (!event.formData || eformPreflights.has(event.target) || !eformProseCarrier.isSavingEForm(event.target)) return;
            const state = describe(event.target);
            if (state) event.formData.set(PARAMETER, encode(state));
        }, true);
    } else {
        const nativeSubmit = HTMLFormElement.prototype.submit;
        HTMLFormElement.prototype.submit = function () {
            if (eformProseCarrier.postsToEFormSave(this, null)) addTemporaryInput(this);
            return nativeSubmit.apply(this, arguments);
        };
        document.addEventListener("submit", function (event) {
            if (!event.defaultPrevented && eformProseCarrier.isSavingEForm(event.target)) addTemporaryInput(event.target);
        });
    }

    return {describe: describe, encode: encode, addTemporaryInput: addTemporaryInput};
})();
// </eform-choice-state>

function submitEForm() {
	const ef = getEForm();
	if (!ef) {
		// Nothing will be submitted. This happens when a template's own script points the form
		// elsewhere, as the Rourke form's growth chart buttons do until its Save Draft or Sign & Save
		// puts the form back. The abandoned action's flag must go, or the form's own Save Draft
		// would carry it into the download, fax or email workflow; and the locked spinner Download
		// and Fax raise must come down, or it covers the form until a reload loses what was entered.
		clearWorkflowFlags();
		HideSpin();
		showErrorAlert();
		return false;
	}
	if (typeof eformProseCarrier !== "undefined"
			&& eformProseCarrier.postsToEFormSave(ef, null)
			&& eformProseCarrier.checkFormLimits(ef, null)) {
		return false;
	}
	ef.submit();
	return true;
}

let editorLoadingBlockCount = 0;

/**
 * True when the Rich Text Letter editor is still initializing: its template dropdown still shows the
 * legacy " loading... " placeholder. Saving now would serialize the half-built editor and persist a
 * broken snapshot that renders as an empty "loading" page forever, so every save/download/fax/email
 * entry point checks this BEFORE showing a (locked) spinner or appending action inputs — otherwise
 * an abort would leave an undismissable overlay and stale hidden inputs behind. After a few
 * consecutive blocks the editor is probably broken (a failed template fetch never leaves the
 * placeholder), so escalate the message and post a marker to the server rather than telling the
 * clinician to "wait" forever. The (visible) alert is raised here so callers stay simple.
 */
function editorStillLoading() {
    if (typeof window.cancelPendingFaxSubmission === 'function') { window.cancelPendingFaxSubmission(); }
    // Measurement loads must settle before any save/download/fax workflow flags or spinner.
    if (typeof window.measurementHistoryStillLoading === 'function' && window.measurementHistoryStillLoading()) {
        if (typeof window.cancelLetterOutput === 'function') { window.cancelLetterOutput(); }
        window.needToConfirm = true;
        alert('Measurements are still loading. Please wait before saving or printing this letter.');
        return true;
    }
	// Scoped to the editor's OWN template dropdown (#template, created by editControl2.js and
	// repopulated when efmformrtl_templates returns). The previous query was every `select option`
	// in the document, and the "loading..." literal appears nowhere in CARLOS-shipped code — it can
	// only come from a stored eForm's markup. So any third-party form that happened to ship an
	// option with that exact text blocked Save, Download, Fax, Email and Add-to-Documents outright,
	// with no timeout, and the escalation below told the clinician to reopen the letter, which
	// reproduced it.
	const templateSelect = document.getElementById('template');
	const stillLoading = templateSelect !== null
		&& Array.from(templateSelect.options)
			.some((option) => option.textContent.trim() === 'loading...');
	if (!stillLoading) {
		editorLoadingBlockCount = 0;
		return false;
	}
	editorLoadingBlockCount += 1;
	if (editorLoadingBlockCount >= 3) {
		try {
			const contextEl = document.getElementById('context');
			const fidEl = document.getElementById('fid');
			if (contextEl && fidEl) {
				jQuery.post(contextEl.value + '/eform/logEformError',
					{ formId: fidEl.value, error: 'RTL editor never left loading state; save blocked' });
			}
		} catch (e) {
			// best-effort telemetry only; never let it block the guard
		}
		// After three blocks the editor is not going to finish (a failed template fetch never
		// leaves the placeholder), so the choice is the clinician's: refusing forever loses whatever
		// they have typed, which is its own kind of data loss. The risk is named rather than implied.
		return !confirm('The letter editor did not finish loading. Saving now may store an incomplete '
			+ 'letter that reopens as a blank "loading" page.\n\nClick OK to save anyway, or Cancel to '
			+ 'close and reopen the letter.');
	}
	alert('The letter editor is still loading. Please wait a moment and try again.');
	return true;
}

/**
 * True when the eForm declares HTML5 constraints that are not satisfied, in which case the save
 * cannot proceed and the reason has been shown to the user.
 *
 * <p>Why this guard has to exist: {@link remoteSave} submits through the eForm's own
 * {@code <input type="submit" name="SubmitButton">} when the form declares one, and clicking a
 * native submit button runs constraint validation. A form with an unsatisfied {@code required}
 * field therefore never posts — but the click throws nothing, so remoteSave used to report success
 * and the composite callers carried on. Since remoteDownload/remoteFax/remoteEmail/saveAsEdoc show
 * a LOCKED spinner and set their workflow flag BEFORE saving, the result was an undismissable
 * overlay over a form that was never saved: the same hazard the editorStillLoading() guard above
 * already defends against. Observed on a real clinic form whose Past Medical History field is
 * marked required.</p>
 *
 * <p>The check is deliberately applied to every save path, not only the native-button one. The
 * other paths reach the server through HTMLFormElement.submit(), which bypasses constraint
 * validation entirely — so before this, whether a form author's {@code required} was enforced at
 * all depended on the incidental detail of whether their form declared a submit button. Two
 * different validation semantics for the same action is the underlying defect; this makes the
 * stricter, author-intended one uniform.</p>
 *
 * <p>Cleanup here (unlike the editorStillLoading guard) must also clear the workflow flags: those
 * callers check editorStillLoading BEFORE setting their flag, but the form's validity cannot be
 * known until the save is actually attempted, so by this point the flag is already on the form and
 * a later plain Save would otherwise ride it into a download/fax/email.</p>
 */
function eFormValidationBlocked() {
	// Input types the readonly attribute applies to (HTML spec); it is ignored on all others.
	// Function-scoped on purpose: this is a classic script sharing the global lexical scope with
	// eForm template scripts, so a top-level const could collide with a template's own name.
	const READONLY_INPUT_TYPES = ["text", "search", "url", "tel", "email", "password", "date", "month",
		"week", "time", "datetime-local", "number"];
	// Input types whose required constraint means "has text", the only constraint a text field can
	// mirror. required is ignored on hidden, range, color and the button types; on checkbox, radio
	// and file it means checked, selected or attached, which subject text cannot express, and
	// moveSubjectReverse() has hidden that control so the clinician could no longer satisfy it.
	const MIRRORED_REQUIRED_INPUT_TYPES = READONLY_INPUT_TYPES;
	const ef = getEForm();
	// moveSubjectReverse() turns the template's subject input into type="hidden", which the browser
	// excludes from constraint validation, and the toolbar's own subject lives in a separate form
	// that is never submitted. Enforce the template's required subject on the field the clinician
	// actually edits, so hiding the original does not silently drop the author's constraint.
	const templateSubject = ef && ef.elements ? ef.elements["subject"] : null;
	const toolbarSubject = document.getElementById("remote_eform_subject");
	// A disabled template subject (directly or through a disabled fieldset) is barred from
	// native constraint validation, so its requirement must not carry over either.
	// A readonly textarea, or a readonly input of a type readonly applies to, is barred as well.
	// moveSubjectReverse() has since made the input type="hidden", so read the template's own type
	// it recorded. (:read-only is broader than the attribute, so check the property.)
	// The template's own input type: recorded by moveSubjectReverse() before it hid the input,
	// otherwise the browser's normalized type (an unknown type such as "textbox" reads as "text").
	const templateSubjectType = templateSubject && templateSubject.tagName === "INPUT"
		? (templateSubject.dataset.carlosOriginalType || templateSubject.type) : null;
	const templateSubjectReadOnly = !!templateSubject && templateSubject.readOnly === true
		&& (templateSubject.tagName === "TEXTAREA" || (templateSubject.tagName === "INPUT"
			&& READONLY_INPUT_TYPES.includes(templateSubjectType)));
	// Only a text-like requirement (a text-like input, textarea or select) transfers to the toolbar's
	// text field; see MIRRORED_REQUIRED_INPUT_TYPES for why the others do not.
	const templateSubjectRequirementApplies = !!templateSubject
		&& (templateSubject.tagName !== "INPUT" || MIRRORED_REQUIRED_INPUT_TYPES.includes(templateSubjectType));
	const templateSubjectDisabled = !!templateSubject && ((typeof templateSubject.matches === "function"
		&& templateSubject.matches(":disabled")) || templateSubjectReadOnly);
	// The only custom error on the toolbar field is the select check below, and it is recomputed from
	// the current value on every save. Clear it first: a template script can correct the subject and
	// fire input, and moveSubjectReverse() then copies the value over without the toolbar's own input
	// event, so a stale error would otherwise keep blocking a now-valid subject.
	if (toolbarSubject && typeof toolbarSubject.setCustomValidity === "function") {
		toolbarSubject.setCustomValidity("");
	}
	if (templateSubject && templateSubject.required === true && templateSubjectRequirementApplies
			&& !templateSubjectDisabled && toolbarSubject
			&& typeof toolbarSubject.checkValidity === "function") {
		toolbarSubject.required = true;
		if (!toolbarSubject.checkValidity()) {
			reopenHiddenToolbar();
			toolbarSubject.reportValidity();
			HideSpin();
			clearWorkflowFlags();
			return true;
		}
	}
	// A textarea or select template subject is only hidden (moveSubjectReverse() can make only an
	// input type="hidden"), so it still takes part in the full-form validation below, while
	// moveSubject() copies the toolbar's value into it only after this check. Mirror it first, or a
	// required subject that started empty blocks every save on a control the clinician cannot see.
	if (templateSubject && toolbarSubject
			&& (templateSubject.tagName === "TEXTAREA" || templateSubject.tagName === "SELECT")) {
		const subjectValue = toolbarSubject.value;
		templateSubject.value = subjectValue;
		// A select takes only one of its options; any other toolbar text leaves it unselected, which
		// would save an empty subject even when the select is optional. Report it on the toolbar
		// field (the select itself is hidden), with the select's own message when it has one. A
		// disabled select (directly or through a fieldset) is neither validated nor submitted, so it
		// keeps its existing save behaviour.
		if (templateSubject.tagName === "SELECT" && typeof toolbarSubject.setCustomValidity === "function"
				&& !(typeof templateSubject.matches === "function" && templateSubject.matches(":disabled"))
				&& (templateSubject.value !== subjectValue
					// A disabled option (or one in a disabled optgroup) can be selected by value but is
					// never submitted, so a non-empty subject that lands on one would also be lost.
					|| (subjectValue !== "" && templateSubject.selectedIndex >= 0
						&& templateSubject.options[templateSubject.selectedIndex].matches(":disabled"))
					|| (typeof templateSubject.checkValidity === "function" && !templateSubject.checkValidity()))) {
			toolbarSubject.setCustomValidity(templateSubject.validationMessage || subjectNotAnOptionMessage());
			toolbarSubject.addEventListener("input", function () { toolbarSubject.setCustomValidity(""); },
				{ once: true });
			reopenHiddenToolbar();
			toolbarSubject.reportValidity();
			HideSpin();
			clearWorkflowFlags();
			return true;
		}
	}
	// No resolvable form, or a browser/form without the constraint API: nothing can be asserted, so
	// never block on it — the pre-existing submit paths stay exactly as they were.
	if (!ef || typeof ef.checkValidity !== "function" || ef.checkValidity()) {
		return false;
	}
	// reportValidity focuses the offending control and shows the browser's own message, which names
	// the field. Do not substitute a generic alert: the clinician needs to know WHICH field. A
	// browser shows nothing at a field that is not displayed, so that one is named in a message.
	const hiddenField = hiddenInvalidField(ef);
	if (typeof ef.reportValidity === "function") {
		ef.reportValidity();
	}
	HideSpin();
	clearWorkflowFlags();
	if (hiddenField) {
		alert(invalidFieldHiddenMessage(hiddenField));
	}
	return true;
}

/**
 * The invalid field to name when none of the form's invalid fields is displayed, else null. A closed
 * section (details) that holds the field is opened first; the browser can then show its message there.
 */
function hiddenInvalidField(form) {
	const isDisplayed = field => typeof field.checkVisibility === "function"
		? field.checkVisibility({ visibilityProperty: true, checkVisibilityCSS: true })
		: field.getClientRects().length > 0;
	let first = null;
	// Read through the prototype: a form can have a field named "elements". Loop without array
	// methods: a form's own old Prototype.js replaces them.
	for (const field of Reflect.get(HTMLFormElement.prototype, "elements", form)) {
		if (!field.willValidate || field.validity.valid) continue;
		if (isDisplayed(field)) return null;
		first = first || field;
	}
	if (!first) return null;
	for (let section = first.closest("details"); section; section = section.parentElement.closest("details")) {
		section.open = true;
	}
	return isDisplayed(first) ? null : first;
}

/**
 * Localized text for an invalid field that is not displayed, rendered by the server like
 * subjectNotAnOptionMessage(): {0} is what the form calls the field, {1} the browser's own reason.
 */
function invalidFieldHiddenMessage(field) {
	let label = "";
	if (field.labels && field.labels[0]) {
		// A label can wrap its field; the choices of a list are not part of its name.
		const copy = field.labels[0].cloneNode(true);
		copy.querySelectorAll("input, select, textarea, button").forEach(control => control.remove());
		label = copy.textContent;
	}
	const names = [field.getAttribute("aria-label"), label, field.title, field.name, field.id, field.type];
	let name = "";
	for (let i = 0; i < names.length && !name; i++) {
		name = (names[i] || "").replace(/\s+/g, " ").trim();
	}
	const toolbar = document.getElementById("eform_floating_toolbar");
	const message = (toolbar && toolbar.getAttribute("data-invalid-field-hidden"))
		|| 'This eForm cannot be saved yet. The field "{0}" is not shown on the page and must be corrected first: {1}';
	return message.replace(/\{([01])\}/g, (match, index) => index === "0" ? name : field.validationMessage);
}

// The toolbar fax field can live outside the eForm it will be copied into.
function checkEFormPhoneInputs() {
    if (!window.carlosPhoneInput) return true;
    const form = getEForm();
    const fax = document.getElementById('remoteFaxNumber');
    for (const scope of [form, fax]) {
        if (!scope || window.carlosPhoneInput.check(scope)) continue;
        if (scope === fax) reopenHiddenToolbar();
        const invalid = scope.querySelector?.('[aria-invalid="true"]') || scope;
        const section = invalid.closest?.('details');
        if (section) section.open = true;
        invalid.focus?.();
        return false;
    }
    return true;
}

/** A form's own save button works while the toolbar is hidden; a field to correct in it must be seen. */
function reopenHiddenToolbar() {
	const nav = document.getElementById("eform_floating_toolbar_nav");
	if (nav && nav.style.display === "none") {
		openToolbar();
	}
}

	/**
	 * Triggers the eForm save/submit function
	 */
function remoteSave() {
    if (window.__carlosEformSubmissionGuard.isSubmitting(getEForm())) return false;
    if (!checkEFormPhoneInputs()) {
        HideSpin();
        clearWorkflowFlags();
        return false;
    }

	try {
		// Last line of defense for direct callers (the plain Save button): composite callers
		// (remoteDownload/remoteFax/remoteEmail) check editorStillLoading() BEFORE their own
		// spinner/input mutations, so by the time they reach here the check is already clear. Hide any
		// spinner a caller may have shown and abort with the function's boolean contract.
		if (editorStillLoading()) {
			HideSpin();
			return false;
		}

		// A legacy string timer that never ran can leave fields unpopulated. That is ADVISORY, not a
		// hard stop: the server render delivers the document with its own advisory banner rather than
		// withholding it, so blocking here would trap the clinician on the client for a document the
		// server would have produced. Surface the shim's warning banner and proceed. The shim's own
		// capture-phase submit listener never fires for these paths, which submit via
		// HTMLFormElement.submit() (no submit event), so consult it directly for the notice.
		const timerCompat = window.__carlosEformTimerCompat;
		if (timerCompat && typeof timerCompat.warnBeforeSubmission === "function") {
			timerCompat.warnBeforeSubmission();
		}

		// Must run before appendImageInputs()/moveSubject() below mutate the form, and before the
		// submit-bound spinner is armed: an abort after those leaves the toolbar's inputs on a form
		// the user is still editing.
		if (eFormValidationBlocked()) {
			return false;
		}
		const proseForm = getEForm();
		if (proseForm && typeof eformProseCarrier !== "undefined"
				&& eformProseCarrier.postsToEFormSave(proseForm, null)
				&& eformProseCarrier.checkFormLimits(proseForm, null)) {
			return false;
		}

		// bind the spinner to the form submit event.
		jQuery('form').on('submit', function(e) {
			ShowSpin(true);
		});

		appendImageInputs();

		moveSubject();

		if (typeof saveRTL === "function") {
			window["saveRTL"]();
			document.RichTextLetter.submit();
			return true;
		}

		const submitButton = document.getElementsByName("SubmitButton")[0];
		if (submitButton) {
			try {
				submitButton.click();
				return true;
			} catch (error) {
				showErrorAlert();
			}
		}

		if(typeof releaseDirtyFlag === "function")
		{
			window["releaseDirtyFlag"]();
		}

		if (typeof submission === "function") {
			try {
				window["submission"]();
				return submitEForm();
			} catch (e) {
				showErrorAlert();
			}
		}

		try {
			return submitEForm();
		} catch (e) {
			showErrorAlert();
		}

		HideSpin();
	} catch (e) {
		showErrorAlert();
	}

	return false;
}

/**
 * The element jQuery UI dialogs opened from the toolbar are appended to: a box-less container at the
 * end of <body> carrying carlos-eform-ui, the scope of the page's Bootstrap copy (#3944). The
 * attachment picker shows and hides its rows with Bootstrap's .d-none, so it needs the scope; and
 * putting the scope above the dialog, where <body> used to be, keeps the dialog's jQuery UI font and
 * colours instead of restyling its content element as if it were the page body.
 */
function eformDialogHost() {
    let host = document.getElementById("carlosEformDialogHost");
    if (!host) {
        host = document.createElement("div");
        host.id = "carlosEformDialogHost";
        host.className = "carlos-eform-ui carlos-eform-dialog-host";
        document.body.appendChild(host);
    }
    return host;
}

/**
 * The jQuery the toolbar's attachment dialog runs on: the copy CARLOS loaded with jQuery UI, kept by
 * eform_page_jquery.js before the form's own scripts ran. A form that loads its own jQuery (the
 * OSCAR 19 Rourke Baby Record, FIB-4, the Rich Text Letter) replaces window.jQuery with a copy that
 * has no .dialog(). Falls back to window.jQuery on a page that did not load that script.
 */
function eformToolbarJQuery() {
    return window.__carlosEformJQuery || window.jQuery;
}

/**
 * Triggers the eForm attach function
 */
eformToolbarJQuery()(document).on('click', '*[data-poload]', function () {
    const jq = eformToolbarJQuery();
    if (typeof jq.fn.dialog !== "function") {
        // No jQuery UI on this page. Say so here: failing inside .dialog() would leave the toolbar
        // disabled by the picker's load callback, with no dialog to close and re-enable it.
        showError("The attachment picker could not be opened on this form. Save your work and reload the page.");
        return;
    }
    const demographicNo = document.getElementById("demographicNo").value;
    const fdid = document.getElementById("fdid").value;
    const context = document.getElementById("context").value;
    let trigger = jq(this);
    trigger.data('poload', context + '/chooseEFormAttachments?demographicNo=' + demographicNo + '&fdid=' + fdid);
    trigger.off('click');
    let title = trigger.attr("title");
    let pickerLoaded = false;
    jq("#attachDocumentDisplay").load(trigger.data('poload'), function (response, status, xhr) {
        if (status === "success" && jq('#attachDocumentsForm').length) {
            pickerLoaded = true;
            // Disable the floating toolbar when the attachment window opens
            const eformFloatingToolbar = document.getElementById("eform_floating_toolbar");
            eformFloatingToolbar.classList.add("disabled-toolbar");

            jq('#attachDocumentList').find(".delegateAttachment").each(function (index, data) {
                let delegate = "#" + this.id.split("_")[1];
                let element = jq('#attachDocumentsForm').find(delegate);
                if (element.length === 0) {
                    if (this.name === 'formNo' && document.getElementById('entry_formNo' + this.value)) {
                        element = addFormIfNotFound(data, demographicNo, delegate);
                    } else {
                        // Unlisted/restricted attachments cannot disappear merely because the
                        // picker does not offer them. Show an explicit removal choice instead.
                        element = jq('<input>', {
                            type: 'checkbox', name: this.name, value: this.value,
                            id: this.id.substring('delegate_'.length), class: 'unlisted_attachment_check'
                        });
                        const message = eformUnavailableAttachmentLabel(jq('#attachDocumentsForm'), this.name, this.value);
                        const label = jq('<label>').append(element).append(document.createTextNode(' ' + message));
                        jq('#attachDocumentsForm').append(jq('<div>').append(label));
                    }
                }
                element.attr("checked", true);

                // Expand list if selected lab is older version
                if (element.attr('data-version')) {
                    expandLabVersionList(element.parent().parent().parent().find('.collapse-arrow'));
                }
            });
        }
    }).dialog({
        title: title,
        appendTo: eformDialogHost(),
        modal: true,
        closeText: "Save and Close",
        height: 'auto',
        width: 'auto',
        resizable: true,
        open: function (event, ui) {
            jq(this).parent().css({
                top: 0,
                left: 0
            });

            let closeBtn = jq(this).parent().find(".ui-dialog-titlebar-close");
            closeBtn.removeClass("ui-button-icon-only");
            closeBtn.addClass("save-and-close-button");
            closeBtn.html("Save and Close");
        },

        close: function () {
            // The picker fragment cancels a preview still loading on dialogclose, but binds that
            // handler through window.jQuery. A form that loads its own jQuery has replaced it, and
            // this dialog's events, raised through the saved copy, never reach it: closing (Escape
            // included) would leave the preview's locked spinner over the form. Cancelling twice
            // where both run is harmless.
            if (typeof window.cancelAttachmentPreview === "function") {
                window.cancelAttachmentPreview();
            }
        },

        beforeClose: function (event, ui) {
            if (!pickerLoaded) return;
            // before the dialog is closed:

            // check if list exists, if yes then empty it otherwise create new
            if (jq('#attachDocumentList').length === 0) {
                const attachDocumentList = jq('<div>', {'id': 'attachDocumentList'});
                jq('form:first').append(attachDocumentList);
            }
            // Build and validate every delegate before touching the stored list: a selection
            // that eformAttachmentSubmissionValue refuses (a lab checkbox without a valid
            // source) must not leave the list half replaced or empty, or the next save would
            // silently drop the attachments the form already had.
            let inputs;
            try {
                inputs = jq('#attachDocumentsForm').find(".document_check:checked:not(input[disabled='disabled']), .lab_check:checked:not(input[disabled='disabled']), .form_check:checked:not(input[disabled='disabled']), .eForm_check:checked:not(input[disabled='disabled']), .hrm_check:checked:not(input[disabled='disabled']), .unlisted_attachment_check:checked"
                ).map(function () {
                    const element = jq(this);
                    return jq("<input />", {
                        type: 'hidden',
                        name: element.attr('name'),
                        value: eformAttachmentSubmissionValue(element),
                        id: "delegate_" + element.attr('id'),
                        class: 'delegateAttachment'
                    })[0];
                }).get();
            } catch (selectionError) {
                alert('An attachment selection is invalid. Please reselect it.');
                return false;
            }

            // pass the checked documents to the eForm document list(attachDocumentList)
            jq('#attachDocumentList').empty().append(inputs);

            // show total attachments
            jq('#remoteTotalAttachments').empty().append(jq('.delegateAttachment').length);

            // Enable the floating toolbar when the attachment window closes
            const eformFloatingToolbar = document.getElementById("eform_floating_toolbar");
            eformFloatingToolbar.classList.remove("disabled-toolbar");
        }
    });
});

/** The server supplies the lab label only for users with lab read access to this patient. */
function eformUnavailableAttachmentLabel(picker, name, value) {
    const labLabel = picker.attr('data-unavailable-lab');
    if (name === 'labNo' && labLabel && /^(UNRESOLVED|HL7|MDS|CML|BCP):[1-9][0-9]*$/.test(value)) {
        return labLabel.replace('{0}', value.replace(/^UNRESOLVED:/, ''));
    }
    return picker.attr('data-unavailable-attachment');
}

/** Preserve the lab source when transferring a picker selection to the saved form. */
function eformAttachmentSubmissionValue(element) {
    const value = element.val();
    if (element.attr('name') !== 'labNo' || element.hasClass('unlisted_attachment_check')) return value;
    const source = element.attr('data-lab-type');
    if (!/^(HL7|MDS|CML|BCP)$/.test(source || '') || !/^[1-9][0-9]*$/.test(value)) {
        throw new Error('Invalid lab attachment selection');
    }
    return source + ':' + value;
}

/**
 * This function adds the old form to the attachment window only if that form is displayed in the consultForm/eForm attachments.
 * The attachment window only displays the latest (updated) forms.
 */
function addFormIfNotFound(form, demographicNo, delegate) {
    const checkboxName = form.getAttribute('name');
    const formValue = form.getAttribute('value');
    const formId = "formNo" + formValue;
    const formName = document.getElementById("entry_" + formId).getAttribute('data-formName');
    const formDate = document.getElementById("entry_" + formId).getAttribute('data-formDate');

    const checkbox = jQuery('<input>', {
        class: 'form_check',
        type: 'checkbox',
        name: checkboxName,
        id: formId,
        value: formValue,
        title: formName
    });

    const label = jQuery('<label>', {
        for: formId,
        text: "(Not Latest Version) " + formName + " " + formDate
    });

    const previewButton = jQuery('<button>', {
        class: 'preview-button',
        type: 'button',
        text: 'Preview',
        title: 'Preview'
    }).click(function () {
        const formPreview = 'previewEncounterForm?formId=' + encodeURIComponent(formValue)
            + '&formName=' + encodeURIComponent(formName)
            + '&demographicNo=' + encodeURIComponent(demographicNo);
        getPdf('FORM', formValue, formPreview);
    });

    const newLiFormElement = jQuery('<li>', {
        class: 'form',
    }).append(checkbox).append(label).append(previewButton);
    jQuery('#formList').find('.selectAllHeading').after(newLiFormElement);

    return jQuery('#attachDocumentsForm').find(delegate);
}

/**
 * Imported Rich Text Letters define these hooks in the template itself. Bind them
 * after parsing, before Start() runs, regardless of the catalog name or import date.
 */
function installLetterAttachments() {
    const panel = document.getElementById('tdAttachedDocs');
    if (!panel || typeof window.popupEformUpload !== 'function' || typeof window.fetchAttached !== 'function') return;

    const demo = document.getElementById('demographicNo')?.value;
    const fdid = document.getElementById('fdid')?.value;
    // Only the saved view emits the save result. The add view can echo a query
    // parameter called fdid, which is not evidence that a letter has been saved.
    const error = document.getElementById('error');
    const saved = error && error.value !== 'true' && /^[1-9]\d*$/.test(fdid) && /^[1-9]\d*$/.test(demo);
    const context = document.getElementById('context').value;
    const base = context + '/eform/';
    // Original RTL 2.0 links the retired FA4 file. The bundled editor uses FA6.
    const icons = document.querySelector('link[href="../css/font-awesome.min.css"]');
    if (icons) icons.href = context + '/css/fontawesome-all.min.css';
    // The custom eFormbox Start() probes the old JSP without a chart or letter
    // and disables Attach File on 404. Probe the gated empty sidebar instead.
    if (document.getElementById('AttachFile') && window.jQuery?.ajaxPrefilter) {
        window.jQuery.ajaxPrefilter(function (options) {
            if (options.type === 'GET' && options.url === '../eform/attachEform.jsp') {
                options.url = base + 'displayAttachedFiles';
            }
        });
    }
    const list = document.getElementById('attachDocumentList');
    // The floating picker stages a selection until the next letter save.
    // A paperclip refresh must never overwrite those unsaved choices.
    // Compare each field exactly. Default array sorting joins pairs with commas.
    function compareField(a, b) {
        if (a === b) return 0;
        return a < b ? -1 : 1;
    }
    function selection() {
        const pairs = Array.from(list.querySelectorAll('.delegateAttachment'), input => [input.name, input.value]);
        pairs.sort(([nameA, valueA], [nameB, valueB]) => compareField(nameA, nameB) || compareField(valueA, valueB));
        return JSON.stringify(pairs);
    }
    let persisted = selection();
    let picker;
    let refresh = 0;

    window.popupEformUpload = function () {
        if (!saved) {
            alert('Save this letter successfully before attaching chart documents.');
        } else if (selection() !== persisted) {
            alert('Save your toolbar attachment changes before using the paperclip.');
        } else if (picker && !picker.closed) {
            picker.focus();
        } else {
            picker = window.open(base + 'attachEform?demo=' + demo + '&requestId=' + fdid,
                '_blank', 'popup,width=850,height=700,scrollbars=yes,resizable=yes');
        }
        return false;
    };

    window.fetchAttached = async function () {
        if (!saved) {
            panel.textContent = 'No attachments';
            return;
        }
        const current = ++refresh;
        try {
            const response = await fetch(base + 'displayAttachedFiles?requestId=' + fdid, {cache: 'no-store'});
            if (!response.ok || response.redirected) throw new Error('Could not load letter attachments');
            const html = await response.text();
            if (current === refresh) panel.innerHTML = DOMPurify.sanitize(html, {
                ALLOWED_TAGS: ['span', 'br', 'em'], ALLOWED_ATTR: ['class']
            });
        } catch {
            if (current === refresh) panel.textContent = 'Error loading attachments';
        }
    };

    // Lab and encounter-form links are bound to the one-use submission token.
    // Read both from the same authorized rendering. Never execute the template
    // again or replace the clinician's live editor with the saved letter.
    window.letterAttachmentsSaved = async function (source, data) {
        if (source !== picker || data.get('requestId') !== fdid || data.get('demoNo') !== demo) return false;
        const tokenSelector = 'input[type=hidden][name=carlosEformSubmission]';
        const token = document.querySelector(tokenSelector);
        try {
            const response = await fetch(base + 'efmshowform_data?fdid=' + fdid + '&demographicNo=' + demo,
                {cache: 'no-store'});
            if (!response.ok || response.redirected) return false;
            const view = DOMPurify.sanitize(await response.text(), {
                RETURN_DOM_FRAGMENT: true, ALLOWED_TAGS: ['input'],
                ALLOWED_ATTR: ['type', 'name', 'id', 'value', 'class']
            });
            const nextToken = view.querySelector(tokenSelector)?.value;
            if (!token || !nextToken || selection() !== persisted || view.querySelector('#fdid')?.value !== fdid ||
                view.querySelector('#demographicNo')?.value !== demo) return false;

            const inputs = view.querySelectorAll('input[type=hidden].delegateAttachment');
            const previous = view.querySelectorAll('input[type=hidden].delegateOldFormAttachment');
            document.querySelectorAll('.delegateOldFormAttachment').forEach(input => input.remove());
            list.replaceChildren(...inputs, ...previous);
            persisted = selection();
            token.value = nextToken;
            const total = document.getElementById('remoteTotalAttachments');
            if (total) total.textContent = String(inputs.length);
            await window.fetchAttached();
            return true;
        } finally {
            picker = null;
        }
    };
    window.fetchAttached();
}

function addEFormAttachments() {
    const eFormAttachments = jQuery('.delegateAttachment');
    const attachDocumentList = jQuery('<div>', {'id': 'attachDocumentList'});
    jQuery('form:first').append(attachDocumentList);
    eFormAttachments.appendTo(attachDocumentList);

    // Old form versions
    const oldVersionForms = jQuery('.delegateOldFormAttachment');
    const eForm = jQuery('#FormName');
    oldVersionForms.appendTo(eForm);
}

/**
 * Adds a hidden input field into the eForm form with instructions to
 * open 'Save as' window dialog
 */
function remoteDownload() {
    // Check BEFORE ShowSpin(true) (a locked overlay) and before appending the action input: if the
    // editor is still loading, aborting after either would strand an undismissable spinner and a
    // stale saveAndDownloadEForm=true that a later plain Save would silently ride into a download.
    if (editorStillLoading()) {
        return;
    }
    clearWorkflowFlags();
    ShowSpin(true);
    setHiddenFormInput("saveAndDownloadEForm", "saveAndDownloadEForm", "true");

    remoteSave();
}

/**
 * Tells the reader that the render reported a condition that did not withhold the document.
 *
 * Advisory conditions - an uncaught error in the form's own script, a dialog the renderer had to
 * suppress, a legacy timer that threw - now deliver the PDF instead of blocking it. Without this the
 * clinician receives a possibly-truncated document with no indication anything happened; on the
 * preview path they already get an equivalent banner.
 *
 * A count only, rendered with textContent: console and dialog text is form-authored and can carry
 * PHI, and this page renders clinical documents so it must never become an HTML sink.
 */
function showRenderAdvisory() {
    const field = document.getElementById("advisoryIssues");
    const count = field ? Number(field.value) : 0;
    if (!count || count < 1) {
        return;
    }
    const notice = document.createElement("div");
    notice.id = "carlos-render-advisory";
    notice.setAttribute("role", "status");
    notice.style.cssText = "position:fixed;z-index:2147483646;top:0;left:0;right:0;padding:10px;"
            + "background:#fff3cd;color:#664d03;border-bottom:1px solid #ffc107;"
            + "font:14px sans-serif;text-align:center";
    notice.textContent = "This form reported " + count
            + (count === 1 ? " issue" : " issues")
            + " while rendering. The downloaded PDF may be missing content - check it against the form.";
    document.body.insertBefore(notice, document.body.firstChild);
}

function downloadEForm() {
    const eFormPDF = document.getElementById("eFormPDF").value;
    const eFormPDFName = document.getElementById("eFormPDFName").value;
    if (!eFormPDF && !eFormPDFName) {
        return;
    }
    const pdfData = new Uint8Array(atob(eFormPDF).split('').map(char => char.charCodeAt(0)));
    const pdfBlob = new Blob([pdfData], {type: 'application/pdf'});
    const downloadLink = document.createElement('a');
    downloadLink.href = URL.createObjectURL(pdfBlob);
    downloadLink.download = eFormPDFName;
    downloadLink.click();
    URL.revokeObjectURL(downloadLink.href);
    document.getElementById("eFormPDF").value = "";
    document.getElementById("eFormPDFName").value = "";
}

/**
 * Print the live page, including unsaved edits. The browser's print dialog offers Save as PDF.
 * Call the browser directly: template PrintButton/formPrint handlers may also submit the form.
 * Rich Text Letters keep the actual printable document in their editor frame.
 */
function remotePrintOnly() {
    if (editorStillLoading()) return;
    const options = document.getElementById('remotePrintOptions');
    if (options) options.open = false;
    const editor = document.getElementById('Letter') && document.getElementById('edit');
    const printWindow = editor?.contentWindow || window;
    printWindow.focus();
    printWindow.print();
}

/**
 * Adds a hidden input field into the eForm form with instructions to
 * open the Oscar Fax dialog.
 */
function remoteFax() {
    // Check before appending any action input: aborting the save after appending faxEForm=true (and
    // stale recipient values) would leave them on the form for a later plain Save to ride into the
    // fax workflow unexpectedly.
    if (editorStillLoading()) {
        return;
    }
    clearWorkflowFlags();
    if (!checkEFormPhoneInputs()) return;
    // Resolve the recipient before declaring the fax intent, so a failure here cannot leave
    // faxEForm=true on the form for a later plain Save to ride into the fax workflow.
    const chosen = selectedEformFaxRecipient();
    const answer = window.carlosPhoneInput?.read(chosen.fax, 'fax');
    if (answer?.outcome === 'flagged') {
        window.alert(window.carlosPhoneInput.messageText(answer));
        return;
    }
    setHiddenFormInput("faxAction", "faxEForm", "true");
    // Include empty overrides too: clearing a recipient must not resurrect a template's old number.
    setHiddenFormInput("recipient", "recipient", chosen.name);
    setHiddenFormInput("recipientFaxNumber", "recipientFaxNumber", answer?.shown ?? chosen.fax);

    remoteSave();
}

/**
 * Sets (creating once, then reusing by id) a hidden input on the primary form. Reuse-by-id keeps
 * repeated aborted/retried actions from accumulating duplicate id/name inputs (form encoding takes
 * the first, so a stale duplicate could otherwise win over a fresh value).
 */
function setHiddenFormInput(id, name, value) {
    // Scoped to inputs the toolbar itself created. A bare getElementById(id) matched the eForm's own
    // markup too — eForms are third-party HTML and a referral form with its own visible "recipient"
    // field is entirely plausible — so the clinician's typed value was overwritten on Fax. The
    // removal side below was already guarded by this marker, which meant clearWorkflowFlags() then
    // refused to remove the hijacked field and the overwritten value survived into the save.
    let input = document.querySelector(
        '[data-carlos-workflow-flag][id="' + CSS.escape(id) + '"]');
    if (!input) {
        input = document.createElement("input");
        input.setAttribute("id", id);
        input.setAttribute("name", name);
        input.setAttribute("type", "hidden");
        // Ownership marker. eForms are third-party HTML and may legitimately carry their own
        // visible inputs with these ids (a referral form with its own "recipient" field is entirely
        // plausible), so clearWorkflowFlags() must remove only the nodes the toolbar itself created.
        // Removing by bare id deleted the clinician's field and silently dropped its value.
        input.dataset.carlosWorkflowFlag = "true";
        document.forms[0].prepend(input);
    }
    input.setAttribute("value", value);
    input.value = value;
}

/**
 * Removes every workflow-intent hidden input (and fax recipient inputs). Each composite action
 * (download/fax/email/edocument) calls this before setting its own flag, so a flag left behind by a
 * previously prevented/aborted attempt cannot ride a later action into the wrong server-side
 * workflow (e.g. a stale faxEForm=true making a later Save enter the fax path).
 */
function clearWorkflowFlags() {
    if (typeof window.cancelPendingFaxSubmission === 'function') { window.cancelPendingFaxSubmission(); }
    // Scoped to toolbar-created nodes only (see setHiddenFormInput). Never select by bare id: the
    // surrounding eForm is author-supplied HTML and may own an element of the same name.
    document.querySelectorAll('[data-carlos-workflow-flag]').forEach(function (el) {
        if (el.parentNode) {
            el.parentNode.removeChild(el);
        }
    });
}

/**
 * Adds a hidden input field into the eForm form with instructions to
 * open the Oscar Email dialog.
 */
function remoteEmail() {
    // Reject a pending letter before asking for consent or changing workflow intent.
    if (editorStillLoading()) {
        return;
    }
    if (!document.getElementById("hasValidRecipient") || !document.getElementById("emailConsentStatus") || !document.getElementById("emailConsentName")) {
        alert("Valid recipient or consent parameter is not defined in the EForm.");
        return;
    }

    const hasValidRecipient = document.getElementById("hasValidRecipient").value;
    const emailConsentStatus = document.getElementById("emailConsentStatus").value;
    const emailConsentName = document.getElementById("emailConsentName").value;

    if (hasValidRecipient === "false") {
        alert("Sorry - this patient does not have a valid email address in their demographic. Please update their demographic and try again.");
        return;
    }

    // The server does not send to a patient who refused email, so there is nothing to acknowledge.
    if (emailConsentStatus === "Explicit Opt-Out") {
        const toolbar = document.getElementById("eform_floating_toolbar");
        alert((toolbar && toolbar.getAttribute("data-email-refused"))
            || "This patient refused email. CARLOS does not send any until the consent in the chart is changed. Save this eForm, change the consent, then open the saved eForm to email it.");
        return;
    }

    if (emailConsentStatus !== "Explicit Opt-In") {
        const userResponse = prompt("This patient has not explicitly opted-in: [" + emailConsentName + "]\nType 'Yes' to acknowledge you understand the risks before proceeding.", "No");
        if (userResponse === null || userResponse.toLowerCase() !== 'yes') {
            return;
        }
    }

    clearWorkflowFlags();
    setHiddenFormInput("emailAction", "emailEForm", "true");
    remoteSave();

}

/**
 * Triggers the eForm print function
 */
/**
 * Clears any workflow intent left on the form, then saves.
 *
 * Bound to the plain Save button. remoteSave() itself must NOT do this: the composite actions
 * (remoteDownload/remoteFax/remoteEmail/remoteEdocument) clear and then set their own flag before
 * calling it, so clearing inside remoteSave would erase the intent they just declared.
 *
 * Without it, a cancelled composite leaves its inputs behind. A form-authored onsubmit that returns
 * false cancels the POST, but remoteSave() still reports success, so faxEForm/recipient/
 * recipientFaxNumber survive on the form — and AddEFormController reads those parameters verbatim, so
 * the clinician's next plain Save would take the fax branch with the earlier recipient.
 */
function remoteSaveOnly() {
    // The manager preview has no patient to save into (demographic -1); refuse even when the
    // Save button is reached before the toolbar guard hid it (#3904).
    if (isAdminPreview()) {
        return false;
    }
    clearWorkflowFlags();
    return remoteSave();
}

function remotePrint() {
    if (editorStillLoading()) {
        return;
    }
    // Same reason as remoteSaveOnly above: Print saves, and must not inherit a cancelled Fax's intent.
    clearWorkflowFlags();
    if (!isAdminPreview() && (!checkEFormPhoneInputs() || eFormValidationBlocked())) {
        return;
    }

    if (typeof formPrint === "function") {
        try {
            console.log("Printing document remotely with formPrint method");
            formPrint();
        } catch (e) {
            console.log("Eform returns fatal error while using formPrint function " + e);
            hailMary();
        }
    } else if (typeof printLetter === "function") {
        try {
            console.log("Printing document remotely with printLetter method")
            printLetter();
        } catch (e) {
            console.log("Eform returns fatal error while using printLetter function " + e);
            hailMary();
        }
    } else if (document.getElementsByName("PrintButton") && document.getElementsByName("PrintButton")[0]) {
        try {
            console.log(document.getElementsByName("PrintButton"));
            console.log("Remotely clicking button with name PrintButton");
            document.getElementsByName("PrintButton")[0].click();
        } catch (e) {
            console.log("Error locating PrintButton " + e);
            hailMary();
        }
    } else if (document.getElementById('edit')) {
        try {
            console.log("Content has been edited and no print method was found. Executing window.print");
            document.getElementById('edit').contentWindow.print();
        } catch (e) {
            console.log("Error locating PrintButton " + e);
            hailMary();
        }
    } else {
        hailMary()
    }

    // The save follows the print, as it always has: remoteSave() submits the form and navigates this
    // window away, so it must not run before the page has been handed to the printer.
    // The manager preview has no patient, so Print only prints there. Before #3901 an edited
    // preview, or one without dirty detection, still reached remoteSave() and posted a
    // patientless form; the new prompt would otherwise also offer a meaningless chart save.
    if (isAdminPreview()) {
        return;
    }
    saveAfterPrint(typeof needToConfirm === 'undefined' ? undefined : needToConfirm);
}

/**
 * Decides what Print does about saving the eForm to the eChart, given the eForm's dirty flag.
 *
 * - "save": the form was edited (flag truthy), or it has no dirty-form detection at all (flag
 *   undefined). Both keep their long-standing behaviour of saving on every print.
 * - "confirm": the form has dirty detection and it reports no manual edit. This used to skip the
 *   save silently, so a printed form was missing from the chart with no hint to the provider
 *   (issue #3901). Clinicians routinely print forms whose content is entirely pre-filled from the
 *   chart, so "not edited" does not mean "nothing worth keeping"; the provider decides.
 *
 * Adapted from MagentaHealth/Open-O b5dca89b7a, which also prompts for forms without dirty
 * detection. CARLOS keeps saving those unconditionally: without a dirty flag the toolbar cannot
 * tell an untouched form from an edited one, and prompting there would let a Cancel drop edits.
 *
 * @param {*} dirtyFlag the eForm's global needToConfirm, or undefined when the form declares none
 * @returns {"save"|"confirm"}
 */
function printSaveDecision(dirtyFlag) {
    if (typeof dirtyFlag === 'undefined' || dirtyFlag) {
        return "save";
    }
    return "confirm";
}

/**
 * Localized text for a toolbar subject that is none of a select subject's options, rendered by the
 * server onto the toolbar fragment's root element. English fallback for when it did not load.
 */
function subjectNotAnOptionMessage() {
    const toolbar = document.getElementById("eform_floating_toolbar");
    const message = toolbar ? toolbar.getAttribute("data-subject-not-an-option") : null;
    return message || "The subject must be one of this eForm's subject options.";
}

/**
 * Localized text for the "save the unedited form?" prompt, rendered by the server onto the
 * toolbar fragment's root element. English fallback for when the fragment did not load.
 */
function printSaveUneditedConfirmMessage() {
    const toolbar = document.getElementById("eform_floating_toolbar");
    const message = toolbar ? toolbar.getAttribute("data-print-save-unedited-confirm") : null;
    return message || "You haven't manually edited this eForm. Would you like to save a copy to the patient's chart anyway?";
}

/**
 * Applies {@link printSaveDecision} once per Print click. The form has already been printed by the
 * time this runs, so Cancel only declines the chart copy; it never withdraws the printout.
 *
 * @param {*} dirtyFlag see printSaveDecision
 * @returns {boolean} true when a save was attempted and remoteSave() reported success
 */
function saveAfterPrint(dirtyFlag) {
    if (printSaveDecision(dirtyFlag) === "confirm" && !confirm(printSaveUneditedConfirmMessage())) {
        return false;
    }
    return remoteSave();
}

function hailMary() {
    console.log("Just do window print.")
    try {
        window.print();
    } catch {
        alert("Cannot print. Try the print button on the eForm.");
    }
}

/**
 * Adds a hidden input field into the eForm form with instructions to
 * to generate a PDF of this form and then to
 * save it into the eChart Documents directory.
 */
function remoteEdocument() {
    // Check BEFORE clearing/appending the action input, matching remoteDownload/remoteFax/remoteEmail:
    // aborting after setting saveAsEdoc=true would strand that flag on the form, and a later plain
    // Save would silently ride it into the save-as-eDoc workflow.
    if (editorStillLoading()) {
        return;
    }
    clearWorkflowFlags();
    setHiddenFormInput("saveAsEdoc", "saveAsEdoc", "true");

    remoteSave();

}

/**
 * Close the entire eForm window.
 */
function remoteClose() {
    window.close();
}

/**
 * Move the eForm subject value from the remote tool bar into the
 * eForm form.
 * Should be done just before the save process.
 */
function moveSubject() {
    let remoteSubject = document.getElementById("remote_eform_subject");
    // No toolbar input (its fragment failed to load, or a save ran before it arrived) means there
    // is no toolbar value to copy: keep the form's own subject rather than writing "undefined".
    if (!remoteSubject) {
        return;
    }

    let localSubject = document.forms[0].elements["subject"];
    if (localSubject) {
        localSubject.value = remoteSubject.value;
    }
}

function moveSubjectReverse() {
    let subjectElement = document.forms[0].elements["subject"];
    let subjectElementValue = "";

    if (subjectElement) {
        subjectElementValue = subjectElement.value;
    } else // create the subject element for later
    {
        subjectElement = document.createElement("input");
        subjectElement.id = "subject";
        subjectElement.name = "subject";
        subjectElement.type = "hidden";
        document.forms[0].appendChild(subjectElement);
    }

    // Keep the original field as the submitted value and as a target for template scripts.
    if (subjectElement.labels) {
        Array.from(subjectElement.labels).forEach(label => { label.hidden = true; });
    }
    // Many Galaxy forms use a bare text node instead of a label element.
    const caption = subjectElement.previousSibling;
    if (caption?.nodeType === Node.TEXT_NODE) {
        caption.textContent = caption.textContent.replace(/\bSubject:\s*$/i, '');
    }
    if (subjectElement.tagName === "INPUT") {
        // Record the template's own type before hiding the field: the save-time subject check
        // needs it to know whether readonly applied (an unknown or missing type is text).
        if (!subjectElement.dataset.carlosOriginalType) {
            // The DOM type, not the attribute: it is lower-cased and maps a missing or unknown
            // type (e.g. "textbox") to "text", which is how the browser treated the field.
            subjectElement.dataset.carlosOriginalType = subjectElement.type;
        }
        subjectElement.type = "hidden";
    }
    subjectElement.hidden = true;
    let localSubject = document.getElementById("remote_eform_subject");
    if (localSubject) {
        localSubject.value = subjectElementValue;
    }
}

/**
 * Close this toolbar. Exposes buttons and text that is
 * hidden underneath.
 * A button is still visible on the right side to
 * restore the toolbar.
 */
function closeToolbar() {

    let toolbarContainer = document.getElementById("eform_floating_toolbar");
    let toolbarNav = document.getElementById("eform_floating_toolbar_nav");
    if (toolbarContainer && toolbarNav) {
        toolbarNav.style.display = "none";

        const openToolbarButton = document.getElementById("openToolbarButton");
        openToolbarButton.style.display = "block";
        openToolbarButton.style.minHeight = "50px";

    }
}

/**
 * Restore the floating toolbar.
 * @returns
 */
function openToolbar() {
    const openToolbarButton = document.getElementById("openToolbarButton");
    const toolbarNav = document.getElementById("eform_floating_toolbar_nav");
    const toolbarContainer = document.getElementById("eform_floating_toolbar");
    if (toolbarContainer && openToolbarButton && toolbarNav) {
        toolbarContainer.removeAttribute("style");
        toolbarNav.removeAttribute("style");
        openToolbarButton.style.display = "none";
    }
}

/**
 * Many eforms will already have various buttons for printing, submitting, etc.
 * These buttons should not necessarily be removed because remotesave() and remoteprint() may rely on these buttons
 * To avoid user confusion as to which button to click, this function hides these buttons.
 * The one exception is a script-only SubmitButton the toolbar's Save cannot press: see
 * isScriptOnlySubmitButton().
 */
function hideElements() {
    const idsOfButtonsToHide = ["SubmitButton", "ResetButton", "PrintButton", "PrintSubmitButton",
        "PrintSaveButton", "pdfButton", "pdfSaveButton", "fax_button", "faxSave_button"];
    for (let i = 0; i < idsOfButtonsToHide.length; i++) {
        let el = document.getElementById(idsOfButtonsToHide[i]);

        if (!el) {
            el = document.getElementsByName(idsOfButtonsToHide[i]);
        }

        if (idsOfButtonsToHide[i] === "SubmitButton" && isScriptOnlySubmitButton(el)) {
            prepareSaveBeforeScriptOnlySubmit(el);
            continue;
        }

        if (el && el.constructor === NodeList && el.length > 0) {
            for (let i = 0; i < el.length; i++) {
                el[i].style.display = "none";
            }
        } else if (el && el.constructor !== NodeList) {
            el.style.display = "none";
        }
    }
}

/**
 * The visual eForm editor once wrote the weeks box of a promised tickler without a name, so the number
 * the clinician chose was never sent. Forms with the editor's named tickler fields get the name here.
 */
function nameTicklerWeeksBox() {
    const weeks = document.getElementById("tickler_weeks");
    if (weeks && !weeks.name && document.getElementsByName("tickler_send_to").length > 0) {
        weeks.name = "tickler_weeks";
    }
}

/**
 * A form of the eForm Generator with "Include automatic ticklers" asks for its tickler itself: its Save
 * calls setAtickler() and submits the form once that request has succeeded. Templates and saved copies
 * keep the script they were generated with, so what the older script gets wrong is put right here:
 *
 * - A tickler that is refused must not keep the form from being saved. The clinician is told, and the
 *   form's script is answered as if the request had succeeded, because then it submits the form.
 * - A saved copy does not ask for a tickler. Every later save, print, download or fax stores a new copy
 *   and would add one more reminder to that of the first save. The clinician is told that too.
 * - One page asks for one tickler, however often Save is pressed.
 */
function superviseGeneratorTickler() {
    const setAtickler = window.setAtickler;
    if (typeof setAtickler !== "function" || !String(setAtickler).includes("/tickler/add")) {
        return;
    }
    // A clinic can have given its form a button that only sets a tickler. That button keeps asking.
    const askedBySave = String(window.releaseDirtyFlag).includes("setAtickler(");
    const savedCopy = Boolean(document.getElementById("fdid")?.value);
    let asked = null;
    window.setAtickler = function () {
        const ask = () => withLocalDays(() => setAtickler.apply(this, arguments));
        if (!askedBySave) {
            return ask();
        }
        if (asked) {
            return asked;
        }
        const outcome = eformToolbarJQuery().Deferred();
        const saveWithout = function (message) {
            asked = null;
            window.alert(message);
            outcome.resolve(null, "success", {status: 200});
            return outcome.promise();
        };
        if (savedCopy) {
            return saveWithout(ticklerNotRepeatedMessage());
        }
        let request;
        try {
            request = ask();
        } catch {
            return saveWithout(ticklerNotCreatedMessage());
        }
        if (typeof request?.then !== "function") {
            return request;
        }
        asked = outcome.promise();
        request.then(function (answer) {
            if (answer?.status === "ERROR") {
                saveWithout(ticklerNotCreatedMessage());
            } else {
                outcome.resolve.apply(outcome, arguments);
            }
        }, function () {
            saveWithout(ticklerNotCreatedMessage());
        });
        return asked;
    };
}

/**
 * Runs an older generator script, which cuts its dates out of toISOString(). That is the UTC day: from
 * the late afternoon on it is tomorrow in the clinic. The REST route reads such a date as a day in the
 * clinic, so meanwhile toISOString() gives the same moment with the clinic's date, time and offset.
 */
function withLocalDays(buildRequest) {
    const toISOString = Date.prototype.toISOString;
    Date.prototype.toISOString = function () {
        const offset = -this.getTimezoneOffset();
        const twoDigits = (number) => String(Math.floor(number)).padStart(2, "0");
        return toISOString.call(new Date(this.getTime() + offset * 60000)).slice(0, -1)
            + (offset < 0 ? "-" : "+") + twoDigits(Math.abs(offset) / 60) + ":" + twoDigits(Math.abs(offset) % 60);
    };
    try {
        return buildRequest();
    } finally {
        Date.prototype.toISOString = toISOString;
    }
}

/** The texts of superviseGeneratorTickler(), rendered like subjectNotAnOptionMessage(). */
function ticklerNotCreatedMessage() {
    const toolbar = document.getElementById("eform_floating_toolbar");
    const message = toolbar ? toolbar.getAttribute("data-tickler-not-created") : null;
    return message || "The follow-up tickler for this eForm could not be created. Please arrange this follow-up "
        + "yourself. The eForm will still be saved.";
}

function ticklerNotRepeatedMessage() {
    const toolbar = document.getElementById("eform_floating_toolbar");
    const message = toolbar ? toolbar.getAttribute("data-tickler-not-repeated") : null;
    return message || "This eForm was saved before, so saving it now does not create a follow-up tickler. "
        + "If you still need one, please add it yourself.";
}

/**
 * True when the form's own SubmitButton is one the toolbar's Save cannot stand in for, so
 * hideElements() must leave it for the clinician.
 *
 * <p>hideElements() hides the form's submit button because remoteSave() presses it, and
 * remoteSave() finds that button by NAME only. A control that has the id but not the name is never
 * pressed: Save falls through to a plain HTMLFormElement.submit(). For a native submit control
 * that is the same request. For a script button (type="button") it is not, because the button's
 * own handler is the only thing that runs the form's logic. The OSCAR 19 Rourke Baby Record's
 * "Sign & Save" is such a button: its handler marks the record signed, sends the risk factors and
 * family history to the chart and opens the next screening form. Hidden, none of that could be
 * done from the page.</p>
 *
 * <p>The manager preview stays as it was: it has no patient to save into, so nothing that saves
 * is offered there.</p>
 */
function isScriptOnlySubmitButton(el) {
    if (!el || el.constructor === NodeList || isAdminPreview()) {
        return false;
    }
    if (document.getElementsByName("SubmitButton").length > 0) {
        return false;
    }
    return String(el.getAttribute("type") || "").toLowerCase() === "button";
}

/**
 * Runs the toolbar Save's own steps before a script-only SubmitButton's handler does the form's save
 * (see isScriptOnlySubmitButton): the subject check, then the image placeholders, the toolbar's
 * subject and the state of the boxes and lists put into the form. Without them that button saved
 * what the toolbar's Save would not: a subject the clinician typed in the toolbar never reached the
 * form, and a form whose subject check fails was saved anyway.
 *
 * <p>A capture listener on the document runs before every listener on the button, its inline
 * onclick included, so a failed check stops the click before the form's handler sees it. The form's
 * handler may still overwrite the subject afterwards (the Rourke form's Sign &amp; Save writes its
 * own "Submitted ..." subject); the toolbar only supplies what Save would have.</p>
 *
 * @param {HTMLElement} button the form's visible script-only SubmitButton
 */
function prepareSaveBeforeScriptOnlySubmit(button) {
    document.addEventListener("click", function (event) {
        const target = event.target;
        if (target !== button && !(typeof button.contains === "function" && button.contains(target))) {
            return;
        }
        if (!checkEFormPhoneInputs() || eFormValidationBlocked()) {
            event.preventDefault();
            event.stopImmediatePropagation();
            return;
        }
        appendImageInputs();
        moveSubject();
        // The Rourke form posts jQuery's serialize(), which fires no formdata event.
        eformChoiceState.addTemporaryInput(document.forms[0]);
    }, true);
}

/**
 * A javascript includes method
 * @returns
 */
function includeHTML(elmnt) {
    const file = "../eform/eformFloatingToolbar/eform_floating_toolbar";
    const xhttp = new XMLHttpRequest();
    xhttp.onreadystatechange = function () {
        if (this.readyState === 4) {

            if (this.status === 200) {
                let toolbarWrapper = document.createElement("div");
                toolbarWrapper.setAttribute("id", "toolbarWrapper");
                // carlos-eform-ui scopes the page's Bootstrap copy to the toolbar, so the eForm
                // around it keeps its own styling (#3944).
                toolbarWrapper.setAttribute("class", "carlos-eform-ui hidden-print DoNotPrint no-print");
                // Same-origin JSP fragment (eform_floating_toolbar) without inline event handlers.
                toolbarWrapper.innerHTML = this.responseText; // nosemgrep: javascript.browser.security.insecure-document-method.insecure-document-method
                elmnt.append(toolbarWrapper);
                bindToolbarHandlers(toolbarWrapper);
                window.__carlosEformTimerCompat?.labelNotice?.();
                // Initialize only once the asynchronous toolbar input exists.
                moveSubjectReverse();
                // The toolbar arrives after DOMContentLoaded, so the preview guard that ran there
                // found no Save button yet: hide it now that the fragment is in the DOM (#3904).
                hideAdminPreviewSaveButton();
                initializeFaxRecipient();
                positionToolbarAfterForm(toolbarWrapper);

                // After adding floating toolbar update number of attachments
                jQuery('#remoteTotalAttachments').empty().append(jQuery('.delegateAttachment').length);

					// Check email privilege and if not, hide the Email button.
					handleEmailPrivilege();
            }

            if (this.status === 404) {
                elmnt.append("eForm tool bar not found.");
            }
        }
    }
    xhttp.open("GET", file, true);
    xhttp.send();
    /* Exit the function: */
    return;

}

/**
 * Wires event handlers for the floating toolbar fragment after injection.
 * Replaces inline onclick/onsubmit attributes removed from eform_floating_toolbar.jspf.
 */
function bindToolbarHandlers(wrapper) {
    const form = wrapper.querySelector('#eform_floating_toolbar_form');
    if (form) {
        form.addEventListener('submit', function (event) {
            event.preventDefault();
        });
    }
    const bindings = [
        ['#remoteSubmitButton', remoteSaveOnly],
        ['#remotePrintButton', remotePrint],
        ['#remotePrintPdfButton', remotePrintOnly],
        ['#remoteSavePdfButton', remoteDownload],
        ['#remoteDownloadButton', remoteDownload],
        ['#remoteFaxButton', remoteFax],
        ['#remoteSaveEdocumentButton', remoteEdocument],
        ['#remoteEmailButton', remoteEmail],
        ['#remoteCloseEformWindow', remoteClose],
        ['#closeToolbarButton', closeToolbar],
        ['#openToolbarButton', openToolbar]
    ];
    for (const [selector, handler] of bindings) {
        const el = wrapper.querySelector(selector);
        if (el) {
            el.addEventListener('click', handler);
        }
    }
}

/**
 * Insert additional elements into the eForm to support
 * launch of the floating toolbar.
 */
function addNavElement() {

    includeHTML(document.body);

}

/** Place the toolbar after even absolutely positioned legacy eForm pages. */
function positionToolbarAfterForm(wrapper) {
    // Keep open menus inside the viewport when the toolbar wraps on a narrow screen.
    wrapper.querySelectorAll('details').forEach(details => {
        details.addEventListener('toggle', () => {
            if (!details.open) return;
            const menu = details.querySelector('.eform-options');
            const anchor = details.getBoundingClientRect();
            const left = anchor.left;
            menu.style.right = 'auto';
            menu.style.left = Math.max(8 - left,
                Math.min(0, document.documentElement.clientWidth - left - menu.offsetWidth - 8)) + 'px';
            const above = window.innerHeight - anchor.bottom < menu.offsetHeight
                && anchor.top >= menu.offsetHeight;
            menu.style.top = above ? 'auto' : '100%';
            menu.style.bottom = above ? '100%' : 'auto';
        });
    });
    let queued = false;
    function place() {
        queued = false;
        // Print media hides the toolbar (display:none), and a toolbar with no box measures its top as 0:
        // placing it then added the whole form height to the gap, so after printing the toolbar sat a
        // second form-height below the eForm. Keep the last placement until it is rendered again; the
        // print media listener below places it once the screen layout is back.
        if (!wrapper.getClientRects().length) return;
        // Reset the gap before measuring so the toolbar cannot grow its own offset.
        wrapper.style.marginTop = "16px";
        let bottom = 0;
        document.querySelectorAll('body *').forEach(element => {
            if (element === wrapper || wrapper.contains(element) || element.contains(wrapper) || element.closest('dialog')) return;
            const style = getComputedStyle(element);
            if (style.position === 'fixed' || style.display === 'none') return;
            const rect = element.getBoundingClientRect();
            if (rect.width || rect.height) bottom = Math.max(bottom, rect.bottom + window.scrollY);
        });
        const top = wrapper.getBoundingClientRect().top + window.scrollY;
        wrapper.style.marginTop = Math.max(16, Math.ceil(bottom - top + 32)) + 'px';
    }
    function schedule() {
        if (!queued) { queued = true; requestAnimationFrame(place); }
    }
    const observer = new MutationObserver(records => {
        if (records.some(record => !wrapper.contains(record.target))) schedule();
    });
    observer.observe(document.body, {subtree: true, childList: true, characterData: true,
        attributes: true, attributeFilter: ['class', 'style', 'hidden', 'width', 'height',
            'open', 'rows', 'cols', 'size', 'type', 'id']});
    if (window.ResizeObserver) {
        const resize = new ResizeObserver(schedule);
        Array.from(document.forms).filter(form => !wrapper.contains(form)).forEach(form => resize.observe(form));
    }
    document.addEventListener('load', schedule, true);
    window.addEventListener('resize', schedule);
    // Leaving print media changes no element or size the observers above see, so re-place the toolbar
    // explicitly: a change made while it was hidden for printing has not been measured yet.
    const printMedia = window.matchMedia ? window.matchMedia('print') : null;
    // A browser without MediaQueryList.addEventListener (Safari before 14) still re-places the
    // toolbar through the afterprint listener below.
    printMedia?.addEventListener?.('change', schedule);
    window.addEventListener('afterprint', schedule);
    schedule();
}

function selectedEformFaxRecipient() {
    const fax = document.getElementById('remoteFaxNumber');
    const name = document.getElementById('remoteFaxRecipient');
    // The edited number wins even when the name field is missing: falling through to the eForm's
    // own recipient would fax a number the clinician had replaced.
    if (fax && fax.dataset.edited === 'true') return {name: name ? name.value.trim() : '', fax: fax.value};
    const chosen = window.carlosEformFax ? window.carlosEformFax.recipient() : {name: '', fax: ''};
    if (name && name.dataset.edited === 'true') chosen.name = name.value.trim();
    return chosen;
}

function initializeFaxRecipient() {
    const fax = document.getElementById('remoteFaxNumber');
    const name = document.getElementById('remoteFaxRecipient');
    if (!fax) return;
    let chosenOptionValue = '';
    // Edit tracking for the number does not depend on the name field: without it a replacement
    // number typed here was never marked edited, and Fax sent the eForm's own recipient instead.
    ['input', 'change'].forEach(event => {
        // Any number entered or chosen in the field itself replaces the pending cleared state.
        fax.addEventListener(event, () => {
            chosenOptionValue = '';
            fax.dataset.edited = 'true';
            delete fax.dataset.cleared;
        });
    });
    // A number the clinician typed is theirs; one filled in from the directory, the eForm or the
    // list belongs to the recipient it was chosen for. Directory selection assigns both fields and
    // dispatches a synthetic change, so only trusted typing marks the number as typed.
    fax.addEventListener('input', event => { if (event.isTrusted) fax.dataset.typed = 'true'; });
    fax.addEventListener('change', event => { if (!event.isTrusted) delete fax.dataset.typed; });
    // Everything below except the name handling also runs without a recipient-name field: the
    // displayed number must keep following the eForm's list and designer choices, because that
    // is where Fax sends when the number has not been edited here.
    function setFaxValue(value) {
        if (!window.carlosPhoneInput?.setValue(fax, value)) fax.value = value;
    }
    function refresh() {
        if (fax.dataset.edited === 'true') return;
        const chosen = selectedEformFaxRecipient();
        setFaxValue(chosen.fax);
        // A number the clinician typed into the form's own other-fax field is theirs, like one
        // typed here, so editing the recipient name must keep it. Numbers from a list, the
        // designer or the directory stay tied to their recipient.
        if (chosen.manual) fax.dataset.typed = 'true';
        else delete fax.dataset.typed;
        if (name && name.dataset.edited !== 'true') name.value = chosen.name;
    }
    const fromForm = document.getElementById('remoteFaxFromForm');
    function refreshOptions() {
        if (!fromForm) return;
        fromForm.replaceChildren(new Option("Use the eForm's fax number", ""));
        const seen = new Set();
        ['faxnumList', 'otherFaxSelect'].forEach(id => {
            const select = document.getElementById(id);
            if (!select || !select.options) return;
            Array.from(select.options).forEach(option => {
                if (!option.value.trim() || seen.has(option.value)) return;
                seen.add(option.value);
                const name = option.getAttribute('name') || option.textContent.trim();
                const item = new Option(name + ' — ' + option.value, option.value);
                item.dataset.recipientName = name;
                fromForm.add(item);
            });
        });
        fromForm.value = seen.has(chosenOptionValue) ? chosenOptionValue : '';
    }
    if (fromForm) fromForm.addEventListener('change', () => {
        const option = fromForm.options[fromForm.selectedIndex];
        chosenOptionValue = option?.value || '';
        delete fax.dataset.cleared;
        if (option && option.value) {
            setFaxValue(option.value);
            // A recipient chosen from the menu names itself, so it is no longer a typed name.
            if (name) { name.value = option.dataset.recipientName; delete name.dataset.edited; }
            fax.dataset.edited = 'true';
            delete fax.dataset.typed;
        } else {
            delete fax.dataset.edited;
            delete fax.dataset.typed;
            if (name) delete name.dataset.edited;
            refresh();
        }
    });
    if (name) {
        // Only the clinician's own typing makes the name theirs. A directory pick fills it with a
        // synthetic change and names the recipient whose number it chose, so a later choice on the
        // eForm's own list must replace that name along with the number instead of pairing the
        // directory recipient's name with the list recipient's number. Typing is tracked through
        // trusted input only: leaving the field after a pick fires a trusted change for the
        // picked value, which is not the clinician's own name.
        name.addEventListener('input', event => { if (event.isTrusted) name.dataset.edited = 'true'; });
        name.addEventListener('change', event => { if (!event.isTrusted) delete name.dataset.edited; });
        // Typing a different recipient name must not keep the previous recipient's number: the fax
        // would go there under the new name. Clear it (as an explicit empty override, so the eForm's
        // number is not resurrected either) until a directory row or a typed number supplies one.
        // The clear is marked separately from a number the clinician chose, so a later explicit choice
        // on the eForm itself can still fill the number for the newly typed recipient.
        name.addEventListener('input', event => {
            if (!event.isTrusted || fax.dataset.typed === 'true') return;
            setFaxValue('');
            chosenOptionValue = '';
            fax.dataset.edited = 'true';
            fax.dataset.cleared = 'true';
            if (fromForm) fromForm.value = '';
        });
    }
    const options = document.getElementById('remoteFaxOptions');
    if (options) options.addEventListener('toggle', () => { refreshOptions(); refresh(); });
    document.addEventListener('change', event => {
        if (!['otherFaxInput', 'faxnumList', 'otherFaxSelect'].includes(event.target.id)) return;
        if (event.isTrusted) {
            // The clinician chose a number on the eForm itself after a toolbar or directory choice:
            // the latest explicit choice wins. Programmatic copies (untrusted) never lift an override.
            chosenOptionValue = '';
            delete fax.dataset.edited;
            delete fax.dataset.typed;
            delete fax.dataset.cleared;
            refresh();
            return;
        }
        // A list or designer selection made after the name was retyped is a new, explicit source:
        // lift only the pending clear (never a typed or menu-chosen number) and let it fill in.
        if (fax.dataset.cleared === 'true') {
            delete fax.dataset.cleared;
            delete fax.dataset.edited;
        }
        refresh();
    });
    if (name && typeof setupFaxRecipientAutocomplete === 'function') {
        setupFaxRecipientAutocomplete({contextPath: document.getElementById('context').value,
            nameInputId: name.id, faxInputId: fax.id, dropdownId: 'remoteFaxSuggestions'});
    }
    refresh();
}

function showError(message) {
    if (!message) {
        message = "Failed to process eForm. Please refer to the server logs for more details."
    }
    alert(message.replace(/\\n/g, "\n"));
}

/*
 * Show or hide the loading spinner
 * if locked is true: can't click away
 * if locked is false: can click away from it
 */
function ShowSpin(locked) {
    let screen = document.getElementById("oscar-spinner-screen");
    let spinner = document.getElementById("oscar-spinner");

    screen.classList.add("active-oscar-spinner");
    spinner.classList.add("active-oscar-spinner");

    if (locked) {
        screen.removeEventListener("click", HideSpin);
    } else {
        screen.addEventListener("click", HideSpin);
    }
    return true;
}

function HideSpin() {
    let screen = document.getElementById("oscar-spinner-screen");
    let spinner = document.getElementById("oscar-spinner");

    screen.classList.remove("active-oscar-spinner");
    spinner.style.opacity = "0";

    setTimeout(function () {
        spinner.classList.remove("active-oscar-spinner");
        spinner.style.opacity = "1";
    }, 300);
}

	/**
	 * A counter hack for a hack.
	 * This method moves the image SRC values into hidden place-holders in the Form element
	 * A counter-measure to ensure images that are set by Javascript methods are captured
	 * when the form is saved or rendered into a pdf.
	 */
	function appendImageInputs() {
		jQuery("form[method='POST'] img").each(function () {
			const id = jQuery(this).attr('id');
			const src = jQuery(this).attr('src') || "";

			// Skip image if it doesn't have an ID
			if (!id || id.trim() === "") {
				return true;
			}

			const inputId = 'carlos-img-' + id;

			// Remove any existing hidden input for this image
			jQuery("input[type='hidden'][id='" + inputId + "']").remove();

			// Add a fresh hidden input
			jQuery('<input>', {
				id: inputId,
				name: 'carlos-image-link',
				value: JSON.stringify({ id: id, value: src }),
				type: 'hidden'
			}).appendTo("form[method='POST']");
		});
	}

	jQuery(window).on('load', function() {
		appendImageInputs();
	})

	/**
	 * Disables resizing on all textarea elements to prevent content from being
	 * truncated during PDF generation.
	 */
	function disableTextareaResize() {
		if (document.getElementById("eform-disable-textarea-resize")) {
			return;
		}

		const style = document.createElement("style");
		style.id = "eform-disable-textarea-resize";
		style.textContent = "textarea { resize: none !important; }";
		document.head.appendChild(style);
	}

	function handleEmailPrivilege() {
		// Get the value of the element with ID 'hasEmailPrivilege'
		const hasEmailPrivilege = document.getElementById('hasEmailPrivilege');

		if (hasEmailPrivilege) {
			const value = hasEmailPrivilege.value.toLowerCase();
			if (value === 'false') {
				// If 'hasEmailPrivilege' is false, hide the 'remoteEmailButton'
				document.getElementById('remoteEmailButton').style.display = 'none';
			}
		}
	}
