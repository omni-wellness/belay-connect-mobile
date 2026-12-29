"""Data-only device steps for an immutable Belay workflow skill or a local Hermes profile."""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re

# Only these selectors are interpreted on the tablet. An ID is not a position.
FIELDS = {
    "visible": {"target"}, "tap": {"target"}, "fill": {"target", "input"},
    "select": {"target", "input"}, "expect": {"target", "input"},
    "keys": {"target", "input", "map"}, "block": {"if"},
    "dismiss": {"if", "target"}, "commit": {"target"}, "inspect": set(),
    "match": {"after", "target", "input", "choices"},
}
NAME = re.compile(r"[a-z][a-z0-9_]{0,47}")
HASH = re.compile(r"[0-9a-f]{64}")
TARGET = re.compile(r"(?:id:[A-Za-z_][A-Za-z0-9_]{0,70}|text:[^\x00-\x1f]{1,80})")


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def _unique(items):
    out = dict(items)
    require(len(out) == len(items), "duplicate field")
    return out


def validate(body):
    """Canonicalize before hashing. Never interpolate a value into a selector, key or action."""
    plan = json.loads(body, object_pairs_hook=_unique)
    require(set(plan) == {"title", "package", "inputs", "steps"}, "workflow fields")
    require(re.fullmatch(r"[a-z][a-z0-9_.]{2,119}", plan["package"]), "application")
    require(0 < len(plan["title"]) <= 70 and plan["title"].isprintable(), "title")
    inputs, steps = plan["inputs"], plan["steps"]
    require(isinstance(inputs, dict) and all(NAME.fullmatch(k) and v in {"phone", "text"}
                                           for k, v in inputs.items()), "input type")
    require(isinstance(steps, list) and len(steps) <= 48, "steps")
    used, checks, written = set(), set(), set()
    for i, step in enumerate(steps):
        op = step["op"]
        fields = FIELDS.get(op, set())
        if op == "commit" and "readback" in step:
            fields = fields | {"readback", "input"}
        require(op in FIELDS and set(step) == fields | {"op"}, "step fields")
        if op in {"inspect", "match", "commit"}:
            require(i == len(steps) - 1, "terminal step")
        for key in ("target", "after", "if", "readback"):
            if key in step:
                require(TARGET.fullmatch(step[key]), "selector")
        if "input" in step:
            name = step["input"]
            require(name in inputs, "undeclared input")
            used.add(name)
            if op == "expect":
                checks.add(name)
            if op in {"fill", "keys"}:
                written.add(name)
        if op == "keys":
            keys = step["map"]
            require(keys and all(len(k) == 1 and re.fullmatch(r"(id|hold):[A-Za-z_][A-Za-z0-9_]{0,70}", v)
                                 for k, v in keys.items()), "key map")
        if op == "match":
            choices = step["choices"]
            require(checks and step["after"] != step["target"] and step["input"] not in checks, "reply anchor")
            require(1 <= len(choices) <= 12 and all(k.strip() and NAME.fullmatch(v)
                                                   for k, v in choices.items()), "choices")
        if op == "commit":
            require(checks and written <= checks, "check all inputs before submitting")
            if "readback" in step:
                require(step["input"] in written and checks - {step["input"]}, "check the destination")
                require(step["readback"].startswith("id:") and all(
                    step["readback"] != s.get("target") for s in steps), "independent readback")
        if op in {"dismiss", "block"}:
            require(i + 1 < len(steps) and "target" in steps[i+1], "missing next target")
    require(used == inputs.keys(), "unused input")
    canonical = json.dumps(plan, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
    require(len(canonical.encode()) <= 16000, "oversize")
    return canonical


def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()


def save(folder: Path, body: str) -> str:
    canonical = validate(body)
    version = digest(canonical)
    folder.mkdir(mode=0o700, parents=True, exist_ok=True)
    path = folder / (version + ".json")
    try:
        fd = os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    except FileExistsError:
        require(path.read_text() == canonical, "corrupt version")
    else:
        with os.fdopen(fd, "w") as f:
            f.write(canonical)
    return version


def load(folder: Path, version: str):
    require(HASH.fullmatch(version), "invalid version")
    body = (folder / (version + ".json")).read_text()
    require(digest(body) == version and validate(body) == body, "changed version")
    return json.loads(body)


def from_skill(folder: Path, skill, *, key, revision, sha256):
    """The owner-scoped WorkflowSkill comes from Belay, never a model-provided history."""
    require((skill.key, skill.revision, skill.sha256) == (key, revision, sha256)
            and digest(skill.body) == sha256, "stale workflow skill")
    return save(folder, skill.body)


def author_tool(folder):
    """Expose saving only in an authoring turn. A saved workflow grants no authority to run."""
    def store(args, **_):
        try:
            require(set(args) == {"body"}, "body")
            return json.dumps({"version": save(folder, args["body"])})
        except (ValueError, TypeError, KeyError, AttributeError, OSError):
            return '{"error":"Invalid workflow. Check step fields, inputs and final checks."}'
    return dict(name="tablet_save", toolset="belay_mobile", handler=store, schema={
        "name": "tablet_save", "description": "Check and save a reusable tablet workflow. Use the tablet-author skill. "
        "Only selectors and parameter names belong here. Returns a pinned version. This never runs a task.",
        "parameters": {"type": "object", "properties": {"body": {"type": "string"}},
                       "required": ["body"], "additionalProperties": False}})


def register_author(registry, folder, *, scope):
    require(scope, "scope")
    registry.register(scope=scope, **author_tool(folder))
