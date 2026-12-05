# Contributing a script

## Folder layout

```
scripts/<name>/                 lowercase letters, digits and dashes, e.g. scripts/oak-chopper
scripts/<name>/script.properties
scripts/<name>/README.md        what it does, requirements, known limits
scripts/<name>/src/community/<package>/...   <package> = <name> without dashes, e.g. community/oakchopper
scripts/<name>/resources/       optional: tsv/txt/properties/json/png/md/csv only
```

`script.properties`:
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

A pull request touches **one** script folder. If you are not listed in `authors` of that folder, one of the listed
authors has to approve the change in the pull request before it can be merged.

## Checklist

- [ ] `bash tools/check.sh <name>` passes (compile + scan).
- [ ] You ran it in your own client (`bash tools/check.sh --build <name>`, see the README) and set `tested-api` to that
      client's API version. Say in the pull request how long and where you ran it.
- [ ] **Every repeatable action is bounded.** The server punishes repeated pointless clicking. Count failed attempts per
      target and stop, wait or log out after a few (see the example script). Never retry forever.
- [ ] **Look at the result of every action** (`Wait.sleepUntil(...)` returns true/false) instead of assuming it worked.
- [ ] Use the API for input (`interact(...)`, `Inventory`, `Bank`, `Walker`): it goes through the built-in click guard
      and human-like mouse. There is no other way to send input.
- [ ] Long walks go through `djurs.walker.Walker`.
- [ ] No own threads. If you really need one, wrap it with `ScriptContext.wrap(...)` so stop/pause still work
      (the scan warns about threads).
- [ ] Store data with `djurs.api.AccountStore`, not files.
- [ ] No xp in skills the script does not mention in `xp=`.
- [ ] Options use `@Option` with `tab`/`section` so the settings window stays tidy.

## What the scan checks

`tools/ScriptScan.java` reads the compiled classes and only allows references on its allow-list (see the rules in the
README). The version that counts is the one the maintainer runs when building a release; the copy in this repository is
there so you get the same answer before you open a pull request. Pull requests that change `tools/`, `sdk/` or
`.github/` are only accepted from maintainers.

## API versions

See [API versions](README.md#api-versions) in the README: what the files in `sdk/` are, how the minimum API of your
script is computed, and what happens when the API changes. In short: compile against the stub, keep `tested-api`
honest, and run your script again after a release that changes something it uses. When a release breaks a script, the
maintainer opens an issue for its authors; a script that stays broken may be disabled.

## Terms

- Contributions are licensed under the MIT license of this repository.
- The DjuRSBot maintainer may modify, disable or remove any script, at any time, for any reason (for example a bug,
  an API change, a risk for players' accounts, or no longer being maintained). A disabled script stops on players'
  clients through the signed updater.
- Merging a pull request does not mean the script will be shipped to players.
- Do not submit code you did not write or are not allowed to share.
