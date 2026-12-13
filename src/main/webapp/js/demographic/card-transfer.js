// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const cardTransferData = document.currentScript.dataset;

Attach(
    cardTransferData.lastname,
    cardTransferData.firstname,
    cardTransferData.hin,
    cardTransferData.dobyear,
    cardTransferData.dobmonth,
    cardTransferData.dobdate,
    cardTransferData.vercode,
    cardTransferData.sex,
    cardTransferData.effyear,
    cardTransferData.effmonth,
    cardTransferData.effdate,
    cardTransferData.endyear,
    cardTransferData.endmonth,
    cardTransferData.enddate
);
