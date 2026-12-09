# DjuRSBot community scripts

Scripts for [DjuRSBot](https://djurs-docs.rslauncher.workers.dev/en/), written by players, shared with everyone.

Each script lives in its own folder under `scripts/`. Its authors keep maintaining it here through pull requests. Once a
script is reviewed and merged, the maintainer can ship it to players through the DjuRSBot updater (signed, like the
official scripts). Players choose whether they want community scripts at all.

- **Want to write a script?** Read [CONTRIBUTING.md](CONTRIBUTING.md): how to start, the rules, how to version, and
  what happens to your pull request.
- **Found a bug in a community script?** [Open an issue](../../issues/new) with the script name and the version shown in
  the client (for example `Example woodcutter 1.2.0`), what you expected and what happened.
- **Need something the API doesn't have?** Open an issue with the label `api-request`.

## How it works

1. **You write a script** against the public API: `sdk/djurs-api-stub.jar` (compile against it) and the docs at
   https://djurs-docs.rslauncher.workers.dev/en/. Start by copying `scripts/example-woodcutter`.
2. **You test it in your own client** (see [Test in the client](#test-in-the-client)).
3. **You open a pull request** with source code only (no jars). The `check` workflow compiles it, runs a bytecode scan
   (`tools/ScriptScan.java`) that enforces the [rules](#rules-enforced-by-the-scan), checks the version and changelog,
   and computes which API version the script needs.
4. **A maintainer reviews and merges.** Merging does not ship anything by itself.
5. **The maintainer ships it**: builds the jar from the merged commit on their own machine, runs the scan again with
   their own copy of the scanner, and publishes it through the signed DjuRSBot updater. The shipped commit gets a tag
   `<folder>/v<version>` and a GitHub release with that version's changelog. Players never receive a jar built by
   GitHub or by the author.

## For players

- Community scripts are **off by default**. Turn them on in the launcher settings; they appear under their own heading
  in the sidebar, with the version and the authors. (This setting arrives with the next DjuRSBot update.)
- They are reviewed and scanned, but they are not written by the DjuRSBot maintainer. Use them at your own risk, like
  any bot script.
- A script can be **disabled remotely** (for example after a bug or an API change). It then stops in your client and
  shows the reason; it comes back when a fixed version is shipped.
- A jar you put in `bot\scripts\` yourself is **not** scanned or reviewed by anyone. Only run jars you built from
  source you trust.

## Versions

Three version numbers play a role. Only the first one is yours to set.

| What | Where | Who sets it |
|---|---|---|
| **Script version** (`1.4.2`) | `version` in `@ScriptManifest`, plus an entry in the script's `CHANGELOG.md` | you, in every pull request that changes the script |
| **API version** (`144`) | `sdk/API-VERSION`; your script's minimum API is computed by the check | DjuRSBot releases |
| **Shipped version** | tag `<folder>/v<version>` + a GitHub release in this repository, and the updater manifest | the maintainer, when shipping |

### Script version

- Use `MAJOR.MINOR.PATCH` ([semantic versioning](https://semver.org)), starting at `1.0.0` (or `0.x.y` while the script
  is not ready for everyday use).
  - **PATCH** (`1.4.2` → `1.4.3`): bug fixes, no change for the player.
  - **MINOR** (`1.4.3` → `1.5.0`): new options, new locations or methods, behaviour players will notice. Existing
    settings keep working.
  - **MAJOR** (`1.5.0` → `2.0.0`): options renamed or removed (players have to set them again), different requirements
    (items, quests, members), or a different activity.
- **Every pull request that changes a script raises its version** and adds a section for that version at the top of
  `scripts/<name>/CHANGELOG.md`. The check refuses a pull request that changes code without a higher version or without
  a changelog entry. Fixing a typo in the README only needs no version change.
- The version in `@ScriptManifest` is the only place it lives: the client shows it, bug reports quote it and the
  shipped tag uses it.
- A merged version is not necessarily shipped. Several merged versions may go out together as the newest one.
- **History per script**: every script has its own folder, so `git log scripts/<name>` and the GitHub history of that
  folder show every change. Each shipped version has a tag and a release; compare two shipped versions with
  `../../compare/<name>/v1.0.0...<name>/v1.1.0`, or see the code exactly as shipped by browsing the tag.

### API version

Every DjuRSBot release contains one version of the API. Each public class and method has the API version in which it
appeared; versions only go up.

| File | What it is |
|---|---|
| `sdk/RELEASE` | DjuRSBot release the stub comes from (e.g. `0.6.1`) |
| `sdk/API-VERSION` | API version of that release (e.g. `144`) |
| `sdk/djurs-api-stub.jar` | the public API of that release, for compiling (no implementation details) |
| `sdk/api-history.txt` | for every class/member the API version it appeared in |

- **Your script's minimum API** is the highest version of everything it uses. `tools/check.sh` prints it
  (`needs API N or newer`) and puts it in the jar (`Djurs-Min-Api`). A client with an older API skips the jar and logs
  `jar ... skipped: it requires API version N, this client has M`.
- **The docs can be ahead of the release**: they are published when the API changes, before players get it. If the
  docs show a method the stub doesn't have, it isn't released yet; wait for the next release.
- **`tested-api` in `script.properties`** is the API version you last actually ran your script on (`0` = not run yet).
  The check warns when a newer release is out, so players and reviewers can see how fresh your testing is.

### When the API changes

- Before every DjuRSBot release, the maintainer checks all shipped scripts against the new API: does the jar players
  already have still link (every class and method it uses still exists with the same signature), and does the source
  still compile. A break is fixed in the API or reported to you before players get the release.
- After the release, `sdk/` is updated here and the workflow re-checks every script on `main`.
- The API aims to never remove or change existing methods; when behaviour changes, the release notes say so. Run your
  script again on the new release and raise `tested-api` (no script version change needed if nothing else changed).
- A script that stays broken may be disabled for players until it is fixed (see [CONTRIBUTING.md](CONTRIBUTING.md#terms)).

## Test in the client

```sh
bash tools/check.sh --build <name>      # checks, then writes out/community-<name>.jar
```
Copy the jar to `bot\scripts\` in your DjuRSBot folder (next to `DjursLauncher.exe`). The client picks it up within a
few seconds and lists it under **Scripts** in the sidebar; copy it again after a change and it reloads. Your client's
API version is in `sdk/API-VERSION` if you run the newest release (the launcher updates itself).

## Rules (enforced by the scan)

Community scripts can only use:
- the public DjuRSBot API (`djurs.*`), except `djurs.internal` and a few members that would escape these rules;
- a safe part of the JDK: `java.lang` (without reflection, processes, class loaders, `System.getenv/exit/...`),
  `java.util` (without prefs, logging, ServiceLoader, jar), `java.time`, `java.text`, `java.math`, in-memory `java.io`
  streams, and `java.awt` geometry/colors.

Not allowed: files (`java.io.File`, `java.nio.file`), network (`java.net`), reflection and method handles, native code,
`java.awt.Robot`, your own class loaders, third-party libraries, and resources other than
`tsv/txt/properties/json/png/md/csv`. Need to store something? Use `djurs.api.AccountStore` (per account, with keys of its own per script). Need something
the API doesn't have? Open an issue.

### External data (API 148, DjuRSBot 0.6.3)

No `java.net`, but a script can fetch approved JSON data through the DjuRSBot server with `djurs.api.WebData`:

```java
@ScriptManifest(name = "My script", version = "1.0.0", sources = {"wiki-prices"})
public class MyScript extends Script {
    public int loop() {
        WebData.get("wiki-prices", "/latest?id=1973").ifPresent(json ->
            Log.info("high: " + json.get("data").get("1973").get("high").asLong(-1)));
        return 60_000;
    }
}
```

- A community script only gets the sources it lists in `@ScriptManifest(sources = {...})`; the reviewer checks that list.
- The server only fetches what is on its approved list (each source, path and parameter): see
  `https://update.rslauncher.workers.dev/data-sources`. Right now: `wiki-prices` (OSRS Wiki real-time prices:
  `/latest`, `/latest?id=<item>`, `/mapping`, `/5m`, `/1h`, `/24h`) and `wiki-mmg` (the money making guides bucket query).
  Need another URL? Open an issue.
- `WebData.get` blocks (default 10 s) and returns `Optional<Json>`; when it is empty, `WebData.lastError()` says why.
  At most 30 requests per minute per script, one at a time; responses are cached for the time the server allows.
  Don't call it from a `@Subscribe` method.

The scan is only the first line. The client also refuses `djurs.internal` to community scripts at runtime, and every
pull request is read by a reviewer. See [CONTRIBUTING.md](CONTRIBUTING.md) for the full checklist, including the
bot-protection rules.

## Run the checks locally

```sh
bash tools/check.sh                 # all scripts
bash tools/check.sh example-woodcutter
```
Requires JDK 21 (`javac`, `java`, `jar` on PATH, or `JAVA_HOME`). Works on Linux, macOS and Git Bash on Windows.

## License

MIT, see [LICENSE](LICENSE). By contributing you agree to the terms in [CONTRIBUTING.md](CONTRIBUTING.md#terms),
including that the DjuRSBot maintainer may modify, disable or remove any script at any time.
