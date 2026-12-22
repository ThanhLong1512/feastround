# Repository rulesets

These files are the source of truth for the rulesets on GitHub. Change a file here
through a pull request, then apply it by hand (rulesets are repository settings, not
workflow files, so nothing applies them automatically).

| File | Protects | Rules |
| --- | --- | --- |
| `main.json` | the default branch | no deletion or force push, linear history, signed commits, squash-only pull requests with resolved conversations, required checks |
| `release-tags.json` | tags `v*` | a release tag can be created but never moved or deleted |

## Apply

Find the ruleset id, then replace the ruleset with the file:

```sh
gh api repos/ThanhLong1512/feastround/rulesets --jq '.[] | "\(.id) \(.name)"'
gh api --method PUT repos/ThanhLong1512/feastround/rulesets/<id> --input .github/rulesets/<name>.json
```

For a new ruleset use `--method POST repos/ThanhLong1512/feastround/rulesets` instead.
Afterwards, check that the live ruleset still matches the file:

```sh
gh api repos/ThanhLong1512/feastround/rulesets/<id> --jq '{name, target, enforcement, conditions, rules, bypass_actors}'
```
