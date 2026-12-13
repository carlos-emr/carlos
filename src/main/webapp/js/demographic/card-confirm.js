// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const cardConfirmData = document.currentScript.dataset;

function Attach(lname, fname, hin, yob, mob, dob, vercode, sex, effyear, effmonth, effdate, endyear, endmonth, enddate) {
    // A stale popup must never copy a card into a different registration or chart.
    const owner = window.opener;
    const form = owner && !owner.closed && owner.demographicSwipePopup === window
        && (owner.document.forms.adddemographic || owner.document.forms.updatedelete);
    const adding = form && form.name === 'adddemographic';
    const fields = {
        last_name: lname, first_name: fname, hin, ver: vercode, sex,
        year_of_birth: yob, month_of_birth: mob, date_of_birth: dob,
        [adding ? 'inputDOB' : 'dob']: [yob, mob, dob].join('-'),
        eff_date_year: effyear, eff_date_month: effmonth, eff_date_date: effdate,
        hc_renew_date_year: endyear, hc_renew_date_month: endmonth, hc_renew_date_date: enddate
    };
    if (adding) {
        fields.eff_date = [effyear, effmonth, effdate].join('-');
        fields.hc_renew_date = [endyear, endmonth, enddate].join('-');
    }
    // Validate every target before assigning anything. Save rebuilds the hidden
    // date parts from the visible dates, so the two representations must agree.
    if (!form || Object.keys(fields).some(name => !form.elements.namedItem(name)
            || form.elements.namedItem(name).disabled)) {
        alert(cardConfirmData.cannotApply);
        return;
    }
    if (!adding && !confirm(cardConfirmData.replaceMessage)) return;
    for (const [name, value] of Object.entries(fields)) {
        form.elements.namedItem(name).value = value;
    }
    window.close();
}

document.addEventListener('DOMContentLoaded', function () {
    const fields = ['last_name', 'first_name', 'hin', 'year_of_birth', 'month_of_birth', 'date_of_birth',
        'ver', 'sex', 'eff_date_year', 'eff_date_month', 'eff_date_date', 'end_date_year', 'end_date_month', 'end_date_date'];
    document.querySelector('[data-confirm-card]').addEventListener('click', function () {
        Attach(...fields.map(name => document.querySelector('input[readonly][name="' + name + '"]').value));
    });
});
