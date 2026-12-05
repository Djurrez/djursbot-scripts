# DjuRSBot community scripts

Scripts for [DjuRSBot](https://djurs-docs.rslauncher.workers.dev/en/), written by players, shared with everyone.

Each script lives in its own folder under `scripts/`. You keep maintaining your own script here through pull requests;
once a script is reviewed and merged, it can be shipped to players through the DjuRSBot updater (signed, like the
official scripts). Players choose whether they want community scripts at all.

## How it works

1. **You write a script** against the public API (`sdk/djurs-api-stub.jar`, docs at
   https://djurs-docs.rslauncher.workers.dev/en/).
2. **You open a pull request** with source code only (no jars). The `check` workflow compiles it and runs a bytecode
   scan (`tools/ScriptScan.java`) that enforces the rules below.
3. **A maintainer reviews and merges.** Merging does not ship anything by itself.
4. **The maintainer builds the release** from the merged commit and publishes it through the signed DjuRSBot updater.
   Players never receive a jar built by GitHub.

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
Requires JDK 21 (`javac`, `java` on PATH). Works on Linux, macOS and Git Bash on Windows.

## License

MIT, see [LICENSE](LICENSE). By contributing you agree to the terms in [CONTRIBUTING.md](CONTRIBUTING.md), including that
the DjuRSBot maintainer may modify, disable or remove any script at any time.
