# Alberta Netcare patient context

> **Clean-room functional specification** · Juno Spring Boot · B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-netcare.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Purpose and scope

A clinic can configure Netcare while chart launch remains unavailable. Specify
that distinction so an installation can be checked without contacting a live
portal. The launch and logout contract below describes a dormant capability.
There is no established patient data return channel.

## 2. External interface

The settings belong to three different parties.

| Party | Setting | Effect |
| --- | --- | --- |
| Deployment | Launcher, login and logout destinations and conformance code | Supplies the portal connection information |
| Organization | Netcare integration switch | Records a preference for the organization |
| Provider | Optional Netcare user ID | Identifies a particular user to the portal |

## 3. Requirements for the reviewed configuration

- **FR-NC-1** An administrator shall be able to change the organization
  setting independently of a provider's Netcare ID. Saving one provider's
  ID shall leave another provider's setting unchanged.
- **FR-NC-2** For an authorized configuration read, `GET /integrations/netcare/config`
  relative to the REST base shall return a JSON success response whose
  `body` contains `conformanceCode`, `launcherUrl`, `loginUrl` and `logoutUrl`.
  A chart identifier is unnecessary for this request.
- **FR-NC-3** Keep chart launch hidden with the switch off **and** with the
  switch on. Loading or changing charts shall issue no patient search.
  Saving a conformance code or provider ID does not change this requirement.

## 4. Conditional interface for offline comparison only

Use a simulated launcher. These observations do not authorize enabling the
control or sending health identifiers in production URLs.

- **FR-NC-4** When testing the dormant control in isolation, a missing or empty
  personal health number (PHN) shall disable launch and explain
  the missing information. A nonempty PHN enables the action, even
  when it consists solely of spaces. This historical check establishes no
  checksum or issuer validation.
- **FR-NC-5** A launch request shall target a reusable external browsing context.
  The launcher receives a GET with `CTX_Application` set to
  `Citrix.MPS.App.Portal.PLB` and `NFuse_AppCommandLine` containing the login
  destination and its encoded search parameters. Decode the outer request
  before inspecting the inner parameters. Parameter order is immaterial.
- **FR-NC-6** After an attempted launch, local sign-out shall attempt a logout
  through the same launcher and application, using the logout destination
  alone as the command. With no attempt recorded, skip external logout.
  Local sign-out shall proceed independently of portal confirmation.
  A submitted logout clears the pending attempt. No successful external sign-in
  or sign-out can be inferred from either request.

| Login parameter | Value |
| --- | --- |
| `applicationName` | `Aligndex EMPI` |
| `confCode` | Deployment conformance code |
| `contextView` | `EMRPatient` |
| `EMRPatient.Id.id` | Current patient's PHN, preserving leading zeros |
| `EMRPatient.Id.idType` | `AB_ULI` (Alberta unique lifetime identifier) |
| `entryPointName` | `Search for a Patient-EMR` |
| `userID` | Provider's Netcare ID, omitted when missing or empty, retained for spaces |

## 5. Verification

| Case | Stimulus | Expected result |
| --- | --- | --- |
| V-NC-1 | Give two providers different IDs, change the first and toggle the integration. | Second ID survives. Neither provider owns the clinic switch. |
| V-NC-2 | Read configuration without opening a chart. | All four configured values match, with no patient context. |
| V-NC-3 | Open a chart with a PHN and switch patients under both switch settings. | No launch control or outbound patient request. |
| V-NC-4 | Exercise the isolated control with an empty PHN, spaces and a synthetic PHN. | Empty disables launch with an explanation. Spaces and the synthetic PHN both enable it. |
| V-NC-5 | Simulate launches for `00TEST-A` and `00TEST-B` with an empty ID and then `U+1`. | Same target, different patient. After decoding, the first omits userID and the second preserves the plus sign. |
| V-NC-6 | Sign out before launch, then after a launch with no portal reply. Repeat after logout submission. | External logout counts are zero, one and zero. Local logout proceeds in every case. |

## 6. Open decisions

Obtain current Alberta conformance and privacy requirements before considering
a live handoff. Check for whitespace-only IDs, chart changes during launch, disclosure through browser
history or logs, unavailable configuration, blocked windows and external logout
that may be interrupted by local navigation. The switch alone resolves none
of these questions.
