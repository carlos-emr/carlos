/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import {canonicalAnswer} from './controls.js';
import {confirm, inform, isDialogOpen, showDialog, tickButtons} from './dialogs.js';
import {el, freeId, listOf, uuid, withWords} from './dom.js';
import {clock, dateTime, say} from './messages.js';
import {isRecorded, NULL, received, same} from './model.js';
import {isConfirmation, Server, showFile} from './server.js';

/** What follows the submissions that every form has. */
const SUBMISSIONS = {save: 'stay', saveExit: 'exit'};
/** States of an entry in the chart about which the clinician has to know something. */
const EFFECTS = {pending: 'info', failed: 'error', skipped: 'warning'};
/** Time between two messages that a window is still open. */
const STILL_OPEN = 4 * 60 * 1000;
const BLOCKING = {error: 0, confirm: 1, warning: 2};
/** Nothing was asked and nothing was told: see {@link Session.examine}. */
const NOTHING = {accepted: [], told: []};
/** What is wrong with an entry itself, whatever the rules of the form say about it. */
const UNFINISHED = new Set(['invalid', 'characters', 'length']);
const idsOf = findings => [...new Set(findings.map(({id}) => id))];
/** Why the server refused a save. Most of its sentences begin with the words of the engine themselves, which one is enough of. */
const notSaved = message => {
    const lead = say('save.refused');
    const plain = text => text.replaceAll('’', "'");
    return message && plain(message).startsWith(plain(lead).replace(/\.$/, '')) ? message : [lead, message].filter(Boolean).join(' ');
};

/**
 * Saving, private drafts, printing and leaving. The rule behind everything here: what the clinician entered stays in the
 * window until CARLOS has confirmed that it is saved, and nothing is ever saved twice.
 */
export class Session {
    #attempt = null;
    /** What the server has found wrong in the last save that was pressed: {isOfAnswers, sentences, cells}, or null. */
    #refused = null;
    #isSending = false;
    #isLeaving = false;
    #isFinished = false;
    #drafting = null;
    /** A save has made the record one that is only read. The window shows it so as soon as nothing is running any more. */
    #isClosing = false;
    #isStopped = false;
    /** The answers of the last draft that the server has confirmed, and when. */
    #kept = null;
    #returned = '';
    /** Whether another window of this user has work of its own, which keeps the work of this one from being kept. */
    #isBlocked = false;
    /** Chart values that the clinician took over, until a save has stored them. */
    #refreshed = new Map();
    /** Questions whose chart value the server still offers, so that a save has to name only the question. */
    #offered;
    /** A draft was offered and the clinician has not said what to do with it. Until then nothing may replace or remove it. */
    #isUndecided = false;
    /** CARLOS may hold a draft that this window has kept, or that the clinician took over in it. */
    #hasDraft = false;
    /** Automatic cleanup left excluded answers on the server. Only an explicit discard should remove them. */
    #hasExcluded = false;
    /** What the page said after the last save. */
    #savedWords = '';
    /** The clinician has left without saving, but the browser did not close the window. */
    #isDiscarded = false;
    /** The clinician was told that the session has ended. Nothing goes to the server by itself any more. */
    #isEnded = false;
    #hasSaved = false;
    /** Entries in the chart that the saved answers ask for and that no save has made yet, as the server names them. */
    #waiting = [];
    /** What the clinician has read and accepted, with the answers of that moment: see {@link examine}. */
    #seen = new Set();
    /** For each operation whose rows are in use the values with which it was asked, as text. */
    #asked = new Map();
    /** Warnings that the clinician was shown before a save, as text: the server repeats them after it. */
    #told = new Set();
    /** What the last save has to say and the clinician cannot have read yet: {severity, text} by the id of the notice. */
    #unread = new Map();
    /** The record was saved for the first time, and what its opening would read now has not been looked at. */
    #isFirst = false;
    /** Operations of the opening whose rows the page still has to read. */
    #late = new Set();
    /** The window was to be closed and stays only because something has to be read first. */
    #isHeld = false;
    /** Entries in the chart that are on their way. */
    #entering = 0;
    /** Requests to write in the chart whose answer nobody has, by operation and values, as text. */
    #unconfirmed = new Map();

    constructor(data, model, view) {
        this.data = data;
        this.model = model;
        this.view = view;
        this.server = new Server(data.urls);
        this.token = data.editor?.token;
        this.#offered = new Set((data.chartRefresh ?? []).map(({item}) => item));
        this.lifecycle = data.behaviour?.lifecycle ?? {};
        this.encounter = window.encounterTarget?.(window);
        for (const {then} of Object.values(this.lifecycle.submissions ?? {})) if (![undefined, 'stay', 'exit', 'continue'].includes(then)) throw new Error('Unknown value ' + then);
    }

    get record() { return this.data.record; }

