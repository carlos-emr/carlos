/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.tickler.pageUtil;

/**
 * Dedicated route for maintaining clinic-wide shared Tickler suggested text
 * ({@code POST /tickler/EditTicklerTextSuggest}); request parameters cannot select the tickler editor.
 *
 * <p>Requires {@code _tickler w} (write privilege), matching {@link io.github.carlos_emr.carlos.tickler.gate.ViewTicklerSuggestedText2Action}
 * and {@code ticklerSuggestedText.jsp}, with per-request bounds, 100-character length limits,
 * pre-save active/inactive state validation, and structured audit logging.</p>
 */
public class EditTicklerTextSuggest2Action extends EditTickler2Action {
    @Override
    protected boolean suggestedTextRoute() { return true; }
}
