/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var settings = {};
    var latestAllergyRead = new Map();
    var latestAllergySearch = 0;

    function clearAllergyReads() {
        latestAllergyRead.clear();
        $('.ajax-loader').removeClass('ajax-loader');
    }

    function updateStatusButtonState() {
        if (settings.disableStatusWhenEditing) {
            $('.deleteAllergyLink').prop('disabled', !!document.getElementById('RxAddAllergyForm'));
        }
    }

    function isEmpty() {
        var form = document.forms.searchAllergy2;
        if (!form || form.searchString.value.length === 0) {
            window.alert('Search Field is Empty');
            if (form && form.searchString) {
                form.searchString.focus();
            }
            return false;
        }
        return true;
    }

    function setTypes(checked) {
        var form = document.forms.searchAllergy2;
        if (!form) {
            return;
        }
        form.type1.checked = checked;
        form.type2.checked = checked;
        form.type3.checked = checked;
        form.type4.checked = checked;
    }

    function paramHasNkda(param) {
        var nkdaParam = settings.nkdaParam || 'name=No Known Drug Allergies';
        var raw = String(param);
        if (raw.indexOf(nkdaParam) >= 0) {
            return true;
        }
        if (!/%[0-9A-Fa-f]{2}|\+/.test(raw)) {
            return false;
        }
        try {
            return decodeURIComponent(raw.replace(/\+/g, ' ')).indexOf(nkdaParam) >= 0;
        } catch (err) {
            return false;
        }
    }

    function reportAllergyRequestFailure(path, status) {
        $('.ajax-loader').removeClass('ajax-loader');
        if (window.CarlosAllergyDialog) {
            window.CarlosAllergyDialog.reportRequestFailure(path, status);
        } else {
            window.alert((window.CarlosAllergyDialogMessages || {}).msgRequestFailedReload
                || 'The allergy request did not complete. Reload this page before trying again.');
        }
    }

    function renderSearchResults(html, id, path) {
        var targets = Array.isArray(id) ? id : [id];
        var replacements = [];
        for (var i = 0; i < targets.length; i++) {
            var found = jQuery(targets[i], html);
            if (found.length === 0) {
                reportAllergyRequestFailure(path, 200);
                return false;
            }
            replacements.push([targets[i], found]);
        }
        $.each(replacements, function (idx, replacement) {
            $(replacement[0]).replaceWith(replacement[1]);
        });
        $('.ajax-loader').removeClass('ajax-loader');
        if (window.CarlosAllergyDialog) {
            window.CarlosAllergyDialog.clearRequestFailure();
        }
        updateStatusButtonState();
        if (targets.indexOf('#addAllergyDialogue') >= 0) {
            var dialogue = document.getElementById('addAllergyDialogue');
            if (dialogue) {
                carlosPage.begin(dialogue);
                if (settings.scrollToDialogue) {
                    dialogue.scrollIntoView({block: 'nearest'});
                }
            }
        }
        return true;
    }

    function sendSearchRequest(path, param, target) {
        if (param === undefined || param === null) {
            return;
        }
        var isSearch = target === '#searchResultsContainer';
        var isRead = target === '#addAllergyDialogue' || isSearch;
        if (settings.checkNkda && document.forms.searchAllergy2 && paramHasNkda(param)) {
            var iNKDA = document.forms.searchAllergy2.iNKDA.value;
            var hasDrugAllergy = document.forms.searchAllergy2.hasDrugAllergy.value;
            if (hasDrugAllergy === 'true') {
                window.alert('Active drug allergy exists!');
                return;
            }
            if (iNKDA > 0) {
                var iAtoA = param.indexOf('allergyToArchive=');
                if (iAtoA > 0) {
                    iAtoA = param.substring(iAtoA + 'allergyToArchive='.length);
                }
                if (iAtoA < 0 || iNKDA > iAtoA) {
                    window.alert('"No Known Drug Allergies" already exists!');
                    return;
                }
            }
        }
        if (!settings.checkNkda) {
            if (document.body.inert) {
                return;
            }
            if (!isRead) {
                if (document.getElementById('RxAddAllergyForm')) {
                    return;
                }
                clearAllergyReads();
                document.body.inert = true;
            }
        }
        var ticket = {};
        var searchId = isSearch ? ++latestAllergySearch : null;
        if (!settings.checkNkda && isRead) {
            latestAllergyRead.set(target, ticket);
        }
        if (isSearch && !settings.checkNkda) {
            $(target).empty();
        }
        if (target === '#addAllergyDialogue') {
            latestAllergyRead.delete('#searchResultsContainer');
        }
        var isCurrent = function () {
            if (settings.checkNkda) {
                return !isSearch || searchId === latestAllergySearch;
            }
            return !isRead || latestAllergyRead.get(target) === ticket;
        };
        $.ajax({
            url: path,
            type: 'POST',
            data: param,
            dataType: 'html',
            complete: function () {
                if (!settings.checkNkda && !isRead) {
                    document.body.inert = false;
                }
            },
            success: function (data) {
                if (!isCurrent()) {
                    return;
                }
                if (!renderSearchResults(data, target, path)) {
                    if (isSearch && settings.checkNkda) {
                        $(target).empty();
                    }
                    return;
                }
                if (target === '.Step1Text') {
                    window.location.reload();
                }
            },
            error: function (xhr) {
                if (!isCurrent()) {
                    return;
                }
                if (isSearch && settings.checkNkda) {
                    $(target).empty();
                }
                reportAllergyRequestFailure(path, xhr ? xhr.status : 0);
            }
        });
    }

    function addAtcClassAllergy(name, atc, buttonValue) {
        $('.highLightButton').removeClass('highLightButton');
        var param = 'ID=&type=8&name=' + encodeURIComponent(name) + '&atc=' + encodeURIComponent(atc);
        sendSearchRequest(settings.addReactionUrl, param, '#addAllergyDialogue');
        $("input[value='" + buttonValue + "']").addClass('highLightButton');
    }

    document.addEventListener('rx-allergy-saving', clearAllergyReads);

    carlosPage.start('rx.showAllergies', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        if (document.forms.searchAllergy2 && document.forms.searchAllergy2.type4) {
            document.forms.searchAllergy2.type4.checked = true;
        }
        updateStatusButtonState();
    });

    carlosPage.on('submit', {
        'rx.submitSearchForm': function (form, event) {
            event.preventDefault();
            $('#searchStringButton').click();
        }
    });

    carlosPage.on('change', {
        'rx.toggleTypeSelectAll': function (checkbox) {
            setTypes(checkbox.checked);
        }
    });

    carlosPage.on('click', {
        'rx.clearHighlightButtons': function () {
            $('.ControlPushButton').removeClass('highLightButton');
        },
        'rx.searchAllergies': function () {
            if (!isEmpty()) {
                return;
            }
            $('.highLightButton').removeClass('highLightButton');
            var form = $('#searchAllergy2');
            $('#searchString').addClass('ajax-loader');
            sendSearchRequest(form.attr('action'), form.serialize(), '#searchResultsContainer');
        },
        'rx.addCustomNkda': function () {
            $('.highLightButton').removeClass('highLightButton');
            sendSearchRequest(settings.addReactionUrl, 'ID=0&type=0&' + (settings.nkdaParam || 'name=No Known Drug Allergies'),
                '#addAllergyDialogue');
            $("input[value='NKDA']").addClass('highLightButton');
        },
        'rx.addPenicillinAllergy': function () {
            addAtcClassAllergy(settings.penicillinAllergen, settings.penicillinAtc, 'Penicillin');
        },
        'rx.addSulfaAllergy': function () {
            addAtcClassAllergy(settings.sulfaAllergen, settings.sulfaAtc, 'Sulfa');
        },
        'rx.addCustomAllergy': function () {
            $('.highLightButton').removeClass('highLightButton');
            var name = document.getElementById('searchString').value;
            if (!isEmpty()) {
                return;
            }
            name = name.toUpperCase();
            if (window.confirm('Adding custom allergy: ' + name)) {
                sendSearchRequest(settings.addReactionUrl, 'ID=0&type=0&name=' + encodeURIComponent(name),
                    '#addAllergyDialogue');
                $("input[value='Custom Allergy']").addClass('highLightButton');
            }
        },
        'rx.modifyAllergy': function (control, event) {
            event.preventDefault();
            sendSearchRequest(settings.addReactionUrl, control.dataset.params, '#addAllergyDialogue');
        },
        'rx.changeAllergyStatus': function (control, event) {
            event.preventDefault();
            $('#allergy_' + new URLSearchParams(control.dataset.params).get('ID')).addClass('highLightRow');
            if (window.confirm(control.textContent.trim() + ' this Allergy?')) {
                sendSearchRequest(control.dataset.url, control.dataset.params, '.Step1Text');
            }
        },
        'rx.chooseAllergen': function (control, event) {
            event.preventDefault();
            $('.highLightButton').removeClass('highLightButton');
            var param = 'ID=' + encodeURIComponent(control.dataset.id)
                + '&type=' + encodeURIComponent(control.dataset.type)
                + '&name=' + encodeURIComponent(control.dataset.desc);
            sendSearchRequest(settings.addReactionUrl, param, '#addAllergyDialogue');
            $('#searchResultsContainer').html('');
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
        }
    });
}());
