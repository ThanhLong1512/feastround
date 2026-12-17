# /// script
# requires-python = ">=3.9"
# dependencies = ["pyyaml>=6"]
# ///
"""Create labels, milestones, epics and issues on GitHub from a backlog YAML file.

Dry run by default: prints what it would do and never calls GitHub.

    uv run tools/backlog/create_backlog.py backlog-s0-s4.yaml --repo ThanhLong1512/feastround
    uv run tools/backlog/create_backlog.py backlog-s0-s4.yaml --repo ThanhLong1512/feastround --apply
    uv run tools/backlog/create_backlog.py backlog-s0-s4.yaml --repo ThanhLong1512/feastround --apply --project 1

Requirements: gh authenticated (`gh auth login`); for --project also
`gh auth refresh -s project`. Issues whose title already exists are skipped,
so re-running is safe.
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
from pathlib import Path
from typing import Any, Dict, List, Optional

import yaml

HERE = Path(__file__).resolve().parent
LABELS_FILE = HERE.parent.parent / ".github" / "labels.yml"
SIZE_TO_FIELD = {"xs": "XS", "s": "S", "m": "M", "l": "L"}
LAYER_NAMES = {
    "unit": "Unit / property-based",
    "integration": "Integration (Testcontainers)",
    "contract": "Contract",
    "e2e": "E2E",
}


class Gh:
    """Thin wrapper around the gh CLI. In dry-run mode nothing is executed."""

    def __init__(self, repo: str, apply: bool) -> None:
        self.repo = repo
        self.apply = apply
        self.owner = repo.split("/")[0]

    def run(self, *args: str, stdin: Optional[str] = None, read_only: bool = False) -> str:
        if not self.apply and not read_only:
            print("  [dry-run] gh " + " ".join(_quote(a) for a in args))
            return ""
        result = subprocess.run(
            ["gh", *args], input=stdin, capture_output=True, text=True, check=False
        )
        if result.returncode != 0:
            sys.exit(f"gh {' '.join(args)}\n failed: {result.stderr.strip()}")
        return result.stdout.strip()

    def try_run(self, *args: str) -> str:
        """Like run, but returns an empty string instead of exiting on failure."""
        result = subprocess.run(["gh", *args], capture_output=True, text=True, check=False)
        return result.stdout.strip() if result.returncode == 0 else ""

    def json(self, *args: str) -> Any:
        out = self.run(*args, read_only=True)
        return json.loads(out) if out else None


def _quote(arg: str) -> str:
    return f'"{arg}"' if (" " in arg or not arg) else arg


# ───────────────────────────── rendering ─────────────────────────────

def render_issue_body(item: Dict[str, Any], numbers: Dict[str, int]) -> str:
    lines: List[str] = []
    lines.append("## Context\n")
    lines.append(str(item.get("context", "")).strip() + "\n")
    lines.append("## Acceptance criteria\n")
    for criterion in item.get("acceptance", []):
        lines.append(f"- [ ] {criterion}")
    lines.append("")
    layers = item.get("tests") or []
    if layers:
        lines.append("## Test layers\n")
        for layer in layers:
            lines.append(f"- {LAYER_NAMES.get(layer, layer)}")
        lines.append("")
    deps = item.get("depends_on") or []
    if deps:
        lines.append("## Depends on\n")
        for dep in deps:
            lines.append(f"- #{numbers[dep]}" if dep in numbers else f"- {dep}")
        lines.append("")
    if item.get("notes"):
        lines.append("## Notes\n")
        lines.append(str(item["notes"]).strip() + "\n")
    lines.append("---")
    lines.append(
        f"Plan ID: `{item['id']}` · Sprint {item['sprint']} · "
        f"Size {item['size'].upper()} · Estimate {item['estimate']} h"
    )
    return "\n".join(lines) + "\n"


def render_epic_body(epic: Dict[str, Any]) -> str:
    def bullets(key: str, checkbox: bool = False) -> str:
        prefix = "- [ ] " if checkbox else "- "
        return "\n".join(prefix + str(x) for x in epic.get(key, []))

    return (
        f"## Problem\n\n{epic['problem']}\n\n"
        f"## Goals\n\n{bullets('goals')}\n\n"
        f"## Non-goals\n\n{bullets('non_goals')}\n\n"
        f"## Exit criteria\n\n{bullets('exit', checkbox=True)}\n\n"
        f"---\nPlan ID: `{epic['id']}` · Target (forecast): {epic.get('target', '–')}\n"
        "Sub-issues are linked by tools/backlog/create_backlog.py.\n"
    )


def issue_labels(item: Dict[str, Any]) -> List[str]:
    labels = [f"type/{item['type']}", f"prio/{item['priority']}", f"size/{item['size']}"]
    labels += [f"area/{a}" for a in item.get("areas", [])]
    labels += [f"risk/{r}" for r in item.get("risk", [])]
    return labels


# ───────────────────────────── GitHub steps ─────────────────────────────

def ensure_labels(gh: Gh) -> None:
    labels = yaml.safe_load(LABELS_FILE.read_text(encoding="utf-8"))
    print(f"Labels: {len(labels)} from {LABELS_FILE.name}")
    for label in labels:
        gh.run(
            "label", "create", label["name"], "--repo", gh.repo,
            "--color", label["color"], "--description", label["description"], "--force",
        )


def ensure_milestones(gh: Gh, milestones: List[Dict[str, Any]]) -> None:
    existing = set()
    if gh.apply:
        data = gh.json("api", f"repos/{gh.repo}/milestones?state=all&per_page=100")
        existing = {m["title"] for m in data or []}
    for m in milestones:
        if m["title"] in existing:
            print(f"Milestone exists: {m['title']}")
            continue
        print(f"Milestone: {m['title']}")
        args = ["api", f"repos/{gh.repo}/milestones", "-f", f"title={m['title']}",
                "-f", f"description={m.get('description', '').strip()}"]
        if m.get("due_on"):
            args += ["-f", f"due_on={m['due_on']}T00:00:00Z"]
        gh.run(*args)


def existing_issues(gh: Gh) -> Dict[str, int]:
    if not gh.apply:
        return {}
    data = gh.json("issue", "list", "--repo", gh.repo, "--state", "all",
                   "--limit", "1000", "--json", "number,title")
    return {i["title"]: i["number"] for i in data or []}


def create_issue(gh: Gh, title: str, body: str, labels: List[str],
                 milestone: Optional[str]) -> int:
    args = ["issue", "create", "--repo", gh.repo, "--title", title, "--body-file", "-"]
    for label in labels:
        args += ["--label", label]
    if milestone:
        args += ["--milestone", milestone]
    url = gh.run(*args, stdin=body)
    return int(url.rstrip("/").split("/")[-1]) if url else 0


def link_sub_issue(gh: Gh, parent: int, child: int) -> None:
    if not gh.apply:
        print(f"  [dry-run] link #{child or '?'} as sub-issue of #{parent or '?'}")
        return
    child_id = gh.run("api", f"repos/{gh.repo}/issues/{child}", "--jq", ".id", read_only=True)
    gh.run("api", "-X", "POST", f"repos/{gh.repo}/issues/{parent}/sub_issues",
           "-F", f"sub_issue_id={child_id}")


# ───────────────────────────── Project (v2) ─────────────────────────────

ITERATION_QUERY = """
query($id: ID!) {
  node(id: $id) {
    ... on ProjectV2 {
      fields(first: 50) {
        nodes {
          ... on ProjectV2IterationField {
            id name
            configuration {
              iterations { id title }
              completedIterations { id title }
            }
          }
        }
      }
    }
  }
}
"""


ITEM_QUERY = """
query($owner: String!, $name: String!, $number: Int!) {
  repository(owner: $owner, name: $name) {
    issue(number: $number) {
      projectItems(first: 20) { nodes {
        id
        project { id }
        priority: fieldValueByName(name: "Priority") { __typename }
      } }
    }
  }
}
"""


class Project:
    def __init__(self, gh: Gh, number: int) -> None:
        self.gh = gh
        self.number = str(number)
        self.fields: Dict[str, Dict[str, Any]] = {}
        self.iterations: Dict[str, str] = {}
        self.iteration_field_id: Optional[str] = None
        self.project_id = ""
        if gh.apply:
            self._load()

    def _load(self) -> None:
        view = self.gh.json("project", "view", self.number, "--owner", self.gh.owner,
                            "--format", "json")
        self.project_id = view["id"]
        data = self.gh.json("project", "field-list", self.number, "--owner", self.gh.owner,
                            "--format", "json", "--limit", "100")
        for f in data.get("fields", []):
            self.fields[f["name"]] = f
        result = self.gh.json("api", "graphql", "-f", f"query={ITERATION_QUERY}",
                              "-f", f"id={self.project_id}")
        for node in result["data"]["node"]["fields"]["nodes"]:
            if node and "configuration" in node:
                self.iteration_field_id = node["id"]
                cfg = node["configuration"]
                for it in cfg["iterations"] + cfg["completedIterations"]:
                    self.iterations[it["title"]] = it["id"]

    def add(self, issue_number: int, values: Dict[str, Any]) -> None:
        url = f"https://github.com/{self.gh.repo}/issues/{issue_number}"
        if not self.gh.apply:
            print(f"  [dry-run] add #{issue_number or '?'} to project {self.number}: {values}")
            return
        item_id = self._item_id(issue_number)
        if not item_id:
            # The project may add new issues by itself at the same moment, so a failed
            # add is fine as long as the item is there afterwards.
            added = self.gh.try_run("project", "item-add", self.number, "--owner", self.gh.owner,
                                    "--url", url, "--format", "json")
            item_id = json.loads(added)["id"] if added else self._item_id(issue_number)
        if not item_id:
            sys.exit(f"could not add issue #{issue_number} to project {self.number}")
        # Priority goes last: needs_fields() treats it as "every field was written".
        for name in sorted(values, key=lambda n: n == "Priority"):
            self._set(item_id, name, values[name])

    def needs_fields(self, issue_number: int) -> bool:
        """True when an earlier run stopped before filling this issue's fields."""
        item = self._item(issue_number)
        return item is None or item["priority"] is None

    def _item(self, issue_number: int) -> Optional[Dict[str, Any]]:
        owner, name = self.gh.repo.split("/")
        data = self.gh.json("api", "graphql", "-f", f"query={ITEM_QUERY}", "-f", f"owner={owner}",
                            "-f", f"name={name}", "-F", f"number={issue_number}")
        nodes = data["data"]["repository"]["issue"]["projectItems"]["nodes"]
        return next((n for n in nodes if n["project"]["id"] == self.project_id), None)

    def _item_id(self, issue_number: int) -> Optional[str]:
        item = self._item(issue_number)
        return item["id"] if item else None

    def _set(self, item_id: str, name: str, value: Any) -> None:
        base = ["project", "item-edit", "--id", item_id, "--project-id", self.project_id]
        if name == "Iteration":
            it = self.iterations.get(str(value))
            if not (self.iteration_field_id and it):
                print(f"  ! iteration '{value}' not found — set it by hand")
                return
            self.gh.run(*base, "--field-id", self.iteration_field_id, "--iteration-id", it)
            return
        field = self.fields.get(name)
        if not field:
            print(f"  ! project field '{name}' not found — skipped")
            return
        if field.get("type") == "ProjectV2SingleSelectField":
            option = next((o for o in field.get("options", []) if o["name"] == str(value)), None)
            if not option:
                print(f"  ! option '{value}' missing in field '{name}' — skipped")
                return
            self.gh.run(*base, "--field-id", field["id"], "--single-select-option-id", option["id"])
        elif name.startswith("Estimate") or name.startswith("Actual"):
            self.gh.run(*base, "--field-id", field["id"], "--number", str(value))
        elif name == "Target date":
            self.gh.run(*base, "--field-id", field["id"], "--date", str(value))
        else:
            self.gh.run(*base, "--field-id", field["id"], "--text", str(value))


