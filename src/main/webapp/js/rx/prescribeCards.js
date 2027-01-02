/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Initialises and delegates events for dynamically inserted prescription cards
 * (WEB-INF/jsp/rx/prescribe.jsp and WEB-INF/jsp/carlosrx/prescribe.jsp) without inline scripts
 * or event-handler attributes.
 */
(function () {
    'use strict';

    function handleEnter(inField, ev) {
        var charCode = ev && ev.which ? ev.which : (ev ? ev.keyCode : 0);
        if (charCode !== 13) {
            return;
        }
        // Directions are a textarea (#4996): plain Enter opens Special Instructions; Shift+Enter adds a line.
        if (ev.shiftKey) {
            return;
        }
        if (ev.preventDefault) {
            ev.preventDefault();
        }
        var id = inField.id.split('_')[1];
        if (typeof window.showHideSpecInst === 'function') {
            window.showHideSpecInst('siAutoComplete_' + id);
        }
    }

    function showHideSpecInst(elementId) {
        var el = document.getElementById(elementId);
        if (!el) {
            return;
        }
        if (el.style.display === 'none' || window.getComputedStyle(el).display === 'none') {
            el.classList.remove('carlos-collapsed');
            el.style.display = '';
        } else {
            el.classList.add('carlos-collapsed');
            el.style.display = 'none';
        }
    }

    window.handleEnter = handleEnter;
    window.showHideSpecInst = showHideSpecInst;

    function initCard(fieldset) {
        var raw = fieldset.dataset.cardInit;
        if (!raw) {
            return;
        }
        var info;
        try {
            info = JSON.parse(raw);
        } catch (_err) {
            return;
        }
        var rowId = info.rowId;
        var rxNameEl = document.getElementById('drugName_' + rowId);
        if (rxNameEl) {
            rxNameEl.value = info.drugName || '';
            if (typeof window.restoreRxCardPolicy === 'function') {
                window.restoreRxCardPolicy(rxNameEl.closest('fieldset'));
            }
        }

        if (window.jQuery) {
            var $ = window.jQuery;
            $('#rx_save_updates_' + rowId).hide();

            var indication = $('#jsonDxSearch_' + rowId);
            var code = $('#codeTxt_' + rowId);
            if (info.carlosRx) {
                indication.on('input', function () {
                    code.val('');
                });
            }
            indication.autocomplete({
                source: function (request, response) {
                    $.ajax({
                        url: info.dxSearchUrl,
                        type: 'POST',
                        data: 'keyword=' + encodeURIComponent(request.term),
                        dataType: 'json',
                        success: function (data) {
                            response($.map(data, function (item) {
                                return {
                                    label: item.description.trim() + ' (' + item.code + ')',
                                    value: item.code,
                                    id: item.id
                                };
                            }));
                        }
                    });
                },
                delay: 100,
                minLength: 2,
                select: function (event, ui) {
                    event.preventDefault();
                    indication.val(ui.item.label);
                    code.val(ui.item.value);
                },
                focus: function (event, ui) {
                    event.preventDefault();
                    if (!info.carlosRx && ui && ui.item) {
                        indication.val(ui.item.label);
                    }
                },
                open: function () {
                    $(this).removeClass('ui-corner-all').addClass('ui-corner-top');
                },
                close: function () {
                    $(this).removeClass('ui-corner-top').addClass('ui-corner-all');
                }
            });

            if (!info.carlosRx) {
                $('#repeats_' + rowId).on('keyup', function () {
                    if (this.value > 0) {
                        $('#longTermY_' + rowId).prop('checked', true).trigger('change');
                    }
                });
            }

            $('#siInput_' + rowId).autocomplete({
                source: function (request, response) {
                    $.ajax({
                        url: info.specialInstructionsUrl,
                        type: 'POST',
                        data: {query: request.term},
                        dataType: 'json',
                        success: function (data) {
                            response(data.results ? data.results.slice(0, 40) : []);
                        },
                        error: function () {
                            console.error('Special Instructions autocomplete failed');
                            response([]);
                        }
                    });
                },
                minLength: 1,
                select: function (event, ui) {
                    $('#siInput_' + rowId).val(ui.item.value).trigger('change');
                    return false;
                }
            });
        }

        if (info.renalDosingEnabled && typeof window.getRenalDosingInformation === 'function') {
            window.getRenalDosingInformation('renalDosing_' + rowId, info.atcCode || '');
        }
        if (info.ontarioLucEnabled && typeof window.getLUC === 'function') {
            window.getLUC('luc_' + rowId, rowId, info.din || '');
        }
        if (typeof window.checkAllergy === 'function') {
            window.checkAllergy(rowId, info.atcCode || '', info.din || '');
        }
        if (typeof window.checkIfInactive === 'function') {
            window.checkIfInactive(rowId, info.din || '');
        }

        var keepStagedRx = true;
        if (info.discontinuedLatest && info.archivedReason !== 'represcribed') {
            var message = 'This drug was discontinued'
                + (info.archivedDate ? ' on ' + info.archivedDate : '')
                + ' because of ' + (info.archivedReason || '')
                + ' are you sure you want to continue it?';
            if (!window.confirm(message)) {
                keepStagedRx = false;
                if (typeof window.removePrescribingDrug === 'function') {
                    window.removePrescribingDrug(document.getElementById('set_' + rowId), info.drugReferenceId);
                }
            }
        }

        if (keepStagedRx) {
            if (typeof window.calculateRxData === 'function') {
                window.calculateRxData(rowId, info.priceQuantity || '', Boolean(info.carriedDirections));
            }
            var focusInput = info.customDrug
                ? document.getElementById('drugName_' + rowId)
                : (info.lastInBatch ? document.getElementById('instructions_' + rowId) : null);
            if (focusInput) {
                focusInput.focus();
            }
        }
    }

    function initInstructionAutocomplete(element) {
        if (element.dataset.autocompleteInstructions !== 'true' || !window.jQuery) {
            return;
        }
        var $ = window.jQuery;
        var suggestUrl = element.dataset.instructionsSuggestUrl;
        if (!suggestUrl) {
            return;
        }
        $("[id^='instructions_']").autocomplete({
            source: function (request, response) {
                var randId = this.element[0].id.split('_')[1];
                $.ajax({
                    url: suggestUrl,
                    type: 'POST',
                    data: 'randomId=' + randId + '&term=' + encodeURIComponent(request.term),
                    dataType: 'json',
                    success: function (data) {
                        response($.map(data.results, function (item) {
                            return {label: item, value: item};
                        }));
                    },
                    error: function () {
                        response([]);
                    }
                });
            },
            minLength: 1,
            delay: 200,
            select: function (event, ui) {
                event.preventDefault();
                $(this).val(ui.item.value);
                if (typeof window.RxInputValidation !== 'undefined' &&
                        typeof window.RxInputValidation.showDoseNotation === 'function') {
                    window.RxInputValidation.showDoseNotation(this, 'rxDoseNotation_' + this.id.split('_')[1]);
                }
                if (typeof window.parseIntr === 'function') {
                    window.parseIntr(this);
                }
            },
            open: function () {
                $(this).removeClass('ui-corner-all').addClass('ui-corner-top');
            },
            close: function () {
                $(this).removeClass('ui-corner-top').addClass('ui-corner-all');
            }
        });
    }

    window.carlosPage.start('rx.prescribe-card', initCard);
    window.carlosPage.start('rx.prescribe-batch', function (element) {
        window.counterRx = 0;
        initInstructionAutocomplete(element);
    });

    window.carlosPage.on('click', {
        'rx-card.add-fav': function (control, event) {
            event.preventDefault();
            if (typeof window.addFav === 'function') {
                window.addFav(control.dataset.rowId, control.dataset.drugName || '');
            }
        },
        'rx-card.remove': function (control, event) {
            event.preventDefault();
            if (typeof window.removePrescribingDrug === 'function') {
                window.removePrescribingDrug(control.closest('fieldset'), Number(control.dataset.drugRefId || '0'));
            }
        },
        'rx-card.retry-calc': function (control) {
            if (typeof window.retryRxCalculation === 'function') {
                window.retryRxCalculation(control);
            }
        },
        'rx-card.reopen': function () {
            if (typeof window.reopenRxPage === 'function') {
                window.reopenRxPage();
            }
        },
        'rx-card.toggle-spec-inst': function (control, event) {
            event.preventDefault();
            showHideSpecInst('siAutoComplete_' + control.dataset.rowId);
        },
        'rx-card.med-history': function (control, event) {
            event.preventDefault();
            if (typeof window.displayMedHistory === 'function') {
                window.displayMedHistory(control.dataset.rowId);
            }
        },
        'rx-card.instructions-ref': function (control, event) {
            event.preventDefault();
            if (typeof window.displayInstructions === 'function') {
                window.displayInstructions(control.dataset.rowId);
            }
        },
        'rx-card.toggle-more': function (control, event) {
            event.preventDefault();
            if (control.dataset.mode === 'rx') {
                var rowId = control.dataset.rowId;
                var panel = document.getElementById('rx_more_' + rowId);
                if (panel) {
                    panel.style.display = panel.style.display === 'none' ? '' : 'none';
                }
                if (typeof window.updateMoreLess === 'function') {
                    window.updateMoreLess('moreLessWord_' + rowId);
                }
            } else if (typeof window.updateMoreLess === 'function') {
                window.updateMoreLess(control);
            }
        },
        'rx-card.toggle-prn': function (control, event) {
            event.preventDefault();
            var rowId = control.dataset.rowId;
            if (typeof window.setPrn === 'function') {
                window.setPrn(rowId);
            }
            if (typeof window.updateProperty === 'function') {
                window.updateProperty('prnVal_' + rowId);
            }
        },
        'rx-card.save-links': function (control) {
            if (typeof window.saveLinks === 'function') {
                window.saveLinks(control.dataset.rowId);
            }
        },
        'rx-card.dismiss-refill-error': function (control) {
            var target = document.getElementById('refillDurationError_' + control.dataset.rowId);
            if (target) {
                target.classList.add('d-none');
            }
        },
        'rx-card.toggle-outside-provider': function (control) {
            var target = document.getElementById('otext_' + control.dataset.rowId);
            if (target) {
                target.style.display = target.style.display === 'none' ? '' : 'none';
            }
        },
        'rx-card.toggle-start-unknown': function (control) {
            if (typeof window.toggleStartDateUnknown === 'function') {
                window.toggleStartDateUnknown(control.dataset.rowId);
            }
        }
    });

    window.carlosPage.on('change', {
        'rx-card.custom-name-change': function (control) {
            if (typeof window.saveCustomName === 'function') {
                window.saveCustomName(control);
            }
        },
        'rx-card.drug-name-change': function (control) {
            if (typeof window.changeDrugName === 'function') {
                window.changeDrugName(control.dataset.rowId, control.dataset.origDrugName || '');
            }
        },
        'rx-card.term-change': function (control) {
            if (typeof window.updateShortTerm === 'function') {
                window.updateShortTerm(control.dataset.rowId, control.dataset.shortTerm === 'true');
            }
        },
        'rx-card.instructions-change': function (control) {
            if (typeof window.parseIntr === 'function') {
                window.parseIntr(control);
            }
        },
        'rx-card.update-property': function (control) {
            if (typeof window.updateProperty === 'function') {
                window.updateProperty(control.id);
            }
        },
        'rx-card.refill-duration-change': function (control) {
            var errEl = document.getElementById('refillDurationError_' + control.dataset.rowId);
            if (!/^\d*$/.test(control.value.trim())) {
                if (errEl) {
                    errEl.classList.remove('d-none');
                }
                control.focus();
                return;
            }
            if (errEl) {
                errEl.classList.add('d-none');
            }
        },
        'rx-card.pickup-change': function (control) {
            if (typeof window.checkPickupField === 'function') {
                window.checkPickupField(control, control.dataset.pickupKind || 'date');
            }
        }
    });

    window.carlosPage.on('input', {
        'rx-card.custom-name-input': function (control) {
            if (typeof window.validateCustomName === 'function') {
                window.validateCustomName(control);
            }
        },
        'rx-card.instructions-input': function (control) {
            if (typeof window.RxInputValidation !== 'undefined' &&
                    typeof window.RxInputValidation.showDoseNotation === 'function') {
                window.RxInputValidation.showDoseNotation(control, 'rxDoseNotation_' + control.dataset.rowId);
            }
        },
        'rx-card.quantity-input': function (control) {
            if (typeof window.markRxQuantityInput === 'function') {
                window.markRxQuantityInput(control);
            }
        },
        'rx-card.repeats-input': function (control) {
            if (typeof window.updateLongTerm === 'function') {
                window.updateLongTerm(control.dataset.rowId, control);
            }
        },
        'rx-card.text-input': function (control) {
            if (typeof window.markRxTextInput === 'function') {
                window.markRxTextInput(control);
            }
        },
        'rx-card.dose-input': function (control) {
            if (typeof window.markRxDoseInput === 'function') {
                window.markRxDoseInput(control);
            }
        }
    });

    window.carlosPage.on('focus', {
        'rx-card.editable-focus': function (control) {
            if (typeof window.lookEdittable === 'function') {
                window.lookEdittable(control.id);
            }
        }
    });

    window.carlosPage.on('blur', {
        'rx-card.quantity-blur': function (control, event) {
            if (typeof window.commitRxQuantityOnBlur === 'function') {
                window.commitRxQuantityOnBlur(control, event.relatedTarget);
            }
        },
        'rx-card.update-property': function (control) {
            if (typeof window.updateProperty === 'function') {
                window.updateProperty(control.id);
            }
        },
        'rx-card.editable-blur-update': function (control) {
            if (typeof window.lookNonEdittable === 'function') {
                window.lookNonEdittable(control.id);
            }
            if (typeof window.updateProperty === 'function') {
                window.updateProperty(control.id);
            }
        }
    });

    window.carlosPage.on('keypress', {
        'rx-card.instructions-keypress': function (control, event) {
            handleEnter(control, event);
        }
    });

    window.carlosPage.on('keydown', {
        'rx-card.dose-keydown': function (control, event) {
            if (typeof window.finishDoseOnEnter === 'function') {
                window.finishDoseOnEnter(event, control);
            }
        }
    });
}());
