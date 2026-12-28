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
import {formatValue} from './expression.js';

/**
 * Every wording of the engine in the browser. The page data carries the same keys, with the prefix "form.engine.",
 * from the CARLOS resource bundles; this English text is used only for a key that is missing there.
 */
export const ENGLISH = Object.freeze({
    'action.save': 'Save',
    'action.saveExit': 'Save and exit',
    'action.print': 'Print',
    'action.exit': 'Exit',
    'action.nextPage': 'Next',
    'action.previousPage': 'Previous',
    'action.refreshChart': 'Update from chart',
    'action.rowAdd': 'Add row',
    'action.rowRemove': 'Remove',
    'action.rowUp': 'Move up',
    'action.rowDown': 'Move down',
    'action.help': 'Help',
    'answer.yes': 'Yes',
    'answer.no': 'No',
    'answer.ticked': 'ticked',
    'answer.unticked': 'not ticked',
    'answer.none': 'Not answered',
    'answer.stored': 'Stored: {value}',
    'answer.storedHint': 'This stored value cannot be shown as an answer. It is kept until you change this question.',
    'answer.keepStored': 'Keep the stored value',
    'answer.notRecalculated': 'Not recalculated',
    'answer.notRecalculatedHint': 'This is an earlier result. Chart information that it needs is not available.',
    'answer.notCalculated': 'Not calculated',
    'answer.notCalculatedHint': 'Chart information that this result needs is not available.',
    'answer.notRecalculatedUnreadable': 'This is an earlier result. A stored answer that it needs cannot be read. Answer that question to calculate it again.',
    'answer.notCalculatedUnreadable': 'A stored answer that this result needs cannot be read. Answer that question to calculate it.',
    'answer.manual': 'Entered by hand',
    'answer.replaced': 'A recalculation replaced the value {value}.',
    'answer.returned': 'Entered before, shown again',
    'answer.returnedList': 'These earlier answers are shown again, because the question that they depend on is answered as before. Please check them: {list}',
    'answer.suggested': 'Suggested, not saved',
    'answer.suggestedResult': 'Not saved: this result was made from suggested answers',
    'answer.confirm': 'Use this answer',
    'value.unavailable': 'Not available',
    'unavailable.hint': 'This answer cannot be shown here. Either the database of this clinic has no field for it, or what is stored cannot be read. That is not the same as an unanswered question.',
    'unreadable.hint': 'The stored text is damaged. It is shown above the form.',
    'unreadable.title': 'What is stored for these questions is damaged and cannot be read. That does not mean that nothing was answered: {list}',
    'unavailable.title': 'These answers cannot be shown here. Either the database of this clinic has no field for them, or what is stored cannot be read. That does not mean that nothing was answered: {list}',
    'value.stale': '{value} (not recalculated)',
    'value.unmarked': 'Highlighting not available',
    'answer.recalculate': 'Calculate again',
    'answer.option': '{question}: {option}',
    'answer.row': '{question} (row {row})',
    'answer.counter': '{used} of {limit}',
    'date.choose': 'Choose a date: {question}',
    'date.title': 'Choose a date',
    'date.month': 'Month',
    'date.year': 'Year',
    'date.previousMonth': 'Previous month',
    'date.nextMonth': 'Next month',
    'date.today': 'Today',
    'date.clear': 'Clear',
    'date.year-first': 'YYYY{separator}MM{separator}DD',
    'date.partial': 'YYYY-MM-DD, YYYY-MM or YYYY',
    'date.day-first': 'DD{separator}MM{separator}YYYY',
    'date.month-first': 'MM{separator}DD{separator}YYYY',
    'problem.date': 'Enter a valid date as {pattern}.',
    'problem.partialDate': 'Enter a valid date as {pattern}, or only the year, or the year followed by the month.',
    'problem.dateRange': 'Enter a year from {min} to {max}.',
    'problem.number': 'Enter a number, with a point for decimals.',
    'problem.integer': 'Enter a whole number.',
    'problem.fraction': 'Digits after the decimal point: at most {fraction}.',
    'problem.whole': 'Digits before the decimal point: at most {whole}.',
    'problem.negative': 'Enter a number that is not negative.',
    'problem.minimum': 'Enter {min} or more.',
    'problem.above': 'Enter more than {min}.',
    'problem.maximum': 'Enter {max} or less.',
    'problem.time': 'Enter a time as HH:MM.',
    'problem.timeSeconds': 'Enter a time as HH:MM:SS.',
    'problem.characters': 'This answer contains a character that cannot be saved.',
    'problem.length': 'This answer has {used} characters. At most {limit} can be saved.',
    'problem.required': 'Answer this question.',
    'problem.choice': 'Choose one of the answers.',
    'problem.rows': 'Rows that are needed: at least {min}.',
    'problem.locked': '{question} is locked and was not changed.',
    'problem.stale': '{question}: {value} is an earlier result. It could not be calculated again.',
    'problem.unknown': '{question} is not answered. Nobody can tell whether an answer is needed, because chart information is not available.',
    'problem.unchecked': '{question}: not checked, because chart information that the check needs is not available. Please check it yourself.',
    'problem.uncheckedForm': 'A check of this form could not be made, because chart information that it needs is not available. Please check it yourself.',
    'problem.unknownUnreadable': '{question} is not answered. Nobody can tell whether an answer is needed, because a stored answer cannot be read.',
    'problem.uncheckedUnreadable': '{question}: not checked, because a stored answer that the check needs cannot be read. Please check it yourself.',
    'problem.uncheckedFormUnreadable': 'A check of this form could not be made, because a stored answer that it needs cannot be read. Please check it yourself.',
    'problem.suggested': 'This answer is only suggested. Use it or enter another one.',
    'problem.uncalculated': '{question} could not be calculated and has no value.',
    'problem.print': 'The form was not printed. Check these answers:',
    'problem.page': 'Check these answers before you leave this page:',
    'problem.warnings': 'Please note:',
    'page.label': 'Pages',
    'page.position': 'Page {page} of {pages}: {label}',
    'page.leaveChanged': 'Save your changes before you open another page?',
    'page.leave': 'Continue without saving',
    'hidden.title': 'Recorded answers that are not shown now: {count}',
    'hidden.unsaved': 'Answers that are not saved yet and not shown now: {count}',
    'hidden.recorded': 'The record has: {value}',
    'hidden.show': 'Show',
    'undisplayed.details': 'Details that are kept with the record: {count}',
    'undisplayed.title': 'Recorded values without a question on this form: {count}',
    'state.unsaved': 'Unsaved changes',
    'state.saving': 'Saving…',
    'state.saved': 'Saved at {time}.',
    'state.savedWithout': 'Saved at {time}. Suggested answers that were not saved: {count}.',
    'state.unchanged': 'There are no changes to save.',
    'state.draft': 'Unsaved answers kept privately at {time}.',
    'state.draftUnchecked': 'Not saved in the record, because some answers have to be checked. Kept privately at {time}.',
    'state.draftWithout': 'Not kept, because it is not finished: {list}.',
    'state.draftFailed': 'Your unsaved answers could not be kept on the server. Save the form.',
    'state.timedUnknown': 'CARLOS did not confirm the automatic save. Your entries may already be in the record. Save the form: it is never saved twice.',
    'state.timedFailed': 'The automatic save did not work. Save the form.',
    'state.closed': 'Saved. This record can no longer be changed.',
    'state.printedNew': 'Not saved. This form is not in the chart.',
    'state.printedUnsaved': 'Contains answers that are not saved.',
    'save.unknown': 'CARLOS did not confirm the save. Your answers are still in this window. Try again: the form is never saved twice.',
    'save.later': 'You changed other answers while the form was being saved. They are not saved yet.',
    'save.stale': 'This record was changed in another window or by someone else. Your answers were not saved and are still in this window.',
    'save.denied': 'You are not allowed to save this form. Your answers were not saved.',
    'save.unavailable': 'CARLOS could not save the form now. Your answers are still in this window. Try again in a moment.',
    'save.invalid': 'CARLOS did not accept the form. Your answers were not saved.',
    'save.check': 'The form was not saved. Check these answers:',
    'save.refused': 'The form was not saved.',
    'save.kept': 'Your unsaved answers are kept privately. They are offered again when you open the form.',
    'save.notKept': 'Your unsaved answers are only in this window. Copy what you still need before you close it or load it again.',
    'save.session': 'You have been signed out. Sign in again in another window. This window can no longer save: open the form again and enter there what is missing. What you typed stays readable here.',
    'save.signIn': 'Sign in',
    'save.retry': 'Try again',
    'save.address': 'The form is saved, but this window has kept its old address. Do not reload it: open the form again from the chart instead.',
    'save.reopen': 'Your answers are saved. Do not save them again. This window no longer matches the saved form and cannot be used any further.',
    'save.reopenAction': 'Open the saved form',
    'save.lost': 'CARLOS no longer knows this window, so it can save nothing more. The answers below are not in the record. Copy them, open the form again and enter them there.',
    'save.lostNothing': 'CARLOS no longer knows this window. Everything is saved. Open the form again before you change anything.',
    'save.openLatest': 'Open the current record',
    'save.changes': 'Your unsaved answers',
    'save.confirmAccept': 'Save anyway',
    'save.effect.pending': 'The form is saved. Work for another system is still pending: {name}.',
    'save.effect.failed': 'The form is saved, but this was not done: {name}.',
    'save.effect.skipped': 'The form is saved, but this was not entered in the chart: {name}.',
    'save.effect.waiting': 'Saved in the form, but not entered in the chart yet: {list}.',
    'save.effect.by': 'This is done with “{action}”.',
    'exit.title': 'Leave this form?',
    'exit.message': 'There are changes that are not saved.',
    'exit.unknown': 'CARLOS did not confirm the last save. Your entries may already be in the record. Look there before you enter them again.',
    'exit.discard': 'Leave without saving',
    'exit.anyway': 'Leave anyway',
    'exit.stay': 'Stay',
    'exit.close': 'You can close this window now.',
    'exit.discarded': 'Your last entries were not saved. You can close this window now.',
    'exit.unread': 'The form is saved. Please read this before you close the window.',
    'encounter.copy': 'The form is saved. The note could not take this text. Copy it into the encounter note:',
    'encounter.refresh': 'The form is saved. The chart behind this window still shows the earlier list. Reload the chart.',
    'draft.found': 'You have unsaved answers from {time}.',
    'draft.restore': 'Use them',
    'draft.discard': 'Discard them',
    'draft.notDiscarded': 'CARLOS did not confirm that the unsaved answers are discarded.',
    'draft.undecided': 'Until you decide, new answers in this window are saved only when you press save.',
    'draft.replaces': 'The unsaved answers would replace these answers:',
    'draft.replace': '{question}: {now} becomes {next}',
    'draft.restored': 'Your unsaved answers are in the form again. They are not saved yet.',
    'draft.partly': 'No answers were restored. Your current answers are unchanged. This form cannot accept answers for {list}.',
    'chart.title': 'Chart details have changed',
    'chart.found': 'Details in the chart differ from this record.',
    'chart.review': 'Review',
    'chart.question': 'Question',
    'chart.record': 'In this record',
    'chart.now': 'In the chart now',
    'chart.use': 'Use {question} from the chart',
    'chart.apply': 'Use the selected details',
    'chart.same': 'The details in this record are the same as in the chart.',
    'chart.applied': 'The selected details were copied. Save the form to keep them.',
    'print.unshown': 'Recorded answers that are not shown above: {count}',
    'print.contradiction': 'These answers exclude each other. They are printed as they were recorded:',
    'print.part': 'Only one page of this form is printed: {page}',
    'print.pages': 'Which pages?',
    'print.none': 'Tick what is to be printed.',
    'print.current': 'This page',
    'print.all': 'All pages',
    'print.uncorrected': 'These answers have to be corrected before the form can be saved. You can print the form as it is.',
    'print.uncorrectedReport': 'This report cannot show these answers before they are corrected.',
    'print.asIs': 'Print as it is',
    'print.pagesAsIs': 'Print the pages as they are',
    'print.anyway': 'Print anyway',
    'print.unsaved': 'This report shows only saved answers. Your latest changes are not saved.',
    'print.saveFirst': 'Save and print',
    'print.withoutSaving': 'Print without saving',
    'print.newForm': 'This form is not saved yet. If you print it without saving, the printed pages say that it is not saved.',
    'print.changedForm': 'Your latest changes are not saved. If you print without saving, the printed pages say that they are not saved.',
    'print.original': 'Use original report',
    'print.corrected': 'Print corrected copy',
    'print.correctionOffer': 'The original report uses version {original}. A corrected copy uses version {fixed} and only the saved answers. It leaves this record unchanged.',
    'print.saved': 'Print the saved record',
    'print.needsSave': 'Save the form before you print this report.',
    'print.preparing': 'Preparing the report…',
    'print.failed': 'The report could not be prepared. The saved form is not affected.',
    'print.refused': 'The report was not printed. The saved form is not affected.',
    'print.download': 'Download',
    'print.newWindow': 'Open in a new window',
    'enter.leave': 'What you entered in this window is lost when you close it.',
    'picture.missing': 'A picture of this form could not be loaded. Do not use this part without it.',
    'picture.again': 'Load it again',

    'replace.answers': 'Answers that would be replaced: {count}',
    'replace.locked': 'Nothing was changed, because these questions cannot be changed now:',

    'dialog.ok': 'OK',
    'dialog.cancel': 'Cancel',
    'dialog.close': 'Close',
    'dialog.continue': 'Continue',
    'dialog.confirm': 'Please confirm',
    'dialog.choose': 'Choose',
    'dialog.all': 'Select all',
    'dialog.none': 'None',
    'dialog.nothing': 'Nothing was found.',
    'dialog.unavailable': 'Chart information that this step needs is not available.',
    'dialog.search': 'Filter the list',
    'help.about': '{title}. Edition {edition}, release {release}.',
    'open.unavailable': 'This is not available for this record.',
    'open.blocked': 'The window was blocked. Allow pop-up windows for CARLOS and try again.',
    'open.waiting': 'Choose an entry in the other window, or close that window.',
    'open.needsSave': 'Save the form first.',
    'open.unsaved': 'Your latest changes are not saved. The other window will not show them.',
    'invoke.denied': 'This information is not available to you.',
    'invoke.failed': 'The chart information could not be read. Nothing was changed.',
    'invoke.waiting': 'More information from the chart is waiting to be filled in. Save the form first, so that it does not replace anything that you entered.',
    'invoke.retry': 'Try again',
    'invoke.loaded': 'The chart information is available now.',
    'invoke.unknown': 'CARLOS did not confirm this step, so it may have been carried out. Try again here: it is never carried out twice.',
    'invoke.look': 'CARLOS did not confirm this step, so it may have been carried out. Look in the chart before you enter it again.',
    'invoke.entered': 'The entry is saved. Do not enter it again.',
    'invoke.older': 'The entry is saved. Do not enter it again. This page still shows the state before the entry.',
    'invoke.notRead': 'The chart information could not be read again.',
    'invoke.done': 'CARLOS has confirmed this step.',
    'invoke.notDone': 'This step was not carried out.',
    'rows.remove': 'Remove this row and its answers?',
    'rows.full': 'No more rows can be added. The limit is {max}.',
    'rows.notAdded': 'The limit of {max} rows is reached. Entries that were not added: {count}.',
    'rows.added': 'Row {row} was added.',
    'rows.removed': 'The row was removed.',
    'rows.moved': 'The row is now number {row}.',
    'plot.outside': 'Not on the chart: {list}',
    'plot.unusable': 'not usable here',
    'plot.empty': 'There are no values to show on the chart.',
    'plot.unavailable': 'Some values of this chart are not available.',
    'fatal.title': 'This form cannot be opened',
    'fatal.message': 'The form uses something that this version of CARLOS does not know. Nothing was changed. Tell your administrator: {detail}',
    'fatal.command': 'This step did not work. Your answers are still in this window. Tell your administrator: {detail}',
    'fatal.stopped': 'The form stopped because of an error. Your last change may not be shown correctly, and the form cannot be saved from this window. Tell your administrator: {detail}'
});
const PREFIX = 'form.engine.';
let table = {};
let language = 'en';