# ───────────────────────────── main ─────────────────────────────

def validate(backlog: Dict[str, Any]) -> None:
    ids = {e["id"] for e in backlog["epics"]} | {i["id"] for i in backlog["issues"]}
    seen = set()
    errors = []
    for item in backlog["issues"]:
        if item["epic"] not in ids:
            errors.append(f"{item['id']}: unknown epic {item['epic']}")
        for dep in item.get("depends_on", []):
            if dep not in ids:
                errors.append(f"{item['id']}: unknown dependency {dep}")
            elif dep not in seen:
                errors.append(f"{item['id']}: depends on {dep}, which appears later in the file")
        if item["size"] not in SIZE_TO_FIELD:
            errors.append(f"{item['id']}: invalid size {item['size']}")
        if len(item["title"]) > 90:
            errors.append(f"{item['id']}: title longer than 90 characters")
        seen.add(item["id"])
    if errors:
        sys.exit("Backlog file is invalid:\n  " + "\n  ".join(errors))


def epic_fields(epic: Dict[str, Any], defaults: Dict[str, Any]) -> Dict[str, Any]:
    return {
        "Status": defaults.get("status", "Backlog"),
        "Phase": defaults.get("phase", "P1-MVP"),
        "Priority": "P1",
        "Target date": epic.get("target", ""),
    }


