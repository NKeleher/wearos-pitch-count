# Dugout Relief for Wear OS

Count baseball pitches and softball innings on a Wear OS watch, linked to
[Dugout Relief](https://dugoutrelief.com).

**Not ready to use yet.** It hasn't been tried on a watch. It's a port of the
[Pebble app](https://github.com/NKeleher/pebble-pitch-count), which is out now.

## Build it

You need [just](https://just.systems) and [Homebrew](https://brew.sh). Then:

```bash
just pre-install   # once: Java 21 and the Android CLI
just install       # Android SDK packages, with the emulator (several GB)
just dev           # build, and open the app on a small emulator
just dev large     # the same on a large one
just logs          # follow the app's log (or: just logs large)
just stop          # stop the emulator (or: just stop large)
just check         # everything CI runs
```

`just check` runs the tests, lint, and build, and saves a picture of every
screen in `build/shots`. To build without an emulator, `just install-sdk` is
enough. `just` lists the other commands.

Without Homebrew, install Java 21 and the
[Android CLI](https://developer.android.com/tools/agents/android-cli) yourself.
If Java or the Android SDK isn't where the `Justfile` expects, set `JAVA_HOME`
and `ANDROID_HOME`.

The emulators run with no window: `just screen` saves a picture. On Linux, your
user needs access to `/dev/kvm`, usually by joining the `kvm` group.

## Working on it

[`AGENTS.md`](AGENTS.md) has the rules for people and AI agents alike.
[`PRODUCT.md`](PRODUCT.md), [`DESIGN.md`](DESIGN.md), and [`BRAND.md`](BRAND.md)
say what it does, how it looks, and how it talks.

[`RELEASING.md`](RELEASING.md) covers trying it on a real watch and Google Play.

## License

MIT, in [`LICENSE`](LICENSE). The Android skills in `.claude/skills` are
Google's, under Apache 2.0. The fonts are under the Open Font License, in
[`licenses`](licenses).
