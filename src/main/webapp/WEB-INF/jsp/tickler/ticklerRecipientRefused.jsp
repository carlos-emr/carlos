<%-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later --%>
<%--
Purpose: Machine-readable refusal of a Tickler recipient that is no longer active.
Features: AddTicklerController sets HTTP 400 and the tickler-recipient-refused marker lets
ticklerAdd.js retain its draft and tickler-refusal-diagnostics.js verify the owned refusal.
Parameters: None; the controller validates the recipient and sets HTTP 400 before showing this page.
@since 2026-11-09
--%>
<span id="tickler-recipient-refused"></span>
