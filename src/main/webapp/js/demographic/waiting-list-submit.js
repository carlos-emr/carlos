// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const waitingListSubmitData = document.currentScript.dataset;

document.add2WLFrm.action = waitingListSubmitData.contextPath + "/waitinglist/Add2WaitingList";
document.add2WLFrm.submit();