    #after(submission) {
        const own = this.lifecycle.submissions ?? {};
        if (Object.hasOwn(own, submission)) return own[submission].then ?? 'stay';
        if (Object.hasOwn(SUBMISSIONS, submission)) return SUBMISSIONS[submission];
        throw new Error('Unknown submission ' + submission);
    }

    isComplete(submission) {
        return this.lifecycle.submissions?.[submission]?.complete ?? (this.lifecycle.completeOn ?? ['saveExit']).includes(submission);
    }

    // ---- opening

    start() {
        const {data, model, view} = this;
        for (const [index, {severity, text, url}] of (data.notices ?? []).entries()) {
            const actions = typeof url === 'string' && /^\/(?![/\\])/.test(url)
                ? [{label: say('save.openLatest'), run: () => { open(url, '_blank'); return false; }}] : [];
            view.notice('server-' + index, {severity, text, actions});
        }
        this.#tellUnavailable();
        const {damaged} = model;
        const missing = [...model.unavailable].filter(id => !damaged.has(id));
        if (missing.length) view.notice('unavailable', {severity: 'warning', text: say('unavailable.title', {list: view.namesOf(missing).join('; ')})});
        if (damaged.size) view.notice('unreadable', {severity: 'warning', text: say('unreadable.title', {list: view.namesOf(damaged).join('; ')})});
        this.#watchWindow();
        // Of a new form nothing is recorded yet.
        const {answers, details} = view.withoutControl(() => !data.record.isNew);
        if (answers.length || details.length) view.notice('undisplayed', {text: answers.length ? say('undisplayed.title', {count: answers.length}) : '',
            more: [answers.length ? listOf(answers) : null, details.length ? el('details', {}, el('summary', {text: say('undisplayed.details', {count: details.length})}), listOf(details)) : null]});
        if (!model.readOnly) {
            this.#offerDraft();
            this.#offerChart();
            this.#watchDrafts();
        }
        const found = model.findings(['open']).filter(({kind}) => kind === 'check' || kind === 'unchecked');
        if (found.length) view.notice('checks', {severity: 'warning', text: say('problem.warnings'),
            more: [el('ul', {}, ...found.map(finding => el('li', {text: view.sentenceOfFinding(finding)})))]});
        view.onChange = () => this.#changed();
        // Typing calls the model from an event of the browser, not from a command.
        addEventListener('error', ({error}) => { if (model.isBroken) this.fail(error); });
        addEventListener('beforeunload', event => { if (this.#wouldLose) event.preventDefault(); });
        this.#changed();
    }

    /** Whether this window can still make an entry in the chart. */
    get canWrite() { return Boolean(this.token) && !this.#isStopped; }

    /** Whether something is lost, or nobody knows whether it was done, when the window goes away now. */
    get #wouldLose() {
        return !this.#isLeaving && (this.model.isDirty || this.#isSending || this.#attempt !== null || this.#waiting.length > 0 ||
            this.#entering > 0 || this.#unconfirmed.size > 0 || this.commands.hasEntries);
    }

    /** A tick that was set again by mistake must not bring earlier answers unnoticed, also not on another page. */
    #tellReturned() {
        const list = [...this.model.returned].map(cell => this.view.nameOf(cell)).join('; ');
        if (list === this.#returned) return;
        this.#returned = list;
        this.view.notice('returned', {text: list ? say('answer.returnedList', {list}) : undefined});
    }

    #changed() {
        this.#tellReturned();
        const isDirty = this.model.isDirty;
        // Leaving a form that shows only suggestions asks nothing, but on paper they look like what is recorded. A new form
        // in which nothing was entered is an empty one, to be filled in by hand.
        this.view.tellPaper(this.record.isNew ? isDirty ? say('state.printedNew') : '' : isDirty || this.model.suggested.length ? say('state.printedUnsaved') : '');
        if (this.#isStopped || this.#isSending) return;
        if (isDirty && !this.#attempt) this.view.setState(say('state.unsaved'));
        else if (!isDirty && this.view.state.textContent.startsWith(say('state.unsaved'))) this.view.setState('');
    }

    /** Chart information that a form needs and did not get. */
    #tellUnavailable() {
        for (const operation of this.model.results.keys()) this.#tellResult(operation, this.commands.inputOf(operation, {}, {}));
    }

    /** What the server has read by itself, at the opening or at a save. */
    #tellResult(operation, input) {
        const {state, message} = this.model.results.get(operation);
        const isMissing = state === 'denied' || state === 'failed';
        this.#remember(operation, input, isMissing ? {} : {message});
        if (isMissing) this.#tellMissing(operation, state, message, 'invoke.' + state);
    }

    /**
     * What the entries of a save have changed in the chart, as the server has read it after them. When it could not be read
     * nobody knows it, so nothing stays of what was read before. The question was asked with the saved answers: what was
     * entered during the save makes it another one.
     */
    #takeResults(results = {}) {
        const {commands, model} = this;
        for (const [operation, result] of Object.entries(results)) model.setResult(operation, model.typedResult(operation, result));
        for (const operation of Object.keys(results)) this.#tellResult(operation, commands.inputOf(operation, {}, {moment: model.moment, isUntouched: true}));
    }

    /** What was asked last. A message with the rows says what the list does not have, such as entries that this user may not read. */
    #remember(operation, input, {message}) {
        this.#asked.set(operation, JSON.stringify(input));
        this.view.notice('operation-' + operation, {text: message || undefined});
    }

    /** Says that an operation gave nothing. Only a failed read is worth another attempt. @param first words before all others */
    #tellMissing(operation, state, message, reason, first = null) {
        const {load} = this.data.behaviour?.operations?.[operation] ?? {};
        const canRepeat = state === 'failed' && reason !== 'save.session' && load !== undefined && (this.token ?? this.data.editor?.readingToken);
        this.view.notice('operation-' + operation, {severity: 'warning', canClose: !canRepeat || load === 'demand',
            text: [first && say(first), message, say(reason)].filter(Boolean).join(' '),
            actions: canRepeat ? [{label: say('invoke.retry'), run: () => this.#retry(operation)}] : []});
    }

    async #retry(operation) {
        if (this.data.behaviour.operations[operation].load === 'demand') {
            const result = await this.read(operation, this.#inputOf(operation));
            if (result) this.view.announce(say('invoke.loaded'));
            return result !== null;
        }
        this.#late.add(operation);
        await this.commands.start(null, () => this.#readLate());
        // The notice says by now whatever is to be said.
        return false;
    }

    #inputOf(operation) { return this.commands.inputOf(operation, {}, {moment: this.model.moment}); }

    /** The opening of a saved record can read more than that of a new one. A save that ends the work reads nothing. */
    #readAfterSave() {
        if (this.#isFirst || this.#late.size) this.commands.start(null, () => this.#readLate());
    }

    /**
     * Reads what an opening reads and this window does not have, and then does with it what the opening does. It waits
     * while that would touch an answer that is not saved, because the commands of an opening know only recorded ones.
     */
    async #readLate() {
        const {commands, view} = this;
        if (this.#isLeaving || this.#isClosing || this.#isHeld || this.#isStopped || !(this.token ?? this.data.editor?.readingToken)) return;
        if (this.#isFirst) commands.notRead().forEach(name => this.#late.add(name));
        this.#isFirst = false;
        view.notice('late');
        const names = [...this.#late];
        if (!names.length || this.#mustWait(names)) return;
        const answers = [];
        for (const name of names) {
            const input = this.#inputOf(name);
            answers.push([name, input, await this.#ask(name, input)]);
        }
        // The clinician can type while the server is being asked. After the save the question can be another one, so nothing is kept.
        if (this.#mustWait(names)) return;
        this.#late.clear();
        const arrived = answers.filter(([name, input, answer]) => this.#take(name, input, answer)).map(([name]) => name);
        if (!arrived.length) return;
        view.announce(say('invoke.loaded'));
        await commands.arrived(arrived);
    }

    #mustWait(names) {
        const {commands, view} = this;
        if (!commands.wouldReplace(names)) return false;
        view.notice('late', {severity: 'warning', canClose: false, text: say('invoke.waiting'),
            actions: [{label: say('action.save'), run: async () => {
                await commands.press('save', {}, this);
                return false;
            }}]});
        return true;
    }

    // ---- checking

    /**
     * Applies the checks of an event and asks what has to be asked.
     *
     * @param isSaving a save follows, so that accepting a question here means that the answer is saved
     * @param already what this returned a moment ago for the same press of a button, or for the request that is repeated
     * @return ids of the checks that the clinician accepted and of those that only told something, or null when the event must not go on
     */
    async examine(events, {submission, counts, title, isSaving = events.includes('save'), already = NOTHING}) {
        const {model, view} = this;
        // Another page is no reason to take away what the last save asked for, nor to insist on an entry that is not finished,
        // unless a check of the package looks at it before the next page.
        // Paper takes such an entry as it is: askToPrint speaks about it.
        const isPaging = events.includes('leavePage');
        const isFree = isPaging || events.includes('print');
        if (!isPaging) view.clearIssues();
        const found = model.findings(events, {submission, counts}).filter(({kind}) => !isFree || !UNFINISHED.has(kind)).sort((one, other) => BLOCKING[one.severity] - BLOCKING[other.severity]);
        const of = severity => found.filter(finding => finding.severity === severity);
        const errors = of('error');
        if (errors.length) {
            view.showProblems(title, errors.map(finding => view.entryOf(finding)));
            return null;
        }
        // A package asks at every page and every save, as the old pages do. What the engine itself does not know, because the
        // chart could not be read, is said once about the same answers.
        const isOpen = finding => finding.kind === 'check' || !this.#isSeen(finding, events);
        const warnings = of('warning').filter(finding => !already.told.includes(finding.id) && isOpen(finding));
        if (warnings.length) await inform(this.#sentences(warnings));
        const questions = of('confirm');
        const open = questions.filter(finding => !already.accepted.includes(finding.id) && isOpen(finding));
        const accept = say(isSaving ? 'save.confirmAccept' : isPaging ? 'dialog.continue' : 'print.anyway');
        if (open.length && !await this.#askAnyway(this.#sentences(open), open.flatMap(({cells}) => cells), accept)) return null;
        for (const finding of of('warning')) this.#told.add(view.sentenceOfFinding(finding));
        // A timed save, which asks nothing, can store with the same answers what was accepted here, also for a package.
        for (const finding of [...warnings, ...questions]) if (finding.kind !== 'stale') this.#seen.add(this.#mark(finding, events));
        return {accepted: idsOf(questions), told: idsOf(of('warning'))};
    }

    /** What a finding says about which answers, and what the clinician wanted to do. */
    #mark(finding, events) {
        return JSON.stringify([events.includes('save') ? 'save' : events, finding.id, this.view.textOf(finding), this.model.answersBehind(finding).map(({answer}) => [answer.state, answer.text])]);
    }

    #isSeen(finding, events) { return this.#seen.has(this.#mark(finding, events)); }

    #sentences(findings) { return [...new Set(findings.map(finding => this.view.sentenceOfFinding(finding)))]; }

    /**
     * What keeps the form from being saved before it is printed: an entry that is no answer, and what a check refuses, when
     * there is something to save.
     */
    refusals(isSaving) {
        const {model} = this;
        const events = this.isComplete('save') ? ['save', 'complete'] : ['save'];
        return isSaving || model.isDirty ? model.findings(events, {submission: 'save'}).filter(({severity}) => severity === 'error') : model.problems();
    }

    /**
     * Asks about answers that cannot be saved as they are. They must not keep the clinician from printing: the form on
     * paper has always shown whatever is typed, and it says itself that it is not saved.
     *
     * @param findings of {@link refusals}
     * @param isPossible whether what was asked for can show them. If not, the pages can
     * @param hasRecord whether it can show the saved record instead
     * @return 'page' to print them as they are, 'saved' to print the saved record, null to correct the answers first
     */
    askToPrint(findings, title, options) {
        return this.#askToPrint({sentences: this.#sentences(findings), cells: findings.flatMap(({cells}) => cells)}, title, options);
    }

    /**
     * The same after the server has refused the save before a print, because of something that the page did not know, such as
     * an entry in the chart. Printing would otherwise save again and be refused again, every time.
     *
     * @return as {@link askToPrint}; null as well when the save has ended in another way
     */
    async askAfterRefusal(title, options) { return this.#refused && this.#askToPrint(this.#refused, title, options); }

    async #askToPrint({sentences, cells}, title, {isPossible = true, hasRecord = false} = {}) {
        const {view} = this;
        const wanted = await showDialog({title, body: [say(isPossible ? 'print.uncorrected' : 'print.uncorrectedReport'), el('ul', {}, ...sentences.map(text => el('li', {text})))],
            buttons: [{label: say('dialog.cancel'), value: null}, ...hasRecord ? [{label: say('print.saved'), value: 'saved'}] : [],
                {label: say(isPossible ? 'print.asIs' : 'print.pagesAsIs'), value: 'page', primary: true}]});
        if (!wanted && cells.length) view.focus(cells[0]);
        return wanted;
    }

    /**
     * Asks before something is printed that is not in the chart: such a paper can go to a third party, and it says itself
     * that it is not saved.
     *
     * @return 'save' to save it first, 'print' to print it as it is, null when there is nothing to ask, undefined to print nothing
     */
    async askToSave(title) {
        if (!this.canWrite || !this.model.isDirty) return null;
        const wanted = await showDialog({title, body: [say(this.record.isNew ? 'print.newForm' : 'print.changedForm')], buttons: [{label: say('dialog.cancel'), value: null},
            {label: say('print.withoutSaving'), value: 'print'}, {label: say('print.saveFirst'), value: 'save', primary: true}]});
        return wanted ?? undefined;
    }

    async #askAnyway(messages, cells = [], accept = say('save.confirmAccept')) {
        const isAccepted = await confirm(messages, {accept});
        if (!isAccepted && cells.length) this.view.focus(cells[0]);
        return isAccepted;
    }

    // ---- saving

    /**
     * Saves the form.
     *
     * @param isStep part of something else: nothing is said when there is nothing to save, and the window stays open
     * @param isAsking the package can have a question before the save also where it is a part of something else
     * @param already see {@link examine}
     * @param repeats an attempt that the server did not carry out and that is made again
     * @return false when what comes after the save must not happen
     */
    async save(submission, {isStep, isAsking = !isStep, already, repeats} = {}) {
        const {model, view} = this;
        const isExit = this.#after(submission) === 'exit' && !isStep;
        this.#refused = null;
        if (this.#isStopped || model.readOnly || this.#isSending) return false;
        if (this.#drafting) await this.#drafting;
        if (this.#isStopped || model.readOnly || this.#isSending) return false;
        repeats ??= this.#attempt;
        // An earlier attempt without an answer comes first: only then is it known what is still to be saved.
        const isRepeated = this.#attempt !== null;
        const isSame = repeats?.submission === submission && repeats.changes === this.#changesToSend();
        // Whoever accepted something for a request has accepted it for its repeat, but not for what was typed since.
        if (isSame) already = repeats.examined;
        if (isRepeated) {
            if (!await this.#send(this.#attempt)) return false;
            // What was entered since then is kept before anybody is asked about it.
            await this.#settleDraft(true);
        }
        const isComplete = this.isComplete(submission);
        // The confirmed attempt was this save. A timed one has done nothing of what a submission does besides.
        const isDone = isRepeated && isSame && !repeats.body.timed && !model.hasPageToSave;
        // The attempt can have closed the record, which then takes no other save.
        if (isRepeated && !isDone && !this.token) return !model.isDirty;
        if (!isDone) {
            const examined = await this.examine(isComplete ? ['save', 'complete'] : ['save'], {submission, already, title: say('save.check')});
            if (!examined) return false;
            const isNeeded = model.isDirty || model.hasPageToSave || this.#taken().length || this.record.isNew || this.lifecycle.saveWhen === 'always' ||
                isComplete && this.record.complete === false || !Object.hasOwn(SUBMISSIONS, submission) || this.#waiting.some(({on}) => on.includes(submission));
            if (!isNeeded) {
                if (isExit) return await this.#mayLeave() && this.#leave();
                if (!isStep && !isRepeated) view.setState(say('state.unchanged'));
                this.#readAfterSave();
                return true;
            }
            const question = this.lifecycle.confirmSave?.[submission];
            if (question !== undefined && isAsking && !await confirm(view.wording(question, {}), {accept: say('action.save')})) return false;
            if (!await this.#send(this.#prepare(submission, examined))) return false;
            await this.#settleDraft();
        }
        if (!isExit) {
            this.#readAfterSave();
            return true;
        }
        if (model.isDirty) {
            view.notice('save', {severity: 'warning', text: say('save.later')});
            return false;
        }
        return await this.#mayLeave() && this.#finish(isComplete);
    }

    #prepare(submission, examined, timed = false) {
        const {model} = this;
        const refresh = this.#taken();
        return {submission, examined, changes: this.#changesToSend(), snapshot: model.snapshot(), refresh,
            body: {token: this.token, receipt: uuid(), submission, page: model.page ?? null, ...model.patch(refresh), accepted: examined.accepted, refresh, timed,
                ...this.#isUndecided ? {keepDraft: true} : {}}};
    }

    /** Everything that a save would send now, as text. */
    #changesToSend() {
        const refresh = this.#taken();
        return JSON.stringify([this.model.patch(refresh), refresh]);
    }

    /** Questions that still have the chart value that was taken over. The server knows the value itself; anything else in them was entered later. */
    #taken() { return [...this.#refreshed].filter(([item, value]) => same(this.model.cell(item).answer, value)).map(([item]) => item); }

    /** What a draft can hold: a chart value of a question that nobody can answer is offered again instead. */
    #draftPatch() { return this.model.patch(this.#taken().filter(item => this.model.questions.get(item).readOnly)); }

    /** Sends one attempt. Its body never changes, so that repeating it can only confirm what has already been saved. */
    async #send(attempt) {
        const {view} = this;
        this.#isSending = true;
        view.main.setAttribute('aria-busy', 'true');
        view.setState(say('state.saving'));
        view.notice('save');
        const result = await this.server.sendSafely(this.data.urls.save, attempt.body, isConfirmation);
        this.#isSending = false;
        view.main.removeAttribute('aria-busy');
        this.#attempt = null;
        if (result.state === 'ok') return this.#accept(attempt, result.data);
        view.setState(say('state.unsaved'), true);
        const again = {label: say('save.retry'), run: () => this.commands.start(this, () => this.save(attempt.submission, {repeats: attempt}))};
        if (result.state === 'unknown') {
            this.#attempt = attempt;
            view.notice('save', {severity: 'error', text: say('save.unknown'), actions: [again], canClose: false});
            return false;
        }
        if (result.state === 'signedOut') {
            // The answer to an earlier try of the same attempt may have been lost, so it keeps its receipt.
            this.#attempt = attempt;
            this.#tellEnded();
            return false;
        }
        return this.#refuse(attempt, result.error, again);
    }

    /** The editor of this window ended with the session. Another attempt has no chance, also after a new sign-in. */
    #tellEnded() {
        this.#isEnded = true;
        this.view.notice('save', {severity: 'error', text: say('save.session'), canClose: false, more: this.model.isDirty ? [this.#changes()] : [], actions: [
            {label: say('save.signIn'), run: () => { open(this.server.context + '/', '_blank'); return false; }}]});
    }

    async #refuse(attempt, error, again) {
        const {view} = this;
        const {code, message, items = [], confirm: questions = []} = error;
        // A check has one sentence for all its questions.
        const found = Map.groupBy(items, ({message: text}) => text);
        const entries = [...found].map(([text, places]) => ({text, cells: places.filter(({item}) => this.model.questions.has(item)).flatMap(({item, row}) =>
            this.model.cells(item).filter(cell => row === undefined || row === null || cell.row?.key === String(row)))}));
        if (code === 'check' && !entries.length && questions.length) {
            const cells = questions.flatMap(({id}) => {
                const [, about, name] = /^(?:([^:]+):)?(.+)$/.exec(id);
                const asked = about === 'calculation' || about === 'required' ? [name] : this.model.checks.find(check => check.id === name)?.items ?? [];
                return asked.filter(item => this.model.questions.has(item)).flatMap(item => this.model.cells(item));
            });
            if (!await this.#askAnyway(questions.map(question => question.message), cells)) return false;
            // The clinician approved the submitted answers. Keep that snapshot and its row keys so
            // model.saved leaves edits made while awaiting the server pending for a separate save.
            const accepted = [...new Set([...attempt.examined.accepted, ...idsOf(questions)])];
            return this.#send({...attempt, examined: {...attempt.examined, accepted},
                body: {...attempt.body, receipt: uuid(), accepted}});
        }
        if (code === 'check' || code === 'invalid') {
            const isHere = entries.some(({cells}) => cells.some(cell => view.canReach(cell)));
            // Where the reason belongs to questions, the server repeats it with each of them.
            const told = isHere ? entries : entries.filter(({text}) => !message || !text.includes(message));
            this.#refused = {isOfAnswers: code === 'check', sentences: told.length ? told.map(({text}) => text) : [message || say('save.' + code)], cells: entries.flatMap(({cells}) => cells)};
            const title = code === 'invalid' ? [say('save.invalid'), message].filter(Boolean).join(' ') : isHere ? say('save.check') : told.length ? say('save.refused') : notSaved(message);
            const unsaved = el('div', {role: 'status'});
            view.showProblems(title, told, [], [unsaved]);
            // Nothing on the page helps, so the form will be closed or loaded again.
            if (!isHere && this.model.isDirty) await this.#tellKept(unsaved);
            return false;
        }
        if (code === 'conflict') return this.#endRepeated(attempt, message);
        const actions = {stale: [this.#latest()], unavailable: [again]}[code] ?? [];
        const text = ['stale', 'denied', 'unavailable'].includes(code) ? say('save.' + code) : say('save.invalid');
        // The clinician needs the entered answers to repeat them in the current record.
        view.notice('save', {severity: 'error', text: [text, code === 'stale' ? '' : message].filter(Boolean).join(' '), actions, canClose: false, more: code === 'stale' ? [this.#changes()] : []});
        return false;
    }

    #latest() { return {label: say('save.openLatest'), run: () => { open(this.data.urls.latest ?? this.data.urls.form, '_blank'); return false; }}; }

    /** Says what becomes of the unsaved answers when this window is closed or loaded again. */
    async #tellKept(place) {
        const isKept = this.#autosave.mode !== 'off' && await this.#keepDraft();
        const unfinished = isKept ? this.#unfinished() : '';
        place.replaceChildren(el('p', {text: [say(isKept ? 'save.kept' : 'save.notKept'), unfinished].filter(Boolean).join(' ')}), ...isKept && !unfinished ? [] : [this.#changes()]);
    }

    /** The unsaved answers as a list that can be read and copied. Without {@code changed} it is made anew whenever it is unfolded. */
    #changes(changed) {
        const list = el('ul', {});
        const fill = () => {
            const cells = changed ?? [...this.model.everyCell()].filter(cell => cell.isEdited);
            list.replaceChildren(...cells.map(cell => el('li', {text: this.view.sentenceOf(cell)})));
        };
        fill();
        return el('details', {on: {toggle: event => { if (event.currentTarget.open) fill(); }}}, el('summary', {text: say('save.changes')}), list);
    }

    #accept(attempt, reply) {
        const {model, view} = this;
        const wasNew = this.record.isNew;
        this.token = reply.token;
        // One that the clinician has not decided about is not of this window yet.
        this.#hasExcluded = false;
        this.#hasDraft = reply.hasDraft === true && !this.#isUndecided;
        if (wasNew) this.#isFirst = true;
        this.#tellSaved(reply, attempt.body.timed);
        for (const item of attempt.refresh) {
            this.#refreshed.delete(item);
            // The server offers it to the next save no more. Whoever wants the chart value again enters it as an answer.
            this.#offered.delete(item);
        }
        model.setRecord({...this.record, ...reply.record});
        // Every save gives the record another number. Those of the opening would open the older one.
        this.data.links = reply.links;
        Object.assign(this.data.urls, reply.urls);
        this.#showAddress();
        try {
            // Later edits can put a question back to the value that it had before the save. That is a change again.
            model.saved(attempt.snapshot, reply);
            this.#takeResults(reply.results);
        } catch (error) {
            return this.#endAfterSave(attempt, error);
        }
        this.#kept = null;
        this.#isBlocked = false;
        view.notice('other-draft');
        this.#hasSaved = true;
        this.#isEnded = false;
        view.clearIssues();
        this.#waiting = (reply.effects ?? []).filter(({state}) => state === 'waiting');
        view.notice('effects', this.#waiting.length ? {severity: 'warning', text: this.#waitingText(), canClose: false} : undefined);
        if (wasNew || !attempt.body.timed) this.#refreshChartWindow();
        this.#changed();
        this.#savedWords = this.#savedText();
        view.setState(model.isDirty ? say('state.unsaved') : this.#savedWords);
        if (model.isDirty && !attempt.body.timed) view.announce(say('save.later'));
        this.#isClosing = !this.token;
        return true;
    }

    /** Address at which this window shows the saved record. */
    #address() {
        const address = new URL(location.href);
        const source = new URL(this.data.urls.form ?? location.href, location.href).searchParams.get('source');
        if (source) address.searchParams.set('source', source);
        address.searchParams.set('formId', this.record.id);
        return address;
    }

    /** Reloading this window has to open what was saved, not another new form. The save is done, whatever the browser says to it. */
    #showAddress() {
        const {view} = this;
        view.notice('address');
        try {
            const address = this.#address();
            if (address.href !== location.href) history.replaceState(history.state, '', address);
        } catch {
            // A browser allows only so many changes of the address in a short time.
            view.notice('address', {severity: 'warning', text: say('save.address')});
        }
    }

    /** What the server says about a save. Until the clinician presses something after it, nobody can have read it. */
    #tellSaved({notices = [], effects = []}, isTimed) {
        const {view} = this;
        const unread = this.#unread;
        // A save that nobody asked for must not take away the words of the one before.
        if (!isTimed) {
            this.#isHeld = false;
            view.notice('unread');
            for (const {dataset: {notice: id}} of view.notices.querySelectorAll('[data-notice^="saved-"]')) if (!unread.has(id)) view.notice(id);
        }
        const tell = (id, severity, text, isUrgent) => {
            view.notice(id, {severity, text});
            if (isUrgent) unread.set(id, {severity, text});
        };
        for (const {severity, text} of notices) tell('saved-' + text, severity, text, ['warning', 'error'].includes(severity) && !this.#told.has(text));
        for (const {id, state, message} of effects) {
            const own = 'effect-' + id;
            view.notice(own);
            unread.delete(own);
            if (Object.hasOwn(EFFECTS, state)) tell(own, EFFECTS[state], say('save.effect.' + state, {name: message || id}), true);
        }
    }

    /** The clinician pressed something while these notices were on the page. */
    noticesSeen() { this.#unread.clear(); }

    /** The saved answers that are not in the chart yet, and the way to get them there. */
    #waitingText() {
        const {model, view} = this;
        const ways = new Map();
        for (const {id, message, on, items = []} of this.#waiting) {
            const way = Object.keys(SUBMISSIONS).find(name => on.includes(name)) ?? '';
            const names = items.length ? items.map(item => view.nameOfItem(item)) : [message || id];
            ways.set(way, new Set([...ways.get(way) ?? [], ...names]));
        }
        return [...ways].map(([way, names]) => say('save.effect.waiting', {list: [...names].join(', ')}) + (way ? ' ' + say('save.effect.by', {action: say('action.' + way)}) : '')).join(' ');
    }

    #savedText() {
        const {length: count} = this.model.suggested;
        return say(count ? 'state.savedWithout' : 'state.saved', {time: clock(), count});
    }

    /**
     * The save worked, but its answer does not tell which row or suggestion is which. An edit made now could reach another
     * row, so the window only shows what it has, says that nothing has to be repeated and opens the saved form again.
     */
    #endAfterSave(attempt, error) {
        console.error(error);
        this.view.setState(say('state.saved', {time: clock()}));
        this.#end(attempt, say('save.reopen'), {label: say('save.reopenAction'), run: () => {
            this.#isLeaving = true;
            location.replace(this.#address());
            return false;
        }});
        // Nothing was entered after the save, so a draft that it left has nothing that is still wanted.
        if (this.#hasDraft && this.#isLeaving) void this.#keep('discard', true, !this.#isDiscarded);
        return false;
    }

    /**
     * An earlier attempt of the save was carried out, and the server has no answer to it any more, because the editor is
     * gone. Its words say so. Anything more from here would only be refused.
     */
    #endRepeated(attempt, message) {
        this.#attempt = null;
        this.view.setState('');
        return this.#end(attempt, message, this.#latest());
    }

    /** The save of an attempt was carried out, but this window cannot go on from it. It shows what was entered after that. @return false */
    #end({snapshot}, text, action) {
        const {model, view} = this;
        const later = [...model.everyCell()].filter(cell => cell.answer !== snapshot.answers.get(cell) && (snapshot.answers.has(cell) || isRecorded(cell.answer)));
        this.#isStopped = true;
        this.#isLeaving = !later.length;
        view.sheet.inert = true;
        view.notice('save', {severity: 'error', canClose: false, text: text + (later.length ? ' ' + say('save.later') : ''), more: later.length ? [this.#changes(later)] : [], actions: [action]});
        return false;
    }

    /** Every command has ended. What follows a save in the same command, such as printing or opening a bill, comes before the window goes. */
    allDone() { if (this.#isClosing) this.#close(); }

    /** The record can no longer be changed from this window. What is entered later stays visible, with a word about it. */
    #close() {
        const {model, view} = this;
        // Not every browser waits in print() until the paper is made.
        if (view.isPrinting) return addEventListener('afterprint', () => this.allDone(), {once: true});
        this.#isClosing = false;
        view.setState(say('state.closed'));
        const recovery = document.getElementById?.('encounterFormRecovery');
        const hasRecovery = Boolean(recovery && !recovery.hidden);
        if (hasRecovery || this.#isLeaving || this.#isFinished) {
            view.sheet.inert = true;
            view.updateOffers();
            return;
        }
        if (model.isDirty) return view.notice('save', {severity: 'warning', text: say('state.closed') + ' ' + say('save.later'), more: [this.#changes()], canClose: false});
        if (this.#waiting.length || this.#unread.size) return view.notice('save', {severity: 'warning', text: say('state.closed'), canClose: false});
        this.#isLeaving = true;
        location.replace(this.#address());
    }

    /** Tells the window that opened this one which record was saved. A page such as a bill may show a list of them. */
    #tellOpener() {
        const {opener} = window;
        const {data: {form, chart}, record} = this;
        try {
            if (!opener || opener.closed) return;
            opener.dispatchEvent(new opener.CustomEvent('carlos:form-saved', {detail: {form: form.id, record: record.id, demographicNo: chart?.demographicNo}}));
        } catch (error) {
            // The clinician may have gone to another site in that window, which is then closed to this one.
            if (error.name !== 'SecurityError') throw error;
        }
    }

    #refreshChartWindow() {
        const told = {severity: 'info', text: say('encounter.refresh')};
        const failed = () => this.view.notice('chart-window', told);
        this.view.notice('chart-window');
        // Without the shared script nobody has told the window behind this one.
        const isMissing = !window.refreshEncounterForms && window.opener && !window.opener.closed;
        if (isMissing || window.refreshEncounterForms?.(window, this.data.chart?.demographicNo, failed) === false) {
            failed();
            this.#unread.set('chart-window', told);
        }
        this.#tellOpener();
    }

    // ---- leaving

    /** After a save that ends the work: offers the text to the open note and closes the window. */
    #finish(isComplete) {
        const {view, lifecycle: {encounterText}} = this;
        document.getElementById?.('encounterFormRecovery')?.remove();
        this.#isFinished = true;
        const text = isComplete && encounterText !== undefined ? view.wording(encounterText, {}) : '';
        if (!text) return this.#leave();
        const note = el('textarea', {id: 'encounterFormReference', class: 'form-control form-control-sm', rows: 3, readonly: true, 'aria-label': say('encounter.copy')});
        const recovery = el('div', {id: 'encounterFormRecovery', class: 'nf-notice alert alert-warning', role: 'alert', hidden: true}, el('p', {text: say('encounter.copy')}), note);
        view.notices.append(recovery);
        // The note gets the text at once, also when this window has a reason to stay: it can be closed in more ways than one.
        const own = {opener: window.opener, document, close: () => this.#leave()};
        if (window.completeEncounterForm) window.completeEncounterForm(own, this.data.chart?.demographicNo, text, this.encounter);
        else {
            // The shared script did not load, so that nobody else keeps the text.
            note.value = text;
            recovery.hidden = false;
        }
        if (!recovery.hidden && this.#unread.size) this.#hold();
        return true;
    }

    /**
     * Closes the window; where the browser does not allow it, says that it can be closed. A window that closes takes the
     * words of the last save with it, so it stays when nobody can have read them.
     */
    #leave() {
        if (this.#unread.size) return this.#hold();
        // What was given up, or taken back after it was kept, would be offered as unsaved work at the next opening.
        if (this.#isDiscarded && (this.#hasDraft || this.#hasExcluded)) void this.#keep('discard', true);
        else if (this.#hasDraft && !this.model.isDirty) void this.#keep('discard', true, true);
        this.#isLeaving = true;
        window.close();
        setTimeout(() => {
            if (window.closed) return;
            // Nothing can be lost any more when the clinician has given it up.
            this.#isLeaving = this.#isDiscarded;
            const isUnknown = this.#attempt !== null;
            this.view.notice('exit', {severity: isUnknown ? 'warning' : 'success', canClose: !this.#isDiscarded,
                text: isUnknown ? say('exit.unknown') + ' ' + say('exit.close') : say(this.#isDiscarded ? 'exit.discarded' : 'exit.close')});
        }, 400);
        return true;
    }

    /** Shows first of all what has to be read. The form is saved, so the button only closes the window. */
    #hold() {
        const {view} = this;
        this.#isHeld = true;
        const texts = [...this.#unread.values()];
        for (const id of this.#unread.keys()) view.notice(id);
        const notice = view.notice('unread', {severity: texts.some(({severity}) => severity === 'error') ? 'error' : 'warning', text: say('exit.unread'),
            more: [el('ul', {}, ...texts.map(({text}) => el('li', {text})))], canClose: false,
            actions: [{label: say('dialog.close'), run: async () => {
                this.noticesSeen();
                let isLeft = false;
                await this.commands.start(notice, async () => { isLeft = await (this.model.isDirty ? this.exit() : this.#leave()); });
                return isLeft;
            }}]});
        view.notices.prepend(notice);
        notice.tabIndex = -1;
        notice.focus({preventScroll: true});
        view.reveal(notice);
        return false;
    }

    /** Leaving ends what this window knows about entries in the chart that are still to be made. */
    async #mayLeave() {
        if (!this.#waiting.length) return true;
        const isBound = this.#waiting.some(({on}) => on.includes('saveExit'));
        const wanted = await showDialog({title: say('exit.title'), body: [this.#waitingText()], buttons: [{label: say('exit.stay'), value: null},
            {label: say('exit.anyway'), value: 'leave'}, ...isBound ? [{label: say('action.saveExit'), value: 'save', primary: true}] : []]});
        if (wanted === 'save') await this.save('saveExit');
        return wanted === 'leave';
    }

    async exit() {
        const {model} = this;
        if (model.readOnly || this.#isDiscarded) return this.#leave();
        if (!model.isDirty && !this.#attempt) {
            return await this.#mayLeave() && this.#leave();
        }
        const isLater = this.#attempt?.changes !== this.#changesToSend();
        const wanted = await showDialog({title: say('exit.title'), body: [...this.#attempt ? [say('exit.unknown')] : [], ...isLater ? [say('exit.message')] : [],
            ...this.#waiting.length ? [this.#waitingText()] : []], buttons: [{label: say('exit.stay'), value: null},
            {label: say('exit.discard'), value: 'discard'}, {label: say('action.saveExit'), value: 'save', primary: true}]});
        if (wanted === 'save') return this.save('saveExit');
        if (wanted !== 'discard') return false;
        // What nobody has read yet comes first. After it the clinician decides again.
        return this.#unread.size ? this.#hold() : this.#discard();
    }

    /** Nothing of this window is saved or kept from now on, also when the browser leaves it open. */
    #discard() {
        const {view} = this;
        this.#isStopped = true;
        this.#isDiscarded = true;
        view.sheet.inert = true;
        view.setState('');
        for (const id of ['draft', 'save']) view.notice(id);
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
        this.view.updateOffers();
        this.view.setState(say('state.unsaved'), true);
        this.view.notice('stopped', {severity: 'error', text: say('fatal.stopped', {detail: error.message}), canClose: false, more: [this.#changes()]});
    }

    /**
     * Tells CARLOS now and then that this window is still open, so that forms opened later do not take its editor away.
     * A window that CARLOS has forgotten says so at once: whatever is typed from then on could not be saved.
     */
    #watchWindow() {
        const url = this.data.urls.window;
        if (!url || !this.token) return;
        let last = Date.now();
        const ask = async () => {
            if (document.visibilityState !== 'visible' || !this.token || this.#isStopped || this.#isEnded || this.#isSending || this.#attempt) return;
            last = Date.now();
            const {token} = this;
            const {state, error} = await this.server.send(url, {token, open: true});
            // A save that was sent meanwhile replaces the token, and says itself how it ended.
            if (token !== this.token || this.#isSending || this.#isStopped || this.#attempt) return;
            if (state === 'signedOut') this.#tellEnded();
            else if (state === 'refused' && error.code === 'invalid') this.#lose();
        };
        const tell = () => { ask().catch(error => this.fail(error)); };
        setInterval(tell, STILL_OPEN);
        document.addEventListener('visibilitychange', () => { if (Date.now() - last >= STILL_OPEN) tell(); });
        addEventListener('pageshow', event => { if (event.persisted) tell(); });
        addEventListener('pagehide', () => { if (this.token) void this.server.send(url, {token: this.token, open: false}, {isLast: true}); });
    }

    #lose() {
        const {model, view} = this;
        this.#isStopped = true;
        view.sheet.inert = true;
        if (model.isDirty) view.setState(say('state.unsaved'), true);
        view.notice('save', {severity: 'error', canClose: false, text: say(model.isDirty ? 'save.lost' : 'save.lostNothing'), more: model.isDirty ? [this.#changes()] : [],
            actions: [{label: say('save.reopenAction'), run: () => { open(this.data.urls.latest ?? this.data.urls.form, '_blank'); return false; }}]});
    }

    // ---- drafts and timed saves

    /** A package that says nothing about it keeps unsaved answers as a draft. */
    get #autosave() { return {mode: 'draft', seconds: 60, ...this.lifecycle.autosave}; }

    #watchDrafts() {
        const {mode, seconds} = this.#autosave;
        if (!['off', 'draft', 'revision'].includes(mode)) throw new Error('Unknown autosave ' + mode);
        if (mode === 'off') return;
        setInterval(() => { if (!isDialogOpen()) this.commands.start('timed', () => this.#saveTimed(mode)); }, seconds * 1000);
        // The last moment at which a page that is being closed or signed out can still send something.
        document.addEventListener('visibilitychange', () => {
            if (document.visibilityState !== 'hidden' || this.#isLeaving) return;
            // Nobody looks at the page now. When the clinician comes back, both are there to read.
            this.#keepDraft(true).catch(error => {
                this.view.setState(say('state.draftFailed'), true);
                this.fail(error);
            });
        });
    }

    async #saveTimed(mode) {
        const {model, view} = this;
        if (this.#drafting) await this.#drafting;
        if (this.#isStopped || this.#isEnded || this.#isSending || this.#attempt || !this.token || this.#isUndecided) return;
        if (mode === 'draft' || !model.isDirty) return this.#keepDraft();
        // Chart history never gets by itself what a save of the clinician would refuse or ask about.
        const events = ['save'];
        const found = model.findings(events, {submission: 'save'});
        if (found.some(finding => finding.severity === 'error' || finding.severity === 'confirm' && !this.#isSeen(finding, events))) return this.#keepDraft(false, true);
        const attempt = this.#prepare('save', {accepted: idsOf(found.filter(({severity}) => severity === 'confirm')), told: []}, true);
        this.#isSending = true;
        const result = await this.server.sendSafely(this.data.urls.save, attempt.body, isConfirmation);
        this.#isSending = false;
        if (result.state === 'ok') {
            if (this.#accept(attempt, result.data)) await this.#settleDraft();
            this.#readAfterSave();
        } else if (result.state === 'refused' && ['check', 'invalid'].includes(result.error?.code)) await this.#keepDraft(false, true);
        else if (result.state === 'refused' && result.error.code === 'conflict') this.#endRepeated(attempt, result.error.message);
        else {
            if (result.state !== 'refused') this.#attempt = attempt;
            if (result.state === 'signedOut') this.#tellEnded();
            view.setState(say({signedOut: 'state.unsaved', unknown: 'state.timedUnknown'}[result.state] ?? 'state.timedFailed'), true);
        }
    }

    /** A draft holds answers. What is typed and not one yet would be lost with this window, and that has to be said. */
    #unfinished() {
        const names = [...this.model.everyCell()].filter(({answer}) => answer.state === 'INVALID').map(cell => this.view.nameOf(cell));
        return names.length ? say('state.draftWithout', {list: names.join(', ')}) : '';
    }

    /** Serializes draft requests; dispatches the initial visibilitychange keepalive synchronously and skips overlapping ones. */
    #runDraft(isLast, work) {
        if (this.#drafting && isLast) return Promise.resolve();
        const next = this.#drafting ? this.#drafting.then(work) : new Promise((resolve, reject) => {
            try {
                Promise.resolve(work()).then(resolve, reject);
            } catch (error) {
                reject(error);
            }
        });
        const tracked = next.then(() => {}, () => {}).finally(() => { if (this.#drafting === tracked) this.#drafting = null; });
        this.#drafting = tracked;
        return next;
    }

    /**
     * @param isUnchecked a timed save would have stored the answers, but they have to be looked at first
     * @return true when the server has all answers of now that are finished
     */
    #keepDraft(isLast, isUnchecked = false) {
        return this.#runDraft(isLast, () => this.#keepDraftNow(isLast, isUnchecked));
    }

    async #keepDraftNow(isLast, isUnchecked = false) {
        const {model, view} = this;
        if (!this.token || this.#isSending || this.#isStopped || this.#isDiscarded || this.#isEnded || this.#isUndecided) return;
        if (!model.isDirty) return this.#dropDraftNow(isLast);
        const patch = this.#draftPatch();
        const changes = JSON.stringify(patch);
        const unfinished = this.#unfinished();
        const without = unfinished && ' ' + unfinished;
        // Keeping nothing would remove what was kept before.
        if (![patch.set, patch.rows].some(part => Object.keys(part).length)) {
            if (!this.#isSending && model.isDirty) view.setState(say('state.unsaved') + without);
            return;
        }
        if (changes !== this.#kept?.changes) {
            const {token} = this;
            const had = this.#hasDraft;
            // Also when the answer is lost, or comes after the clinician has taken everything back.
            this.#hasDraft = true;
            const result = await this.#keep('keep', isLast);
            if (token !== this.token || this.#isStopped || this.#isDiscarded) return;
            if (result.state === 'refused') this.#hasDraft = had;
            if (result.state !== 'ok') this.#kept = null;
            if (result.state === 'signedOut') {
                this.#tellEnded();
                if (!this.#isSending && model.isDirty) view.setState(say('state.unsaved') + without, true);
                return;
            }
            // Another window of this user keeps work of its own. That is told once, and tried again: it may be saved or closed by now.
            const isBlocked = result.state === 'refused' && result.error.code === 'conflict';
            if (isBlocked !== this.#isBlocked) {
                this.#isBlocked = isBlocked;
                view.notice('other-draft', {severity: 'warning', text: isBlocked ? result.error.message : undefined});
            }
            if (isBlocked) {
                if (!this.#isSending && model.isDirty) view.setState(say('state.unsaved') + without, true);
                return;
            }
            if (result.state !== 'ok') {
                if (!this.#isSending && model.isDirty) view.setState(say('state.draftFailed'), true);
                return;
            }
            this.#kept = {changes, time: clock()};
            // The response confirms only the snapshot sent. Typing remains possible during the request.
            if (changes !== JSON.stringify(this.#draftPatch()) || unfinished !== this.#unfinished()) {
                if (model.isDirty && !this.#isSending) view.setState(say('state.unsaved'));
                return false;
            }
        }
        if (!this.#isSending && model.isDirty) view.setState(say(isUnchecked ? 'state.draftUnchecked' : 'state.draft', {time: this.#kept.time}) + without);
        return true;
    }

    /**
     * A save that was confirmed at its repeat leaves a draft that holds more than the save: what was entered while nobody knew
     * whether it was carried out, and may have been taken back since. The saved answers in it would be offered as unsaved work
     * in the next new form. What is unsaved now takes its place, and when that is nothing, it goes.
     *
     * @param isRepeated what is unsaved now is kept also when no draft was left
     */
    async #settleDraft(isRepeated = false) {
        if (!this.token || this.#isStopped) return;
        const {model} = this;
        const {set, rows} = this.#draftPatch();
        const isNothing = !model.isDirty || ![set, rows].some(part => Object.keys(part).length);
        const isLeft = this.#hasDraft;
        if (isLeft && isNothing) await this.#dropDraft();
        // Of an entry that is not finished this says that it is not kept.
        if ((isLeft || isRepeated) && model.isDirty && this.#autosave.mode !== 'off') await this.#keepDraft();
    }

    /** What was kept and then taken back would be offered as unsaved work at the next opening. */
    #dropDraft(isLast) {
        return this.#runDraft(isLast, () => this.#dropDraftNow(isLast));
    }

    async #dropDraftNow(isLast) {
        if (!this.#hasDraft || !this.token || this.#isSending || this.#isStopped || this.#isDiscarded) return;
        const {token} = this;
        const {state, data} = await this.#keep('discard', isLast, true);
        if (token !== this.token || this.#isStopped || this.#isDiscarded) return;
        if (state !== 'ok') this.#kept = null;
        if (state === 'signedOut') return this.#tellEnded();
        // The next time tries it again.
        if (state !== 'ok') return;
        this.#hasDraft = false;
        this.#hasExcluded = data?.hasDraft === true;
        this.#kept = null;
        // The words of the save that left this draft stay.
        if (!this.#isSending && !this.model.isDirty && this.view.state.textContent !== this.#savedWords) this.view.setState('');
    }

    #keep(action, isLast, automatic = false) {
        const {model, server, token, data} = this;
        const body = {token, action, ...automatic ? {automatic} : {}, page: model.page ?? null, ...action === 'keep' ? this.#draftPatch() : {set: {}, rows: {}}};
        // Browsers refuse to finish a large request after the page is gone.
        return server.send(data.urls.draft, body, {isLast: isLast && JSON.stringify(body).length < 60000});
    }

    #offerDraft() {
        const {data: {draft}, view} = this;
        if (!draft) return;
        this.#isUndecided = true;
        // Nothing of it fits this record any more. The clinician still decides when it goes, so a save leaves it alone.
        const isEmpty = ![draft.set, draft.rows].some(part => Object.keys(part).length);
        const hasTimer = this.#autosave.mode !== 'off';
        // A save can replace the editor token. Run decisions in click order with saves,
        // and ignore a second decision if the first already settled this offer.
        const decide = action => async () => {
            // The command queue reports exceptions. Only a successful decision may dismiss the offer.
            const result = await this.commands.start(null, () => this.#isUndecided && this.canWrite && action());
            return result === true;
        };
        view.notice('draft', {severity: 'warning', text: say('draft.found', {time: draft.saved ? dateTime(draft.saved) : '?'}), canClose: false,
            more: [draft.notice, hasTimer && say('draft.undecided')].filter(Boolean).map(text => el('p', {text})), actions: [
                ...isEmpty ? [] : [{label: say('draft.restore'), run: decide(() => this.#restoreDraft(draft))}],
                {label: say('draft.discard'), run: decide(async () => {
                    const {state, error} = await this.#keep('discard');
                    const isDone = state === 'ok';
                    if (state === 'signedOut') this.#tellEnded();
                    else view.notice('draft-discard', {severity: 'error', text: isDone ? undefined : [say('draft.notDiscarded'), error?.message].filter(Boolean).join(' ')});
                    if (isDone) {
                        this.#isUndecided = false;
                        view.notice('draft-restored');
                    }
                    return isDone;
                })}
            ]});
    }

    /** @return false when the clinician wants to keep the answers that the draft would replace; it stays offered */
    async #restoreDraft(draft) {
        const {model, view} = this;
        // Recorded or typed later than the draft: replacing it is a decision of its own.
        const isOld = draft.isOlder === true || this.#hasSaved;
        const replaced = model.replacedBy(draft, canonicalAnswer).filter(({cell}) => isOld || cell.isEdited);
        const lines = replaced.map(({cell, next}) => say('draft.replace', {question: view.nameOf(cell), now: view.wordsOf(cell),
            next: view.wordsOf(cell, next) || say('answer.none')}));
        if (lines.length && !await showDialog({title: say('draft.replaces'), body: [el('ul', {}, ...lines.map(text => el('li', {text})))],
            buttons: [{label: say('dialog.cancel'), value: null}, {label: say('draft.restore'), value: true, primary: true}]})) return false;
        const left = model.restore(draft, canonicalAnswer, {requireAll: true});
        if (left.length) {
            // The server normally filters these out. Keep the offer undecided if the page still
            // could not restore everything, so that a visibility change cannot delete the draft.
            const names = left.map(id => model.groups.get(id)?.text || model.questions.get(id)?.text || id);
            view.notice('draft-restored', {severity: 'warning', text: say('draft.partly', {list: names.join(', ')})});
            return false;
        }
        view.notice('draft-discard');
        this.#isUndecided = false;
        this.#hasDraft = true;
        for (const cell of model.everyCell()) if (cell.isChanged) view.settled(cell);
        if (draft.page && view.pages.has(draft.page)) view.pages.show(draft.page);
        view.notice('draft-restored', {text: say('draft.restored'), severity: 'info'});
        return true;
    }

    // ---- chart details that changed since the record was made

    #offerChart() {
        const {data, view} = this;
        const {mode = 'offer', message} = data.behaviour?.chartRefresh ?? {};
        if (!['offer', 'command', 'warn'].includes(mode)) throw new Error('Unknown refresh ' + mode);
        if (!data.chartRefresh?.length || mode === 'command') return;
        view.notice('chart', {text: message === undefined ? say('chart.found') : view.wording(message, {}),
            actions: mode === 'warn' ? [] : [{label: say('chart.review'), run: () => this.commands.press('refreshChart', {}, this)}]});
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
                el('td', {text: view.wordsOf(entry.cell)}), el('td', {text: view.wordsOf(entry.cell, entry.answer)}));
        });
        const table = el('table', {class: 'table table-sm nf-chart-table'}, el('thead', {}, el('tr', {}, el('td'),
            ...['question', 'record', 'now'].map(key => el('th', {scope: 'col', text: say('chart.' + key)})))), el('tbody', {}, ...rows));
        const chosen = await showDialog({title: say('chart.title'), body: [table], wide: true, buttons: [{label: say('dialog.cancel'), value: null},
            {label: say('chart.apply'), primary: true, accept: () => entries.filter((entry, index) => rows[index].querySelector('input').checked)}]});
        if (!chosen?.length) return false;
        const taken = chosen.map(({item, cell, answer}) => ({item, cell, value: isRecorded(answer) ? answer : NULL}));
        model.edit(taken.map(({cell, value}) => [cell, value]));
        for (const {item, cell, value} of taken) {
            if (this.#offered.has(item)) this.#refreshed.set(item, value);
            view.settled(cell);
        }
        view.notice('chart', {severity: 'info', text: say('chart.applied')});
        return true;
    }

    // ---- operations and reports

    /**
     * An entry in the chart that is no part of a save. Until its answer is certain, the same step with the same values is the
     * same request with the same receipt: the server makes the entry once, whoever repeats it, the notice or the clinician.
     *
     * @param isInWindow a window for entries says itself why the entry was not made
     * @param later what follows when the entry is confirmed only after another attempt from the notice; receives the result
     * @return {isDone: true, result}, or {isDone: false, text, isUnknown, isEnded}
     */
    async carryOut(operation, input, {isInWindow = false, later} = {}) {
        const {data, model, view} = this;
        const key = JSON.stringify([operation, input]);
        const prior = this.#unconfirmed.get(key);
        const body = prior ? {...prior, token: this.token ?? prior.token} : {token: this.token, receipt: uuid(), operation, input};
        this.#entering++;
        const result = await this.server.sendSafely(data.urls.invoke, body, reply => this.#isReadable(operation, reply));
        this.#entering--;
        const {code, message} = result.error ?? {};
        // An attempt before a server that is too busy, or before the end of the session, may have been carried out.
        if (result.state === 'unknown' || result.state === 'signedOut' || code === 'unavailable') {
            this.#unconfirmed.set(key, body);
            const isEnded = result.state === 'signedOut';
            const text = isEnded ? say('invoke.look') + ' ' + say('save.session') : say('invoke.unknown');
            const repeat = async () => {
                const next = await this.carryOut(operation, input, {later});
                if (next.isDone) await later?.(next.result);
            };
            view.notice('unconfirmed-' + body.receipt, {severity: 'error', canClose: false, text,
                actions: isEnded ? [] : [{label: say('invoke.retry'), run: () => this.commands.start(body, repeat)}]});
            return {isDone: false, isUnknown: true, isEnded, text};
        }
        this.#unconfirmed.delete(key);
        view.notice('unconfirmed-' + body.receipt);
        if (result.data?.state === 'ok') {
            const rows = model.typedResult(operation, result.data);
            model.setResult(operation, rows, result.data.renewed);
            view.notice('operation-' + operation, {severity: 'success', text: rows.message || say('invoke.done')});
            return {isDone: true, result: rows};
        }
        const {unavailable} = data.behaviour.operations[operation];
        // A conflict is the answer to a repeated step that was done. What the package says about a step that was not would be wrong.
        const text = code === 'conflict' ? message : [unavailable !== undefined && view.wording(unavailable, {}), message ?? result.data?.message].filter(Boolean).join(' ') || say('invoke.notDone');
        view.notice('operation-' + operation, isInWindow ? undefined : {severity: 'error', text});
        return {isDone: false, isUnknown: false, isEnded: false, text};
    }

    /** An answer that cannot be read confirms nothing. The names of its fields are for the administrator, its values are not. */
    #isReadable(operation, reply) {
        try {
            return typeof reply?.state === 'string' && Boolean(this.model.typedResult(operation, reply));
        } catch {
            console.error('Unknown result of ' + operation);
            return false;
        }
    }

    /**
     * Reads what an operation gives, in the place of what it gave before.
     *
     * @param isAfterEntry the same command has just made an entry in the chart, which a failed read does not undo
     * @return result with its rows, or null after telling why there is none
     */
    async read(operation, input, {isAfterEntry = false} = {}) { return this.#take(operation, input, await this.#ask(operation, input), isAfterEntry); }

    #ask(operation, input) {
        const {data} = this;
        return this.server.sendSafely(data.urls.invoke, {token: this.token ?? data.editor?.readingToken, receipt: uuid(), operation, input});
    }

    /** Puts what the server answered in the place of what the operation gave before. @return the rows, or null after telling why there are none */
    #take(operation, input, result, isAfterEntry) {
        const {model} = this;
        const state = result.state === 'ok' ? result.data.state : result.error?.code === 'denied' ? 'denied' : 'failed';
        if (state === 'ok') {
            const rows = model.typedResult(operation, result.data);
            model.setResult(operation, rows, result.data.renewed);
            this.#remember(operation, input, rows);
            return rows;
        }
        // What was there stays when the same question was asked again. Earlier rows are not the answer to another one, and what was made of them is not current.
        const isSame = this.#asked.get(operation) === JSON.stringify(input);
        const isKept = isSame && model.results.get(operation)?.state === 'ok';
        if (!isSame) {
            model.setResult(operation, {state, rows: [], message: result.data?.message ?? null}, result.data?.renewed);
            this.#remember(operation, input, {});
        }
        const reason = result.state === 'signedOut' ? 'save.session' : state === 'failed' && isAfterEntry ? 'invoke.notRead' : 'invoke.' + state;
        // With the answer of the operation the server sends the words of the package. A request that failed as a whole has none, and nobody would know what is missing.
        const {unavailable} = this.data.behaviour.operations[operation];
        const message = result.state === 'ok' ? result.data.message : [unavailable !== undefined && this.view.wording(unavailable, {}), result.error?.message].filter(Boolean).join(' ');
        this.#tellMissing(operation, state, message, reason, isAfterEntry ? isKept ? 'invoke.older' : 'invoke.entered' : null);
        return null;
    }

    async printReport({report, selection, pages, save = 'changed'}) {
        const {data, model, view} = this;
        const definition = data.reports?.[report];
        if (!definition) throw new Error('Unknown report ' + report);
        // A corrected copy must never pass through save, chart refresh or printing the contents of an editor.
        if (data.printCorrection && this.record.id) {
            const choice = await showDialog({title: view.wording(definition.title, {recorded: new Map()}), body: [say('print.correctionOffer', {original: data.form.release, fixed: data.printCorrection.release})],
                buttons: [{label: say('dialog.cancel'), value: null}, {label: say('print.original'), value: 'original'},
                    {label: say('print.corrected'), value: 'corrected'}]});
            if (!choice) return false;
            if (choice === 'corrected') {
                // Pin the same revision for both the page dialog and the request, even if a save finishes in between.
                const record = this.record.id;
                const url = data.urls.report;
                const scope = {recorded: new Map()};
                const savedTitle = view.wording(definition.title, scope);
                const wanted = selection ?? await (pages === 'choose' ? this.#choosePages(definition, savedTitle, scope) : this.#chooseSelection(definition, savedTitle, scope));
                if (wanted === null) return false;
                return this.#sendReport({record, report, selection: wanted || null, printCorrection: data.printCorrection.manifest}, savedTitle, url);
            }
        }
        const title = view.wording(definition.title, {});
        const canSave = () => Boolean(!model.readOnly && this.token);
        const isDue = save === 'always' || save === 'changed' && model.isDirty;
        const wrong = canSave() ? this.refusals(isDue) : [];
        const isDeclared = canSave() && !wrong.length && isDue;
        const isAsking = !isDeclared && !wrong.length && definition.shows === 'current';
        const answer = isAsking ? await this.askToSave(title) : null;
        if (answer === undefined) return false;
        const isSaving = isDeclared || answer === 'save';
        const already = canSave() ? await this.examine(['print'], {title: say('problem.print'), isSaving}) : NOTHING;
        if (!already) return false;
        // The server makes a paper of answers that a check of the save refuses, but not of an entry that is no answer, nor for a window that it does not know.
        const isPossible = () => definition.shows === 'current' && !model.problems().length && this.#refused?.isOfAnswers !== false;
        const hasRecord = () => Boolean(this.record.id);
        this.#refused = null;
        let instead = wrong.length ? await this.askToPrint(wrong, title, {isPossible: isPossible(), hasRecord: hasRecord()}) : undefined;
        if (instead === null) return false;
        const isOfPages = () => instead === 'page' && !isPossible();
        if (isOfPages()) return this.commands.printScreen({isAsked: true});
        const saves = async options => {
            if (await this.save('save', {isStep: true, ...options})) return true;
            instead = await this.askAfterRefusal(title, {isPossible: isPossible(), hasRecord: hasRecord()});
            return instead !== null;
        };
        if (!isSaving && !this.record.id && definition.shows !== 'current') {
            await inform(say('print.needsSave'), title);
            return false;
        }
        // Whoever cancels the choice of pages has not saved anything either.
        const wanted = selection ?? await (pages === 'choose' ? this.#choosePages(definition, title) : this.#chooseSelection(definition, title));
        if (wanted === null) return false;
        if (isSaving && !await saves({isAsking, already})) return false;
        if (isOfPages()) return this.commands.printScreen({isAsked: true});
        // The save can have made the record one that is only read.
        const isCurrent = definition.shows === 'current' && canSave() && instead !== 'saved' && (!this.record.id || model.isDirty || model.suggested.length > 0);
        if (model.isDirty && !isCurrent && !instead) {
            const wish = await showDialog({title, body: [say('print.unsaved')], buttons: [{label: say('dialog.cancel'), value: null}, {label: say('print.saved'), value: 'saved'},
                ...canSave() ? [{label: say('print.saveFirst'), value: 'save', primary: true}] : []]});
            if (!wish || wish === 'save' && !await saves({isAsking: true})) return false;
            if (isOfPages()) return this.commands.printScreen({isAsked: true});
        }
        const taken = this.#taken();
        return this.#sendReport({token: isCurrent ? this.token : null, record: isCurrent ? null : this.record.id, report,
            selection: wanted === '' ? null : wanted, ...isCurrent ? {...model.patch(taken), ...taken.length ? {refresh: taken} : {}} : {set: {}, rows: {}}}, title);
    }

    async #sendReport(body, title, url = this.data.urls.report) {
        const {model, view} = this;
        view.setState(say('print.preparing'));
        const result = await this.server.send(url, body);
        view.setState(model.isDirty ? say('state.unsaved') : '');
        if (result.file) {
            await showFile(result.file, title);
            return true;
        }
        const items = result.error?.items ?? [];
        const text = result.state === 'signedOut' ? say('save.session') : say(result.state === 'refused' ? 'print.refused' : 'print.failed');
        view.notice('report', {severity: 'error', text: [text, result.error?.message].filter(Boolean).join(' '), more: items.length ? [el('ul', {}, ...items.map(({message}) => el('li', {text: message})))] : []});
        return false;
    }

    /** Parts of a report that can be printed on their own; '' for all of it. */
    async #chooseSelection({selections = []}, title, scope = {}) {
        const offered = selections.filter(({when}) => this.model.holds(when, scope));
        if (!offered.length) return '';
        const result = await showDialog({title, body: [say('print.pages')], buttons: [{label: say('dialog.cancel'), value: null},
            ...offered.map(({id, label}) => ({label: this.view.wording(label, scope), value: {id}})), {label: say('print.all'), value: {id: ''}, primary: true}]});
        return result && result.id;
    }

    /** Lets the clinician tick the parts that are printed. @return their ids in the order of the report, or null */
    async #choosePages({selections}, title, scope = {}) {
        const {model, view} = this;
        const {pages} = view;
        const offered = selections.filter(({when}) => model.holds(when, scope));
        const unknown = selections.filter(({when}) => model.lack(when, scope) !== null);
        const missing = unknown.map(({label}) => el('p', {class: 'nf-lack', text: view.wording(label, scope) + ': ' + say('dialog.unavailable')}));
        if (!offered.length) {
            await inform(missing.length ? missing : say('dialog.nothing'), title);
            return null;
        }
        const isHere = ({id}) => pages.isOnePage && id === pages.current;
        const hasHere = offered.some(isHere);
        const boxes = offered.map(selection => el('input', {type: 'checkbox', value: selection.id, checked: !hasHere || isHere(selection)}));
        const ticked = () => boxes.filter(box => box.checked).map(({value}) => value);
        const hint = el('p', {class: 'nf-error', role: 'status', id: freeId('nf-print')});
        const list = el('fieldset', {class: 'nf-entry-section', 'aria-describedby': hint.id}, el('legend', {text: say('print.pages')}), tickButtons(boxes),
            ...boxes.map((box, index) => el('div', {}, el('label', {}, ...withWords(box, view.wording(offered[index].label, scope))))));
        return showDialog({title, body: [list, ...missing, hint], buttons: [{label: say('dialog.cancel'), value: null},
            {label: say('action.print'), primary: true, accept: () => ticked().length ? ticked().join(',') : false}], opened: dialog => {
            const print = dialog.querySelector('.nf-dialog-buttons').lastChild;
            list.addEventListener('change', () => {
                print.disabled = !ticked().length;
                hint.textContent = print.disabled ? say('print.none') : '';
            });
        }});
    }
}
