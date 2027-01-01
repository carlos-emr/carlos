/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;

    function formatMessageForEncounter() {
        const fromText = (document.getElementById('sentBy')?.textContent || '').trim();
        const toText = (document.getElementById('sentTo')?.textContent || '').trim();
        const dateText = (document.getElementById('sentDate')?.textContent || '').replace(/\s+|\n+/g, '').replace(/\u00a0/g, ' ');
        const subjectText = (document.getElementById('msgSubject')?.textContent || '').trim();
        const bodyText = (document.getElementById('msgBody')?.value || '').trim();
        return 'From: ' + fromText
            + '\nTo: ' + toText
            + '\nDate: ' + dateText
            + '\nSubject: ' + subjectText
            + '\n\n' + bodyText;
    }

    function sameOriginOpener() {
        try {
            const candidate = (window.parent && window.parent.opener) ? window.parent.opener : window.opener;
            if (candidate && !candidate.closed && candidate.location.origin === window.location.origin) {
                return candidate;
            }
        } catch {
            return null;
        }
        return null;
    }

    function handlePatientAction(demographicNo, msgId, providerNo, action) {
        if (!demographicNo) {
            return;
        }
        if (action === 'linkToDemographic') {
            window.carlosPostForm(settings.linkMessageUrl, {
                demographic_no: demographicNo,
                messageID: msgId
            });
            return;
        }
        if (action !== 'writeToEncounter') {
            return;
        }

        const windowProps = 'height=700,width=980,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const openerRef = sameOriginOpener();
        const noteEditor = openerRef ? openerRef.document.getElementById('noteEditor' + demographicNo) : null;
        const ngApp = openerRef ? openerRef.document.documentElement.getAttribute('ng-app') : null;
        const win = window.open('', settings.apptProviderTitle);

        if (win && typeof win.pasteToEncounterNote === 'function' && String(win.demographicNo) === String(demographicNo)) {
            win.pasteToEncounterNote(formatMessageForEncounter());
        } else if (noteEditor) {
            if (win) {
                win.close();
            }
            noteEditor.value = noteEditor.value + '\n' + formatMessageForEncounter();
        } else if (ngApp && openerRef) {
            if (win) {
                win.close();
            }
            const formatted = '\n' + formatMessageForEncounter();
            const currentPath = openerRef.location.href;
            const targetPath = currentPath.substring(0, currentPath.indexOf('#') + 2)
                + 'record/' + demographicNo + '/summary?noteEditorText=' + encodeURIComponent(formatted);
            openerRef.location.href = targetPath;
        } else {
            if (win) {
                win.close();
            }
            const popUp = window.open('', settings.apptProviderTitle, windowProps);
            window.carlosPostForm(
                settings.writeToEncounterUrl,
                {
                    demographic_no: demographicNo,
                    msgId: msgId,
                    providerNo: providerNo,
                    encType: 'messenger'
                },
                {target: settings.apptProviderTitle, popup: popUp}
            );
            if (popUp) {
                if (!popUp.opener) {
                    popUp.opener = window;
                }
                popUp.focus();
            }
        }
    }

    function initViewer() {
        const bodyField = document.getElementById('msgBody');
        const viewerEl = document.getElementById('viewer');
        if (!bodyField || !viewerEl) {
            return;
        }
        const content = bodyField.value.replace(/\r\n/g, '\n');
        try {
            new window.toastui.Editor.factory({
                el: viewerEl,
                usageStatistics: false,
                viewer: true,
                initialEditType: 'wysiwyg',
                initialValue: content,
                height: '500px',
                customHTMLSanitizer: (html) => carlosPage.clean(html)
            });
            const rendered = document.querySelector('#viewer .toastui-editor-contents');
            const printHelper = document.getElementById('print_helper');
            if (rendered && printHelper) {
                const printed = rendered.cloneNode(true);
                printed.querySelectorAll('a[href]').forEach((link) => {
                    const address = link.getAttribute('href');
                    if (address && link.textContent.trim() !== address) {
                        link.appendChild(document.createTextNode(' (' + address + ')'));
                    }
                });
                printed.classList.add('msg-view-offscreen');
                printed.style.width = rendered.offsetWidth + 'px';
                document.body.appendChild(printed);
                printHelper.textContent = printed.innerText;
                document.body.removeChild(printed);
            }
        } catch (error) {
            console.error('Toast UI viewer failed to initialize:', error);
            bodyField.classList.remove('msg-view-body-hidden');
            const warning = document.createElement('div');
            warning.className = 'alert alert-warning mt-2';
            warning.textContent = settings.viewerLoadWarning;
            viewerEl.parentNode.insertBefore(warning, viewerEl);
        }
    }

    carlosPage.start('messenger.viewMessage', (root) => {
        settings = JSON.parse(root.dataset.settings);
        initViewer();
        const form = document.forms[0];
        if (form && form.keyword && form.demographic_no && form.selectedDemo && window.carlosMessenger) {
            window.carlosMessenger.initDemographicAutocomplete(
                settings.searchAutocompleteUrl,
                form.keyword,
                form.demographic_no,
                form.selectedDemo
            );
        }
    });

    carlosPage.on('click', {
        'messenger.searchDemo': () => {
            const form = document.forms[0];
            if (form && window.carlosMessenger) {
                window.carlosMessenger.popupSearchDemo(settings.searchDemoUrl, form.keyword ? form.keyword.value : '');
            }
        },
        'messenger.linkToDemographic': (button) => {
            const form = document.forms[0];
            const demoNo = form && form.demographic_no ? form.demographic_no.value : '';
            handlePatientAction(demoNo, button.dataset.messageId || '', button.dataset.providerNo || '', 'linkToDemographic');
        },
        'messenger.clearDemographic': () => {
            const form = document.forms[0];
            if (form) {
                if (form.demographic_no) {
                    form.demographic_no.value = '';
                }
                if (form.selectedDemo) {
                    form.selectedDemo.value = 'none';
                }
            }
        },
        'messenger.writeToEncounter': (button) => {
            handlePatientAction(
                button.dataset.demographicNo || '',
                button.dataset.messageId || '',
                button.dataset.providerNo || '',
                'writeToEncounter'
            );
        }
    });
}());
