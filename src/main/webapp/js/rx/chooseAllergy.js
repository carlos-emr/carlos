/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var settings = {};

    function isEmpty() {
        var form = document.forms.RxSearchAllergyForm;
        if (!form || form.searchString.value.length === 0) {
            window.alert('Search Field is Empty');
            if (form && form.searchString) {
                form.searchString.focus();
            }
            return false;
        }
        return true;
    }

    function submitAddReaction(id, type, name, atc) {
        var form = document.getElementById('addReactionForm');
        if (!form) {
            return;
        }
        form.action = settings.addReactionUrl || form.action;
        form.elements.ID.value = id;
        form.elements.type.value = type;
        form.elements.name.value = name;
        form.elements.atc.value = atc || '';
        form.submit();
    }

    function setTypes(checked) {
        var form = document.forms.RxSearchAllergyForm;
        if (!form) {
            return;
        }
        form.type1.checked = checked;
        form.type2.checked = checked;
        form.type3.checked = checked;
        form.type4.checked = checked;
    }

    carlosPage.start('rx.chooseAllergy', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        var searchField = document.getElementById('searchString');
        if (searchField) {
            searchField.focus();
        }
    });

    carlosPage.on('submit', {
        'rx.submitAllergySearch': function (form, event) {
            if (!isEmpty()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'rx.resetSearch': function () {
            var form = document.forms.RxSearchAllergyForm;
            if (!form) {
                return;
            }
            form.searchString.value = '';
            form.searchString.focus();
        },
        'rx.addCustomAllergy': function () {
            if (!isEmpty()) {
                return;
            }
            var name = document.getElementById('searchString').value.toUpperCase();
            window.alert(name);
            submitAddReaction('0', '0', name, '');
        },
        'rx.addCustomNkda': function () {
            submitAddReaction('0', '0', settings.nkdaLabel || 'NKDA', '');
        },
        'rx.addPenicillinAllergy': function () {
            submitAddReaction('', '8', settings.penicillinAllergen, settings.penicillinAtc);
        },
        'rx.addSulfaAllergy': function () {
            submitAddReaction('', '8', settings.sulfaAllergen, settings.sulfaAtc);
        },
        'rx.selectAllTypes': function () {
            setTypes(true);
        },
        'rx.clearAllTypes': function () {
            setTypes(false);
        },
        'rx.chooseAllergen': function (control, event) {
            event.preventDefault();
            submitAddReaction(control.dataset.id, control.dataset.type, control.dataset.desc, '');
        },
        'rx.toggleAllergySection': function (control, event) {
            event.preventDefault();
            var typecode = control.dataset.type;
            var img = document.getElementById(typecode + '_img');
            var content = document.getElementById(typecode + '_content');
            if (!img || !content) {
                return;
            }
            if (img.src.indexOf('expander') !== -1) {
                img.src = settings.collapserImgUrl;
                content.classList.remove('carlos-collapsed', 'rx-allergy-section-collapsed');
                content.classList.add('rx-allergy-section-expanded');
            } else {
                img.src = settings.expanderImgUrl;
                content.classList.remove('rx-allergy-section-expanded');
                content.classList.add('carlos-collapsed', 'rx-allergy-section-collapsed');
            }
        },
        'rx.navigateToUrl': function (control) {
            if (control.dataset.url) {
                window.location.href = control.dataset.url;
            }
        }
    });
}());
