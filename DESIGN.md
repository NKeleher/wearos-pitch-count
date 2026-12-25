# Design: Dugout Relief for Wear OS

Built, and tried on emulators: nothing here has been tried on a real watch.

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
| `muted` | `#A9B7C4` | Link status, `of 85`, corner words |
| `track` | `#2F4353` | The part of the ring not filled |
| `go` | `#4CC2B4` | Ring in normal play, a lit corner, a batter's number |
| `warn` | `#F2C14E` | Two pitches or fewer from a rest day or the limit, `Finish the batter`, `No signal` |
| `limit` | `#FF8A7A` | At the daily limit, and nowhere else |

Color is never alone. Words, the ring, and a buzz say it too.

## Type

- **Count:** Big Shoulders Display, ExtraBold, digits only. It's sized to the
  screen (80 of the small screen's 192), not to the text setting: it's as big as
  it can be already.
- **Everything else:** Libre Franklin. Sentence 15sp, name, balls and strikes,
  and corner words 14sp, second line 13sp, status and `Undo` 12sp.
- Text grows with the watch's setting, and must still fit at the biggest one.
- Too wide: use the shorter wording, then step down a size, never below 10sp. Cut
  with an ellipsis only as a last resort.

## The Mound, in the field

```
              #12
            1-2 ● ○ ○
     Ball               Strike
               18
              of 85
     Foul 3 to 1 rest day In play
        Inn 3 · Up to date
              Undo
```

- **Ring:** 300 degrees round the edge, open at the bottom, with a notch at each
  rest day. At the limit it closes to a full circle and gets thicker.
- **Corners:** the whole quarter of the screen is the target. The word curves
  along the ring, in `muted`.
- **Center:** a dead spot about 24dp across, where the four meet.
- **Undo:** a 48dp target in the ring's opening. It wins over the corners.
- **Menu:** a small arrow at the very bottom edge says to swipe up. It isn't a
  button: there's no room for a second 48dp one beside `Undo`. A tap on it does
  nothing, so it never undoes a pitch by mistake.
- **Status:** `Inn 3 · Up to date` above `Undo`. When the sentence needs two
  lines, they take its place, and trouble (`No signal`, `12 waiting`) moves
  under the count. Trouble always shows. Once someone has scored, `Us 3-5` takes
  the place of `Up to date`.
- **Time left:** `of 85 · 22 min` under the count, or only the time where both
  don't fit. What's waiting to be sent comes first.

## Touch

- A tap counts if it lasts 30 to 800 ms and moves less than 12dp. A brush or a
  drag doesn't.
- It counts when the finger lifts, and the quarter it started in is the pitch.
- The corner lights in `go` for 120 ms and its word turns white.
- Only one finger counts at a time.
- Swiping right closes the app, the menu, or a prompt.
- Swiping up 40dp opens the menu, from anywhere but a prompt. So does turning the
  crown or bezel about two clicks: a sleeve that nudges it opens nothing. With
  TalkBack, the big number opens it.

## Prompts and notices

Prompts sit over the lower half. Each has one button that fills the bottom of
the glass, and the corners do nothing until it's answered.

| Prompt | Button | Otherwise |
| --- | --- | --- |
| Three outs | We're batting | Swipe right: not yet |
| New pitcher? | Start | Swipe right |
| New game? | Start | Swipe right |
| Reset game? | Reset | Swipe right |
| Game ended? | Close | Swipe right |
| Unlink phone? | Unlink | Swipe right |

`Out?` is different, because the next pitch may come first. For 2.5 s after a
ball in play, the In play corner lights up and becomes `Out`, with a bar running
down. The same corner twice is in play, then out. Any other corner counts the
next pitch, which means safe, and so does waiting.

Notices (`#7 pitching`, `Inning 2`, `Us 3-5`, `Nothing to undo`) last 2 s. A time
limit's is `No new inning in 15 min`, or `No new in 15 min` where that doesn't fit.

TalkBack says each notice and prompt as it comes. With it on, notices and `Out?`
last 10 s, and longer still if the watch's accessibility settings ask for it.

## At bat

The batter's number in `go`, so it isn't read as a pitch count, with who's on
deck and in the hole. The left half is `Previous`, the right half `Next`, and
`Take the field` fills the bottom. No ring, and no buzzes. With no signal, that
takes the place of who's in the hole. The score and the time left go under them,
in `muted`. With large text there's room for two lines: who's in the hole goes
first, then the score and time if there's no signal.

A batter with no number shows their spot in the order, in `muted`. With no order
from Dugout Relief, it shows the pitcher's count in `muted` and `We're batting`,
or the score and the time left.

## Menu

A scrolling list that turns with the crown. It opens at the top, or on
`New pitcher` when the sentence says `Change pitchers`. At bat it has `Undo`,
since `Take the field` covers the one on the Mound. It shows the time at the top.
The Mound has no room for it.

## Dimmed

When the watch dims: the count in white outline, with a thin arc, the inning,
and the time in `muted`, with the score and the time left. At least 85% of the
screen stays black, and nothing comes within 6dp of the edge, since the watch
shifts a dimmed screen to protect it. On screens with few colors when dimmed,
all of it is plain white with hard edges. No animation, and no corners, because
a tap then only wakes the watch. It hears from the phone about once a minute.

So that a pitch isn't lost to waking it, the screen stays on while fielding, for
a minute after the last pitch or touch.

## On the watch face

While a game is on, the diamond mark sits on the watch face, one tap from the
count. Its words are `#12: 18 of 85`: numbers, never names. It goes when the game
does, or 6 hours after the last change. The app asks to send notifications once:
when it's linked, or at the first change of sides if it isn't. It works the same
without them.

## Haptics

Same timings as Pebble, in milliseconds. A new one stops the one before. All are
marked as alarms: Android takes a short unmarked buzz for touch feedback, and a
watch with that turned off would count a ball without a buzz.

| Event | Pattern |
| --- | --- |
| Ball | 30 |
| Strike | 30, pause 90, 30 |
| Foul; out with no pitch | 60 |
| In play; hit by pitch; news from the phone | 120 |
| Undo; take off 1 pitch | 30, 60, 30, 60, 30 |
| Two pitches from a rest day or the limit (one inning in softball) | 80, 120, 80 |
| A time limit near or reached | 100, 100, 100, 100, 400 |
| A rest day reached | 300, 150, 300 |
| The limit | 500, 200, 500, 200, 500, and once more after 20 s unless touched |

Moving through the batting order doesn't buzz: a buzz means a pitch or a
warning.

## Motion

A corner lights for 120 ms, and the bar on `Out?` runs for 2.5 s. Nothing decorative, and nothing that delays the next
tap. With animations off in the watch's settings, states change at once, and
the bar stays full until time is up.
