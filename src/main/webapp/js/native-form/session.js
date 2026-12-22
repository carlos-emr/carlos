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
import {answerText, canonicalAnswer} from './controls.js';
import {confirm, inform, isDialogOpen, showDialog} from './dialogs.js';
import {el, listOf, uuid} from './dom.js';
import {clock, dateTime, say} from './messages.js';
import {isRecorded, NULL, received} from './model.js';
import {Server, showFile} from './server.js';

const SUBMISSIONS = {save: {then: 'stay'}, saveExit: {then: 'exit'}};
const BLOCKING = {error: 0, confirm: 1, warning: 2};

/**
 * Saving, private drafts, printing and leaving. The rule behind everything here: what the clinician entered stays in the
 * window until CARLOS has confirmed that it is saved, and nothing is ever saved twice.
 */
export class Session {
    #attempt = null;
    #isSending = false;
    #isLeaving = false;
    #isStopped = false;
    #keptChanges = '';
    #refreshed = new Set();
    /** A draft was offered and the clinician has not said what to do with it. Until then nothing may replace or remove it. */
    #isUndecided = false;
    #hasSaved = false;

    constructor(data, model, view) {
        this.data = data;
        this.model = model;
        this.view = view;
        this.server = new Server(data.urls);
        this.token = data.editor?.token;
        this.lifecycle = data.behaviour?.lifecycle ?? {};
        this.submissions = {...SUBMISSIONS, ...this.lifecycle.submissions};
        this.encounter = window.encounterTarget?.(window);
        for (const {then} of Object.values(this.submissions)) if (![undefined, 'stay', 'exit', 'continue'].includes(then)) throw new Error('Unknown value ' + then);
    }

    get record() { return this.data.record; }

