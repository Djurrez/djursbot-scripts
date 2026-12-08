# Contributing a script

Thanks for helping. This guide covers everything from the first idea to a shipped script. The short version:
one folder per script, source code only, every repeatable action bounded, raise the version and write a changelog entry
in every pull request, and run it in your own client before you ask for a review.

## 1. Before you start

- **Check that it doesn't exist yet**: look in `scripts/` and in the open pull requests. Improving an existing script is
  usually better than adding a second one for the same activity.
- **For a new script, open an issue first** (label `new-script`) with the activity, the account type (f2p/members) and
  the skills it gives xp in. A short "yes, go ahead" saves you work if it is something we won't ship (see below).
  Small scripts and fixes can go straight to a pull request.
- **Need an API change?** Open an issue (label `api-request`) with what you need and why. API changes only reach players
  with a DjuRSBot release, so plan for that.

### What we don't accept

- Anything aimed at other players: PvP, player killing, luring, scamming, trading or chat automation.
- Real-world trading, gold farming for sale, mass account creation, or anything that handles logins or passwords.
- Scripts that try to get around the rules below or the client's protection (obfuscated code, encoded strings that
  are turned into code or class names, abuse of the API to reach `djurs.internal`).
- Copied code you are not allowed to share (other bots' scripts included), and third-party libraries.
- Scripts that put accounts at obvious risk: endless clicking, walking into the Wilderness without the player asking for
  it, spending large amounts of gold without a limit.

## 2. Set up

1. Fork this repository and create a branch, e.g. `oak-chopper`.
2. Install JDK 21. On Windows, use Git Bash for the commands below.
3. Copy `scripts/example-woodcutter` to `scripts/<name>` and rename:

```
scripts/<name>/                              lowercase letters, digits and dashes, e.g. scripts/oak-chopper
scripts/<name>/script.properties
scripts/<name>/README.md                     what it does, requirements, options, known limits
scripts/<name>/CHANGELOG.md                  one section per version, newest on top
scripts/<name>/src/community/<package>/...   <package> = <name> without dashes, e.g. community/oakchopper
scripts/<name>/resources/                    optional: tsv/txt/properties/json/png/md/csv only
```

4. Fill in `script.properties`:

```properties
# GitHub handles of the people who maintain this script (comma separated)
authors=your-github-handle
# f2p or members
membership=f2p
# skills this script gives xp in (comma separated), or none
xp=woodcutting
# API version (sdk/API-VERSION) of the DjuRSBot client you last ran this script on; 0 = not run yet
tested-api=144
```

5. Set the `@ScriptManifest`: a **unique** `name` (not the name of an official DjuRSBot script or another community
   script; this is what players see and start), `version = "1.0.0"` (or `0.1.0` while it is not ready for everyday
   use), `author` = your name or handle, and a one-line `description`.

## 3. Write the script

The API docs (https://djurs-docs.rslauncher.workers.dev/en/) explain the harness: `Script` and `StateMachineScript`,
options, overlays, pauses and the watchdog. Read the example script; it shows the two rules that matter most.

### Must

- [ ] **Every repeatable action is bounded.** The server punishes repeated pointless clicking. Count failed attempts per
      target and stop, wait or log out after a few (see the example). Never retry forever, also not when an object is
      unreachable or a window doesn't open.
- [ ] **Look at the result of every action** (`Wait.sleepUntil(...)` returns true/false) instead of assuming it worked.
- [ ] Input only through the API (`interact(...)`, `Inventory`, `Bank`, `Widget.interact`). It goes through the click
      guard and the human-like mouse; there is no other way to send input.
- [ ] Long walks through `djurs.walker.Walker`.
- [ ] No own threads. If you really need one, wrap it with `ScriptContext.wrap(...)` so stop and pause still work
      (the scan warns about threads).
- [ ] Store data with `djurs.api.AccountStore`, not files. Your script gets its own keys automatically: it cannot read
      or overwrite what other scripts store, and they cannot read yours.
- [ ] No xp in skills that are not listed in `xp=`. Bury no bones, cook nothing "for the xp" unless that is the point.
- [ ] `loop()` returns quickly (one action per round) and keeps its state in fields; long waits inside one `loop()`
      block level-up windows and pauses.
- [ ] A clear stop: the script stops itself (return `-1`) with a status when it cannot continue (no axe, no food, goal
      reached), instead of waiting forever.

### Should

- [ ] Use the anti-ban helpers: `Wait.react()` after "done", `Tempo.pause(...)` between interface steps,
      `Tempo.maybeLapse()` at decision points, `Mistakes.maybe()` before a new action. They make the script behave like
      the player's own recorded style.
- [ ] Return `false` from `canBreak()` when a break would hurt (in combat, bank open), so the break handler waits.
- [ ] Options with `@Option(tab, section, ...)` so the settings window stays tidy; sensible defaults; limits (`min`,
      `max`) on numbers; a cost limit on anything that spends gold.
- [ ] An overlay (`overlay()`) with the state and xp per hour, if the script trains a skill.
- [ ] Player-visible text in English, passed through `I18n.tr(...)` (status, log lines; option and manifest texts are
      translated automatically). Optional: a translation in `resources/lang/<language>.tsv`, one line per text:
      `English text<TAB>translation`, with `%d`/`%s` in the same places (`\t`, `\n` and `\\` as escapes). DjuRSBot
      currently supports `nl` (Dutch).

```text
# resources/lang/nl.tsv
Chopping %s	%s hakken
Inventory full	Inventory vol
Which tree to chop	Welke boom je hakt
```
- [ ] Readable code: normal names, short comments where the game does something unexpected.

## 4. Test

```sh
bash tools/check.sh <name>              # compile + scan + version checks
bash tools/check.sh --build <name>      # same, then writes out/community-<name>.jar
```

Copy the jar to `bot\scripts\` in your DjuRSBot folder; the client loads it within a few seconds. Run it on an account
you can afford to lose, long enough to see the whole cycle several times (bank trips, level-ups, a break). Watch the
log in the client for lines repeating without progress: stop at once if you see a loop.

Then set `tested-api` to your client's API version (`sdk/API-VERSION` if you run the newest release).

## 5. Version and changelog

Every pull request that changes code, options or resources of a script:

1. **raises `version` in `@ScriptManifest`** following [semantic versioning](README.md#script-version): PATCH for fixes,
   MINOR for new options or behaviour, MAJOR when options are renamed/removed or requirements change;
2. **adds a section at the top of `CHANGELOG.md`** for that version:

```markdown
## 1.5.0
- New option "Drop logs" to power-chop instead of stopping when full.
- Fixed: stopped at the willow trees in Draynor when another player was chopping.

## 1.4.3
- Fixed: kept clicking a tree that had just fallen.
```

Write for players: what changed for them, not how. The check fails when the code changed but the version did not go
up, when the version is not higher than on `main`, or when `CHANGELOG.md` has no section for it. Changes to `README.md`
only need no new version.

## 6. Open the pull request

- One pull request touches **one** script folder, and only files under `scripts/`.
- Fill in the template: what changed and why, and **where and how long you tested** (account type, location, hours).
- Source only: no jars, class files or other binaries.
- If you are not listed in `authors` of that folder, one of the listed authors has to approve the change in the pull
  request before it can be merged.
- The `check` workflow must be green. Its result is advisory for the maintainer (a pull request could change the
  workflow), but a red check is never merged.

## 7. Review

A reviewer reads the whole change, not only the diff of the last commit. We look at:

- the rules above, and anything the scan cannot see (logic that clicks in a loop, missing limits, risky walking);
- whether the README and options match what the code does;
- whether the version and changelog are right;
- whether it was really tested on the stated API version.

Possible outcomes: **merged**, **changes requested** (push more commits to the same branch; no need to open a new pull
request), or **closed** with the reason. A pull request without a reply to requested changes for 30 days may be closed;
you can reopen it later.

Review will eventually be done first by an automated reviewer, with the maintainer deciding. You will see its comments
in the pull request like any other review.

## 8. After the merge

- Merging does not ship the script. The maintainer ships merged scripts from time to time, usually together with a
  DjuRSBot release or as a separate script update, and tags the shipped commit `<folder>/v<version>`.
- Players get it through the signed updater once they have turned on community scripts.
- Bug reports from players arrive as issues with the script name in the title. Authors are expected to respond; the
  maintainer may fix urgent problems directly (and will tell you in the issue).

## 9. Keeping your script alive

- After a DjuRSBot release, run your script again and raise `tested-api`. When a release breaks your script, the
  maintainer opens an issue for its authors before players get that release, if at all possible.
- If you stop maintaining a script, say so in an issue: someone else can take over (add them to `authors`).
- A script that stays broken, or whose authors don't respond to a serious issue for 30 days, may be disabled for players
  and later removed.

## What the scan checks

`tools/ScriptScan.java` reads the compiled classes and only allows references on its allow-list (see the rules in the
README). The version that counts is the one the maintainer runs when shipping; the copy in this repository is there so
you get the same answer before you open a pull request. Pull requests that change `tools/`, `sdk/` or `.github/` are
only accepted from maintainers.

## Terms

- Contributions are licensed under the MIT license of this repository.
- The DjuRSBot maintainer may modify, disable or remove any script, at any time, for any reason (for example a bug,
  an API change, a risk for players' accounts, or no longer being maintained). A disabled script stops on players'
  clients through the signed updater.
- Merging a pull request does not mean the script will be shipped to players.
- Do not submit code you did not write or are not allowed to share.
- Be civil in issues and reviews. Harassment gets you blocked from the repository.
