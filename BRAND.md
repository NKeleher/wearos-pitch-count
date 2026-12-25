# Brand

Dugout Relief for Wear OS shares its brand with the web app and the Pebble app.
This holds what's needed to write and draw for this watch. The full guide is
[Pebble's `BRAND.md`](https://github.com/NKeleher/pebble-pitch-count/blob/main/BRAND.md).
Where the two differ on anything but hardware, that one is right.

**Name:** Dugout Relief\
**Subtitle:** Pitch counts on your wrist\
**Price:** Free. No account, no subscription, no ads.

## Voice

Direct, calm, and honest. Coach to coach, in words you'd say at the fence.

- State the count and what comes next. The coach decides.
- Short words, active voice, sentence case, American spelling, serial comma.
- No exclamation marks, emoji, clichés, or hype.
- Name both sports: baseball counts pitches, softball counts innings.

| Moment | Don't say | Say |
| --- | --- | --- |
| Next step | Rest threshold approaching | 3 to 1 rest day |
| Mid-batter | Threshold crossed mid-AB | Finish the batter / Still no rest day |
| Pitch limit | MAX PITCHES EXCEEDED | At the limit / Finish the batter |
| Softball limit | Inning quota reached | At the limit / Finish the inning |
| Ball in play | Record defensive out? | Out? |
| No signal | Sync error: 3 pending events | 3 waiting, last sent 4m ago |
| Time running out | TIME WARNING: 15:00 | No new inning in 15 min / Hard stop in 5 min |
| New pitcher | Substitution confirmed | #7 pitching |

## Words

| Idea | Say | Not |
| --- | --- | --- |
| The connection | link, linked, Not linked, Unlink phone | sync, pair |
| All is well | Up to date | Synced, Connected |
| The score | Us 3-5, We scored, They scored | Home, Away, Runs |
| Connection down | No signal | Offline |
| No game | No game under way | No game in progress |
| Days off | rest day, rest days | days of rest |
| Switching sides | We're batting / Take the field | Offense / Defense |
| A pitch taken back | Undo, Take off 1 pitch | Revert, Decrement |
| The pitcher | `#12`, or `Hank` if turned on | a child's full name |

"Online sync" is a different feature, in the web app. Never use "sync" here.

## Look

- **Mark:** Coach at the plate, always on its Baseball Blue tile.
- **Baseball Blue** `#1B4965`, **Infield Dirt** `#D4A574` (fills only, never
  text), **Neutral Light** `#ECF0F1`.
- **Type:** Big Shoulders Display for the count, Libre Franklin for the rest.
- Flat shapes. No shadows, gradients, photos, or decorative icons.

Screen colors are in [`DESIGN.md`](DESIGN.md).

## Never claim

- Anything not built and released. Mark it **Planned** in our own docs.
- That it "syncs", or that data never leaves the watch while linked.
- That it guarantees the rules are followed. Coaches check their own league's.
- That it edits lineups, shows season stats, or replaces the web app.
- Quotes, ratings, or numbers without a real source.
