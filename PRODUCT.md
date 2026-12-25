# Product

<!-- impeccable:product-schema 1 -->

What Dugout Relief for Wear OS will be at 1.0. It matches the Pebble app, 1.4.0,
unless this says otherwise. Until 1.0 ships, nothing here may be claimed in
public.

## Platform

android

Wear OS 4 and later, round screens. Standalone: no phone app.

## Users

Volunteer youth baseball and softball coaches, mostly parents in rec and Little
League programs. Coach Pitch through Majors first, with older divisions
supported.

They stand in the dugout or at the fence in bright sun, eyes on the pitcher and
hands often busy. They check the watch in half a second between pitches.

## Purpose

Count every pitch on the wrist, feel each rest-day step and the daily limit as
it comes, and never type a count into Dugout Relief afterward.

## How it works

- **Linking:** the watch shows an eight-digit code. The coach types it into
  Dugout Relief once. No account.
- **One at-bat:** balls, strikes, outs, side, inning, and who's up are the same
  on the phone and the watch, and either can change them. Dugout Relief wins a
  clash, but no pitch counted on the watch is lost to one. Extra innings start
  on the phone.
- **Score:** a run for whoever is at bat, added from the menu or on the phone,
  and shown as `Us 3-5` in place of `Up to date`. Undo takes one back. No
  innings, no players, and gone with the game.
- **Time left:** with a time limit set in Dugout Relief, the line under the count
  adds `22 min`, or `Last inning · 12 min` once no new inning can start. The watch buzzes
  as a limit comes near, on its own clock, so it works with no signal. The app
  must be open; a dimmed screen will do.
- **No signal:** every change is saved at once and sent when the connection is
  back, even with the app closed.
- **Not linked:** it still counts pitches, balls, strikes, outs, and innings.
  Limits and rest days come from Dugout Relief.

## Controls

Touch comes first: most Wear OS watches give apps no buttons.

| Action | How |
| --- | --- |
| Ball, Strike, Foul, In play | Tap that corner: top left, top right, bottom left, bottom right |
| Out on a ball in play | That corner again, while it says `Out` |
| Undo | The button at the bottom edge |
| Menu | Swipe up, or turn the crown. With TalkBack, double-tap the big number |
| Answer a prompt | Its button. Swipe right for "not yet" |
| Close the app | Swipe right |
| At bat | Left half `Previous`, right half `Next`, and `Take the field` at the bottom |

**Menu:** `We're batting`, `They scored`, `Hit by pitch`, `Out, no pitch`, `Take
off 1 pitch` (baseball), `New pitcher`, `New game` or `Reset game`, and `Unlink
phone`. At bat it starts with `Take the field`, `We scored`, and `Undo` instead.
What can't be undone asks first.

**New pitcher:** linked, a list of up to eight players who can come in, best
first, with what each has left. A pick counts at once, with or without signal.
Undo right after a pick brings the last pitcher back. Anyone else comes in on
the phone.

## Rules it knows

- Baseball: Little League rest days go by the first pitch to the last batter, so
  it says `Finish the batter` and what rest that keeps.
- Softball: innings pitched instead of pitches, and no rest days.
- Walks, strikeouts, fouls with two strikes, three outs, and batting first.
- After 6 hours without a change it asks `New game?`.

Limits and rest days come from Dugout Relief. The watch never decides them.

## Different from Pebble

- Touch in four corners instead of three buttons.
- Black background instead of white.
- A red ring at the limit instead of a red backlight.
- The count on the watch face while a game is on, instead of a line in the
  launcher.
- The screen stays on while fielding, and lets go after a minute without a pitch.

## What passes over the link

Uniform numbers, counts, limits, rest days, who can come in, the batting order,
the at-bat, the score, and the game's time limits. No rosters or accounts. Short
names (`Hank`, `Sam H.`) only if the team's owner turns them on.

## Not doing

Lineups, rosters, season stats, scorekeeping past the runs, messages to parents,
or an account on the watch. It doesn't judge who should pitch.

Later, maybe: a tile, a complication, and extra hardware buttons.

## Principles

1. **Eyes on the field.** A corner and a buzz are enough to count a pitch.
2. **Arm health first.** Limits and rest days are the clearest thing on screen.
3. **Nothing gets lost.** Saved at once, sent when it can be.
4. **One job.** Lineups, the Bullpen, and stats stay in Dugout Relief.

## Accessibility

- Status is never color alone: words, the ring, and a distinct buzz go with it.
- Every corner and button has a label for TalkBack.
- Targets are at least 48dp. Text follows the watch's text size.
- Do Not Disturb lets the buzzes through, except when it's set to total silence.
  Then the status says `Vibration off`.
