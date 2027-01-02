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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: externalized from
 * encounter/calculators/GeneralCalculators.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Generic Unit Conversion Program
    // Author    : Jonathan Weesner (jweesner@cyberstation.net)  21 Nov 95
    // Copyright : You want it? Take it! ... but leave the Author line intact please!

    function convertform(form) {
        var source;
        for (var i = 1; i <= form.count; i++) {
            if (form.elements[i].value.trim() !== "") {
                source = form.elements[i];
                break;
            }
        }
        if (!source) return false;
        var value = Number(source.value);
        var firstvalue = value / source.factor;
        source.setCustomValidity(Number.isFinite(value) && Number.isFinite(firstvalue)
            ? "" : "Enter a finite number.");
        if (!source.reportValidity()) return false;
        for (var j = 1; j <= form.count; j++) {
            var converted = firstvalue * form.elements[j].factor;
            if (!Number.isFinite(converted)) {
                source.setCustomValidity("The value is too large to convert.");
                source.reportValidity();
                return false;
            }
        }
        for (var k = 1; k <= form.count; k++) {
            form.elements[k].value = formatvalue(firstvalue * form.elements[k].factor, form.rsize);
        }
        return true;
    }

    function formatvalue(input, rsize) {
        // Significant figures preserve very small values and scientific notation.
        return String(Number(input.toPrecision(rsize)));
    }

    function convertTemperature(input, outputName, toCelsius) {
        var output = input.form.elements[outputName];
        output.setCustomValidity("");
        if (input.value.trim() === "") {
            input.setCustomValidity("");
            output.value = "";
            return;
        }
        var value = Number(input.value);
        var converted = toCelsius ? (value - 32) * 5 / 9 : value * 9 / 5 + 32;
        var valid = Number.isFinite(value) && Number.isFinite(converted);
        input.setCustomValidity(valid ? "" : "Enter a finite number.");
        output.value = valid ? formatvalue(converted, 10) : "";
        input.reportValidity();
    }

    function resetform(form) {
        clearform(form);
        form.elements[1].value = 1;
        convertform(form);
        return true;
    }

    function clearform(form) {
        for (var i = 1; i <= form.count; i++) {
            form.elements[i].value = "";
            form.elements[i].setCustomValidity("");
        }
        return true;
    }

    function conversionInputChanged(input) {
        // Editing selects the source unit. Merely focusing a field
        // (including reportValidity focusing an error) must preserve it.
        for (var i = 1; i <= input.form.count; i++) {
            var field = input.form.elements[i];
            if (field !== input) field.value = "";
            field.setCustomValidity("");
        }
    }

    function initFactors() {
        // Factors convert the base SI unit to the labelled unit, using exact definitions.
        // Volume columns use U.S. liquid units except the explicitly Imperial gallon.
        // Source: NIST SP 811, Appendix B.8 (conversion factors by unit name).
        // https://www.nist.gov/pml/special-publication-811/nist-guide-si-appendix-b-conversion-factors/nist-guide-si-appendix-b8

        var distance = document.forms[0];
        distance.count = 6;
        distance.rsize = 7;
        distance.val1.factor = 1;            // m to m.
        distance.val2.factor = 1 / 0.0254;   // m to in.
        distance.val3.factor = 1 / 0.3048;   // m to ft.
        distance.val4.factor = 1 / 0.9144;   // m to yards.
        distance.val5.factor = 1 / 1609.344; // m to mi.
        distance.val6.factor = 1 / 1852;     // m to international nautical miles (NIST SP 811).

        var weight = document.forms[1];
        weight.count = 7;
        weight.rsize = 6;
        weight.val1.factor = 1;
        weight.val2.factor = 16 / 0.45359237;
        weight.val3.factor = 1 / 0.45359237;
        weight.val4.factor = 1 / 0.3732417216;
        weight.val5.factor = 1 / (14 * 0.45359237);
        weight.val6.factor = 1 / (2000 * 0.45359237);
        weight.val7.factor = 1 / (2240 * 0.45359237); // kg to long tons, not metric tonnes.

        var volume = document.forms[2];
        volume.count = 5;
        volume.rsize = 6;
        volume.val1.factor = 1;
        volume.val2.factor = 1 / 0.0295735295625;
        volume.val3.factor = 1 / 0.946352946;
        volume.val4.factor = 1 / 3.785411784;
        volume.val5.factor = 1 / 4.54609;
    }

    carlosPage.start('encounter.generalCalculators', initFactors);
    carlosPage.on('click', {
        'encounter.generalCalculators.reset': function (control) {
            resetform(control.form);
        },
        'encounter.generalCalculators.convert': function (control) {
            convertform(control.form);
        }
    });
    carlosPage.on('input', {
        'encounter.generalCalculators.clearOthers': function (control) {
            conversionInputChanged(control);
        }
    });
    carlosPage.on('change', {
        'encounter.generalCalculators.convertTemp': function (control) {
            convertTemperature(control, control.dataset.output, control.dataset.toCelsius === 'true');
        }
    });
}());
