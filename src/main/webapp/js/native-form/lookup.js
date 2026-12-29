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
import {showDialog} from './dialogs.js';
import {say} from './messages.js';

/*
 * Windows that a form opens. Their addresses come from the server; a package only names them.
 *
 * A lookup window gives its choice back to the form that opened it in one of these ways, and then closes itself:
 *   opener.receiveFormLookup(window, {field: 'text', …})
 *   opener.postMessage({type: 'carlos-form-lookup', fields: {field: 'text', …}}, location.origin)
 * and, for the two existing CARLOS lists,
 *   opener.receiveNativeProvider(window, name)                               fields: name, formattedName
 *   opener.receiveNativeReferral(window, [number, name, address, phone, fax])   fields: number, name, formattedName, address, phone, fax
 * Each function returns whether the choice was accepted. Only the window that was opened for the current question can answer.
 */

/**
 * Opens a window of its own each time: a window that is used again could belong to the form of another patient.
 *
 * @return the window, null when the browser blocks it. For a page of another site always true: it learns neither where it
 *     was opened nor can it reach the form, and so the browser does not say whether it opened.
 */
export function openWindow({url, width = 1000, height = 800}) {
    const {protocol, origin} = new URL(url, location.href);
    if (protocol.match(/^https?:$/) === null) throw new Error('Unknown address');
    const isOwn = origin === location.origin;
    const popup = open(url, '_blank', `width=${width},height=${height},resizable=yes,scrollbars=yes${isOwn ? '' : ',noopener,noreferrer'}`);
    return isOwn ? popup : true;
}

/** Window for something of this page that stays open beside it; null when the browser blocks it. */
export const openEmptyWindow = ({width, height}) => open('', '_blank', `width=${width},height=${height},resizable=yes,scrollbars=yes`);

const texts = fields => fields && typeof fields === 'object' && !Array.isArray(fields)
    ? Object.fromEntries(Object.entries(fields).filter(([, value]) => typeof value === 'string').map(([name, value]) => [name, value === '' ? null : value])) : null;

/** Waits for the choice of a lookup window; null when it was closed or the clinician does not want to wait. */
export async function lookUp(popup) {
    let finish = null;
    let result = null;
    const receive = (source, fields) => {
        const given = texts(fields);
        if (source !== popup || result || !given) return false;
        result = given;
        finish?.(true);
        return true;
    };
    const entry = values => ({name: values.name, formattedName: values.name, ...values});
    const names = {
        receiveFormLookup: receive,
        receiveNativeProvider: (source, name) => receive(source, entry({name})),
        receiveNativeReferral: (source, values) => {
            const [number, name, address, phone, fax] = Array.from(values ?? [], value => String(value ?? ''));
            return receive(source, entry({number, name, address, phone, fax}));
        }
    };
    const onMessage = ({source, origin, data}) => { if (origin === location.origin && data?.type === 'carlos-form-lookup') receive(source, data.fields); };
    Object.assign(window, names);
    addEventListener('message', onMessage);
    const watch = setInterval(() => { if (popup.closed) finish?.(null); }, 400);
    try {
        await showDialog({title: say('dialog.choose'), body: [say('open.waiting')], buttons: [{label: say('dialog.cancel'), value: null}],
            opened: (dialog, close) => {
                finish = close;
                popup.focus();
            }});
    } finally {
        clearInterval(watch);
        removeEventListener('message', onMessage);
        for (const name of Object.keys(names)) delete window[name];
    }
    if (!popup.closed) popup.close();
    return result;
}
