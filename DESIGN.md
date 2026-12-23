# Design: Dugout Relief for Wear OS

The plan for the screen. Sizes are starting points, to be settled in previews
and then on a real watch. Once built, this describes what's there.

## The idea

A scoreboard on the wrist: one huge number, a ring filling toward the limit, and
one plain sentence about what comes next. Four corners count the pitch.

## Colors

Black ground, as Google asks of every Wear OS app. The rest come from the web
app's dark theme, so state colors mean the same everywhere.

| Token | Hex | Use |
| --- | --- | --- |
| `ground` | `#000000` | Background |
| `ink` | `#FFFFFF` | Count, names, notches |
| `muted` | `#A9B7C4` | Link status, `of 85`, corner letters |
| `track` | `#2F4353` | The part of the ring not filled |
| `go` | `#4CC2B4` | Ring in normal play, a lit corner, a batter's number |
| `warn` | `#F2C14E` | Two pitches or fewer from a rest day or the limit, `Finish the batter`, `No signal` |
| `limit` | `#FF8A7A` | At the daily limit, and nowhere else |

Color is never alone. Words, the ring, and a buzz say it too.

## Type

- **Count:** Big Shoulders Display, ExtraBold, about 72sp on the small screen.
- **Everything else:** Libre Franklin. Sentence 16sp, name 14sp, status 12sp.
- Nothing a coach needs is under 12sp. Text grows with the watch's setting, and
  must still fit at the biggest one.
- Too wide: step down a size, then use the shorter wording, then wrap. Cut with
  an ellipsis only as a last resort.

## The Mound, in the field

```
          0-2  ● ○ ○
     Ball     #12     Strike
              18
             of 85
     Foul  3 to 1 rest  In play
              Undo
```

- **Ring:** 300 degrees round the edge, open at the bottom, with a notch at each
  rest day.
- **Corners:** the whole quarter of the screen is the target. The word sits near
  the edge, in `muted`.
- **Center:** a dead spot about 24dp across, where the four meet.
- **Undo:** a 48dp target in the ring's opening. It wins over the corners.
- **Status:** `Inn 1 · Up to date` near the bottom. Trouble always shows.

## Touch

- A tap counts if it lasts 30 to 800 ms and moves less than 12dp. A brush or a
  drag doesn't.
- It counts when the finger lifts, and the quarter it started in is the pitch.
- The corner lights in `go` for 120 ms and its word turns white.
- Only one finger counts at a time.
- Swiping right closes the app, or a prompt. Swiping up opens the menu.

## Prompts and notices

Prompts sit over the lower half. Each has one large button.

| Prompt | Button | Otherwise |
| --- | --- | --- |
| Out? | Out | Gone in 2.5 s, or with the next pitch: safe |
| Three outs | We're batting | Swipe right: not yet |
| New pitcher? | Start | Swipe right |
| New game? | Start | Swipe right |
| Reset game? | Reset | Swipe right |
| Game ended? | Close | Swipe right |
| Unlink phone? | Unlink | Swipe right |

During `Out?`, the three corners it doesn't cover still count. During the
others, corners do nothing. Notices (`#7 pitching`, `Inning 2`,
`Nothing to undo`) last 2 s.

## At bat

The batter's number in `go`, so it isn't read as a pitch count, with who's on
deck and in the hole. `Previous` on the left, `Next` on the right, and `Take the
field` at the bottom. No ring, and no buzzes.

## Menu

A scrolling list that turns with the crown. It opens at the top, or on
`New pitcher` when the sentence says `Change pitchers`.

## Dimmed

When the watch dims: the count, a thin ring outline, and the inning, in white on
black. At least 85% of the screen stays black. No animation, and no corners,
because a tap then only wakes the watch.

## Haptics

Same timings as Pebble, in milliseconds. A new one stops the one before.

| Event | Pattern |
| --- | --- |
| Ball | 30 |
| Strike | 30, pause 90, 30 |
| Foul; out with no pitch | 60 |
| In play; hit by pitch; news from the phone | 120 |
| Undo; take off 1 pitch | 30, 60, 30, 60, 30 |
| Two pitches from a rest day or the limit (one inning in softball) | 80, 120, 80 |
| A rest day reached | 300, 150, 300 |
| The limit | 500, 200, 500, 200, 500, and once more after 20 s unless touched |

Moving through the batting order doesn't buzz: a buzz means a pitch or a
warning. The switch in Dugout Relief turns off the pitch ticks, never the
warnings.

## Motion

Corner 120 ms, prompt sliding up 200 ms, ring filling at the limit 300 ms, and
the 2.5 s bar on `Out?`. Nothing decorative, and nothing that delays the next
tap. With animations off in the watch's settings, states change at once.
