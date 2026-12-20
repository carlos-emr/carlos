class FormsTimedAutosave {

    constructor(formId, autosaveInterval, saveEndpointUrl, validationMethod, validationFailedMessage, messageDivName, promptSaveOnClose = false) {
        let formElement = document.getElementById(formId);
        if (!formElement) {
            console.error(`FormsTimedAutosave: formElement \'${formId}\' does not exist`)
        }
        this.formElement = formElement;
        this.idleTime = 0;
        this.changed = false;
        this.changeVersion = 0;
        this.saving = false;
        this.manualPending = false;
        this.saveBlocked = '';
        this.saveEndpointUrl = saveEndpointUrl;
        this.messageDivName = messageDivName;
        this.validationMethod = validationMethod;
        this.validationFailedMessage = validationFailedMessage;
        this.lastsavedDateString = "";

        // bind events
        let boundTimerIncrement = this.timerIncrement.bind(this);
        this.idleInterval = setInterval(boundTimerIncrement, autosaveInterval);
        let boundFormChangedEvent = this.formChangedEvent.bind(this);
        this.formElement.addEventListener('input', boundFormChangedEvent);
        this.formElement.addEventListener('change', boundFormChangedEvent);
        this.formElement.addEventListener('keydown', boundFormChangedEvent);

        if (promptSaveOnClose) {
            let boundPromptSaveBeforeClose = this.promptSaveBeforeClose.bind(this);
            window.addEventListener('beforeunload', boundPromptSaveBeforeClose);
        }

        // Zero the idle timer on change
        this.formElement.addEventListener('dataChanged', () => {
            this.idleTime = 0;
        });
    }

    timerIncrement() {
        this.idleTime += 1;
        if (this.idleTime > 1 && this.hasEdits()) {
            this.saveForm();
        }
    }

    saveForm() {
        if (this.saveBlocked || this.saving) return;
        if (this.validationMethod()) {
            this.sendRequest();
        } else {
            let lastSavedText = this.lastsavedDateString ? ' Last autosaved at ' + this.lastsavedDateString : "";
            this.setMessageDivs(`${this.validationFailedMessage}${lastSavedText}`);
        }
    }

    promptSaveBeforeClose(event) {
        if (this.manualPending || this.hasEdits()) {
            event.preventDefault();
            event.returnValue = true; // any non-null return value causes browser to prompt user
        }
    }

    sendRequest() {
        // A slow save must not start another snapshot on every timer tick.
        if (this.saveBlocked || this.saving) return;
        this.saving = true;
        try {
            this.sendSnapshot();
        } catch (error) {
            this.onSendRequestError();
            if (!this.captureRevision) throw error;
        }
    }

    sendSnapshot() {
        const httpRequest = new XMLHttpRequest();
        const formData = new FormData(this.formElement);
        const acknowledge = this.prepareRevision(formData);
        formData.append('submit', 'autosaveAjax');

        // bind events
        let onSendRequestSuccessEvent = event => this.onSendRequestSuccess(event, acknowledge);
        httpRequest.addEventListener('load', onSendRequestSuccessEvent);
        let onSendRequestErrorEvent = this.onSendRequestError.bind(this);
        httpRequest.addEventListener('error', onSendRequestErrorEvent);
        httpRequest.addEventListener('abort', onSendRequestErrorEvent);
        httpRequest.addEventListener('timeout', onSendRequestErrorEvent);

        httpRequest.open('POST', this.saveEndpointUrl);
        httpRequest.timeout = 60000;
        if ([...formData.values()].some(value => typeof value !== 'string')) {
            httpRequest.send(formData);
        } else {
            // Rourke has hundreds of text/check fields. Use the same encoding as
            // manual Save so these fields do not exceed the multipart part limit.
            httpRequest.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded;charset=UTF-8');
            httpRequest.send(new URLSearchParams(formData).toString());
        }
    }

    formChangedEvent(event) {
        // Keyboard navigation and activating Print do not edit an answer.
        if (this.captureRevision && event?.type === 'keydown') return;
        this.changeVersion += 1;
        this.changed = true;
    }

    // Shortcuts and imports can assign values directly, without an input event.
    // Compare only named answer controls. Do not serialize FormData again: its
    // choice filters intentionally omit unconfirmed defaults.
    captureControls() {
        const fields = Array.from(this.formElement.elements)
            .filter(field => field.name && !['hidden', 'button', 'submit', 'reset'].includes(field.type))
            .map(field => [field, field.value, field.checked]);
        const version = this.changeVersion;
        return () => version === this.changeVersion &&
            fields.every(([field, value, checked]) => field.value === value && field.checked === checked);
    }

    hasEdits() {
        if (!this.changed && this.matchesSaved && !this.matchesSaved()) this.changed = true;
        return this.changed;
    }

    prepareRevision(data) {
        const version = this.changeVersion;
        if (!this.captureRevision) return () => this.changeVersion === version;
        const unchanged = this.captureControls();
        const apply = this.captureRevision(data);
        // Only a validated receipt can advance the controls and reveal saved reports.
        return id => {
            apply(id);
            this.matchesSaved = unchanged;
            for (const space of this.formElement.querySelectorAll('[data-graph-placeholder]')) space.remove();
            for (const link of this.formElement.querySelectorAll('[data-saved-graph][hidden]')) {
                link.hidden = false;
            }
            return unchanged();
        };
    }

    reportBlocked() {
        if (this.actionPending()) return true;
        return this.hasEdits() && !window.confirm(this.formElement.dataset.savedReport);
    }

    // A timed writer returns a query for the current editor. Reject ambiguous
    // revisions before changing the URL, the hidden form fields or the choice baseline.
    validRevision(data) {
        const query = data.newNewUrl;
        if (data.newFormId > 2_147_483_647 || !query.startsWith('?') || query.includes('#')) return false;
        const params = new URLSearchParams(query);
        const ids = params.getAll('formId');
        const field = name => this.formElement.elements.namedItem(name)?.value;
        return ids.length === 1 && ids[0] === String(data.newFormId) && ids[0] !== field('formId')
            && new Set(params.keys()).size === params.size
            && (!params.has('demographic_no') || params.get('demographic_no') === field('demographic_no'))
            && (!params.has('formname') || params.get('formname') === field('form_class'));
    }

    onSendRequestSuccess(event, acknowledge) {
        const stale = event.target.status === 409 && event.target.getResponseHeader('X-Native-Reopen') === '1';
        if (stale && this.captureRevision) return this.stopWrites(this.formElement.dataset.staleAutosave);
        if (stale && this.showAdvice(this.formElement.dataset?.staleAutosave)) {
            clearInterval(this.idleInterval);
            this.changed = true;
            this.saving = false;
            return;
        }
        try {
            // Gateways and expired sessions can answer an autosave with HTML.
            // Only an explicit successful acknowledgement may clear the warning.
            if (event.target.status < 200 || event.target.status >= 300) throw new Error('Autosave failed');
            const data = JSON.parse(event.target.responseText);
            if (!data || data.success !== true || !Number.isSafeInteger(data.newFormId) || data.newFormId <= 0
                || typeof data.newNewUrl !== 'string' || !data.newNewUrl
                || typeof data.formAutosaveDate !== 'string' || !data.formAutosaveDate) throw new Error('Autosave failed');
            if (this.captureRevision && !this.validRevision(data)) throw new Error('Invalid autosave revision');
            window.history.replaceState({fromId: data['newFormId']}, '', data['newNewUrl']);
            this.changed = !acknowledge(data.newFormId);
            this.lastsavedDateString = data['formAutosaveDate'];
            this.setMessageDivs(`Autosaved at ${this.lastsavedDateString}${this.changed ? '. New changes are still unsaved.' : ''}`);
            this.saving = false;
        } catch (error) {
            this.onSendRequestError();
        }
    }

    actionPending() {
        if (!this.saving) return false;
        this.announce(this.formElement.dataset.pendingSave);
        return true;
    }

    manualBlocked() {
        if (!this.saveBlocked) return this.actionPending();
        this.announce(this.saveBlocked);
        return true;
    }

    stopWrites(message) {
        clearInterval(this.idleInterval);
        this.saveBlocked = message;
        this.changed = true;
        this.saving = false;
        this.announce(message);
    }

    // Manual requests use the existing form action and the CSRF-aware CARLOS transport.
    // Build the choice baseline from the same filtered fields the server will receive.
    manualSnapshot(action) {
        const endpoint = NativeTools.local(this.saveEndpointUrl);
        if (!endpoint.endsWith('/form/formname') || !['save', 'exit'].includes(action)) {
            throw new Error('Invalid form action');
        }
        const form = this.formElement;
        const data = new FormData(form);
        const params = new URLSearchParams();
        for (const [key, value] of data) {
            if (typeof value !== 'string') throw new Error('Invalid form part');
            params.append(key, value.replaceAll(/\r\n?|\n/g, '\r\n'));
        }
        // The legacy redirect has no appointment parameter. Keep it in the POST.
        const expected = new URLSearchParams({submit: action});
        for (const name of ['demographic_no', 'formId', 'form_link']) {
            if (params.getAll(name).length !== 1 || !params.get(name)) throw new Error('Missing form identity');
            expected.set(name, params.get(name));
        }
        return {endpoint, url: endpoint + '?submit=' + action, params, expected,
            acknowledge: this.prepareRevision(data)};
    }

    static manualReceipt(request, snapshot) {
        const type = request.getResponseHeader('Content-Type')?.split(';')[0].trim().toLowerCase();
        if (request.status < 200 || request.status >= 300 || type !== 'application/json'
            || request.responseURL !== new URL(snapshot.url, location.origin).href) {
            throw new Error('Missing save receipt');
        }
        const result = JSON.parse(request.responseText);
        NativeManualSave.verify(result, snapshot.expected, snapshot.endpoint);
        return result;
    }

    async submitManual(action, restore) {
        if (this.manualBlocked()) return;
        const form = this.formElement;
        this.saving = true;
        this.manualPending = true;
        let snapshot;
        let result;
        try {
            if (!form.dispatchEvent(new SubmitEvent('submit', {bubbles: true, cancelable: true}))) {
                throw new Error('Submission cancelled');
            }
            snapshot = this.manualSnapshot(action);
            form.inert = true;
            const request = await NativeTools.request(snapshot.url, snapshot.params, {manual: true});
            if (request.status === 409 && request.getResponseHeader('X-Native-Reopen') === '1') {
                return this.stopWrites(form.dataset.staleSave);
            }
            result = FormsTimedAutosave.manualReceipt(request, snapshot);
        } catch {
            // A request may have committed even if the reply was lost. Never replay it.
            if (snapshot) return this.stopWrites(form.dataset.unconfirmedSave);
            clearInterval(this.idleInterval);
            this.changed = true;
            this.announce(form.dataset.failedSave);
            return;
        } finally {
            form.inert = false;
            this.saving = false;
            this.manualPending = false;
            restore?.();
        }
        this.finishManual(snapshot, result);
    }

    finishManual(snapshot, result) {
        const messages = this.formElement.dataset;
        clearInterval(this.idleInterval);
        if (!snapshot.acknowledge(result.formId)) {
            this.changed = true;
            this.announce(messages.newerEdits);
            return;
        }
        this.changed = false;
        this.saveBlocked = messages.savedForm;
        this.setMessageDivs(messages.savedForm);
        try {
            if (result.action === 'exit') window.completeEncounterForm(window, String(result.patient), '');
            else location.assign(result.redirect);
        } catch {
            // The save was acknowledged even if the window could not close or navigate.
            this.announce(messages.savedForm);
        }
    }

    announce(message) {
        if (!this.showAdvice(message)) window.alert(message);
    }

    showAdvice(message) {
        if (!message) return false;
        const notices = Array.from(document.getElementsByName(this.messageDivName));
        for (const notice of notices) {
            notice.setAttribute('role', 'alert');
            notice.innerText = message;
        }
        return notices.some(notice => notice.getClientRects().length > 0);
    }

    onSendRequestError(event) {
        if (this.captureRevision) return this.stopWrites(this.formElement.dataset.unconfirmedSave);
        this.saving = false;
        this.changed = true;
        this.setMessageDivs('Autosave failed. Your changes are still unsaved. Use Save or try again.');
    }

    setMessageDivs(message) {
        let divs = document.getElementsByName(this.messageDivName);
        for (let i = 0; i < divs.length; i++) {
            divs[i].innerText = message;
        }
    }

    setChangedFalse() {
        this.changed = false;
    }
}
