// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
// Install listeners on the controls present in this rendering, including JSP fragments.
// A body load event is delivered to window.
(function () {
    function bind(eventName, action, listener) {
        const selector = '[data-record-' + eventName + '="' + action + '"]';
        document.querySelectorAll(selector).forEach(control => {
            const target = control === document.body && eventName === 'load' ? window : control;
            target.addEventListener(eventName, listener);
        });
    }

    document.querySelectorAll('[data-popup]').forEach(link => {
        link.addEventListener('click', function (event) {
            event.preventDefault();
            const { popup: kind, height, width, popupUrl, window: target } = this.dataset;
            const url = popupUrl || this.href;
            const args = [Number(height), Number(width), url];
            switch (kind) {
                case 'page': popupPage(...args); break;
                case 'chart': popupEChart(...args); break;
                case 'prescription': popupOscarRx(...args); break;
                case 'named': popup(...args, target); break;
                default: throw new Error('Unknown record popup');
            }
        });
    });

    bind('click', 'referral-search', function (event) {
        event.preventDefault();
        referralScriptAttach2('r_doctor_ohip', 'r_doctor');
    });
    bind('blur', 'parse-h-i-nfor-v-c', function () {
        parseHINforVC();
    });
    bind('blur', 'up-case-ctrl', function () {
        upCaseCtrl(this);
    });
    bind('change', 'check-title-sex', function () {
        checkTitleSex(this.value);
    });
    bind('change', 'date', function () {
        parseDateField(this.dataset.field);
    });
    bind('change', 'is-postal-code', function () {
        isPostalCode();
    });
    bind('change', 'is-postal-code2', function () {
        isPostalCode2();
    });
    bind('change', 'referral', function () {
        this.form.elements.r_doctor_ohip.value = this.selectedOptions[0]?.dataset.referralNo || '';
    });
    bind('change', 'roster', function () {
        checkRosterStatus2();
        updateEnrolledTo();
    });
    bind('change', 'search-mode', function () {
        if (this.value === 'search_dob') document.titlesearch.keyword.value = '';
    });
    bind('change', 'sync-input-dob-parts', function () {
        syncInputDobParts();
    });
    bind('change', 'update-paper-archive', function () {
        updatePaperArchive();
    });
    if (document.getElementById('paper_chart_archived')?.dataset?.phonePostback !== undefined) {
        updatePaperArchive();
    }
    bind('change', 'update-patient-status-date', function () {
        updatePatientStatusDate();
    });
    bind('click', 'back', function (event) {
        event.preventDefault();
        history.back();
    });
    bind('click', 'clear-consent', function () {
        consentClearBtn(this.dataset.consent);
    });
    bind('click', 'close', function () {
        if (this.dataset.activeSections) {
            showHideMobileSections(this.dataset.activeSections.split(','));
        } else {
            window.close();
        }
    });
    bind('click', 'inbox', function (event) {
        event.preventDefault();
        window.open(this.href, '_blank', 'resizable=yes,status=yes,scrollbars=yes');
    });
    bind('click', 'new-status', function () {
        newStatus();
    });
    bind('click', 'new-status1', function () {
        newStatus1();
    });
    // The personal editor submits natively, unless onSave refuses. The professional editor uses a button
    // and submits from onSave only after validation.
    bind('click', 'on-save', function (event) {
        if (onSave() === false) event.preventDefault();
    });
    bind('click', 'open', function () {
        window.open(this.dataset.url);
    });
    bind('click', 'provider', function () {
        location.href = this.dataset.url;
    });
    bind('click', 'reset-search', function () {
        document.titlesearch.keyword.value = '';
        document.titlesearch.submit();
    });
    bind('click', 'return-to-opener', function () {
        try {
            if (window.opener && !window.opener.closed) {
                window.opener.location.reload();
                window.close();
                return;
            }
        } catch (error) {
            // An opener from a different origin cannot be reloaded here.
        }
        if (history.length > 1) history.back();
        else window.close();
    });
    bind('click', 'search-all', function () {
        searchAll();
    });
    bind('click', 'search-inactive', function () {
        searchInactive();
    });
    bind('click', 'search-out-of-domain', function () {
        searchOutOfDomain();
    });
    bind('click', 'sections', function () {
        showHideMobileSections(this.dataset.sections.split(','));
    });
    bind('click', 'swipe', function () {
        window.demographicSwipePopup = window.open(this.dataset.url, '_blank',
            'scrollbars=yes,resizable=yes,width=720,height=480');
    });
    bind('click', 'validate-h-c', function () {
        validateHC();
    });
    bind('focus', 'auto-fill-hin', function () {
        autoFillHin();
    });
    bind('input', 'search-date', function () {
        if (document.titlesearch.search_mode.value === 'search_dob') formatDateInput(this);
    });
    bind('keyup', 'search-date', function () {
        if (document.titlesearch.search_mode.value === 'search_dob') formatDateInput(this);
    });
    // A successful save returns a new document. Closing it during parsing aborts
    // the shared logout script that the response filter appends to the document.
    bind('load', 'contact-saved', function () {
        const notice = document.getElementById('contactRefreshUnavailable');
        try {
            if (!window.opener || window.opener.closed) {
                notice.hidden = false;
                return;
            }
            window.opener.location.reload();
        } catch (error) {
            // The opener may have navigated to another origin while this form was open.
            notice.hidden = false;
            if (error.name !== 'SecurityError') throw error;
            return;
        }
        window.close();
    });
    bind('load', 'record', function () {
        setfocus();
        checkONReferralNo();
        checkRosterStatus2();
    });
    bind('load', 'resize-frame', function () {
        this.height = 0;
        this.height = Math.max(800, this.contentDocument.body.offsetHeight);
    });
    bind('load', 'setfocus', function () {
        setfocus();
    });
    bind('load', 'start', function () {
        start();
    });
    bind('mouseover', 'consent-help', function () {
        nhpup.popup(this.dataset.description, { width: 350 });
    });
    bind('pointerdown', 'check-phone', function (event) {
        if (event.button === 0 && window.carlosPhoneInput && !window.carlosPhoneInput.check(this.form)) {
            event.preventDefault();
        }
    });
    bind('submit', 'a-submit', function (event) {
        if (aSubmit() === false) event.preventDefault();
    });
    bind('submit', 'check-type-in', function (event) {
        if (checkTypeIn() === false) event.preventDefault();
    });
    bind('submit', 'check-type-in-edit', function (event) {
        if (checkTypeInEdit() === false) event.preventDefault();
    });
    bind('submit', 'verify-input', function (event) {
        if (verifyInput() === false) event.preventDefault();
    });
})();
