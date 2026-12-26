# AGENTS.md

Instructions for AI coding agents working in `wearos-pitch-count` (Dugout Relief
for Wear OS).

## Read before changing behavior, UI, or copy

- [`PRODUCT.md`](PRODUCT.md): purpose, controls, privacy, and what it won't do.
- [`BRAND.md`](BRAND.md): voice, word choices, and what public copy may claim.
- [`DESIGN.md`](DESIGN.md): colors, type, layout, touch, motion, and haptics.

Keep them in line with the code when you change something on purpose.

## Where the behavior comes from

[`pebble-pitch-count`](https://github.com/NKeleher/pebble-pitch-count) 1.5.0 is
the reference. The rules and the link must behave the same on both watches,
because the phone can't tell which one it's talking to. The screen need not.

- Port, don't redesign: keep the JavaScript's function names and order, so the
  two files can be read side by side.
- A rule changed there is changed here too, and the other way round.
- `RecordedGamesTest` replays 300 random games recorded from Pebble's own `game.js`.
  After a rule changes there, follow the note at the top of
  `scripts/record-games.mjs`. Never edit the recording to make a test pass.
- The relay refuses fields it doesn't know, so Dugout Relief must be live with a
  new one before any watch sends it.

## Modules

| Path | What it holds |
| --- | --- |
| `core/` | The game's rules, the link, and `Mound.kt`: what the screen says, asks, and buzzes. Plain Kotlin: never import `android.*` or `androidx.*`, so its tests run in seconds. |
| `scripts/record-games.mjs` | Records the games `RecordedGamesTest` replays. Needs Node and a `pebble-pitch-count` checkout beside this one. |
| `app/` | Draws what `Mound` says (`MoundScreen.kt`, `AtBatScreen.kt`, `MenuScreen.kt`), turns fingers into corners (`Touch.kt`), and holds storage, the vibrator, and Android's lifecycle. No rules here. |
| `.claude/skills/` | Google's Android skills. Don't edit them: update with `android skills add --agent=claude-code --project=. <name>`. |

There is one screen and a menu. No dependency injection, database, or navigation
library.

## Rules that must not break

**The link**
- Everything runs on one thread. The order of a send, its reply, and a poll
  decides whose count wins.
- Every change here gets the next `seq` and is sent until the relay has it.
  Pitches counted with no signal are never overwritten by an older message from
  the phone.
- A higher `pitcherNo` always wins. On a tie with different players, the phone
  does.
- Take the phone's `play` and `inning` only once it has everything of ours
  (`settled`). Otherwise leave `applied` alone, and it says them again.
- A poll can bring up to 20 messages. Each is the whole state, so only the
  newest counts. If a game `ended` in an earlier one and the newest isn't live,
  it still ended. (On Pebble, `src/pkjs/index.js` does this.)
- Closed, the watch freezes the app, so `SendJob` sends what's left. It must use
  the app's own `Mound`: a second one would send out of order. It never polls:
  nothing buzzes with the app closed.
- The relay's address is `https://dugoutrelief.com/api/v1/watch/`. A local one
  may come only from a debug build setting that isn't committed.

**Privacy**
- The link carries uniform numbers, counts, and the at-bat. Short names come
  only once the team's owner agrees. Show them, but never send them back, log
  them, or put them on the watch face or in a notification.
- No backup or transfer to another device (`data_extraction_rules.xml`).
- App tests use a stand-in relay (`OfflineApp`), so none makes a link on
  dugoutrelief.com.
- No analytics, no accounts, no real player names in tracked files.

**Counting**
- Save on every change, before anything else can happen.
- A swipe right closes the screen. It never counts a pitch.
- Red means the daily limit, and nothing else.

## Copy

American spelling, serial comma, sentence case, both baseball (pitches) and
softball (innings), no emoji, no exclamation marks. The connection is the
**link**, never "sync". Button labels name the action; nothing says "Press S".

## Looking at it

```bash
just test          # rules, link, and what the screen says, seconds
just test-app      # touch and the app itself, on the JVM
just test-relay    # the link against Dugout Relief running on localhost:8000
just shots         # every preview as a PNG in build/shots, no emulator
just dev small     # start the emulator if needed, install, and open the app
just dev small http://10.0.2.2:8000  # the same, with Dugout Relief on this computer
just logs small    # follow its log
just screen small  # save its screen to build/small.png
just stop small
```

`large` works the same way, and both can run at once. Always open the images you
make. With both running, pass `--device=emulator-5570` (small) or `-5572`
(large) to `android` commands.

Give every new state a `@WatchPreviews` preview: small, large, and small with
the biggest text.

## Before finishing

1. `just check` passes. CI runs the same thing.
2. For a link change, `just test-relay` passes too. CI skips it.
3. For a screen change, look at the previews, then at both emulators.
4. Update the docs above if you changed what they say.

Commit or push only when asked. Never publish to Google Play unless asked for
that release. [`RELEASING.md`](RELEASING.md) has the steps.
