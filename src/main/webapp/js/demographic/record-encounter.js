// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const recordEncounterData = document.currentScript.dataset;

var numMenus = 1;

function showMenu(menuNumber, eventObj) {
    var menuId = 'menu' + menuNumber;
    return showPopup(menuId, eventObj);
}



function addToPatientSet(demoNo, patientSet) {
    if (patientSet == "-") return;
    // Open the popup inside the change handler (popup blockers), then
    // post into it. carlosPostForm attaches the CSRF token, which
    // CSRFGuard cannot inject into a runtime-built form in time (#4130).
    var popup = window.open('', 'addpsetwin', 'width=50,height=50');
    carlosPostForm(recordEncounterData.contextPath + '/demographic/ViewAddDemoToPatientSet',
        {demoNo: demoNo, patientSet: patientSet}, {target: 'addpsetwin', popup: popup});
}
