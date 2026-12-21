/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
'use strict';

/** Render the signed observation worksheet and submit explicit edits to its established controller. */
SpecializedViews.register('vascular-tracker', ({form, model, context, record, readOnly, sheet, status}) => {
    const plan = context.worksheet;
    if (!plan?.shared || !context.sparse || !plan.conditional?.length || !plan.regions?.length ||
            !context.controller.operations.includes('save') || !context.controller.operations.includes('exit')) {
        throw new Error('Missing observation contract');
    }
    context.labels = {...context.labels, save: plan.updateLabel};
    const view = new FormView(model, {action, change, toggle, clearChoice});
    view.build(readOnly);
    view.refresh(record);
    const changes = new NativeChanges(view, record, () => {});
    // Examination dates and notes describe a whole group. They remain editable when the
    // clinician opens an inactive section, while its result controls still require a diagnosis.
    const shared = new Set(Object.keys(plan.shared).flatMap(name => [name + 'Date', name + 'Comments']));
    const initialValues = new Map();
    const conditions = plan.conditional.map(({any, keys, region}) => {
        for (const key of any) initialValues.set(key, view.read(key));
        const results = [];
        for (const key of keys) {
            if (shared.has(key)) initialValues.set(key, view.read(key));
            else results.push(key);
        }
        return {any, keys: results, region};
    });
    const regions = new Map([...sheet.querySelectorAll('[data-region]')].map(node => [node.dataset.region, node]));
    if (regions.size !== plan.regions.length || !plan.regions.every(name => regions.has(name))) {
        throw new Error('Unbound observation regions');
    }
    for (const [key, caption] of Object.entries(plan.captions)) {
        const field = view.inputs.get(key);
        let suffix = '';
        if (field.type === 'radio') suffix = key.endsWith('_2') ? ', No' : ', Yes';
        else if (key.endsWith('Comments_')) suffix = ', Comments';
        else if (key.endsWith('Date_')) suffix = ', Observation date';
        if (caption) field.setAttribute('aria-label', caption + suffix);
    }
    let details = false;
    let saving = false;
    let blocked = false;
    let submission = null;
    function showDetails(expanded) {
        details = expanded;
        for (const name of plan.expanded) regions.get(name).hidden = !expanded;
        for (const name of plan.collapsed) regions.get(name).hidden = expanded;
    }
    function toggle(sections) {
        for (const name of sections) {
            if (name === 'details') showDetails(!details);
            else {
                const target = regions.get(name);
                target.hidden = !target.hidden;
            }
        }
    }
    function dependencies() {
        const disabled = new Set();
        for (const {any, keys, region} of conditions) {
            const enabled = any.some(key => view.read(key));
            regions.get(region).hidden = !enabled;
            if (!enabled) for (const key of keys) disabled.add(key);
        }
        if (view.read(plan.negative.when)) for (const key of plan.negative.disable) disabled.add(key);
        for (const [key, input] of view.inputs) input.disabled = readOnly || disabled.has(key);
    }
    function change(key) {
        changes.change(key);
        if (key === plan.negative.when && view.read(key)) {
            for (const choice of plan.negative.set) {
                view.inputs.get(choice).checked = true;
                changes.change(choice);
            }
            for (const choice of plan.negative.disable) {
                if (view.read(choice)) clearChoice(choice);
            }
        }
        const type = model.fields.get(key).type;
        if (type === 'radio' || type === 'checkbox') dependencies();
    }
    function clearChoice(key) {
        if (readOnly || !plan.clear.includes(key)) return;
        const group = model.fields.get(key).group;
        const choices = model.groups.get(group);
        if (!choices.some(member => changes.editable(member))) return;
        for (const member of choices) {
            view.inputs.get(member).checked = false;
            changes.mark(member);
        }
        view.decorate(group, {});
        dependencies();
    }
    function hidden(name, value) {
        const input = document.createElement('input');
        input.type = 'hidden';
        input.name = name;
        input.value = value;
        form.append(input);
        return input;
    }
    function showError(message) {
        status.hidden = false;
        status.classList.replace('alert-info', 'alert-danger');
        status.textContent = [message, ...(context.validationErrors ?? [])].join(' ');
        status.scrollIntoView({block: 'nearest'});
    }
    function dirty() {
        return blocked || changes.pending.size > 0 || Boolean(context.validationErrors?.length);
    }
    function closeWindow() {
        if (!dirty() || window.confirm('Close this form without saving your changes?')) {
            saving = true;
            window.close();
            if (!window.closed) {
                saving = false;
                window.alert('Close this tab to return to the chart.');
            }
        }
    }
    function activeObservations(patch) {
        // Restoring the displayed value must preserve historical flag spellings and differing
        // member values. A rejected submission still carries the clinician's pending edits.
        for (const [key, initial] of initialValues) {
            if (!changes.initialPatchKeys.has(key) && patch[key] === initial) delete patch[key];
        }
        for (const {any, keys} of conditions) {
            if (any.some(key => view.read(key))) continue;
            for (const key of keys) {
                if (Object.hasOwn(patch, key) && patch[key] === (record[key] ?? '')) delete patch[key];
            }
            if (keys.some(key => Object.hasOwn(patch, key))) {
                window.alert('Edited observations are inactive. Re-enable the applicable diagnosis and review them before saving.');
                return false;
            }
        }
        return true;
    }
    function blockSubmission(message) {
        blocked = true;
        form.inert = false;
        for (const button of form.querySelectorAll('button[data-action=save],button[data-action=saveExit]')) {
            button.disabled = true;
        }
        showError(message + ' Keep this window open and check the latest record in the chart before continuing.');
    }
    function declined(result) {
        if (result.errors) {
            context.validationErrors = result.errors;
            form.inert = false;
            showDetails(true);
            showError('No changes were saved.');
        } else {
            blockSubmission(result.warning || 'CARLOS could not confirm the save.');
        }
    }
    function accepted(receipt, later, target, endpoint) {
        const exit = receipt.action === 'exit';
        if (exit ? receipt.reference !== 'See Vascular Tracker Template' : Object.hasOwn(receipt, 'reference')) {
            blockSubmission('CARLOS could not confirm the save.');
            return;
        }
        blocked = true;
        status.hidden = true;
        const id = String(receipt.formId);
        // A successful receipt consumes the editor even when the popup cannot close.
        const message = 'Saved revision ' + id + '. ';
        try {
            const edits = later();
            if (edits.length) {
                showError(message + 'Later changes may be unsaved. Keep this window open and review these entries against the chart.');
                NativeWorksheetSave.laterAnswers(status, edits);
                return;
            }
            saving = true;
            if (exit) {
                window.completeEncounterForm(window, String(receipt.patient), receipt.reference, target);
                const recovery = document.getElementById('encounterFormRecovery');
                if (recovery && !recovery.hidden) recovery.scrollIntoView({block: 'nearest'});
            } else {
                const next = new URL('SetupForm', location.origin + endpoint);
                next.search = new URLSearchParams({formName: 'VTForm', formId: id, demographic_no: String(receipt.patient)});
                location.replace(next.href);
            }
        } catch {
            saving = false;
            showError(message + 'Keep this window open. Reopen the saved revision from the chart and verify your entries.');
        }
    }
    async function submitChanges(name, patch) {
        const command = name === 'saveExit' ? 'exit' : 'save';
        const inputs = [
            hidden('value(formName)', 'VTForm'),
            hidden('demographic_no', String(context.patient)),
            hidden('formId', String(context.source)),
            hidden('submit', command),
            hidden('nativeRevision', String(context.revision)),
            hidden('nativePatch', JSON.stringify(patch))
        ];
        let dispatched = false;
        try {
            submission = new SubmitEvent('submit', {bubbles: true, cancelable: true});
            const later = NativeManualSave.observe(view, changes);
            const target = window.encounterTarget?.(window) ?? null;
            if (!form.reportValidity()) return showError('Review the form and try again. Your changes are unsaved.');
            // Preserve the ordinary submit hooks, including token refresh and cancellation.
            if (!form.dispatchEvent(submission)) return showError('Submission cancelled. Your changes have not been saved.');
            const endpoint = NativeTools.local(form.getAttribute('action'));
            if (!endpoint.endsWith('/form/SubmitForm')) throw new Error('Invalid observation route');
            form.inert = true;
            context.validationErrors = [];
            dispatched = true;
            const result = await NativeWorksheetSave.send(form, context, command);
            if (result.receipt) accepted(result.receipt, later, target, endpoint);
            else declined(result);
        } catch {
            if (dispatched) blockSubmission('CARLOS could not confirm the save.');
            else showError('Could not submit this form. Your changes are unsaved.');
        } finally {
            for (const input of inputs) input.remove();
            submission = null;
        }
    }

    function action(name) {
        if (saving || submission) return;
        if (name === 'browserPrint') return view.printScreen();
        const {patch} = changes.snapshot();
        if (name === 'exit') return closeWindow();
        if (readOnly || blocked || !['save', 'saveExit'].includes(name)) return;
        if (!activeObservations(patch)) return;
        if (name === 'saveExit' && !window.confirm('Are you sure you wish to save and close this window?')) return;
        return submitChanges(name, patch);
    }
    form.addEventListener('submit', event => {
        if (readOnly || blocked || event !== submission) event.preventDefault();
    });
    window.addEventListener('beforeunload', event => {
        if (!saving && (submission || dirty())) {
            event.preventDefault();
            event.returnValue = '';
        }
    });
    window.addEventListener('beforeprint', () => view.beforePrint());
    window.addEventListener('afterprint', () => view.afterPrint());
    showDetails(Boolean(context.validationErrors?.length));
    dependencies();
    if (context.validationErrors?.length) showError('No changes were saved.');
});
