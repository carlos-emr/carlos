// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const waitingListConfirmData = document.currentScript.dataset;

var add2List = confirm("The patient already has an appointment, do you still want to add him/her to the waiting list?");
if (add2List) {

    document.add2WLFrm.action = waitingListConfirmData.contextPath + "/waitinglist/Add2WaitingList";
} else {
    document.add2WLFrm.action =  'DemographicEdit?demographic_no=' + waitingListConfirmData.patient;
}
document.add2WLFrm.submit();
