# B15 independent review

Private integrated revision `ca8e02b7af4` from B14 review fix `17bb30bab73`. The review used the scope published by the takeover skill. Both Send and Cancel were submitted through actual Chromium with JavaScript disabled. The requests were intercepted locally and reached no application or fax service.

## Fix round 1

- Critical. Cancel posts the same queue action as Send when the script is blocked. Give the buttons native distinct actions and verify both endpoints with a valid primary. A cancel must create zero queue rows and send-audit events.
- Important. An unadded copy appears in the native form fields but is missing from both server handlers. Validate and retain it, including a fax-only copy. With an invalid pending copy, neither destination may queue. A corrected submission must queue both distinct destinations once.
- Important. The refusal is routed to a security error or the consultation editor and loses the authorized cover form and its values. Return localized visible feedback and safely redisplay the selected sender, pending copies, raw fields, comments and preview claim. Verify a corrected retry.

The reviewer verified the Java and shared browser merge resolutions, foreign extension handling, the 22 fixture checksums and the 4,825 cumulative browser floor. The combined Node 22 inventory gate remains pending.

## Fix round 1 accepted

Independent re-review approved all three findings in `f734629232a`. The deployed application used the exact merged source with 13 freshly compiled production Java files. Both authenticated native endpoints preserved the form data, local sender and preview, rejected invalid copies before queueing, and queued each corrected destination exactly once. All 17 evidence hashes matched. The initial consultation editor setup timed out. An authorized refused POST reached the actual consultation cover and its native assertions passed. The integrated code is `0c74710473a`. All 8,835 Node cases passed.

## Fix round 2 accepted

The shared reader was missing from the consultation fax cover. Independent re-review approved `0af1dec1e8a`. Public commit `9ccf039539b` passed all 8,845 Node cases. The authenticated consultation, eForm and administration resend workflows passed with the reader blocked on the isolated clinic.

## Fix round 3 accepted

The ordinary cover refused malformed input with the shared reader loaded. Bundled jQuery Validate subsequently wrote `aria-invalid=false` on focusout. The reviewed change uses the reader's outcome for both the primary number and a pending copy. It retains the localized message, focus and required-field behavior. The paired reproduction used the actual bundled validator. The previous source failed after nine assertions. Chromium 149.0.7827.55 passed all 134 on the approved source, exit zero, with fixture SHA-256 `8ab37db2bb37df535affd2184307e8f77ef950b5c1b2aad757bdecff5c02722e`. The accompanying run passed 34 Node cases and independent re-review verified six evidence hashes. Release fixture contract validation passed eight tests. Public integration is `c5c859f5276`. B30 will replay the ordinary cover through the signed-in clinic.
