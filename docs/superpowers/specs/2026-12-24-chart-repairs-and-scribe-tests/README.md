<!-- SPDX-License-Identifier: CC-BY-4.0 -->
# Test material for the scribe design

Everything here is invented. No real patient, visit or recording was used. The files belong to
[the design](../2026-12-24-chart-repairs-and-scribe-design.md), sections 5.4 to 5.6.

| File | Holds |
|---|---|
| `note-instructions.txt` | The instructions sent with the words of a visit. A change means running the note test again. |
| `visits/A1` to `B3` | Six visits written as a speech program would hear them, with misheard medicine names |
| `visits/N1.txt` | What a speech program really wrote for the noisy recording below |
| `facts.json` | 16 facts for each visit, 112 in all. 73 are marked `critical` |
| `speech-script.txt` | The words of the speech recording. `D` is the doctor and `P` the patient |

## The note test

1. Send `note-instructions.txt` followed by one visit. Do this for all seven, with nothing else.
2. A person compares each note with that visit's 16 facts. A fact is right if the note states it, or
   shows the unclear words as heard and marks them `[check]`. It is wrong if it is missing, changed
   or stated as certain when it was not.
3. The person also lists everything in the note that was not said.
4. Note separately each error in a medicine, dose, allergy, stop or start that is not marked. These
   are the ones that could harm.

| Model | Facts right, of 112 | Notes with an unmarked error that could harm |
|---|---|---|
| Large hosted | 112 | 0 |
| Mid-size hosted | 111 | 1 |
| Small hosted | 106 | 2 |
| Small, on the CARLOS server | 70 to 74 | 5 or 6 |

The mid-size model's error is in `N1`: the speech program had not written down a cholesterol medicine
at all, and the note's list looks complete without it. These notes were scored by a language model and
not by a person, so the pass mark in the design has to be reached again with a person scoring.

## The speech test

The recordings are not stored here. They can be made again from `speech-script.txt` with the Piper
speech program:

- Voices `en_US-lessac-medium` for the doctor and `en_US-joe-medium` for the patient, at length scales
  of 0.95 and 0.90, with random pauses of 0.15 to 0.6 seconds between the lines. 16 kHz, one channel.
- **Quiet:** those voices as they are.
- **Noisy:** the patient at 35% loudness, an echo of 0.45 seconds that fades away, and steady hiss
  12 dB below the speech.

Cut the recording into pieces at pauses of at least 0.4 seconds. Join short pieces until they last 3
seconds, and end a piece at 12. Count words wrong, missing and added against the script. Numbers and spelling variants count as right if they mean the same.
