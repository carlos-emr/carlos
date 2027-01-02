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
 * Client-side navigation, validation, popup resizing, and scoring for the Part B rehabilitation study questionnaires
 * and the LateLife FDI visual aid pages.
 *
 * Form element positions are resolved by field name so formScripts.js checks remain accurate regardless of markup
 * structure or whether Save buttons are hidden in view-only mode.
 */
(function () {
    'use strict';

    let activeForm = null;
    let activeConfig = null;

    function numberedRange(prefix, start, end, firstSuffix, lastSuffix) {
        const list = [];
        for (let i = start; i <= end; i++) {
            list.push([prefix + i + firstSuffix, prefix + i + lastSuffix]);
        }
        return list;
    }

    function disabilityGroups(start, end) {
        const list = [];
        for (let i = start; i <= end; i++) {
            list.push(['D' + i + 'VeryOften', 'D' + i + 'Never']);
            list.push(['D' + i + 'Not', 'D' + i + 'Completely']);
        }
        return list;
    }

    const FDI_DEVICE_NUMBERS = [7, 8, 14, 15, 26, 29, 30, 32];
    const FDI_DEVICE_GROUPS = FDI_DEVICE_NUMBERS.map((n) => ['FD' + n + 'None', 'FD' + n + 'Cannot']);
    const FDI_FUNCTION_SCORE_WEIGHTS = [
        ['None', 5],
        ['ALittle', 4],
        ['Some', 3],
        ['ALot', 2],
        ['Cannot', 1]
    ];

    const EXERCISE_MINUTES = {
        '0': 0,
        '1': 15,
        '2': 45,
        '3': 120,
        '4': 180
    };

    const TANGIBLE_HELP_YES = [
        'tangibleHelpHouseY',
        'tangibleHelpYardY',
        'tangibleHelpHomeY',
        'tangibleHelpMealY',
        'tangibleHelpHygieneY',
        'tangibleHelpErrandsY',
        'tangibleHelpTransportY'
    ];

    const SELF_EFFICACY_SCALES = {
        exer: {items: ['ex1', 'ex2', 'ex3'], target: 'exerScore', maxMissing: 1},
        disease: {items: ['disease1'], target: 'diseaseScore', maxMissing: 0},
        help: {items: ['help1', 'help2', 'help3', 'help4'], target: 'helpScore', maxMissing: 1},
        comm: {items: ['communicateWithPhy1', 'communicateWithPhy2', 'communicateWithPhy3'], target: 'commScore', maxMissing: 1},
        manDisease: {
            items: ['manageDisease1', 'manageDisease2', 'manageDisease3', 'manageDisease4', 'manageDisease5'],
            target: 'manDiseaseScore',
            maxMissing: 2
        },
        chores: {items: ['doChore1', 'doChore2', 'doChore3'], target: 'choresScore', maxMissing: 1},
        social: {items: ['social1', 'social2'], target: 'socialScore', maxMissing: 1},
        breath: {items: ['shortBreath1'], target: 'breathScore', maxMissing: 0},
        manSym: {
            items: ['manageSymptoms1', 'manageSymptoms2', 'manageSymptoms3', 'manageSymptoms4', 'manageSymptoms5'],
            target: 'manSymScore',
            maxMissing: 2
        },
        manDpr: {
            items: ['controlDepress1', 'controlDepress2', 'controlDepress3', 'controlDepress4', 'controlDepress5', 'controlDepress6'],
            target: 'manDprScore',
            maxMissing: 2
        }
    };

    const FORMS = {
        disability: {
            size: [768, 748],
            choiceGroups: disabilityGroups(1, 16),
            numericFields: null,
            rangeRules: null,
            pages: ['instruction', 'page1', 'page2', 'page3'],
            hasFooterToggle: true,
            pageChecks: {
                page2: {
                    choiceGroups: disabilityGroups(1, 6),
                    completed: ['D1VeryOften', 'D6Completely', 12, 0]
                },
                page3: {
                    choiceGroups: disabilityGroups(7, 11),
                    completed: ['D7VeryOften', 'D11Completely', 10, 0]
                }
            },
            saveCheck: {
                lastPage: 'page3',
                last: [['D12VeryOften', 'D16Completely', 10, 0]],
                all: [
                    ['D1VeryOften', 'D6Completely', 12, 0],
                    ['D7VeryOften', 'D11Completely', 10, 0],
                    ['D12VeryOften', 'D16Completely', 10, 0]
                ]
            }
        },
        function: {
            size: [768, 732],
            choiceGroups: numberedRange('F', 1, 32, 'None', 'Cannot').concat(FDI_DEVICE_GROUPS),
            numericFields: null,
            rangeRules: null,
            pages: ['instruction', 'page1', 'page2', 'page3', 'page4', 'page5', 'totalScore'],
            hasFooterToggle: true,
            hideSubject2: true,
            pageChecks: {
                page2: {
                    choiceGroups: numberedRange('F', 1, 8, 'None', 'Cannot'),
                    completed: ['F1None', 'F8Cannot', 8, 0]
                },
                page3: {
                    choiceGroups: numberedRange('F', 9, 16, 'None', 'Cannot'),
                    completed: ['F9None', 'F16Cannot', 8, 0]
                },
                page4: {
                    choiceGroups: numberedRange('F', 17, 24, 'None', 'Cannot'),
                    completed: ['F17None', 'F24Cannot', 8, 0]
                },
                page5: {
                    choiceGroups: numberedRange('F', 25, 32, 'None', 'Cannot')
                },
                totalScore: {
                    choiceGroups: numberedRange('F', 25, 32, 'None', 'Cannot'),
                    completed: ['F25None', 'F32Cannot', 8, 0]
                }
            },
            saveCheck: {
                lastPage: 'page5',
                last: [['FD7None', 'FD32Cannot', 8, 0]],
                all: [
                    ['F1None', 'F8Cannot', 8, 0],
                    ['F9None', 'F16Cannot', 8, 0],
                    ['F17None', 'F24Cannot', 8, 0],
                    ['F25None', 'F32Cannot', 8, 0],
                    ['FD7None', 'FD32Cannot', 8, 0]
                ]
            }
        },
        selfAdministered: {
            size: [768, 768],
            choiceGroups: [
                ['healthEx', 'healthP'],
                ['stayInHospNo', 'stayInHospMore3'],
                ['visitPhyNo', 'visitPhyMore3'],
                ['diabetesY', 'diabetesN'],
                ['heartDiseaseY', 'heartDiseaseN'],
                ['anginaPectorisY', 'anginaPectorisN'],
                ['myocardialInfarctionY', 'myocardialInfarctionN'],
                ['anyHeartAttackY', 'anyHeartAttackN'],
                ['relativeTakeCareY', 'relativeTakeCareN']
            ],
            numericFields: null,
            rangeRules: null,
            saveCheck: {
                lastPage: null,
                last: [['healthEx', 'relativeTakeCareN', 9, 0]],
                all: [['healthEx', 'relativeTakeCareN', 9, 0]]
            }
        },
        selfEfficacy: {
            size: [768, 768],
            choiceGroups: null,
            numericFields: null,
            rangeRules: [[
                1, 10,
                'ex1', 'ex2', 'ex3', 'disease1',
                'help1', 'help2', 'help3', 'help4',
                'communicateWithPhy1', 'communicateWithPhy2', 'communicateWithPhy3',
                'manageDisease1', 'manageDisease2', 'manageDisease3', 'manageDisease4', 'manageDisease5',
                'doChore1', 'doChore2', 'doChore3',
                'social1', 'social2', 'shortBreath1',
                'manageSymptoms1', 'manageSymptoms2', 'manageSymptoms3', 'manageSymptoms4', 'manageSymptoms5',
                'controlDepress1', 'controlDepress2', 'controlDepress3', 'controlDepress4', 'controlDepress5', 'controlDepress6'
            ]],
            pages: ['page1', 'page2', 'page3', 'page4', 'page5', 'page6', 'page7', 'page8'],
            pageChecks: {
                page2: {
                    rangeRules: [[1, 10, 'ex1', 'ex2', 'ex3', 'disease1']],
                    completed: ['ex1', 'diseaseScore', 0, 6]
                },
                page3: {
                    rangeRules: [[1, 10, 'help1', 'help2', 'help3', 'help4']],
                    completed: ['help1', 'helpScore', 0, 5]
                },
                page4: {
                    rangeRules: [[1, 10, 'communicateWithPhy1', 'communicateWithPhy2', 'communicateWithPhy3']],
                    completed: ['communicateWithPhy1', 'commScore', 0, 4]
                },
                page5: {
                    rangeRules: [[1, 10, 'manageDisease1', 'manageDisease2', 'manageDisease3', 'manageDisease4', 'manageDisease5']],
                    completed: ['manageDisease1', 'manDiseaseScore', 0, 6]
                },
                page6: {
                    rangeRules: [[1, 10, 'doChore1', 'doChore2', 'doChore3']],
                    completed: ['doChore1', 'choresScore', 0, 4]
                },
                page7: {
                    rangeRules: [[1, 10, 'social1', 'social2', 'shortBreath1']],
                    completed: ['social1', 'breathScore', 0, 5]
                },
                page8: {
                    rangeRules: [[1, 10, 'manageSymptoms1', 'manageSymptoms2', 'manageSymptoms3', 'manageSymptoms4', 'manageSymptoms5']],
                    completed: ['manageSymptoms1', 'manSymScore', 0, 6]
                }
            },
            saveCheck: {
                lastPage: 'page8',
                last: [['controlDepress1', 'manDprScore', 0, 7]],
                all: [
                    ['ex1', 'diseaseScore', 0, 6],
                    ['help1', 'helpScore', 0, 5],
                    ['communicateWithPhy1', 'commScore', 0, 4],
                    ['manageDisease1', 'manDiseaseScore', 0, 6],
                    ['doChore1', 'choresScore', 0, 4],
                    ['social1', 'breathScore', 0, 5],
                    ['manageSymptoms1', 'manSymScore', 0, 6],
                    ['controlDepress1', 'manDprScore', 0, 7]
                ]
            }
        },
        selfManagement: {
            size: [768, 768],
            choiceGroups: [
                ['tangibleHelpHouseN', 'tangibleHelpHouseY'],
                ['tangibleHelpYardN', 'tangibleHelpYardY'],
                ['tangibleHelpHomeN', 'tangibleHelpHomeY'],
                ['tangibleHelpMealN', 'tangibleHelpMealY'],
                ['tangibleHelpHygieneN', 'tangibleHelpHygieneY'],
                ['tangibleHelpErrandsN', 'tangibleHelpErrandsY'],
                ['tangibleHelpTransportN', 'tangibleHelpTransportY'],
                ['emotionalSupportN', 'emotionalSupportY'],
                ['healthEducationN', 'healthEducationY'],
                ['exercisePrgmN', 'exercisePrgmY']
            ],
            numericFields: [
                'mentalStressTimes',
                'mentalStressScore',
                'tangibleHelpScore',
                'emotionalSupportScore',
                'healthEducationHours',
                'healthEducationScore',
                'exercisePrgmHours',
                'exercisePrgmScore',
                'communicateScore'
            ],
            rangeRules: [
                [0, 4, 'ex1', 'ex2', 'ex3', 'ex4', 'ex5', 'ex6'],
                [0, 180, 'exTime1'],
                [0, 900, 'exTime2To6'],
                [0, 5, 'cog1', 'cog2', 'cog3', 'cog4', 'cog5', 'cog6', 'communicate1', 'communicate2', 'communicate3']
            ],
            pages: ['page1', 'page2', 'page3', 'page4', 'page5', 'page6'],
            pageChecks: {
                page2: {
                    rangeRules: [
                        [0, 4, 'ex1', 'ex2', 'ex3', 'ex4', 'ex5', 'ex6'],
                        [0, 180, 'exTime1'],
                        [0, 900, 'exTime2To6']
                    ],
                    completed: ['ex1', 'exTime2To6', 0, 6]
                },
                page3: {
                    rangeRules: [[0, 5, 'cog1', 'cog2', 'cog3', 'cog4', 'cog5', 'cog6']],
                    completed: ['cog1', 'cogScore', 0, 7]
                },
                page4: {
                    numericFields: ['mentalStressTimes', 'mentalStressScore'],
                    completed: ['mentalStressTimes', 'mentalStressScore', 0, 3]
                },
                page5: {
                    choiceGroups: [
                        ['tangibleHelpHouseN', 'tangibleHelpHouseY'],
                        ['tangibleHelpYardN', 'tangibleHelpYardY'],
                        ['tangibleHelpHomeN', 'tangibleHelpHomeY'],
                        ['tangibleHelpMealN', 'tangibleHelpMealY'],
                        ['tangibleHelpHygieneN', 'tangibleHelpHygieneY'],
                        ['tangibleHelpErrandsN', 'tangibleHelpErrandsY'],
                        ['tangibleHelpTransportN', 'tangibleHelpTransportY'],
                        ['emotionalSupportN', 'emotionalSupportY']
                    ],
                    numericFields: ['tangibleHelpScore', 'emotionalSupportScore'],
                    completed: ['tangibleHelpHouseN', 'emotionalSupportScore', 8, 2]
                },
                page6: {
                    choiceGroups: [
                        ['healthEducationN', 'healthEducationY'],
                        ['exercisePrgmN', 'exercisePrgmY']
                    ],
                    numericFields: ['healthEducationHours', 'healthEducationScore', 'exercisePrgmHours', 'exercisePrgmScore'],
                    completed: ['healthEducationN', 'exercisePrgmScore', 2, 2]
                }
            },
            saveCheck: {
                lastPage: 'page6',
                last: [['communicate1', 'communicateScore', 0, 4]],
                all: [
                    ['ex1', 'exTime2To6', 0, 6],
                    ['cog1', 'cogScore', 0, 7],
                    ['mentalStressTimes', 'mentalStressScore', 0, 3],
                    ['tangibleHelpHouseN', 'emotionalSupportScore', 8, 2],
                    ['healthEducationN', 'exercisePrgmScore', 2, 2],
                    ['communicate1', 'communicateScore', 0, 4]
                ]
            }
        },
        treatmentPref: {
            size: [768, 768],
            choiceGroups: [['treatmentGr', 'eitherGr']],
            numericFields: null,
            rangeRules: null,
            saveCheck: null
        }
    };

    function fieldNames(form) {
        return [...form.elements].map((element) => element.name);
    }

    function indexOfField(names, name) {
        return names.indexOf(name);
    }

    function resolveChoiceIndices(names, groups) {
        if (!groups) return null;
        const resolved = [];
        for (const [first, last] of groups) {
            const start = indexOfField(names, first);
            const end = indexOfField(names, last);
            if (start >= 0 && end >= 0) {
                resolved.push(start, end);
            }
        }
        return resolved.length > 0 ? resolved : null;
    }

    function resolveNumericIndices(names, fields) {
        if (!fields) return null;
        const resolved = fields.map((name) => indexOfField(names, name)).filter((idx) => idx >= 0);
        return resolved.length > 0 ? resolved : null;
    }

    function resolveRangeRules(names, rules) {
        if (!rules) return null;
        return rules.map(([lower, upper, ...fields]) => [
            lower,
            upper,
            ...fields.map((name) => indexOfField(names, name)).filter((idx) => idx >= 0)
        ]);
    }

    function completedRange(form, names, spec) {
        const start = indexOfField(names, spec[0]);
        const end = indexOfField(names, spec[1]);
        if (start < 0 || end < 0) return true;
        return window.isFormCompleted(start, end, spec[2], spec[3]);
    }

    function showPage(pageId) {
        if (!activeConfig || !activeConfig.pages) return;
        for (const id of activeConfig.pages) {
            const el = document.getElementById(id);
            if (el) el.style.display = id === pageId ? 'block' : 'none';
        }
        if (activeConfig.hideSubject2) {
            const subject2 = document.getElementById('subject2');
            if (subject2) subject2.style.display = 'none';
        }
        if (activeConfig.hasFooterToggle) {
            const isInstructions = pageId === 'instruction';
            const functionBar = document.getElementById('functionBar');
            const copyRight = document.getElementById('copyRight');
            if (functionBar) functionBar.style.display = isInstructions ? 'none' : 'block';
            if (copyRight) copyRight.style.display = isInstructions ? 'block' : 'none';
        }
    }

    function validateTransition(targetPage) {
        if (!activeForm || !activeConfig || !activeConfig.pageChecks) return true;
        const check = activeConfig.pageChecks[targetPage];
        if (!check) return true;
        const names = fieldNames(activeForm);
        if (check.choiceGroups) {
            const indices = resolveChoiceIndices(names, check.choiceGroups);
            if (indices && !window.is1CheckboxChecked(0, indices)) return false;
        }
        if (check.numericFields) {
            const indices = resolveNumericIndices(names, check.numericFields);
            if (indices && !window.allAreNumeric(0, indices)) return false;
        }
        if (check.rangeRules) {
            const rules = resolveRangeRules(names, check.rangeRules);
            if (rules && !window.areInRange(0, rules)) return false;
        }
        if (check.completed && !completedRange(activeForm, names, check.completed)) return false;
        return true;
    }

    function checkBeforeSave(form) {
        if (!activeConfig || !activeConfig.saveCheck) return true;
        const names = fieldNames(form);
        const {lastPage, last, all} = activeConfig.saveCheck;
        const lastEl = lastPage ? document.getElementById(lastPage) : null;
        const specs = lastEl && lastEl.style.display === 'block' ? last : all;
        return specs.every((spec) => completedRange(form, names, spec));
    }

    function field(form, name) {
        return form.elements.namedItem(name);
    }

    function parseOptionalNumber(raw) {
        const trimmed = String(raw ?? '').trim();
        if (trimmed === '') return null;
        return Number(trimmed);
    }

    function calculateMeanScore(form, itemNames, targetName, maxMissing) {
        const target = field(form, targetName);
        if (!target || itemNames.length === 0) return;
        let score = 0;
        let missing = 0;
        for (const name of itemNames) {
            const input = field(form, name);
            const value = input ? parseOptionalNumber(input.value) : null;
            if (value === null) {
                missing++;
            } else if (!Number.isFinite(value)) {
                target.value = '';
                return;
            } else {
                score += value;
            }
        }
        if (missing > maxMissing) {
            target.value = 'missing';
        } else {
            target.value = window.round_decimals(score / itemNames.length, 2);
        }
    }

    function exerciseMinutes(form, name) {
        const input = field(form, name);
        const key = input ? String(input.value).trim() : '';
        return Object.prototype.hasOwnProperty.call(EXERCISE_MINUTES, key) ? EXERCISE_MINUTES[key] : 0;
    }

    function calculateSelfManagementScore(form, scoreKey) {
        switch (scoreKey) {
            case 'ex1': {
                const target = field(form, 'exTime1');
                if (target) target.value = exerciseMinutes(form, 'ex1');
                break;
            }
            case 'ex2': {
                const target = field(form, 'exTime2To6');
                if (target) {
                    target.value = exerciseMinutes(form, 'ex2')
                        + exerciseMinutes(form, 'ex3')
                        + exerciseMinutes(form, 'ex4')
                        + exerciseMinutes(form, 'ex5')
                        + exerciseMinutes(form, 'ex6');
                }
                break;
            }
            case 'cog':
                calculateMeanScore(form, ['cog1', 'cog2', 'cog3', 'cog4', 'cog5', 'cog6'], 'cogScore', 2);
                break;
            case 'mentalStress': {
                const input = field(form, 'mentalStressTimes');
                const target = field(form, 'mentalStressScore');
                if (!target) break;
                const times = input ? parseOptionalNumber(input.value) : 0;
                if (times === null || times === 0) {
                    target.value = 1;
                } else if (times >= 1 && times <= 7) {
                    target.value = 2;
                } else if (times >= 8) {
                    target.value = 3;
                } else {
                    target.value = 1;
                }
                break;
            }
            case 'tangible': {
                const target = field(form, 'tangibleHelpScore');
                if (!target) break;
                let score = 0;
                for (const name of TANGIBLE_HELP_YES) {
                    const box = field(form, name);
                    if (box && box.checked) score++;
                }
                target.value = score;
                break;
            }
            case 'emotion': {
                const yesBox = field(form, 'emotionalSupportY');
                const target = field(form, 'emotionalSupportScore');
                if (target) target.value = yesBox && yesBox.checked ? 1 : 0;
                break;
            }
            case 'healthEd': {
                const yesBox = field(form, 'healthEducationY');
                const hoursInput = field(form, 'healthEducationHours');
                const target = field(form, 'healthEducationScore');
                if (!target) break;
                let score = 1;
                if (yesBox && yesBox.checked) {
                    const hours = hoursInput ? parseOptionalNumber(hoursInput.value) : null;
                    if (hours !== null && hours >= 1 && hours <= 5) score = 2;
                    else if (hours !== null && hours >= 6 && hours <= 10) score = 3;
                    else if (hours !== null && hours >= 11) score = 4;
                }
                target.value = score;
                break;
            }
            case 'exPrgm': {
                const yesBox = field(form, 'exercisePrgmY');
                const hoursInput = field(form, 'exercisePrgmHours');
                const target = field(form, 'exercisePrgmScore');
                if (!target) break;
                let score = 1;
                if (yesBox && yesBox.checked) {
                    const hours = hoursInput ? parseOptionalNumber(hoursInput.value) : null;
                    if (hours !== null && hours >= 1 && hours <= 18) score = 2;
                    else if (hours !== null && hours >= 19 && hours <= 47) score = 3;
                    else if (hours !== null && hours >= 48) score = 4;
                }
                target.value = score;
                break;
            }
            case 'comm':
                calculateMeanScore(form, ['communicate1', 'communicate2', 'communicate3'], 'communicateScore', 1);
                break;
            default:
                break;
        }
    }

    function handleScoreUpdate(control) {
        const form = control.form || activeForm || document.forms[0];
        if (!form) return;
        const scoreKey = control.dataset.score;
        if (control.form?.dataset.rehabForm === 'selfEfficacy' || activeForm?.dataset.rehabForm === 'selfEfficacy') {
            const scale = SELF_EFFICACY_SCALES[scoreKey];
            if (scale) calculateMeanScore(form, scale.items, scale.target, scale.maxMissing);
            return;
        }
        calculateSelfManagementScore(form, scoreKey);
    }

    function calculateFdiFunctionScore(control, event) {
        if (event) event.preventDefault();
        const form = activeForm || document.forms[0];
        if (!form) return;
        let score = 0;
        for (let i = 1; i <= 32; i++) {
            for (const [suffix, weight] of FDI_FUNCTION_SCORE_WEIGHTS) {
                const box = field(form, 'F' + i + suffix);
                if (box && box.checked) {
                    score += weight;
                }
            }
        }
        const scoreField = field(form, 'score');
        if (scoreField) scoreField.value = score;
        if (validateTransition('totalScore')) {
            showPage('totalScore');
        }
    }

    carlosPage.start('rehabPartB.visualAid', (element) => {
        const [width, height] = (element.dataset.resize || '').split('x').map(Number);
        if (width > 0 && height > 0) {
            window.resizeTo(width, height);
        }
    });

    carlosPage.start('rehabPartB.form', (form) => {
        const key = form.dataset.rehabForm;
        const config = FORMS[key];
        if (!config) return;
        activeForm = form;
        activeConfig = config;
        const names = fieldNames(form);
        // formScripts.js reads these globals during validation and save.
        window.choiceFormat = resolveChoiceIndices(names, config.choiceGroups);
        window.allNumericField = resolveNumericIndices(names, config.numericFields);
        window.allMatch = resolveRangeRules(names, config.rangeRules);
        window.resizeTo(config.size[0], config.size[1]);
    });

    carlosPage.on('click', {
        'rehabPartB.show': (control, event) => {
            if (control.tagName === 'A') event.preventDefault();
            const targetPage = control.dataset.page;
            if (!targetPage) return;
            if (control.dataset.validate === 'true' && !validateTransition(targetPage)) return;
            showPage(targetPage);
        },
        'rehabPartB.toggle': (control, event) => {
            if (control.tagName === 'A') event.preventDefault();
            const target = document.getElementById(control.dataset.target);
            if (!target) return;
            target.style.display = target.style.display === 'block' ? 'none' : 'block';
        },
        'rehabPartB.calculateFdiScore': calculateFdiFunctionScore,
        'rehabPartB.score': handleScoreUpdate,
        'rehabPartB.save': (button, event) => {
            if (!window.onSave()) event.preventDefault();
        },
        'rehabPartB.saveExit': (button, event) => {
            const form = button.form || activeForm || document.forms[0];
            if (!checkBeforeSave(form) || !window.onSaveExit()) event.preventDefault();
        },
        'rehabPartB.exit': () => window.onExit()
    });

    carlosPage.on('change', {
        'rehabPartB.score': handleScoreUpdate
    });
}());
