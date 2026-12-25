// Plays random games through the Pebble app's own rules and saves every state,
// for RecordedGamesTest.kt to replay: the port must match at each step.
//
//   node scripts/record-games.mjs [path to pebble-pitch-count]
//
// The same games every time. After a rule changes in the Pebble app, move
// COMMIT to it, run this, and change Game.kt until the test passes.
import { execFileSync } from "node:child_process";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { gzipSync } from "node:zlib";

const COMMIT = "10ae07200991f4e518cf30bea64d79e6a1eb74f1"; // 1.5.0
const GAMES = 300;
const STEPS = 120;
const OUT = new URL("../core/src/test/resources/recorded-games.jsonl.gz", import.meta.url);

const root = new URL("..", import.meta.url).pathname;
const pebble = process.argv[2] ?? join(root, "../pebble-pitch-count");
const dir = mkdtempSync(join(tmpdir(), "record-games-"));
const file = join(dir, "game.mjs");
writeFileSync(file, execFileSync("git", ["-C", pebble, "show", `${COMMIT}:src/embeddedjs/game.js`]));

let store = new Map();
globalThis.localStorage = { getItem: (k) => store.get(k) ?? null, setItem: (k, v) => store.set(k, v) };

let seed = 0;
// mulberry32
function random() {
	seed = (seed + 0x6d2b79f5) | 0;
	let t = Math.imul(seed ^ (seed >>> 15), 1 | seed);
	t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
	return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
}
const int = (from, to) => from + Math.floor(random() * (to - from + 1));
const pick = (list) => list[int(0, list.length - 1)];

// A fresh copy of the module each time: what a restart of the app does.
let copies = 0;
let game;
async function restart() {
	game = await import(`${pathToFileURL(file)}?${copies++}`);
	game.load();
}

const BANDS = ["21:1,36:2,51:3,66:4", "21:1", "36:2,21:1", ""];
const ORDERS = ["12,7,,4", "4,12,7,9", "12,12,4", "7", "12,7", "", "1,2,3,4,5,6,7,8,9,10,11,12"];
const LIMITS = [85, 75, 50, 6, 0];
// Softball counts outs in thirds, which rarely add up to a whole number exactly.
const total = () => (game.pitcher.sport ? Math.max(0, int(0, 18) / 3 + pick([0, 1e-9, -1e-9])) : int(0, 90));

// What to do, how often, and with what.
const OPS = {
	pitch: [60, () => [pick([0, 0, 0, 1, 1, 1, 2, 3, 4])]],
	out: [6, () => []],
	endFielding: [5, () => []],
	takeField: [7, () => []],
	run: [4, () => []],
	adoptScore: [2, () => [`${int(0, 12)}-${int(0, 12)}`]],
	minusOne: [2, () => []],
	undo: [10, () => []],
	// Undo until there's nothing left: how far back it goes.
	undoAll: [1, () => []],
	step: [6, () => [pick([1, 1, -1])]],
	setOrder: [2, () => [pick(ORDERS), random() < 0.2]],
	setPitcher: [2, () => [pick(["#12", "#7", "", "#1234567890123456"]), pick(LIMITS), pick(BANDS), int(0, 1)]],
	newPitcher: [1, () => []],
	pickPitcher: [3, () => [`${int(0, 99)}/${pick(LIMITS)}/${int(0, 40)}/${pick(BANDS)}`]],
	takeBackPick: [3, () => []],
	adoptCount: [4, () => [random() < 0.5 ? Math.max(0, game.play.count + int(-2, 4)) : total()]],
	adoptPlay: [10, () => [[int(0, 1), int(0, 3), int(0, 2), int(0, 3), int(0, 12)].join("/"), Math.max(1, game.inning() + int(-1, 1)), random() < 0.5, int(-1, 6)]],
	// Its own at-bat coming back.
	echo: [3, () => [int(0, 1)]],
	adoptInning: [4, () => [game.play.inning + int(-1, 2), int(-1, 1)]],
	adoptPitcher: [1, () => [game.pitcher.number + int(-1, 2), total(), random() < 0.5]],
	newGame: [1, () => [random() < 0.5]],
	resetGame: [1, () => [random() < 0.5]],
	restart: [2, () => []],
};
const NAMES = Object.entries(OPS).flatMap(([name, [weight]]) => Array(weight).fill(name));

// RecordedGamesTest.kt writes the same line from the Kotlin game.
function state(result) {
	const p = game.play, pr = game.pitcher;
	return [
		Number(result ?? 0),
		[p.count, p.batterFirst, p.balls, p.strikes, p.outs, p.inning, p.inningsPitched, p.batterOpen, p.pitchedThisInning, p.batting, p.fieldedYet, p.up, p.batted].join(","),
		[pr.name, pr.limit, pr.number, pr.sport, pr.bands.map((b) => `${b.pitch}:${b.days}`).join(",")].join(";"),
		game.batters.join(","),
		[game.inning(), game.atBat(), game.score(), game.headline(), game.lastInning(), game.restDays(p.batterFirst), game.nextBand(p.count)?.pitch ?? 0].join(";"),
		[game.inProgress(), game.atLimit(), game.bandCrossedMidBatter(), game.changedAt > 0].map(Number).join(""),
	].join("|");
}

const lines = [];
const used = new Map();
try {
	for (let g = 0; g < GAMES; g++) {
		seed = g + 1;
		store = new Map();
		await restart();
		lines.push(JSON.stringify(["start", [], state()]));
		for (let i = 0; i < STEPS; i++) {
			const op = pick(NAMES);
			if (op === "step" && !game.batters.length) continue; // the screen offers it only with an order
			const args = OPS[op][1]();
			let result;
			if (op === "restart") await restart();
			else if (op === "echo") result = game.adoptPlay(game.atBat(), game.inning(), false, args[0]);
			else if (op === "undoAll") for (result = 0; game.undo(); ) result++;
			else result = game[op](...args);
			used.set(op, (used.get(op) ?? 0) + 1);
			lines.push(JSON.stringify([op, args, state(result)]));
		}
	}
} finally {
	rmSync(dir, { recursive: true });
}
const gz = gzipSync(`${lines.join("\n")}\n`, { level: 9 });
writeFileSync(OUT, gz);
console.log(`${GAMES} games, ${lines.length} steps, ${Math.round(gz.length / 1024)} KB`);
console.log([...used].map(([k, n]) => `${k} ${n}`).join(", "));
