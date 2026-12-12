// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
document.addEventListener('DOMContentLoaded', function () {
    var items = document.querySelectorAll('.hovereffect');
    for (var i = 0; i < items.length; i++) {
        items[i].addEventListener('mouseover', function () {
            var detail = document.getElementById('healthCareTeamMemberDetail_' + this.id);
            if (detail) {
                nhpup.popup(detail.innerHTML, { width: 250 });
            }
        });
    }
});
