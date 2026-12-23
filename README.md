# Dugout Relief for Wear OS

Count baseball pitches and softball innings on a Wear OS watch, linked to
[Dugout Relief](https://dugoutrelief.com).

**Not ready to use yet.** It hasn't been tried on a watch. It's a port of the
[Pebble app](https://github.com/NKeleher/pebble-pitch-count), which is out now.

## Build it

You need Java 21, [just](https://just.systems), and the
[Android CLI](https://developer.android.com/tools/agents/android-cli). Then:

```bash
android sdk install platforms/android-37.2
android sdk install build-tools/37.0.0
android sdk install platform-tools
just check
```

`just check` runs the tests, lint, and build, and saves a picture of every
screen in `build/shots`. `just` lists the other commands.

If Java or the Android SDK isn't where the `Justfile` expects, set `JAVA_HOME`
and `ANDROID_HOME`.

## Emulators

```bash
android sdk install emulator
android sdk install cmdline-tools/latest
android sdk install system-images/android-36/android-wear-signed/x86_64
just run small   # or large
just screen small
```

They run with no window. On Linux, your user needs access to `/dev/kvm`, usually
by joining the `kvm` group.

## Working on it

[`AGENTS.md`](AGENTS.md) has the rules for people and AI agents alike.
[`PRODUCT.md`](PRODUCT.md), [`DESIGN.md`](DESIGN.md), and [`BRAND.md`](BRAND.md)
say what it does, how it looks, and how it talks.

[`RELEASING.md`](RELEASING.md) covers trying it on a real watch and Google Play.

## License

MIT, in [`LICENSE`](LICENSE). The Android skills in `.claude/skills` are
Google's, under Apache 2.0. The fonts are under the Open Font License, in
[`licenses`](licenses).
