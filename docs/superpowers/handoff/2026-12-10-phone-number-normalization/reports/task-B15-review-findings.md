# B15 independent review

Private integrated revision `ca8e02b7af4` from B14 review fix `17bb30bab73`. The review used the scope published by the takeover skill. Both Send and Cancel were submitted through actual Chromium with JavaScript disabled. The requests were intercepted locally and reached no application or fax service.

## Fix round 1

- Critical. Cancel posts the same queue action as Send when the script is blocked. Give the buttons native distinct actions and verify both endpoints with a valid primary. A cancel must create zero queue rows and send-audit events.
- Important. An unadded copy appears in the native form fields but is missing from both server handlers. Validate and retain it, including a fax-only copy. With an invalid pending copy, neither destination may queue. A corrected submission must queue both distinct destinations once.
- Important. The refusal is routed to a security error or the consultation editor and loses the authorized cover form and its values. Return localized visible feedback and safely redisplay the selected sender, pending copies, raw fields, comments and preview claim. Verify a corrected retry.

The reviewer verified the Java and shared browser merge resolutions, foreign extension handling, the 22 fixture checksums and the 4,825 cumulative browser floor. The combined Node 22 inventory gate remains pending.
