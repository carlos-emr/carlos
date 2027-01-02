/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function ensureNewWindow() {
        if (typeof window.newWindow !== 'function') {
            window.newWindow = function (url, id) {
                window.open(
                    url,
                    id,
                    'toolbar=no,location=no,status=yes,menubar=no,scrollbars=yes,resizable=yes,width=900,height=600,left=200,top=0'
                );
            };
        }
    }

    function checkRowExists(textInput) {
        const rows = document.querySelectorAll('#groupListTbl tbody tr');
        for (const row of rows) {
            const cell = row.querySelectorAll('td')[1];
            if (cell && cell.getAttribute('title') === textInput) {
                return 'exists';
            }
        }
        return '';
    }

    function validateGroupName(input) {
        const value = input.value || '';
        const blank = /^[\s\u001c-\u001f\u0085]*$/u.test(value);
        const maxCodePoints = Number(input.dataset.maxCodepoints || 20);
        const tooLong = Array.from(value).length > maxCodePoints;
        const requiredEl = document.getElementById('groupNameRequired');
        const tooLongEl = document.getElementById('groupNameTooLong');
        const existsEl = document.querySelector('.textExists');
        const addButtons = document.querySelectorAll('.groupAdd');

        if (requiredEl) {
            requiredEl.classList.toggle('d-none', !(blank && value !== ''));
        }
        if (tooLongEl) {
            tooLongEl.classList.toggle('d-none', !(!blank && tooLong));
        }

        const inputCheck = blank || tooLong ? '' : checkRowExists(value);
        if (!blank && !tooLong && inputCheck === '') {
            addButtons.forEach((btn) => {
                btn.removeAttribute('disabled');
                btn.classList.add('btn-success');
            });
            if (existsEl) {
                existsEl.classList.add('d-none');
            }
        } else if (inputCheck === 'exists') {
            addButtons.forEach((btn) => {
                btn.setAttribute('disabled', 'disabled');
                btn.classList.remove('btn-success');
            });
            if (existsEl) {
                existsEl.classList.remove('d-none');
            }
        } else {
            addButtons.forEach((btn) => {
                btn.setAttribute('disabled', 'disabled');
                btn.classList.remove('btn-success');
            });
            if (existsEl) {
                existsEl.classList.add('d-none');
            }
        }
    }

    function initGroups(root) {
        ensureNewWindow();
        if (typeof window.registerFormSubmit === 'function') {
            window.registerFormSubmit('addGroupForm', 'dynamic-content');
            window.registerFormSubmit('eformToGroupForm', 'dynamic-content');
        }
        if (window.bootstrap) {
            root.querySelectorAll('[data-bs-toggle="popover"]').forEach((el) => {
                new window.bootstrap.Popover(el);
            });
        }

        const addGroupForm = document.getElementById('addGroupForm');
        if (addGroupForm) {
            addGroupForm.addEventListener('carlos:admin-request-failed', () => {
                addGroupForm.querySelectorAll('.check').forEach(validateGroupName);
            });
        }

        const toGroupForm = document.getElementById('eformToGroupForm');
        if (toGroupForm) {
            toGroupForm.addEventListener('submit', () => {
                const modalEl = document.getElementById('myModal');
                if (modalEl && window.bootstrap) {
                    window.bootstrap.Modal.getOrCreateInstance(modalEl).hide();
                }
            });
        }
    }

    window.carlosPage.start('eform.manageGroups', initGroups);

    window.carlosPage.on('click', {
        'eform.toggleGroupModal': () => {
            const modalEl = document.getElementById('myModal');
            if (modalEl && window.bootstrap) {
                window.bootstrap.Modal.getOrCreateInstance(modalEl).toggle();
            }
        },
        'eform.previewGroupForm': (link, event) => {
            event.preventDefault();
            ensureNewWindow();
            window.newWindow(link.href, link.dataset.window || 'FormG');
        }
    });

    window.carlosPage.on('input', {
        'eform.validateGroupName': (input) => validateGroupName(input)
    });
    window.carlosPage.on('change', {
        'eform.validateGroupName': (input) => validateGroupName(input)
    });
    window.carlosPage.on('keyup', {
        'eform.validateGroupName': (input) => validateGroupName(input)
    });
}());
