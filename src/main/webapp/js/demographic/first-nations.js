// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
document.addEventListener('DOMContentLoaded', function () {

    // True once the user has explicitly chosen "--" in the community select.
    // The blank option makes an empty community a legitimate choice, so the
    // status-number auto-fill below must not overwrite a deliberate clear; it
    // still fills a community that was simply never set.
    //
    // The flag lives only in this page, so rebuild it from what was saved: entering a
    // 10-digit status number fills an empty community, so a record saved with such a
    // number and an empty community holds a deliberate clear. Without this, the first
    // blur after a reload wrote the band prefix back and the next save undid the clear.
    var savedStatusNumber = document.querySelector("[name='statusNumOrig']");
    var savedCommunity = document.getElementById('fNationCom');
    var communityClearedByUser = !!(savedCommunity && !savedCommunity.value
        && savedStatusNumber && savedStatusNumber.value.length == 10);

    // all that is needed is a full band number OR a Band Name/number, Family Number
    // and family position.

    function evaluateNumber(number) {
        var band;
        var family;
        var familyPositionDigits;
        if (number) {
            var length = number.length;

            if (length == 10) {
                band = number.substring(0, 3);
                family = number.substring(3, 8);
                familyPositionDigits = number.substring(8, 10);

                // fNationCom is rendered only when showBandNumberOnly is off
                // (see the property check further down), so every access to it
                // has to tolerate its absence.
                var communityField = document.getElementById('fNationCom');
                if (communityField && !communityField.value) {
                    if (!communityClearedByUser) {
                        communityField.value = band;
                        if (communityField.value) {
                            document.getElementById('labelfNationCom').value =
                                communityField.options[communityField.selectedIndex].text.trim();
                        }
                    }
                }
                var familyNumber = document.getElementById('fNationFamilyNumber');
                var familyPosition = document.getElementById('fNationFamilyPosition');
                if (familyNumber && !familyNumber.value) {
                    familyNumber.value = family;
                }
                if (familyPosition && !familyPosition.value) {
                    familyPosition.value = familyPositionDigits;
                }
            }
        }

    }

    // The editable fields are already rendered; no global focus handler is required.


    // The First Nation answer follows the number only when the user changes the number: a patient
    // without one, such as a non-status patient, keeps the recorded answer when the field is left.
    var statusNumber = document.getElementById('statusNum');
    var lastStatusNumber = statusNumber.value;
    statusNumber.addEventListener('blur', function () {
        evaluateNumber(statusNumber.value);

        var identity = document.querySelector("[name='aboriginal']");
        if (identity && !identity.disabled && statusNumber.value !== lastStatusNumber) {
            identity.value = statusNumber.value ? "Yes" : "";
        }
        lastStatusNumber = statusNumber.value;
    });

    // Same guard, and it matters more here: an unguarded addEventListener on a
    // null element threw a TypeError out of this DOMContentLoaded handler under
    // showBandNumberOnly, which is the one configuration the element is absent
    // in -- taking every listener registered after it down with it.
    var communitySelect = document.getElementById('fNationCom');
    if (communitySelect) {
        communitySelect.addEventListener('change', function () {
            var selectedOption = communitySelect.options[communitySelect.selectedIndex];
            document.getElementById('labelfNationCom').value = communitySelect.value ? selectedOption.text.trim() : '';
            communityClearedByUser = !communitySelect.value;
        });
        if (communitySelect.dataset?.phonePostback !== undefined) {
            communitySelect.dispatchEvent(new Event('change'));
        }
    }

});
