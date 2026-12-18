// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
jQuery(document).ready(function ($) {
    //--> Popup effects
    $(".hovereffect").mouseover(function () {
        $('#healthCareTeamMemberDetail_' + this.id).toggle();
        $(this).css("fontWeight", "bold");
    });
    $(".hovereffect").mouseout(function () {
        $('#healthCareTeamMemberDetail_' + this.id).toggle();
        $(this).css("fontWeight", "inherit");
    });
})
