/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
/**
 * A questionnaire of the rehabilitation study. It has parts with the ids page1, page2 and so on, of which one is shown,
 * and each question takes one of its boxes.
 *
 *   <form data-start="questionnaire" data-parts='[{"answers": [[6, 10], [12, 16]], "end": 17}]'>
 *
 * "answers" has the first and the last box of each question and "end" the last field of the part, counted among all
 * fields of the form from 0. form/formScripts.js checks the answers and asks the user.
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
        parts = JSON.parse(form.dataset.parts);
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