def issue_fields(item: Dict[str, Any], defaults: Dict[str, Any]) -> Dict[str, Any]:
    fields = {
        "Status": defaults.get("status", "Backlog"),
        "Priority": item["priority"].upper(),
        "Size": SIZE_TO_FIELD[item["size"]],
        "Estimate (h)": item["estimate"],
        "Iteration": f"Sprint {item['sprint']}",
        "Phase": defaults.get("phase", "P1-MVP"),
    }
    if item.get("areas"):
        fields["Area"] = item["areas"][0]
    return fields


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("backlog", help="backlog YAML file (relative to this folder or absolute)")
    parser.add_argument("--repo", required=True, help="owner/name, e.g. ThanhLong1512/feastround")
    parser.add_argument("--apply", action="store_true", help="actually call GitHub")
    parser.add_argument("--project", type=int, help="user Project number to add issues to")
    parser.add_argument("--skip-labels", action="store_true")
    args = parser.parse_args()

    path = Path(args.backlog)
    if not path.is_absolute() and not path.exists():
        path = HERE / path
    backlog = yaml.safe_load(path.read_text(encoding="utf-8"))
    validate(backlog)

    gh = Gh(args.repo, args.apply)
    print(("APPLY" if args.apply else "DRY RUN") + f" → {args.repo}\n")

    if not args.skip_labels:
        ensure_labels(gh)
    ensure_milestones(gh, backlog.get("milestones", []))

    project = Project(gh, args.project) if args.project else None
    defaults = backlog.get("project_defaults", {})
    milestone = defaults.get("milestone")
    have = existing_issues(gh)
    numbers: Dict[str, int] = {}
    created = 0

    print("\nEpics:")
    for epic in backlog["epics"]:
        title = epic["title"]
        if title in have:
            numbers[epic["id"]] = have[title]
            print(f"  exists #{have[title]}: {title}")
            if project and project.needs_fields(have[title]):
                project.add(have[title], epic_fields(epic, defaults))
            continue
        print(f"  create: {title}")
        numbers[epic["id"]] = create_issue(gh, title, render_epic_body(epic),
                                           ["type/epic", "prio/p1"], milestone)
        created += 1
        if project:
            project.add(numbers[epic["id"]], epic_fields(epic, defaults))

    print("\nIssues:")
    for item in backlog["issues"]:
        title = item["title"]
        if title in have:
            numbers[item["id"]] = have[title]
            print(f"  exists #{have[title]}: {title}")
            if project and project.needs_fields(have[title]):
                project.add(have[title], issue_fields(item, defaults))
            continue
        print(f"  create [{item['id']}] {title}  ({item['estimate']} h, sprint {item['sprint']})")
        number = create_issue(gh, title, render_issue_body(item, numbers),
                              issue_labels(item), milestone)
        numbers[item["id"]] = number
        created += 1
        link_sub_issue(gh, numbers[item["epic"]], number)
        if project:
            project.add(number, issue_fields(item, defaults))

    total = sum(i["estimate"] for i in backlog["issues"])
    by_sprint: Dict[int, int] = {}
    for i in backlog["issues"]:
        by_sprint[i["sprint"]] = by_sprint.get(i["sprint"], 0) + i["estimate"]
    print(f"\n{created} new item(s). Estimated hours: {total} "
          + "(" + ", ".join(f"S{k}: {v}" for k, v in sorted(by_sprint.items())) + ")")


if __name__ == "__main__":
    main()
