// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
function Attach(lname, fname, hin, yob, mob, dob, vercode, sex, effyear, effmonth, effdate, endyear, endmonth, enddate) {
    self.close();
    self.opener.document.adddemographic.last_name.value = lname;
    self.opener.document.adddemographic.first_name.value = fname;
    self.opener.document.adddemographic.hin.value = hin;
    self.opener.document.adddemographic.year_of_birth.value = yob;
    self.opener.document.adddemographic.month_of_birth.value = mob;
    self.opener.document.adddemographic.date_of_birth.value = dob;
    self.opener.document.adddemographic.ver.value = vercode;
    self.opener.document.adddemographic.sex.value = sex;
    self.opener.document.adddemographic.eff_date_year.value = effyear;
    self.opener.document.adddemographic.eff_date_month.value = effmonth;
    self.opener.document.adddemographic.eff_date_date.value = effdate;
    self.opener.document.adddemographic.hc_renew_date_year.value = endyear;
    self.opener.document.adddemographic.hc_renew_date_month.value = endmonth;
    self.opener.document.adddemographic.hc_renew_date_date.value = enddate;
}
