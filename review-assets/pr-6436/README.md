# Review screenshots for pull request 6436

Before/after captures of the CARLOS EMR sign-in screens, taken while reviewing
pull request 6436 ("split-panel CARLOS sign-in screens with clearer feedback").

- `before-*`: the pull request's base commit (`74561c6c18`).
- `after-*`: the pull request's head commit (`f7889e2734`).
- `issue-*`: captures that illustrate a specific review finding.
- `final-*`: the branch with the review fixes applied (`48f6f87202`), built
  into Debian packages and installed on a fresh Ubuntu 26.04 container.
  `final-fr-*` are the French password and security record pages whose
  scripts now parse with French messages.

All captures come from a disposable development database with synthetic data.
The MFA enrolment QR codes are blurred and the secret behind them was discarded.

This directory exists only so the review comment can link to the images. It is
not part of the product and should not be merged.
