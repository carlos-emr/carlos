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

// The host authorizes the route, definition digest, record, patient and operation.
// These checks provide immediate feedback. The server validates again before append.
(async () => {
    const form = document.getElementById('native-form');
    const status = document.getElementById('status');
    const header = name => form.elements.namedItem(name);
    let sending = false;
    let unconfirmed = false;
    let retainedDraft = false;
    let permitted = false;
    let autosaving = false;
    let reporting = false;
    let leaving = false;
    let timer;
    function message(text, error = false) {
        status.classList.toggle('alert-danger', error);
        status.classList.toggle('alert-info', !error);
        status.hidden = false;
        status.textContent = text;
    }
    function stop(text) {
        message(text, true);
        permitted = false;
        form.inert = true;
        clearInterval(timer);
    }
    function hidden(name) {
        const input = element('input');
        input.type = 'hidden';
        input.name = name;
        form.append(input);
        return input;
    }
    form.addEventListener('submit', event => {
        if (!permitted || sending || autosaving || form.inert) {
            event.preventDefault();
            return;
        }
        permitted = false;
        sending = true;
    });
    try {
        const data = JSON.parse(document.getElementById('structured-data').dataset.payload);
        const {record, context, readOnly, images, banner} = data;
        const model = {...Definition.load(data.definition), context, images, banner};
        const {actions} = model.definition;
        checkRecord();
        bindContext();
        function checkRecord() {
            if (typeof readOnly !== 'boolean' || model.historicalOnly || !actions || !record || !context ||
                    (context.sparse !== undefined && typeof context.sparse !== 'boolean') ||
                    (!context.sparse && (context.autosave || context.pageNumber)))
                throw new Error('Unsupported form');
            for (const [key, field] of model.fields) {
                const value = record[key];
                const flag = ['checkbox', 'radio'].includes(field.type);
                if ((!context.sparse && !['checkbox', 'text', 'textarea'].includes(field.type)) ||
                        (value != null && typeof value !== (flag ? 'boolean' : 'string')))
                    throw new Error('Unexpected binding');
            }
        }
        function bindContext() {
            for (const key of context.dateKeys ?? []) {
                const field = model.fields.get(key);
                if (field?.type !== 'text' || (field.valueType && field.valueType !== 'date'))
                    throw new Error('Invalid date field');
                field.valueType = 'date';
            }
            NativeCalendar.restrict(model.fields, context.storageDateRange);
            if (context.appointmentNo !== undefined) {
                if (!Number.isSafeInteger(context.appointmentNo) || context.appointmentNo < 1)
                    throw new Error('Invalid appointment');
                hidden('appointmentNo').value = String(context.appointmentNo);
            }
        }
        const patch = context.sparse ? hidden('nativePatch') : null;
        const {variant, routed, dirtyOnly, confirmPage, spread, extra, catalogue, report} = configureReports();
        function configureReports() {
            const mode = context.geometry?.navigation?.mode;
            const variant = mode === 'variant';
            const routed = mode === 'routed';
            const dirtyOnly = routed && context.geometry.navigation.dirtyOnly;
            const confirmPage = routed || mode === 'links' || mode === 'pager' || variant;
            const spread = mode === 'spread';
            const extra = mode === 'links' || spread ? context.geometry.navigation.secondary ?? [] : [];
            const guideReport = !spread && extra.length > 0;
            verifyGuide(extra, spread, guideReport);
            const documentReport = (routed || mode === 'single' || mode === 'pager' || variant || guideReport || spread) && actions.includes('browserPrint');
            if (context.reportAction !== undefined && (!documentReport || !patch || context.autosave ||
                    !['printall', 'preview', 'browser', 'catalogue'].includes(context.reportAction))) throw new Error('Invalid report action');
            if (documentReport && !readOnly && !context.reportAction) throw new Error('Missing report action');
            const catalogue = context.reportAction === 'catalogue';
            if (catalogue !== Boolean(context.catalogues) || catalogue !== (context.geometry?.navigation.surface === 'catalogue'))
                throw new Error('Missing catalogue action');
            if (documentReport && readOnly && !context.printUrl && !catalogue)
                context.labels = {...context.labels, browserPrint: 'Print screen'};
            const report = documentReport && !catalogue && !readOnly && context.reportAction !== 'browser' ? new NativeReport(status) : null;
            return {variant, routed, dirtyOnly, confirmPage, spread, extra, catalogue, report};
        }
        function verifyGuide(extra, spread, guideReport) {
            if (spread && (extra.length !== 1 || extra[0] !== 'about' || !context.aboutUrl ||
                    context.reportAction !== 'preview' || !actions.includes('browserPrint')))
                throw new Error('Incomplete combined guide');
            if (!Array.isArray(extra) || guideReport !== Boolean(context.introduction) ||
                    guideReport && (extra.length !== 2 || extra[0] !== 'printAll' || extra[1] !== 'about' ||
                        !actions.includes('browserPrint') || context.reportAction !== 'preview' ||
                        !Array.isArray(context.introduction) || !context.introduction.length))
                throw new Error('Incomplete guide reports');
        }
        const view = new FormView(model, {
            action: dispatch, navigate, step, growthPrint, pageReport,
            preview: page => {
                const url = context.pageUrls[page - 1];
                tools.popup(url + (url.includes('?') ? '&' : '?') + 'view=1');
            },
            catalogue: (target, code) => catalogues.insert(target, code),
            change: key => changes.change(key),
            reset: keys => changes.reset(keys),
            calculate: key => changes.calculate(key),
            date: (key, action) => tools.date(key, action),
            help: node => tools.help(node),
            age: () => tools.showAge(),
            about: () => tools.popup(context.aboutUrl, true),
            report: key => tools.report(key),
            referral: () => tools.referral.open(),
            provider: key => tools.directory.open(key),
            sync: () => tools.directory.sync(),
            savedPrint: () => NativePreview.saved(changes, data.issues),
            consult: () => tools.popup(context.consultationUrl, false, 'width=960,height=700,scrollbars=yes,resizable=yes'),
            planner: () => tools.popup(context.plannerUrl, false, 'width=950,height=700,scrollbars=yes,resizable=yes')
        });
        view.build(readOnly);
        const refresh = NativeChartRefresh.review(model, readOnly);
        view.refresh(refresh ? {...record, ...refresh.changes} : record);
        const warnings = Object.entries(data.issues ?? {}).filter(([key, code]) =>
            code !== 'null' && !(refresh && Object.hasOwn(refresh.changes, key))).map(([key, code]) => {
            if (!model.fields.has(key)) throw new Error('Unknown historical binding');
            const flag = ['checkbox', 'radio'].includes(model.fields.get(key).type);
            if (code === 'conflict') return {keys: [key], reason: 'Conflicting stored selections', editable: true};
            return {keys: [key], reason: flag
                ? 'Unrecognized stored selection. Verify the original answer before replacing it'
                : 'Stored text requires review (' + code + ')', editable: true};
        });
        view.warnings(warnings, new Set(warnings.map(issue => issue.keys[0])));
        let idle = 0;
        const accepted = new Set();
        const changes = new NativeChanges(view, record, key => {
            accepted.delete(model.fields.get(key).page);
            idle = 0;
            if (context.pageNumber) dirtyControls(true);
        });
        const catalogues = catalogue ? new NativeCatalogues(changes) : null;
        const tools = new NativeTools(form, changes, message);
        const growth = context.growth ? new NativeGrowth(tools) : null;
        const commands = routed ? new NativeRecordCommands(tools) : null;
        if (context.labRows || context.labSuggestions || context.labWarning) {
            NativeLabRows.prepare(changes, header('formId').value !== '0');
        }
        if (context.pageNumber) dirtyControls(false);
        bindCalendars();
        function bindCalendars() {
            for (const key of context.dateKeys ?? []) {
                if (!view.inputs.has(key) || model.fields.get(key)?.valueType !== 'date')
                    throw new Error('Unknown date control');
                if ((view.geometry?.calendars ?? model.calendars).has(key)) continue;
                const button = makeButton('', 'calendar-days', () => tools.date(key, 'calendar'), 'date-tool');
                button.disabled = !changes.editable(key);
                button.dataset.target = key;
                button.setAttribute('aria-label', 'Set ' + key);
                view.inputs.get(key).after(button);
            }
        }
        const interactions = new NativeActions(changes);
        const rehab = context.rehab ? new NativeRehab(changes, context.rehab) : null;
        view.geometry?.verifyActions();
        function dirtyControls(dirty) {
            if (confirmPage && !dirtyOnly) return;
            for (const button of form.querySelectorAll('[data-action]')) {
                const action = button.dataset.action;
                if (['save', 'saveExit'].includes(action)) button.disabled = !dirty;
                if (action === 'exit') button.disabled = dirty;
            }
        }
        const confirmIncomplete = () => window.confirm('You have not filled in all the question(s). Are you sure you want to continue?');
        function checkPage(page, action) {
            if (view.readOnly || accepted.has(page) || !changes.incomplete(action, page)) return true;
            view.select(page - 1);
            if (!confirmIncomplete()) return false;
            accepted.add(page);
            return true;
        }
        function highlight(error) {
            for (const key of error.keys ?? [error.key]) {
                for (const input of view.controls(key)) input.setAttribute('aria-invalid', 'true');
            }
        }
        function step(delta) {
            const next = view.index + delta;
            if (sending || form.inert || next < 0 || next >= view.panels.length) return;
            if (delta > 0 && !view.readOnly) {
                const error = rehab?.validate(view.index + 1)
                    ?? changes.validationError(header('formId').value === '0', view.index + 1)
                    ?? interactions.conflict(view.index + 1);
                if (error) {
                    highlight(error);
                    if (!error.cancelled) window.alert(error.message);
                    return view.focus(error.key);
                }
                if (!checkPage(view.index + 1)) return;
            }
            view.select(next);
            window.scrollTo(0, 0);
        }
        function navigate(page) {
            if (sending || autosaving || form.inert || context.pageNumber === page) return;
            if (variant && !context.alternateUrl) return;
            if (changes.pending.size) {
                if (window.confirm('Would you like to save the changes made on this page first?'))
                    return dispatch('save', page);
                if (!window.confirm('Discard the unsaved changes on this page?')) return;
            }
            leaving = true;
            location.assign(NativeTools.local(variant ? context.alternateUrl : context.pageUrls[page - 1]));
        }
        function confirmPages(action) {
            const original = view.index;
            for (let page = 1; page <= view.panels.length; page++) if (!checkPage(page, action)) return false;
            view.select(original);
            return !changes.incomplete(action, 0) || Boolean(confirmIncomplete());
        }
        function recordRanges() {
            header('confirmedRanges')?.remove();
            if (rehab.confirmed.size) {
                // The server checks this list against Java's natural String order, independent of locale.
                const fields = Array.from(rehab.confirmed.keys());
                fields.sort((left, right) => {
                    if (left === right) return 0;
                    return left < right ? -1 : 1;
                });
                hidden('confirmedRanges').value = fields.join(',');
            }
        }
        function showValidationError(error, auto) {
            highlight(error);
            if (auto) message('Unable to autosave. ' + error.message, true);
            else {
                if (!error.cancelled) window.alert(error.message);
                view.focus(error.key);
            }
            return false;
        }
        function prepare(action, auto = false) {
            const firstSave = header('formId').value === '0';
            const error = rehab?.validate() ?? catalogues?.validate(firstSave) ?? growth?.validate(firstSave)
                ?? commands?.validate(firstSave) ?? tools.observations?.validate() ?? changes.validationError(firstSave)
                ?? tools.timing?.validationError(firstSave) ?? interactions.conflict();
            if (error) return showValidationError(error, auto);
            if (auto && tools.observations?.doseReview()) {
                message('This form requires dose review. Use Save to review the current entries.');
                return false;
            }
            const incomplete = changes.incomplete(action);
            if (incomplete && auto) {
                message('This form requires confirmation. Use Save to review it.');
                return false;
            }
            if (incomplete && context.layout?.sequential) {
                if (!confirmPages(action)) return false;
            } else if (incomplete && !confirmIncomplete()) return false;
            if (rehab) recordRanges();
            header('confirmedIncomplete').value = incomplete ? 'true' : '';
            header('submit').value = action === 'saveExit' ? 'exit' : 'save';
            return true;
        }
        function pageReport(selection) {
            if (sending || reporting || form.inert || !routed) return;
            if (!commands.reports.has(selection)) throw new Error('Report not available on this page');
            if (!readOnly) return printDocument(false, selection);
            if (!context.printUrl) return window.alert('Printing this stored page is unavailable.');
            const separator = context.printUrl.includes('?') ? '&' : '?';
            return tools.popup(context.printUrl + separator + 'nativeSelection=' + encodeURIComponent(selection));
        }
        function growthPrint(selection) {
            if (sending || reporting || form.inert || !growth?.spec.sex || !growth.selections.has(selection)) return;
            if (view.readOnly) {
                if (!context.printUrl) return window.alert('This stored growth chart cannot be printed.');
                const separator = context.printUrl.includes('?') ? '&' : '?';
                return tools.popup(context.printUrl + separator + 'nativeSelection=' + encodeURIComponent(selection));
            }
            return printDocument(false, selection);
        }
        function reportGuidance(result) {
            const issue = result.getResponseHeader('X-Native-Report-Issue');
            if (!issue || result.status !== 422) return '';
            const guidance = {
                CONTENT_TOO_LONG: 'A field exceeds the available space on the PDF. Review long entries, including Other Tests. Use another approved requisition if all tests cannot fit.',
                AMBIGUOUS_ORDER: 'Check each selection and its test name, including the additional Hematology and Immunology lines. Confirm any historical values before printing.',
                HISTORICAL_FIELDS: 'This edition cannot print all historical orders. Review the original and use an approved requisition that includes every required test.'
            };
            return Object.hasOwn(guidance, issue) ? guidance[issue] : '';
        }
        async function printDocument(all = false, selection) {
            if (NativeChartRefresh.blocksReport(context)) return;
            const command = all ? 'previewall' : context.reportAction;
            const save = command === 'printall';
            if (!prepare('save') || (save && !confirmDoses('save'))) return;
            reporting = true;
            let id = '';
            let reopen = false;
            let reloadWarning = '';
            const summary = () => {
                let result;
                if (id) result = 'Saved revision ' + id + '. ';
                else result = save ? 'Save could not be confirmed. Check the chart before retrying. ' : 'Preview only. ';
                return result +
                    (changes.pending.size ? 'Changes remain unsaved on this screen. ' : '') +
                    (reopen ? 'Reopen the form from the chart to continue. ' : '');
            };
            const notify = (text, error) => {
                if (reopen) stop(summary() + text);
                else message(summary() + text + reloadWarning, error || Boolean(reloadWarning));
                status.scrollIntoView({block: 'nearest'});
            };
            try {
                report.open();
                message(save ? 'Saving and preparing the PDF…' : 'Preparing a PDF preview…');
                const snapshot = changes.snapshot();
                const body = new FormData(form);
                body.set('nativePatch', JSON.stringify(snapshot.patch));
                body.set('submit', command);
                if (selection) body.set('nativeSelection', selection);
                // A preset may be the entire order. Guard it even when there are no manual edits.
                if (save) unconfirmed = true;
                const result = await NativeTools.request(form.getAttribute('action'), body, {pdf: true});
                if (save) {
                    const saved = result.getResponseHeader('X-Native-Form-Id');
                    if (!/^[1-9]\d{0,9}$/.test(saved) || Number(saved) > 2147483647 ||
                            saved === header('formId').value) throw new Error('Missing save receipt');
                    id = saved;
                    const editor = result.getResponseHeader('X-Native-Editor');
                    reopen = result.getResponseHeader('X-Native-Reopen') === '1' ||
                        !/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/.test(editor) ||
                        editor === header('structuredEditor').value;
                    header('formId').value = saved;
                    header('structuredEditor').value = reopen ? '' : editor;
                    changes.acknowledge(snapshot);
                    // The save is confirmed even if the PDF fails. Newer edits stay pending.
                    unconfirmed = false;
                    reloadWarning = NativeTools.updateSavedLocation(form);
                }
                const guidance = reportGuidance(result);
                if (guidance) {
                    report.close();
                    notify('No PDF was generated. ' + guidance, true);
                    return;
                }
                const blob = await NativeReport.pdf(result);
                notify('PDF ready.', false);
                report.present(blob);
            } catch {
                report.close();
                notify('The PDF is unavailable. Keep this window open for reference.', true);
            } finally {
                reporting = false;
            }
        }
        function browserPrint(action) {
            if (catalogues) {
                if (view.readOnly || prepare('browserPrint')) catalogues.preview();
                return;
            }
            if (routed) return pageReport('page');
            if (growth) return;
            if (report) return printDocument(spread);
            if (context.printUrl || context.printPages || context.autosave) return tools.report('printUrl');
            if ((variant || tools.observations) && !view.readOnly && !prepare(action)) return;
            return view.printScreen();
        }
        function exitForm() {
            if ((context.pageNumber && !confirmPage) || (dirtyOnly && !changes.pending.size) || window.confirm('Are you sure you wish to exit without saving your changes?')) {
                leaving = true;
                window.close();
                leaving = false;
            }
        }
        function confirmDoses(action, review = tools.observations?.doseReview()) {
            if (!review) return true;
            const save = action === 'saveExit' ? 'Save and close' : 'Save';
            const prompt = 'No disputed dose was applied. Check the current entries before saving.\n\n' +
                review.entries + '\n\n' + save + ' with these entries exactly as shown? Choose Cancel to review them.';
            if (window.confirm(prompt)) return true;
            view.focus(review.key);
            return false;
        }
        function confirmSave(action) {
            const review = tools.observations?.doseReview();
            if (review) return confirmDoses(action, review);
            const direct = dirtyOnly || action === 'save' && context.layout?.directSave === 1;
            return direct || (context.pageNumber && !confirmPage) || window.confirm(action === 'saveExit'
                ? 'Are you sure you wish to save and close this window?' : 'Are you sure you want to save this form?');
        }
        function retainDraft({formId, patient}, edits) {
            // A manual receipt consumes this editor. Keep subsequent values available
            // outside the inert form, including answers from other pages.
            retainedDraft = true;
            sending = false;
            unconfirmed = false;
            header('formId').value = String(formId);
            header('structuredEditor').value = '';
            clearInterval(timer);
            form.inert = true;
            // Keep recovery separate from transient import and history notices.
            const recovery = element('aside', 'alert alert-warning', 'Saved revision ' + formId +
                '. Later changes may still be unsaved. ' +
                'Keep this window open. Reopen the saved form from the chart and check the entries below.' +
                NativeTools.updateSavedLocation(form));
            recovery.id = 'native-retained-draft';
            recovery.setAttribute('role', 'alert');
            const list = element('dl', 'mt-2 mb-0');
            for (const {label, value} of edits) {
                const answer = element('dd');
                answer.append(element('pre', 'text-break', value));
                list.append(element('dt', '', label), answer);
            }
            recovery.append(list);
            status.hidden = true;
            status.after(recovery);
            recovery.scrollIntoView({block: 'nearest'});
            // The editor has been consumed. A chart refresh failure cannot undo the receipt.
            const warn = () => list.before(element('p', 'mt-2 mb-0 fw-semibold',
                'Could not refresh the chart. Reload the chart to see the saved revision.'));
            let refreshed;
            try {
                refreshed = window.refreshEncounterForms(window, String(patient), warn);
            } catch {
                refreshed = false;
            }
            if (refreshed === false) warn();
        }
        async function saveForm(action, page) {
            if (view.readOnly || !['save', 'saveExit'].includes(action) || !prepare(action)) return;
            if (dirtyOnly && !changes.pending.size) return;
            if (!confirmSave(action)) return;
            let result;
            let laterAnswers;
            try {
                laterAnswers = NativeManualSave.observe(view, changes);
                if (patch) patch.value = JSON.stringify(changes.snapshot().patch);
                if (page !== undefined) hidden('nextPage').value = page;
                if (!form.reportValidity()) return;
                // Run CARLOS submit hooks, including token refresh and cancellation,
                // without navigating away from the draft on a network error.
                permitted = true;
                const submit = new SubmitEvent('submit', {bubbles: true, cancelable: true});
                if (!form.dispatchEvent(submit) || !sending) {
                    sending = false;
                    message('Submission cancelled. Your changes have not been saved.', true);
                    return;
                }
                form.inert = true;
                result = await NativeManualSave.send(form, refresh?.version);
            } catch {
                return saveUnconfirmed('');
            } finally {
                permitted = false;
                header('nextPage')?.remove();
            }
            if (Object.hasOwn(result, 'error')) return saveUnconfirmed(result.error);
            const edits = laterAnswers();
            if (edits.length) return retainDraft(result, edits);
            clearInterval(timer);
            leaving = true;
            showReceipt(result);
        }
        function showReceipt(result) {
            const notice = 'Saved revision ' + result.formId + '.';
            message(notice + ' If this window stays open, close it and reopen the saved form from the chart.');
            try {
                if (result.action === 'exit') window.completeEncounterForm(window, String(result.patient), '');
                else location.assign(result.redirect);
            } catch {
                message(notice + ' Could not finish navigation. Reopen the saved form from the chart.', true);
            }
            if (result.action === 'exit') {
                status.append(' ', makeButton('Close window', 'xmark', () => window.close()));
            }
            status.scrollIntoView({block: 'nearest'});
        }
        function saveUnconfirmed(reason) {
            clearInterval(timer);
            unconfirmed = true;
            form.inert = false;
            sending = false;
            message((reason || 'Could not confirm the save. Check the chart before trying again.') +
                ' Your entries are still on this screen. Keep it open while you check.' +
                (context.autosave ? ' Automatic saving is paused.' : ''), true);
            status.scrollIntoView({block: 'nearest'});
        }
        function dispatch(action, page) {
            if (sending || reporting || form.inert || !actions.includes(action) && !extra.includes(action)) return;
            if (action === 'about') return spread ? tools.popup(context.aboutUrl, true) : tools.introduction();
            if (action === 'printAll') return report ? printDocument(true) : tools.report('fullReportUrl');
            if (autosaving) return message('Autosave in progress. Wait for confirmation and try again.');
            if (action === 'browserPrint') return browserPrint(action);
            if (action === 'exit') return exitForm();
            return saveForm(action, page).catch(() => {
                // Preparation can fail before the request, or navigation after a valid receipt.
                if (leaving) {
                    message('Save confirmed. Reopen the saved form from the chart.', true);
                    return;
                }
                saveUnconfirmed('');
            });
        }
        function applyAutosave(result, snapshot) {
            if (typeof result.structuredEditor !== 'string' || !result.structuredEditor.trim())
                throw new Error('Invalid autosave receipt');
            for (const key of tools.reportKeys) {
                if (result[key]) NativeTools.local(result[key]);
            }
            if (Object.hasOwn(result, 'printOmissions')) {
                NativeTools.validateOmissions(result.printOmissions);
                context.printOmissions = result.printOmissions;
            } else if (Object.hasOwn(context, 'printOmissions')) {
                // The save is still confirmed, but never reuse stale print coverage.
                delete result.printUrl;
            }
            header('formId').value = String(result.formId);
            header('structuredEditor').value = result.structuredEditor;
            for (const key of tools.reportKeys) context[key] = result[key];
            for (const footer of form.querySelectorAll('.native-actions')) footer.replaceWith(view.footer(actions));
            changes.acknowledge(snapshot);
            const reloadWarning = NativeTools.updateSavedLocation(form);
            if (!form.inert) message('Autosaved at ' + new Date().toLocaleTimeString() +
                (changes.pending.size ? '. New changes are still unsaved.' : '') + reloadWarning, Boolean(reloadWarning));
        }
        async function autosave() {
            if (++idle < 2 || sending || autosaving || form.inert || !changes.pending.size ||
                    document.querySelector('dialog[open]') || !prepare('save', true)) return;
            autosaving = true;
            const snapshot = changes.snapshot();
            patch.value = JSON.stringify(snapshot.patch);
            try {
                const result = await NativeTools.post(form.getAttribute('action'), new FormData(form), true);
                if (!Number.isSafeInteger(result.formId) || result.formId <= 0 || result.formId > 2147483647 ||
                        String(result.formId) === header('formId').value) throw new Error('Invalid saved revision');
                if (result.reopenRequired === true) {
                    header('formId').value = String(result.formId);
                    header('structuredEditor').value = '';
                    changes.acknowledge(snapshot);
                    stop('Autosaved revision ' + result.formId + '. Reopen the chart to continue.' +
                        (changes.pending.size ? ' Later edits on this screen are unsaved. Keep this window open for reference.' : '') +
                        NativeTools.updateSavedLocation(form));
                    return;
                }
                applyAutosave(result, snapshot);
            } catch {
                clearInterval(timer);
                message('Could not confirm autosave. Changes retained. Check the chart before saving again.', true);
            } finally {
                autosaving = false;
            }
        }
        bindEvents();
        function bindEvents() {
            // An accepted chart update requires a manual save. Do not advance the
            // source editor under the staged proposal via an unrelated autosave.
            if (context.autosave && !refresh && !view.readOnly && actions.includes('save')) timer = setInterval(autosave, 10000);
            window.addEventListener('beforeunload', event => {
                const unsaved = sending || unconfirmed || retainedDraft || refresh || context.sparse && (reporting || changes.pending.size);
                if (leaving || !unsaved) return;
                event.preventDefault();
                event.returnValue = true;
            });
            form.addEventListener('keydown', event => {
                if (!event.defaultPrevented && event.key === 'Enter' && !event.isComposing && event.target.type === 'text') {
                    event.preventDefault();
                    dispatch('save');
                }
            });
            window.addEventListener('beforeprint', () => view.beforePrint());
            window.addEventListener('afterprint', () => view.afterPrint());
            window.addEventListener('pageshow', event => {
                if (event.persisted) stop('This form was restored from history. Reopen it from the chart before editing.');
            });
        }
        if (spread) {
            // Measure the unbroken row once all intrinsic sizes are available. Keep
            // the form inert until the approved images have loaded successfully.
            await document.fonts.ready;
            await Promise.all(Array.from(form.querySelectorAll('img'), image => image.decode()));
            NativeRowHeights.align(view);
        }
        showForm();
        function showForm() {
            form.inert = false;
            if (!readOnly && context.initialFocus) {
                const initial = view.inputs.get(context.initialFocus);
                if (!initial || initial.disabled || initial.readOnly) throw new Error('Invalid initial focus');
                initial.focus({preventScroll: true});
            }
            status.hidden = true;
            if (refresh) message('Chart information updated on screen. Review and save manually. Automatic saving is paused.');
            if (growth && !growth.spec.sex) message('No matching sex-specific reference. Review the chart before printing.', true);
            else if (growth && view.readOnly && !context.printUrl) message('Printing this stored chart is unavailable.', true);
            if (routed && context.chartWarning) message(context.chartWarning, true);
            if (!view.readOnly && context.rosterWarning) window.alert(context.rosterWarning);
            if (!view.readOnly && context.labWarning) message(context.labWarning, true);
        }
    } catch {
        stop('This form could not be loaded. No changes were saved. Reopen it from the chart or contact support.');
    }
})().catch(() => {
    // A missing form or status element can prevent the in-page error handler from running.
    const editor = document.getElementById('native-form');
    if (editor) editor.inert = true;
    window.alert('The form could not open. Reopen it from the chart or contact support.');
});
