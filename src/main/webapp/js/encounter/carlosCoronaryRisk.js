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
 * encounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var ageM = new Array();
    var ageF = new Array();
    var HDL = new Array();
    var TChM = new Array(5);
    var TChF = new Array(5);
    var BPuM = new Array();
    var BPtM = new Array();
    var BPuF = new Array();
    var BPtF = new Array();
    var smokerM = new Array();
    var smokerF = new Array();

    // The ages this page's tables answer for. The cholesterol and smoking
    // tables are banded 20-39, 40-49, 50-59, 60-69 and 70-79: a younger or
    // older patient has no row, and the ladders below would silently hand
    // them the nearest band's points. So the bounds are the tables' own.
    var AGE_MIN = 20;
    var AGE_MAX = 79;
    var Total = 0;
    var i = 0;
    var riskLvl;
    var percent;
    var cellID = 0;
    var lipidLvl;

    for (i = 0; i < 5; i++) {
        TChM[i] = new Array(5);
    }

    for (i = 0; i < 5; i++) {
        TChF[i] = new Array(5);
    }

    // smokerM
    smokerM[0] = 8; // 20-39
    smokerM[1] = 5; // 40-49
    smokerM[2] = 3; // 50-59
    smokerM[3] = 1; // 60-69
    smokerM[4] = 1; // >69

    // smokerF
    smokerF[0] = 9; // 20-39
    smokerF[1] = 7; // 40-49
    smokerF[2] = 4; // 50-59
    smokerF[3] = 2; // 60-69
    smokerF[4] = 1; // >69

    // FEMALE AGE
    ageF[1] = -7; // <=34
    ageF[2] = -3; // 35-39
    ageF[3] = 0; // 40-44
    ageF[4] = 3; // 45-49
    ageF[5] = 6; // 50-54
    ageF[6] = 8; // 55-59
    ageF[7] = 10; // 60-64
    ageF[8] = 12; // 65-69
    ageF[9] = 14; // 70-74
    ageF[10] = 16; // >=75

    // MALE AGE
    ageM[1] = -9; // <=34
    ageM[2] = -4; // 35-39
    ageM[3] = 0; // 40-44
    ageM[4] = 3; // 45-49
    ageM[5] = 6; // 50-54
    ageM[6] = 8; // 55-59
    ageM[7] = 10; // 60-64
    ageM[8] = 11; // 65-69
    ageM[9] = 12; // 70-74
    ageM[10] = 13; // >=75

    // HDL
    HDL[1] = 2; // <1.04
    HDL[2] = 1; // 1.04-1.29
    HDL[3] = 0; // 1.30-1.54
    HDL[4] = -1; // >1.54

    // TChM - 20-39
    TChM[0][0] = 0; // <4.15
    TChM[0][1] = 4; // 4.15-5.19
    TChM[0][2] = 7; // 5.20-6.19
    TChM[0][3] = 9; // 6.20-7.20
    TChM[0][4] = 11; // >7.20

    // TChM - 40-49
    TChM[1][0] = 0; // <4.15
    TChM[1][1] = 3; // 4.15-5.19
    TChM[1][2] = 5; // 5.20-6.19
    TChM[1][3] = 6; // 6.20-7.20
    TChM[1][4] = 8; // >7.20

    // TChM - 50-59
    TChM[2][0] = 0; // <4.15
    TChM[2][1] = 2; // 4.15-5.19
    TChM[2][2] = 3; // 5.20-6.19
    TChM[2][3] = 4; // 6.20-7.20
    TChM[2][4] = 5; // >7.20

    // TChM - 60-69
    TChM[3][0] = 0; // <4.15
    TChM[3][1] = 1; // 4.15-5.19
    TChM[3][2] = 1; // 5.20-6.19
    TChM[3][3] = 2; // 6.20-7.20
    TChM[3][4] = 3; // >7.20

    // TChM - 70-79
    TChM[4][0] = 0; // <4.15
    TChM[4][1] = 0; // 4.15-5.19
    TChM[4][2] = 0; // 5.20-6.19
    TChM[4][3] = 1; // 6.20-7.20
    TChM[4][4] = 1; // >7.20

    // TChF - 20-39
    TChF[0][0] = 0; // <4.15
    TChF[0][1] = 4; // 4.15-5.19
    TChF[0][2] = 8; // 5.20-6.19
    TChF[0][3] = 11; // 6.20-7.20
    TChF[0][4] = 13; // >7.20

    // TChF - 40-49
    TChF[1][0] = 0; // <4.15
    TChF[1][1] = 3; // 4.15-5.19
    TChF[1][2] = 6; // 5.20-6.19
    TChF[1][3] = 8; // 6.20-7.20
    TChF[1][4] = 10; // >7.20

    // TChF - 50-59
    TChF[2][0] = 0; // <4.15
    TChF[2][1] = 2; // 4.15-5.19
    TChF[2][2] = 4; // 5.20-6.19
    TChF[2][3] = 5; // 6.20-7.20
    TChF[2][4] = 7; // >7.20

    // TChF - 60-69
    TChF[3][0] = 0; // <4.15
    TChF[3][1] = 1; // 4.15-5.19
    TChF[3][2] = 2; // 5.20-6.19
    TChF[3][3] = 3; // 6.20-7.20
    TChF[3][4] = 4; // >7.20

    // TChF - 70-79
    TChF[4][0] = 0; // <4.15
    TChF[4][1] = 1; // 4.15-5.19
    TChF[4][2] = 1; // 5.20-6.19
    TChF[4][3] = 2; // 6.20-7.20
    TChF[4][4] = 2; // >7.20

    // BPuM
    BPuM[1] = 0; // <120
    BPuM[2] = 0; // 120-129
    BPuM[3] = 1; // 130-139
    BPuM[4] = 1; // 140-159
    BPuM[5] = 2; // >159

    // BPtM
    BPtM[1] = 0; // <120
    BPtM[2] = 1; // 120-129
    BPtM[3] = 2; // 130-139
    BPtM[4] = 2; // 140-159
    BPtM[5] = 3; // >159

    // BPuF
    BPuF[1] = 0; // <120
    BPuF[2] = 1; // 120-129
    BPuF[3] = 2; // 130-139
    BPuF[4] = 3; // 140-159
    BPuF[5] = 4; // >159

    // BPtF
    BPtF[1] = 0; // <120
    BPtF[2] = 3; // 120-129
    BPtF[3] = 4; // 130-139
    BPtF[4] = 5; // 140-159
    BPtF[5] = 6; // >159

    function invalidAgeMessage() {
        var root = document.querySelector('[data-start="encounter.coronaryRisk"]');
        return root && root.dataset.msgInvalidAge ? root.dataset.msgInvalidAge : '';
    }

    function calculate() {
        Total = 0;
        var ageFactor = 0;
        // Issue #3665, findings 8 and 9: new Number("") is 0 and new Number("abc")
        // is NaN. The band ladder below has no final else, and ageGroup used to be
        // a page-level variable, so a NaN age left it at whatever the PREVIOUS
        // calculation set while ageFactor fell back to 0 -- an answer assembled
        // from two different patients' ages. ageGroup is now local to this call
        // and an age the tables cannot answer is refused before anything is added.
        var ageGroup = 0;
        var age = CarlosCalculatorAge.parseAge(document.calCorArDi.age.value, AGE_MIN, AGE_MAX);
        if (age === null) {
            resetAverageChart();
            document.second.prediction.value = invalidAgeMessage();
            document.calCorArDi.age.focus();
            return;
        }

        if (age <= 39) {
            ageGroup = 0;
        } else if (age <= 49) {
            ageGroup = 1;
        } else if (age <= 59) {
            ageGroup = 2;
        } else if (age <= 69) {
            ageGroup = 3;
        } else if (age > 69) {
            ageGroup = 4;
        }

        if (document.calCorArDi.sex[0].checked) {
            if (age <= 34) {
                ageFactor = ageF[1];
            } else if (age <= 39) {
                ageFactor = ageF[2];
            } else if (age <= 44) {
                ageFactor = ageF[3];
            } else if (age <= 49) {
                ageFactor = ageF[4];
            } else if (age <= 54) {
                ageFactor = ageF[5];
            } else if (age <= 59) {
                ageFactor = ageF[6];
            } else if (age <= 64) {
                ageFactor = ageF[7];
            } else if (age <= 69) {
                ageFactor = ageF[8];
            } else if (age <= 74) {
                ageFactor = ageF[9];
            } else if (age > 74) {
                ageFactor = ageF[10];
            }
        } else {
            if (age <= 34) {
                ageFactor = ageM[1];
            } else if (age <= 39) {
                ageFactor = ageM[2];
            } else if (age <= 44) {
                ageFactor = ageM[3];
            } else if (age <= 49) {
                ageFactor = ageM[4];
            } else if (age <= 54) {
                ageFactor = ageM[5];
            } else if (age <= 59) {
                ageFactor = ageM[6];
            } else if (age <= 64) {
                ageFactor = ageM[7];
            } else if (age <= 69) {
                ageFactor = ageM[8];
            } else if (age <= 74) {
                ageFactor = ageM[9];
            } else if (age > 74) {
                ageFactor = ageM[10];
            }
        }

        // Age Factor
        Total = Total + ageFactor;

        // HDL
        Total = Total + HDL[Number(document.calCorArDi.HDL.value)];

        // TCh
        if (document.calCorArDi.sex[0].checked) {
            Total = Total + TChF[ageGroup][Number(document.calCorArDi.TCh.value)];
        } else {
            Total = Total + TChM[ageGroup][Number(document.calCorArDi.TCh.value)];
        }

        if (document.calCorArDi.treated[0].checked) {
            if (document.calCorArDi.sex[0].checked) {
                Total = Total + BPuF[Number(document.calCorArDi.BP.value)];
            } else {
                Total = Total + BPuM[Number(document.calCorArDi.BP.value)];
            }
        } else {
            if (document.calCorArDi.sex[0].checked) {
                Total = Total + BPtF[Number(document.calCorArDi.BP.value)];
            } else {
                Total = Total + BPtM[Number(document.calCorArDi.BP.value)];
            }
        }

        if (document.calCorArDi.cigs.checked) {
            if (document.calCorArDi.sex[0].checked) {
                Total = Total + smokerF[ageGroup];
            } else {
                Total = Total + smokerM[ageGroup];
            }
        }

        if (document.calCorArDi.sex[0].checked) {
            if (Total > 22) {
                riskLvl = "HIGH";
                lipidLvl = "LDL-C Level(mmol/L) - < 2.0           \n* TC/HDL-C Ratio - < 4.0\n";
            } else if (Total < 20) {
                riskLvl = "LOW";
                lipidLvl = "LDL-C Level(mmol/L) - < 5.0           \n* TC/HDL-C Ratio - < 6.0\n";
            } else {
                riskLvl = "MODERATE";
                lipidLvl = "LDL-C Level(mmol/L) - < 3.5           \n* TC/HDL-C Ratio - < 5.0\n";
            }
        } else {
            if (Total > 14) {
                riskLvl = "HIGH";
                lipidLvl = "LDL-C Level(mmol/L) - < 2.0           \n* TC/HDL-C Ratio - < 4.0\n";
            } else if (Total < 12) {
                riskLvl = "LOW";
                lipidLvl = "LDL-C Level(mmol/L) - < 5.0           \n* TC/HDL-C Ratio - < 6.0\n";
            } else {
                riskLvl = "MODERATE";
                lipidLvl = "LDL-C Level(mmol/L) - < 3.5           \n* TC/HDL-C Ratio - < 5.0\n";
            }
        }

        setChart(Total);

        if (cellID == 1) {
            percent = "< 1%";
        } else if (cellID == 14) {
            percent = ">=30%";
        } else {
            if (document.calCorArDi.sex[0].checked) {
                percent = document.getElementById('2cellR' + cellID).textContent;
            } else {
                percent = document.getElementById('cellR' + cellID).textContent;
            }
        }

        if (document.calCorArDi.diabetic.checked) {
            resetAverageChart();
            document.second.prediction.value = "*****************************************\n"
                + "*Coronary Artery Disease Risk Prediction\n"
                + "*****************************************\n"
                + "* Total Point Count: " + Total + "           \n"
                + "* 10-year Risk: HIGH >= 20%              \n"
                + "*****************************************\n"
                + "*Patients with established CVD, diabetes \n"
                + "*or any atherosclerotic disease are      \n"
                + "*automatically considered high risk      \n"
                + "*with a >=20% 10-year risk.              \n"
                + "*****************************************\n"
                + "* Based on risk, your target lipid       \n"
                + "* levels should be:                      \n"
                + "* LDL-C Level(mmol/L) - < 2.0            \n* TC/HDL-C Ratio - < 4.0\n"
                + "*****************************************";
        } else {
            document.second.prediction.value = "*****************************************\n"
                + "*Coronary Artery Disease Risk Prediction\n"
                + "*****************************************\n"
                + "* Total Point Count:  " + Total + "        \n"
                + "* 10-year Risk: " + riskLvl + " - " + percent + "\n"
                + "*****************************************\n"
                + "* Based on risk, your target lipid       \n"
                + "* levels should be:                      \n"
                + "* " + lipidLvl
                + "*****************************************";
        }
    }

    var pastewin;

    function write2Parent() {
        var text = document.second.prediction.value;
        if (window.opener != null) {
            pastewin = window.opener;
        } else if (pastewin == null && window.pastewin != null) {
            pastewin = window.pastewin;
        }

        if (pastewin.document.forms["caseManagementEntryForm"] == undefined) {
            pastewin.document.encForm.enTextarea.value = pastewin.document.encForm.enTextarea.value + "\n\n" + text;
            // setTimeout allows the browser to realize that the text field has been updated.
            pastewin.setTimeout(function () {
                pastewin.document.encForm.enTextarea.scrollTop = pastewin.document.encForm.enTextarea.scrollHeight;
            }, 0);
            pastewin.document.encForm.enTextarea.focus();
        } else {
            return pastewin.pasteToEncounterNote(text, null, function () { window.close(); }, window);
        }

        window.close();
    }

    function setChart(Total) {
        resetAverageChart();

        if (document.calCorArDi.sex[0].checked) {
            if (Total < 9) {
                cellID = 1;
            } else if (Total <= 12) {
                cellID = 2;
            } else if (Total <= 14) {
                cellID = 3;
            } else if (Total <= 15) {
                cellID = 4;
            } else if (Total <= 16) {
                cellID = 5;
            } else if (Total <= 17) {
                cellID = 6;
            } else if (Total <= 18) {
                cellID = 7;
            } else if (Total <= 19) {
                cellID = 8;
            } else if (Total <= 20) {
                cellID = 9;
            } else if (Total <= 21) {
                cellID = 10;
            } else if (Total <= 22) {
                cellID = 11;
            } else if (Total <= 23) {
                cellID = 12;
            } else if (Total <= 24) {
                cellID = 13;
            } else if (Total >= 25) {
                cellID = 14;
            }
        } else {
            if (Total < 0) {
                cellID = 1;
            } else if (Total <= 4) {
                cellID = 2;
            } else if (Total <= 6) {
                cellID = 3;
            } else if (Total <= 7) {
                cellID = 4;
            } else if (Total <= 8) {
                cellID = 5;
            } else if (Total <= 9) {
                cellID = 6;
            } else if (Total <= 10) {
                cellID = 7;
            } else if (Total <= 11) {
                cellID = 8;
            } else if (Total <= 12) {
                cellID = 9;
            } else if (Total <= 13) {
                cellID = 10;
            } else if (Total <= 14) {
                cellID = 11;
            } else if (Total <= 15) {
                cellID = 12;
            } else if (Total <= 16) {
                cellID = 13;
            } else if (Total >= 17) {
                cellID = 14;
            }
        }

        var prefix;
        var colour;
        if (document.calCorArDi.sex[0].checked) {
            prefix = '2cell';
            if (Total > 22) {
                colour = "#ff0000";
            } else if (Total < 20) {
                colour = "#99FF00";
            } else {
                colour = "#FFFF00";
            }
        } else {
            prefix = 'cell';
            if (Total > 14) {
                colour = "#ff0000";
            } else if (Total < 12) {
                colour = "#99FF00";
            } else {
                colour = "#FFFF00";
            }
        }

        var columns = ['L', 'C', 'R'];
        for (var col = 0; col < columns.length; col++) {
            var cellStyle = document.getElementById(prefix + columns[col] + cellID).style;
            cellStyle.background = colour;
            cellStyle.color = "#000000";
        }
    }

    function resetAverageChart() {
        var prefixes = ['cell', '2cell'];
        var columns = ['L', 'C', 'R'];
        for (var p = 0; p < prefixes.length; p++) {
            for (var row = 1; row <= 14; row++) {
                for (var col = 0; col < columns.length; col++) {
                    var cellStyle = document.getElementById(prefixes[p] + columns[col] + row).style;
                    cellStyle.background = "#ffffff";
                    cellStyle.color = "#000000";
                }
            }
        }
    }

    function setValues() {
        var params = new URLSearchParams(window.location.search);
        var theSex = params.get('sex');
        var theAge = params.get('age');
        if (theSex !== null) {
            if (theSex === 'M') {
                document.calCorArDi.sex[1].checked = true;
            } else if (theSex === 'F') {
                document.calCorArDi.sex[0].checked = true;
            }
        }
        if (theAge !== null) {
            document.calCorArDi.age.value = theAge;
        }
        window.focus();
    }

    carlosPage.start('encounter.coronaryRisk', setValues);
    carlosPage.on('click', {
        'encounter.coronaryRisk.calculate': calculate,
        'encounter.coronaryRisk.paste': write2Parent
    });
}());
