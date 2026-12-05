# DjuRSBot community scripts

Scripts for [DjuRSBot](https://djurs-docs.rslauncher.workers.dev/en/), written by players, shared with everyone.

Each script lives in its own folder under `scripts/`. You keep maintaining your own script here through pull requests;
once a script is reviewed and merged, it can be shipped to players through the DjuRSBot updater (signed, like the
official scripts). Players choose whether they want community scripts at all.

## How it works

1. **You write a script** against the public API: `sdk/djurs-api-stub.jar` (compile against it) and the docs at
   https://djurs-docs.rslauncher.workers.dev/en/. Start by copying `scripts/example-woodcutter`.
2. **You test it in your own client** (see [Test in the client](#test-in-the-client)).
3. **You open a pull request** with source code only (no jars). The `check` workflow compiles it, runs a bytecode scan
   (`tools/ScriptScan.java`) that enforces the rules below, and computes which API version it needs.
4. **A maintainer reviews and merges.** Merging does not ship anything by itself.
5. **The maintainer builds the release** from the merged commit and publishes it through the signed DjuRSBot updater.
   Players never receive a jar built by GitHub.

## API versions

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

- Before every DjuRSBot release, the maintainer checks all merged scripts against the new API: does the jar players
  already have still link (every class and method it uses still exists with the same signature), and does the source
  still compile. A break is fixed in the API or reported to you before players get the release.
- After the release, `sdk/` is updated here and the workflow re-checks every script on `main`.
- The API aims to never remove or change existing methods; when behaviour changes, the release notes say so. Run your
  script again on the new release and raise `tested-api`.
- A script that stays broken may be disabled for players until it is fixed (see CONTRIBUTING.md, Terms).

## Test in the client

```sh
bash tools/check.sh --build <name>      # checks, then writes out/community-<name>.jar
```
Copy the jar to `bot\scripts\` in your DjuRSBot folder (next to `DjursLauncher.exe`). The client picks it up within a
few seconds and lists it under **Scripts** in the sidebar; copy it again after a change and it reloads. Your client's
API version is in `sdk/API-VERSION` if you run the newest release (the launcher updates itself).

A jar you put in `bot\scripts\` yourself is not scanned or reviewed by anyone: only run jars you built from source you
trust.

## Rules (enforced by the scan)

Community scripts can only use:
- the public DjuRSBot API (`djurs.*`), except `djurs.internal` and a few members that would escape these rules;
- a safe part of the JDK: `java.lang` (without reflection, processes, class loaders, `System.getenv/exit/...`),
  `java.util` (without prefs, logging, ServiceLoader, jar), `java.time`, `java.text`, `java.math`, in-memory `java.io`
  streams, and `java.awt` geometry/colors.

Not allowed: files (`java.io.File`, `java.nio.file`), network (`java.net`), reflection and method handles, native code,
`java.awt.Robot`, your own class loaders, and resources other than `tsv/txt/properties/json/png/md/csv`.
Need to store something? Use `djurs.api.AccountStore` (per account). Need something the API doesn't have? Open an issue.

See [CONTRIBUTING.md](CONTRIBUTING.md) for the full checklist, including bot-protection rules.

## Run the checks locally

```sh
bash tools/check.sh                 # all scripts
bash tools/check.sh example-woodcutter
```
Requires JDK 21 (`javac`, `java`, `jar` on PATH, or `JAVA_HOME`). Works on Linux, macOS and Git Bash on Windows.

## License

MIT, see [LICENSE](LICENSE). By contributing you agree to the terms in [CONTRIBUTING.md](CONTRIBUTING.md), including that
the DjuRSBot maintainer may modify, disable or remove any script at any time.
