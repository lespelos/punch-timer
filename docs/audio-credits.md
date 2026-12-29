# Audio credits and licences

Every sound shipped in `app/src/main/res/raw/` and where it comes from. Keep this file in sync when a sound is added, replaced or removed.

| File | Cue | Duration | Peak | Source | Author | Licence |
|---|---|---|---|---|---|---|
| `round_start.wav` | `ROUND_START` (work begins) | 1.18 s | -1.2 dBFS | Generated with Python, NumPy and SciPy | Project maintainer | Original work, no third-party audio. Same licence as the repository, no attribution needed. |
| `round_end.wav` | `ROUND_END` (rest begins) | 1.50 s | -1.5 dBFS | idem | idem | idem |
| `work_warning.wav` | `WORK_WARNING` | 0.56 s | -1.2 dBFS | idem | idem | idem |
| `rest_warning.wav` | `REST_WARNING` | 0.40 s | -8.6 dBFS | idem | idem | idem |
| `countdown_tick.wav` | `COUNTDOWN_TICK` (last 3 s) | 0.10 s | -8.6 dBFS | idem | idem | idem |
| `workout_complete.wav` | `WORKOUT_COMPLETE` | 2.38 s | -1.2 dBFS | idem | idem | idem |

All files: mono, 16-bit PCM, 44.1 kHz. `CueAssetsTest` checks the format, the length and that nothing clips.

Provenance statement from the maintainer (issue #130, 2026-12-29): the sounds were synthesised programmatically; no recording or sample of anyone else's work was used.
The generator script is not in the repository yet (to be added under `tools/` so the files are reproducible).

## Alternatives considered, not shipped

Recorded boxing bells, kept as a fallback if the synthetic bells do not sound good enough on a real phone. Licence terms below are what the source pages state; check the page again before using one.

| Candidate | Source | Licence as stated by the source |
|---|---|---|
| Boxing bell #2 / #3 | <https://bigsoundbank.com/boxing-bell-2-s1927.html>, <https://bigsoundbank.com/boxing-bell-3-s1928.html> | CC0 (public domain) |
| Boxing Bell.wav (Benboncan) | <https://freesound.org/people/Benboncan/sounds/66951/> | Not verified: Freesound licences are per sound (CC0, CC-BY, CC-BY-NC). CC-BY-NC is not usable in a monetised app, CC-BY needs an in-app credit. |

If one is adopted it must be trimmed to a short single strike, normalised to the same level as the others, and added to the table above.
