// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const scheduleAppointmentData = document.currentScript.dataset;

document.addappt.action = scheduleAppointmentData.appointmentUrl;
document.addappt.submit();
