/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/**
 * A questionnaire of the rehabilitation study. It has parts with the ids page1, page2 and so on, of which one is shown,
 * and each question takes one of its boxes.
 *
 *   <form data-start="questionnaire" data-parts='[{"answers": [["Q1Ex", "Q1G"], ["Q2Yes", "Q2No"]], "end": "Q2Cmt"}]'>
 *
 * "answers" has the names of the first and the last box of each question, "end" the name of the last field of the part.
 * form/formScripts.js, which checks the answers and asks the user, knows a field by its place in the form.
 */
(function () {
    'use strict';

    let parts;

    const isComplete = ({answers, end}) => window.isFormCompleted(answers[0][0], end, answers.length, 0);
    const numberOf = (control) => Number(control.closest('[id^="page"]').id.slice('page'.length));
    const elementOf = (number) => document.getElementById('page' + number);

    function show(number) {
        parts.forEach((part, index) => {
            elementOf(index + 1).style.display = index + 1 === number ? 'block' : 'none';
        });
    }

    /** On the last part the others have been asked about already. */
    function mayFinish() {
        const last = parts.length;
        return elementOf(last).style.display === 'block' ? isComplete(parts[last - 1]) : parts.every(isComplete);
    }

    carlosPage.start('questionnaire', (form) => {
        const names = [...form.elements].map((field) => field.name);
        const placeOf = (name) => names.indexOf(name);
        parts = JSON.parse(form.dataset.parts)
            .map(({answers, end}) => ({answers: answers.map((boxes) => boxes.map(placeOf)), end: placeOf(end)}));
        // formScripts.js reads these names when it saves.
        window.choiceFormat = parts.flatMap((part) => part.answers.flat());
        window.allNumericField = null;
        window.allMatch = null;
        window.resizeTo(768, 768);
    });

    carlosPage.on('click', {
        'questionnaire.next': (link) => {
            const number = numberOf(link);
            const part = parts[number - 1];
            if (window.is1CheckboxChecked(0, part.answers.flat()) && isComplete(part)) show(number + 1);
        },
        'questionnaire.previous': (link) => show(numberOf(link) - 1),
        'questionnaire.save': (button, event) => {
            if (!window.onSave()) event.preventDefault();
        },
        'questionnaire.save-exit': (button, event) => {
            if (!mayFinish() || !window.onSaveExit()) event.preventDefault();
        },
        'questionnaire.exit': () => window.onExit()
    });
}());
