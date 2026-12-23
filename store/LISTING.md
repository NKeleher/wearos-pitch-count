# Google Play listing

A draft. Nothing here is public until the app has been tried on a real watch.

## Basics

| Field | Value |
| --- | --- |
| App name | Dugout Relief |
| App ID | `com.dugoutrelief.wear` (can never change) |
| Type, price | App, free |
| Category | Sports |
| Website | `https://dugoutrelief.com` |
| Privacy policy | `https://dugoutrelief.com/privacy` |
| Ads | None |
| Sign-in needed for review | No. It counts without a link. |
| Target audience | 18 and over: it's for coaches, not players |

## Short description

Up to 80 characters.

> Count pitches on your wrist for youth baseball and softball. No account.

## Full description

> Pitch counts on your wrist, for volunteer youth baseball and softball coaches.
>
> Tap a corner for each pitch: Ball, Strike, Foul, or In play. Each has its own
> vibration. The ring fills toward the daily limit, and one line says what comes
> next, such as "3 to 1 rest day" or "Finish the batter".
>
> Link it once with Dugout Relief (dugoutrelief.com) using an eight-digit code.
> Then your watch and your phone keep the same count, balls, strikes, outs, and
> inning. Bring in the next pitcher from your wrist. While your team bats, see
> who's up, on deck, and in the hole.
>
> No signal at the field? Every pitch is saved on the watch and sent when the
> connection is back.
>
> Without a link, it still counts pitches, balls, strikes, outs, and innings.
> Limits and rest days come from Dugout Relief. Always check them against your
> league's rules.
>
> For Wear OS 4 and later. Free. No account, no ads.

## Graphics

| Play asks for | File |
| --- | --- |
| Icon, 512 x 512 | `icon.png` |
| Feature graphic, 1024 x 500 | `feature.png`, drawn from `feature.html` |
| Wear OS screenshots, square, at least 384 x 384 | `1-count.png` to `5-at-bat.png` |

The screenshots are the app alone, on an emulator: Play allows no frame, text,
or transparency.

## Data safety

What the app does, in the form's words. **Read it against the form before
sending it: the answers are yours, and Google holds you to them.**

| Question | Answer | Why |
| --- | --- | --- |
| Does the app collect data? | Yes | Linked or not, it asks dugoutrelief.com for a code. Once linked, it sends the count. |
| Shared with others? | No | It goes to Dugout Relief's own server, and to the phone the coach linked. |
| Encrypted in transit? | Yes | HTTPS only |
| Can people ask for it to be deleted? | Yes | Unlink watch, in Dugout Relief's Settings: it deletes the link and its messages, or says it couldn't and to try again. See below. |
| App activity, other user-generated content | Collected, optional, app functionality | Pitch count, at-bat, inning, and the uniform numbers of pitchers brought in. Kept 12 hours: see below. |
| Device or other IDs | Collected, required, app functionality | The link's random ID. The app asks for one the first time it opens. It's made for this link, and isn't the watch's or the coach's. |
| Name | Not collected | If the team's owner turns names on, short names come to the watch from the phone. The watch never sends them. |
| Location, contacts, health, analytics, crash logs | Not collected | None are used |

### What the server keeps

Set by Dugout Relief's server (`backend/app/api/routes/watch.py` in its own,
private repo) and told to coaches on its
[privacy page](https://dugoutrelief.com/privacy). Checked 2026-12-23; check both
again before sending the form.

- **Messages** (counts, at-bat, uniform numbers): the last 20 each way. Any older
  than 12 hours are never sent on, and are deleted the next time any watch or
  page uses the server. They can stay in the database's history for six more
  hours.
- **The link:** until either side unlinks, or 60 days after Dugout Relief last
  used it. A code nobody enters goes after a day.
- **Unlink phone, on the watch,** asks the server to delete the link once, and
  doesn't try again. With no signal, the watch forgets the link but the server
  keeps it, as above. Unlink watch in Dugout Relief says so if it fails.
