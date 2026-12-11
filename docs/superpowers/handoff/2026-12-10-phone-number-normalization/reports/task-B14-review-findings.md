# B14 independent review

The reviewer compared `715699398c7` with `2c74278db98` on the topic. Three Important findings require changes.

| Location | Finding |
| --- | --- |
| `ManagePharmacy2.jsp` line 132 and `validateTextInputs.js` line 60 | The presence check sees the unsanitized input. With the shared script blocked, a control character passes the check and is removed before serialization. Both Add and Edit send an empty fax. |
| `addappointment.jsp` line 994 and `editappointment.jsp` line 734 | Calling the phone helper unconditionally on search throws when it is unavailable. The normal date-of-birth and card-swipe branches are then bypassed. |
| `ManagePharmacy2.jsp` lines 88 and 130 | A server-refused field has a visible message and focus, but lacks aria-invalid. Its stale error remains until the next Save. Editing the field must clear its own error even without the shared helper. |

The reviewer verified the enabled Rx override controls, the professional-contact work-phone check and safe text rendering of pharmacy refusal messages. Both compliance and code quality required fixes.