export function useMessages(messages, formLanguage) {
    table = messages ?? {};
    language = formLanguage || 'en';
}

/** Wording of the engine for a key without its prefix. */
export function say(key, values) {
    const text = table[PREFIX + key] ?? ENGLISH[key];
    if (text === undefined) throw new Error('Unknown message ' + key);
    return fill(text, values);
}

/** Replaces the {name} places of a text. A place without a value stays visible, so that a faulty text is noticed. */
export function fill(text, values) {
    return values ? text.replace(/\{([A-Za-z][A-Za-z0-9_.-]*)\}/g, (place, name) =>
        Object.hasOwn(values, name) ? String(values[name]) : place) : text;
}

/** Text of a message of the package. {@code textOf} gives the text of an expression in it. */
export function wording(message, textOf) {
    if (message === undefined || message === null) return '';
    if (typeof message === 'string') return message;
    if (Object.hasOwn(message, 'value')) return textOf(message.value);
    if (!Object.hasOwn(table, message.text)) throw new Error('Missing text ' + message.text);
    const values = {};
    for (const [name, value] of Object.entries(message.with ?? {})) values[name] = textOf(value);
    return message.with ? fill(table[message.text], values) : table[message.text];
}

/** The same for words that take no values. */
export const words = message => wording(message, () => { throw new Error('These words take no values'); });

/** A value as people read it. Missing is an empty text. */
export function show(value) {
    if (value === null || value === undefined) return '';
    if (typeof value === 'boolean') return say(value ? 'answer.yes' : 'answer.no');
    if (Array.isArray(value)) return value.filter(entry => entry !== null).map(show).join(', ');
    return formatValue(value);
}

/** Time of day in the form language, for messages about saves. */
export function clock(date = new Date()) {
    return new Intl.DateTimeFormat(language, {hour: '2-digit', minute: '2-digit'}).format(date);
}

export function dateTime(text) {
    const date = new Date(text);
    if (Number.isNaN(date.getTime())) return String(text);
    return new Intl.DateTimeFormat(language, {dateStyle: 'medium', timeStyle: 'short'}).format(date);
}

export const currentLanguage = () => language;