    #definition(submission) {
        if (!Object.hasOwn(this.submissions, submission)) throw new Error('Unknown submission ' + submission);
        return this.submissions[submission];
    }

    isComplete(submission) {
        return this.#definition(submission).complete ?? (this.lifecycle.completeOn ?? ['saveExit']).includes(submission);
    }

    // ---- opening

    start() {
        const {data, model, view} = this;
        for (const [index, {severity, text}] of (data.notices ?? []).entries()) view.notice('server-' + index, {severity, text});
        this.#tellUnavailable();
        // Of a new form nothing is recorded yet.
        const {answers, details} = view.withoutControl(() => !data.record.isNew);
        if (answers.length || details.length) view.notice('undisplayed', {text: answers.length ? say('undisplayed.title', {count: answers.length}) : '',
            more: [answers.length ? listOf(answers) : null, details.length ? el('details', {}, el('summary', {text: say('undisplayed.details', {count: details.length})}), listOf(details)) : null]});
        if (!model.readOnly) {
            this.#offerDraft();
            this.#offerChart();
            this.#watchDrafts();
        }
        const found = model.findings(['open']).filter(({kind}) => kind === 'check');
        if (found.length) view.notice('checks', {severity: 'warning', text: say('problem.warnings'),
            more: [el('ul', {}, ...found.map(finding => el('li', {text: view.textOf(finding)})))]});
        view.onChange = () => this.#changed();
        // Typing calls the model from an event of the browser, not from a command.
        addEventListener('error', ({error}) => { if (model.isBroken) this.fail(error); });
        addEventListener('beforeunload', event => { if (this.#wouldLose) event.preventDefault(); });
        this.#changed();
    }

    get #wouldLose() { return !this.#isLeaving && (this.model.isDirty || this.#attempt !== null); }

    #changed() {
        const isDirty = this.model.isDirty;
        // Leaving a form that shows only suggestions asks nothing, but on paper they look like what is recorded.
        this.view.tellPaper(this.record.isNew ? say('state.printedNew') : isDirty || this.model.suggested.length ? say('state.printedUnsaved') : '');
        if (this.#isStopped || this.#isSending) return;
        if (isDirty && !this.#attempt) this.view.setState(say('state.unsaved'));
        else if (!isDirty && this.view.state.textContent === say('state.unsaved')) this.view.setState('');
    }

    /** Chart information that a form needs and did not get. */
    #tellUnavailable() {
        for (const [operation, {state, message}] of this.model.results) if (state === 'denied' || state === 'failed') this.#tellMissing(operation, state, message, 'invoke.' + state);
    }

    /** Says that an operation gave nothing. Only a failed read is worth another attempt. */
    #tellMissing(operation, state, message, reason) {
        const {load, unavailable} = this.data.behaviour?.operations?.[operation] ?? {};
        const canRepeat = state === 'failed' && load !== undefined && this.token;
        this.view.notice('operation-' + operation, {severity: 'warning', canClose: !canRepeat || load === 'demand',
            text: [unavailable === undefined ? message : this.view.wording(unavailable, {}), say(reason)].filter(Boolean).join(' '),
            actions: canRepeat ? [{label: say('invoke.retry'), run: () => this.#retry(operation)}] : []});
    }

    async #retry(operation) {
        const result = await this.invoke(operation, this.commands.inputOf(operation, {}, {}));
        if (result) this.view.announce(say('invoke.loaded'));
        return result !== null;
    }

    // ---- checking

    /**
     * Applies the checks of an event and asks what has to be asked.
     *
     * @param already ids that the clinician accepted a moment ago in the same action
     * @return ids that the clinician accepted, or null when the event must not go on
     */
    async examine(events, {submission, counts, title, already = []}) {
        const {model, view} = this;
        // Another page is no reason to take away what the last save asked for, nor to insist on an entry that is not finished.
        const isPaging = events.includes('leavePage');
        if (!isPaging) view.clearIssues();
        const found = model.findings(events, {submission, counts}).filter(({kind}) => !isPaging || kind !== 'invalid' && kind !== 'length').sort((one, other) => BLOCKING[one.severity] - BLOCKING[other.severity]);
        const of = severity => found.filter(finding => finding.severity === severity);
        const errors = of('error');
        if (errors.length) {
            view.showProblems(title, errors.map(finding => this.#entry(finding)));
            return null;
        }
        const warnings = of('warning');
        if (warnings.length) await inform(this.#sentences(warnings));
        const questions = of('confirm');
        const open = questions.filter(({id}) => !already.includes(id));
        if (open.length && !await this.#askAnyway(this.#sentences(open), open.flatMap(({cells}) => cells))) return null;
        return [...new Set(questions.map(({id}) => id))];
    }

    #entry(finding) {
        const {label, group, cells} = finding;
        const name = label !== undefined ? this.view.wording(label, {}) : group ? this.model.group(group).text : undefined;
        return {cells, name, text: this.view.textOf(finding)};
    }

    #sentences(findings) {
        return [...new Set(findings.map(finding => this.#entry(finding)).map(({name, text}) => name ? name + ': ' + text : text))];
    }

    async #askAnyway(messages, cells = []) {
        const isAccepted = await confirm(messages, {accept: say('save.confirmAccept')});
        if (!isAccepted && cells.length) this.view.focus(cells[0]);
        return isAccepted;
    }

    // ---- saving

    /**
     * Saves the form.
     *
     * @param isStep part of something else: nothing is said when there is nothing to save, and the window stays open
     * @param already see {@link examine}
     * @return false when what comes after the save must not happen
     */
    async save(submission, {isStep, already} = {}) {
        const {model, view} = this;
        const definition = this.#definition(submission);
        if (this.#isStopped || model.readOnly || this.#isSending) return false;
        // An earlier attempt without an answer comes first: only then is it known what is still to be saved.
        const isRepeated = this.#attempt !== null;
        if (isRepeated && !await this.#send(this.#attempt)) return false;
        const isExit = definition.then === 'exit' && !isStep;
        const isComplete = this.isComplete(submission);
        const accepted = await this.examine(isComplete ? ['save', 'complete'] : ['save'], {submission, already, title: say('save.check')});
        if (!accepted) return false;
        const isNeeded = model.isDirty || model.hasPageToSave || this.#refreshed.size || this.record.isNew || this.lifecycle.saveWhen === 'always' ||
            isComplete && this.record.complete === false || !Object.hasOwn(SUBMISSIONS, submission);
        if (!isNeeded) {
            if (isExit) return this.#leave();
            if (!isStep && !isRepeated) view.setState(say('state.unchanged'));
            return true;
        }
        const {confirmSave} = this.lifecycle;
        if (confirmSave !== undefined && !isStep && !await confirm(view.wording(confirmSave, {}), {accept: say('action.save')})) return false;
        if (!await this.#send(this.#prepare(submission, accepted))) return false;
        if (!isExit) return true;
        if (model.isDirty) {
            view.notice('save', {severity: 'warning', text: say('save.later')});
            return false;
        }
        return this.#finish(isComplete);
    }

    #prepare(submission, accepted, timed = false) {
        const {model} = this;
        const refresh = [...this.#refreshed];
        return {submission, accepted, snapshot: model.snapshot(), refresh,
            body: {token: this.token, receipt: uuid(), submission, page: model.page ?? null, ...model.patch(), accepted, refresh, timed,
                ...this.#isUndecided ? {keepDraft: true} : {}}};
    }

    /** Sends one attempt. Its body never changes, so that repeating it can only confirm what has already been saved. */
    async #send(attempt) {
        const {view} = this;
        this.#isSending = true;
        view.main.setAttribute('aria-busy', 'true');
        view.setState(say('state.saving'));
        view.notice('save');
        const result = await this.server.sendSafely(this.data.urls.save, attempt.body);
        this.#isSending = false;
        view.main.removeAttribute('aria-busy');
        this.#attempt = null;
        if (result.state === 'ok') return this.#accept(attempt, result.data);
        view.setState(say('state.unsaved'), true);
        const again = {label: say('save.retry'), run: () => { this.commands.start(this, () => this.save(attempt.submission)); }};
        if (result.state === 'unknown') {
            this.#attempt = attempt;
            view.notice('save', {severity: 'error', text: say('save.unknown'), actions: [again], canClose: false});
            return false;
        }
        if (result.state === 'signedOut') {
            // The answer to an earlier try of the same attempt may have been lost, so it keeps its receipt.
            this.#attempt = attempt;
            view.notice('save', {severity: 'error', text: say('save.session'), canClose: false, actions: [
                {label: say('save.signIn'), run: () => { open(this.server.context + '/', '_blank'); return false; }}, again]});
            return false;
        }
        return this.#refuse(attempt, result.error, again);
    }

    async #refuse(attempt, error, again) {
        const {view} = this;
        const {code, message, items = [], confirm: questions = []} = error;
        const entries = items.map(({item, row, message: text}) => {
            const cells = item && this.model.questions.has(item) ? this.model.cells(item).filter(cell => row === undefined || row === null || cell.row?.key === String(row)) : [];
            return {cells, text: text || say('problem.required')};
        });
        if (code === 'check' && !entries.length && questions.length) {
            const cells = questions.flatMap(({id}) => id.startsWith('calculation:') ? this.model.cells(id.slice(12)) : this.model.checks.find(check => check.id === id)?.items.flatMap(item => this.model.cells(item)) ?? []);
            if (!await this.#askAnyway(questions.map(question => question.message), cells)) return false;
            return this.#send(this.#prepare(attempt.submission, [...new Set([...attempt.accepted, ...questions.map(({id}) => id)])]));
        }
        if (code === 'check' || code === 'invalid') {
            view.showProblems([say('save.' + code), message].filter(Boolean).join(' '), entries);
            return false;
        }
        const actions = {
            stale: [{label: say('save.openLatest'), run: () => { open(this.data.urls.latest ?? this.data.urls.form, '_blank'); return false; }}],
            conflict: [again], unavailable: [again]
        }[code] ?? [];
        const text = ['stale', 'conflict', 'denied', 'unavailable'].includes(code) ? say('save.' + code) : say('save.invalid');
        // The clinician needs the entered answers to repeat them in the current record.
        view.notice('save', {severity: 'error', text: [text, code === 'stale' ? '' : message].filter(Boolean).join(' '), actions, canClose: false, more: code === 'stale' ? [this.#changes()] : []});
        return false;
    }

    /** The unsaved answers as a list that can be read and copied. */
    #changes(changed = [...this.model.everyCell()].filter(cell => cell.isEdited)) {
        return el('details', {}, el('summary', {text: say('save.changes')}), el('ul', {}, ...changed.map(cell => el('li', {text: this.view.sentenceOf(cell)}))));
    }

    #accept(attempt, reply) {
        const {model, view} = this;
        const wasNew = this.record.isNew;
        this.token = reply.token;
        attempt.refresh.forEach(item => this.#refreshed.delete(item));
        model.setRecord({...this.record, ...reply.record});
        const address = new URL(location.href);
        if (this.record.id && address.searchParams.get('formId') !== String(this.record.id)) {
            // Reloading this window has to open what was saved, not another new form.
            address.searchParams.set('formId', this.record.id);
            history.replaceState(history.state, '', address);
        }
        try {
            // Later edits can put a question back to the value that it had before the save. That is a change again.
            model.saved(attempt.snapshot, reply);
        } catch (error) {
            return this.#endAfterSave(attempt, error);
        }
        this.#keptChanges = '';
        this.#hasSaved = true;
        view.clearIssues();
        for (const [index, {severity, text}] of (reply.notices ?? []).entries()) view.notice('saved-' + index, {severity, text});
        for (const {id, state, message} of reply.effects ?? []) {
            if (state !== 'pending' && state !== 'failed') continue;
            view.notice('effect-' + id, {severity: state === 'failed' ? 'error' : 'info', text: say('save.effect.' + state, {name: message || id})});
        }
        if (wasNew || !attempt.body.timed) this.#refreshChartWindow();
        this.#changed();
        view.setState(model.isDirty ? say('state.unsaved') : this.#savedText());
        if (model.isDirty && !attempt.body.timed) view.announce(say('save.later'));
        if (!this.token) this.#close();
        return true;
    }

    #savedText() {
        const {length: count} = this.model.suggested;
        return say(count ? 'state.savedWithout' : 'state.saved', {time: clock(), count});
    }

    /**
     * The save worked, but its answer does not tell which row or suggestion is which. An edit made now could reach another
     * row, so the window only shows what it has, says that nothing has to be repeated and opens the saved form again.
     */
    #endAfterSave({snapshot}, error) {
        console.error(error);
        const {model, view} = this;
        const later = [...model.everyCell()].filter(cell => cell.answer !== snapshot.answers.get(cell) && (snapshot.answers.has(cell) || isRecorded(cell.answer)));
        this.#isStopped = true;
        this.#isLeaving = !later.length;
        view.sheet.inert = true;
        view.setState(say('state.saved', {time: clock()}));
        view.notice('save', {severity: 'error', canClose: false, text: say('save.reopen') + (later.length ? ' ' + say('save.later') : ''), more: later.length ? [this.#changes(later)] : [],
            actions: [{label: say('save.reopenAction'), run: () => {
                this.#isLeaving = true;
                location.reload();
                return false;
            }}]});
        return false;
    }

    /** The record can no longer be changed from this window. What is entered later stays visible, with a word about it. */
    #close() {
        const {model, view} = this;
        view.setState(say('state.closed'));
        if (model.isDirty) return view.notice('save', {severity: 'warning', text: say('state.closed') + ' ' + say('save.later'), more: [this.#changes()], canClose: false});
        this.#isLeaving = true;
        location.replace(location.href);
    }

    #refreshChartWindow() {
        const failed = () => this.view.notice('chart-window', {severity: 'info', text: say('encounter.refresh')});
        if (window.refreshEncounterForms?.(window, this.data.chart?.demographicNo, failed) === false) failed();
    }

    // ---- leaving

    /** After a save that ends the work: offers the text to the open note and closes the window. */
    #finish(isComplete) {
        const {view, lifecycle: {encounterText}} = this;
        const text = isComplete && encounterText !== undefined ? view.wording(encounterText, {}) : '';
        if (!text || !window.completeEncounterForm) return this.#leave();
        this.#isLeaving = true;
        const note = el('textarea', {id: 'encounterFormReference', class: 'form-control form-control-sm', rows: 3, readonly: true, 'aria-label': say('encounter.copy')});
        const recovery = el('div', {id: 'encounterFormRecovery', class: 'nf-notice alert alert-warning', role: 'alert', hidden: true}, el('p', {text: say('encounter.copy')}), note);
        view.notices.append(recovery);
        window.completeEncounterForm(window, this.data.chart?.demographicNo, text, this.encounter);
        setTimeout(() => { if (recovery.hidden) this.#leave(); }, 1500);
        return true;
    }

    /** Closes the window; where the browser does not allow it, says that it can be closed. */
    #leave() {
        this.#isLeaving = true;
        window.close();
        setTimeout(() => {
            if (window.closed) return;
            this.#isLeaving = false;
            this.view.notice('exit', {severity: 'success', text: say('exit.close')});
        }, 400);
        return true;
    }

    async exit() {
        const {model} = this;
        if (!model.isDirty && !this.#attempt || model.readOnly) return this.#leave();
        const wanted = await showDialog({title: say('exit.title'), body: [say('exit.message')], buttons: [{label: say('exit.stay'), value: null, focus: true},
            {label: say('exit.discard'), value: 'discard'}, {label: say('action.saveExit'), value: 'save', primary: true}]});
        if (wanted === 'save') return this.save('saveExit');
        if (wanted !== 'discard') return false;
        if (!this.#isUndecided && (this.#keptChanges || this.data.draft)) this.#keep('discard', true);
        return this.#leave();
    }

    /**
     * An error of the program. After one during an edit the page may no longer show what the model holds, so nothing can be
     * saved from it. Any other command that fails leaves the answers as they are, and they can still be saved.
     */
    fail(error) {
        console.error(error);
        if (!this.model.isBroken) return this.view.notice('failed', {severity: 'error', text: say('fatal.command', {detail: error.message})});
        if (this.#isStopped) return;
        this.#isStopped = true;
        this.view.setState(say('state.unsaved'), true);
        this.view.notice('stopped', {severity: 'error', text: say('fatal.stopped', {detail: error.message}), canClose: false, more: [this.#changes()]});
    }

    // ---- drafts and timed saves

    #watchDrafts() {
        const {mode = 'off', seconds = 60} = this.lifecycle.autosave ?? {};
        if (!['off', 'draft', 'revision'].includes(mode)) throw new Error('Unknown autosave ' + mode);
        if (mode === 'off') return;
        setInterval(() => { if (!isDialogOpen()) this.commands.start('timed', () => this.#saveTimed(mode)); }, seconds * 1000);
        // The last moment at which a page that is being closed or signed out can still send something.
        document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden' && !this.#isLeaving) this.#keepDraft(true); });
    }

    async #saveTimed(mode) {
        const {model, view} = this;
        if (!model.isDirty || this.#isStopped || this.#isSending || this.#attempt || !this.token || this.#isUndecided) return;
        const cells = [...model.everyCell()];
        // Chart history never gets an answer that is not finished or a result that nobody has accepted.
        if (mode === 'draft' || cells.some(cell => model.problem(cell) || cell.isStale && !cell.isAccepted)) return this.#keepDraft();
        const attempt = this.#prepare('save', [], true);
        this.#isSending = true;
        const result = await this.server.sendSafely(this.data.urls.save, attempt.body);
        this.#isSending = false;
        if (result.state === 'ok') this.#accept(attempt, result.data);
        else {
            if (result.state !== 'refused') this.#attempt = attempt;
            view.setState(say('state.timedFailed'), true);
        }
    }

    async #keepDraft(isLast) {
        const {model, view} = this;
        if (!model.isDirty || !this.token || this.#isSending || this.#isStopped || this.#isUndecided) return;
        const changes = JSON.stringify(model.patch());
        if (changes === this.#keptChanges) return;
        const result = await this.#keep('keep', isLast);
        if (result.state === 'ok') {
            this.#keptChanges = changes;
            if (model.isDirty) view.setState(say('state.draft', {time: clock()}));
        } else view.setState(say('state.draftFailed'), true);
    }

    #keep(action, isLast) {
        const {model, server, token, data} = this;
        const body = {token, action, page: model.page ?? null, ...action === 'keep' ? model.patch() : {set: {}, rows: {}}};
        // Browsers refuse to finish a large request after the page is gone.
        return server.send(data.urls.draft, body, {isLast: isLast && JSON.stringify(body).length < 60000});
    }

    #offerDraft() {
        const {data: {draft}, view} = this;
        if (!draft) return;
        this.#isUndecided = true;
        const hasTimer = (this.lifecycle.autosave?.mode ?? 'off') !== 'off';
        view.notice('draft', {severity: 'warning', text: say('draft.found', {time: draft.saved ? dateTime(draft.saved) : '?'}), canClose: false,
            more: hasTimer ? [el('p', {text: say('draft.undecided')})] : [], actions: [
                {label: say('draft.restore'), run: () => this.#restoreDraft(draft)},
                {label: say('draft.discard'), run: async () => {
                    if ((await this.#keep('discard')).state !== 'ok') return false;
                    this.#isUndecided = false;
                    return true;
                }}
            ]});
    }

    /** @return false when the clinician wants to keep the answers that the draft would replace; it stays offered */
    async #restoreDraft(draft) {
        const {model, view} = this;
        // Recorded or typed later than the draft: replacing it is a decision of its own.
        const isOld = draft.isOlder === true || this.#hasSaved;
        const replaced = model.replacedBy(draft, canonicalAnswer).filter(({cell}) => isOld || cell.isEdited);
        const lines = replaced.map(({cell, next}) => say('draft.replace', {question: view.nameOf(cell), now: answerText(cell, cell.answer),
            then: answerText(cell, next) || say('answer.none')}));
        if (lines.length && !await showDialog({title: say('draft.replaces'), body: [el('ul', {}, ...lines.map(text => el('li', {text})))],
            buttons: [{label: say('dialog.cancel'), value: null, focus: true}, {label: say('draft.restore'), value: true, primary: true}]})) return false;
        const left = model.restore(draft, canonicalAnswer);
        this.#isUndecided = false;
        for (const cell of model.everyCell()) if (cell.isChanged) view.settled(cell);
        if (draft.page && view.pages.has(draft.page)) view.pages.show(draft.page);
        view.notice('draft-restored', {text: [say('draft.restored'), left.length ? say('draft.partly', {list: left.join(', ')}) : ''].filter(Boolean).join(' '), severity: left.length ? 'warning' : 'info'});
        return true;
    }

    // ---- chart details that changed since the record was made

    #offerChart() {
        const {data, view} = this;
        const {mode = 'offer', message} = data.behaviour?.chartRefresh ?? {};
        if (!['offer', 'command', 'warn'].includes(mode)) throw new Error('Unknown refresh ' + mode);
        if (!data.chartRefresh?.length || mode === 'command') return;
        view.notice('chart', {text: message === undefined ? say('chart.found') : view.wording(message, {}),
            actions: mode === 'warn' ? [] : [{label: say('chart.review'), run: () => { this.commands.press('refreshChart', {}, this); }}]});
    }

    /** Lets the clinician choose which changed chart details replace those of the record. */
    async refreshChart() {
        const {data, model, view} = this;
        // The answer counts, for a choice its code. The words of the server are the same for two codes, or in another language.
        const textOf = answer => isRecorded(answer) ? answer.text : '';
        const entries = (data.chartRefresh ?? []).map(({item, label, answer}) => {
            // Without its code nobody knows the chart value, and an empty one would clear the recorded answer.
            if (!answer) throw new Error('No chart answer of ' + item);
            return {item, label, cell: model.cell(item), answer: received(answer, item)};
        })
            .filter(({cell, answer}) => textOf(answer) !== textOf(cell.answer));
        if (!entries.length) {
            await inform(say('chart.same'), say('chart.title'));
            return true;
        }
        const rows = entries.map(entry => {
            const name = entry.label || view.nameOf(entry.cell);
            return el('tr', {}, el('td', {}, el('input', {type: 'checkbox', 'aria-label': say('chart.use', {question: name})})), el('th', {scope: 'row', text: name}),
                el('td', {text: answerText(entry.cell, entry.cell.answer)}), el('td', {text: answerText(entry.cell, entry.answer)}));
        });
        const table = el('table', {class: 'table table-sm nf-chart-table'}, el('thead', {}, el('tr', {}, el('td'),
            ...['question', 'record', 'now'].map(key => el('th', {scope: 'col', text: say('chart.' + key)})))), el('tbody', {}, ...rows));
        const chosen = await showDialog({title: say('chart.title'), body: [table], wide: true, buttons: [{label: say('dialog.cancel'), value: null},
            {label: say('chart.apply'), primary: true, accept: () => entries.filter((entry, index) => rows[index].querySelector('input').checked)}]});
        if (!chosen?.length) return false;
        model.edit(chosen.map(({cell, answer}) => [cell, isRecorded(answer) ? answer : NULL]));
        chosen.forEach(({item, cell}) => { this.#refreshed.add(item); view.settled(cell); });
        view.notice('chart', {severity: 'info', text: say('chart.applied')});
        return true;
    }

    // ---- operations and reports

    /** @return result with its rows, or null after telling why there is none */
    async invoke(operation, input) {
        const {data, model, view} = this;
        const result = await this.server.sendSafely(data.urls.invoke, {token: this.token, receipt: uuid(), operation, input});
        const state = result.state === 'ok' ? result.data.state : result.error?.code === 'denied' ? 'denied' : 'failed';
        if (state === 'ok') {
            const rows = model.typedResult(operation, result.data);
            model.setResult(operation, rows);
            view.notice('operation-' + operation);
            return rows;
        }
        // A read can be repeated at any time. For anything else nobody knows whether it was done.
        const isRead = data.behaviour?.operations?.[operation]?.load !== undefined;
        const reason = result.state === 'signedOut' ? 'save.session' : result.state === 'unknown' && !isRead ? 'invoke.unknown' : 'invoke.' + state;
        this.#tellMissing(operation, state, result.data?.message ?? result.error?.message, reason);
        return null;
    }

    async printReport({report, selection, save = 'changed'}) {
        const {data, model, view} = this;
        const definition = data.reports?.[report];
        if (!definition) throw new Error('Unknown report ' + report);
        const title = view.wording(definition.title, {});
        const canSave = !model.readOnly && this.token;
        const already = canSave ? await this.examine(['print'], {title: say('problem.print')}) : [];
        if (!already) return false;
        if (canSave && (save === 'always' || save === 'changed' && model.isDirty) && !await this.save('save', {isStep: true, already})) return false;
        const isSaved = Boolean(this.record.id);
        const isCurrent = definition.shows === 'current' && canSave && (!isSaved || model.isDirty || model.suggested.length > 0);
        if (!isSaved && definition.shows !== 'current') {
            await inform(say('print.needsSave'), title);
            return false;
        }
        if (model.isDirty && !isCurrent) {
            const wanted = await showDialog({title, body: [say('print.unsaved')], buttons: [{label: say('dialog.cancel'), value: null}, {label: say('print.saved'), value: 'saved'},
                ...canSave ? [{label: say('print.saveFirst'), value: 'save', primary: true, focus: true}] : []]});
            if (!wanted || wanted === 'save' && !await this.save('save', {isStep: true, already})) return false;
        }
        const wanted = selection ?? await this.#chooseSelection(definition, title);
        if (wanted === null) return false;
        view.setState(say('print.preparing'));
        const result = await this.server.send(data.urls.report, {token: isCurrent ? this.token : null, record: isCurrent ? null : this.record.id, report,
            selection: wanted === '' ? null : wanted, ...isCurrent ? model.patch() : {set: {}, rows: {}}});
        view.setState(model.isDirty ? say('state.unsaved') : '');
        if (result.file) {
            await showFile(result.file, title);
            return true;
        }
        const items = result.error?.items ?? [];
        const text = result.state === 'signedOut' ? say('save.session') : say(result.state === 'refused' ? 'print.refused' : 'print.failed');
        view.notice('report', {severity: 'error', text: [text, result.error?.message].filter(Boolean).join(' '), more: items.length ? [el('ul', {}, ...items.map(({item, message}) =>
            el('li', {text: [model.questions.get(item)?.text, message].filter(Boolean).join(': ')})))] : []});
        return false;
    }

    /** Parts of a report that can be printed on their own; '' for all of it. */
    async #chooseSelection({selections = []}, title) {
        const offered = selections.filter(({when}) => this.model.holds(when));
        if (!offered.length) return '';
        const result = await showDialog({title, body: [say('print.pages')], buttons: [{label: say('dialog.cancel'), value: null},
            ...offered.map(({id, label}) => ({label: this.view.wording(label, {}), value: {id}})), {label: say('print.all'), value: {id: ''}, primary: true, focus: true}]});
        return result && result.id;
    }
}
