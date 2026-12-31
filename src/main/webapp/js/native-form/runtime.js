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
import {Commands} from './commands.js';
import {el, isHeldPress} from './dom.js';
import {say, useMessages} from './messages.js';
import {FormModel} from './model.js';
import {Session} from './session.js';
import {FormView} from './view.js';

/*
 * Entry of the browser runtime of native forms. The page carries one block of data and an empty main element; everything
 * else follows from the data. Nothing here knows a form.
 */
const CONTRACT = 1;

/** Opens the form that the data describes. */
export function openForm(data, main) {
    if (data.contract !== CONTRACT) throw new Error('Unknown page data ' + data.contract);
    useMessages(data.messages, data.form.language);
    const model = new FormModel(data);
    const view = new FormView(data, model, main);
    const session = new Session(data, model, view);
    const commands = session.commands = new Commands(data, model, view, session);
    addEventListener('keydown', event => {
        if (!isHeldPress(event)) return;
        event.preventDefault();
        event.stopImmediatePropagation();
    }, true);
    view.open(commands);
    session.start();
    const {initialFocus} = data.behaviour?.lifecycle ?? {};
    if (initialFocus) view.focus(model.cell(initialFocus));
    commands.opened();
    if (data.view === 'print') {
        const triggerPrint = () => {
            Promise.resolve(document.fonts?.ready)
                .then(() => commands.start(null, () => commands.printAddress(new URL(location.href).searchParams.get('page'))))
                .catch(error => session.fail(error));
        };
        if (document.readyState === 'complete') triggerPrint();
        else addEventListener('load', triggerPrint, {once: true});
    }
    return {model, view, session, commands};
}

/** A form that cannot be shown completely is not shown at all: a missing question would look like an unanswered one. */
export function openPage() {
    const main = document.getElementById('native-form');
    try {
        const start = performance.now();
        openForm(JSON.parse(document.getElementById('native-form-data').textContent), main);
        main.dataset.state = 'open';
        // The first drawing, for the performance panel of the browser.
        main.getBoundingClientRect();
        performance.measure('native-form', {start});
    } catch (error) {
        console.error(error);
        main.dataset.state = 'failed';
        main.replaceChildren(el('div', {class: 'alert alert-danger', role: 'alert'},
            el('h1', {class: 'nf-title', text: say('fatal.title')}), el('p', {text: say('fatal.message', {detail: error.message})})));
    }
}

openPage();
