"""Belay Connect Mobile. The local host owns USB and task identity. The model owns neither."""
from __future__ import annotations

import argparse
from . import workflows
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import stat
import subprocess
import sys
import time
from dataclasses import asdict, dataclass, field

PACKAGE = "org.omniwellness.belay.connect.mobile"
DEFAULT = Path.home() / ".config/belay-connect-mobile/link.json"
RESULTS = {
    "pairing": "Confirm the connection on the tablet.",
    "linked": "Tablet connected.",
    "ready": "Tablet ready.",
    "away": "Open Belay Connect Mobile on the unlocked tablet.",
    "busy": "Finish the previous tablet request first.",
    "refused": "The tablet declined this request. Check the connection and request.",
    "unsupported": "Enable Belay Connect Mobile in Accessibility.",
    "unavailable": "No single supported app is available.",
    "changed": "The app changed. The request was stopped.",
    "conflict": "The request changed. No new action was taken.",
    "missing": "No receipt found on this tablet. Check the app before retrying.",
    "review": "Review this request on the tablet.",
    "working": "Tablet task in progress.",
    "stopped": "Stopped before opening the app.",
    "expired": "The review expired. Nothing was launched.",
    "interrupted": "Stopped during preparation. Check the app for partial input.",
    "opened": "The requested app is in front.",
    "verified": "The requested values were verified on screen.",
    "inspected": "Control inventory ready.",
    "attention": "The app needs attention before the workflow can continue.",
    "ambiguous": "Review the conversation. A unique reply could not be established.",
    "waiting": "No matching reply is visible yet.",
    "reported_done": "Staff reported completion.",
    "not_done": "Staff reported the action did not go through.",
    "follow_up": "Staff requested follow-up.",
    "submission_seen": "The app shows the new item. Delivery is unconfirmed.",
    "submitted": "The button was pressed. Verify the outcome in the app.",
    "blocked": "The expected controls were unavailable. Check the tablet for partial input.",
    "occupied": "Existing input was left untouched.",
    "unknown": "Outcome unknown. Check the app before any retry.",
}
PENDING = {"review", "working"}
SCHEMA = {
    "name": "delegate_tablet",
    "description": "Hand the assigned request to the clinic tablet once. Report only its outcome. "
                   "Never infer contact or delivery from a button press. Check uncertain outcomes with staff.",
    "parameters": {"type": "object", "properties": {}, "additionalProperties": False, "required": []},
}


def usb_serial() -> str:
    serial = subprocess.check_output(["adb", "-d", "get-serialno"], stderr=subprocess.DEVNULL,
                                     text=True, timeout=6).strip()
    if not re.fullmatch(r"[a-zA-Z0-9._-]{3,100}", serial) or serial == "unknown":
        raise ValueError("USB device required")
    return serial


@dataclass(frozen=True)
class Link:
    practice: str
    serial: str = field(repr=False)
    key: str = field(repr=False)

    @classmethod
    def load(cls, path: Path):
        if path.is_symlink() or stat.S_IMODE(path.stat().st_mode) & 0o077 or path.stat().st_uid != os.getuid():
            raise ValueError("Protect the tablet link")
        return cls(**json.loads(path.read_text()))

    @classmethod
    def create(cls, path: Path, practice: str):
        if not re.fullmatch(r"[a-zA-Z0-9_-]{1,48}", practice):
            raise ValueError("Use a short clinic identifier")
        link = cls(practice, usb_serial(), secrets.token_hex(32))
        path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
        with os.fdopen(os.open(path, os.O_CREAT | os.O_WRONLY | os.O_EXCL, 0o600), "w") as fp:
            json.dump(asdict(link), fp)
        return link

    def exchange(self, op: str, **data) -> str:
        # Only random correlation values in process arguments. Requests go through stdin.
        if usb_serial() != self.serial:
            return "refused"
        uri = f"content://{PACKAGE}.jobs/{secrets.token_hex(16)}"
        command = ["adb", "-s", self.serial, "shell", "-T", "content"]
        payload = json.dumps(dict(data, op=op, practice=self.practice, key=self.key),
                             ensure_ascii=False, separators=(",", ":")).encode()
        if len(payload) > 32768:
            return "refused"
        params = dict(capture_output=True, timeout=8, check=True)
        result = subprocess.run(command + ["write", "--uri", uri], input=payload, **params)
        if result.stderr or result.stdout:
            return "unknown"
        response = subprocess.run(command + ["read", "--uri", uri], input=b"", **params)
        state = response.stdout.decode().strip()
        if op == "controls" and not response.stderr and state.startswith("["):
            fields = json.loads(state)
            if isinstance(fields, list) and len(fields) <= 120 and all(
                    re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]{0,70}:(field|button|view)", field) for field in fields):
                return state
        if re.fullmatch("option_([0-9]|10|11)", state) and not response.stderr:
            return state
        return state if not response.stderr and state in RESULTS else "unknown"


@dataclass(frozen=True)
class Assignment:
    """Construct from an authorized request, never from tool arguments."""
    practice: str
    request_id: str
    version: str
    values: dict = field(default_factory=dict, repr=False)

    @property
    def identity(self):
        if not self.request_id or not self.practice:
            raise ValueError("Missing assigned identity")
        return hashlib.sha256(json.dumps([self.practice, self.request_id]).encode()).hexdigest()


class MobileTools:
    def __init__(self, link: Link, assignment: Assignment, folder: Path):
        if assignment.practice != link.practice:
            raise ValueError("Wrong practice")
        self.link, self.job = link, assignment
        self.plan = workflows.load(folder, assignment.version)
        self.values = assignment.values.copy()
        workflows.require(self.values.keys() == self.plan["inputs"].keys(), "assignment fields")
        for key, value in self.values.items():
            workflows.require(isinstance(value, str) and value.isprintable() and value.strip() and len(value) <= 500,
                              "invalid input")
            if self.plan["inputs"][key] == "phone":
                workflows.require(re.fullmatch(r"\+[1-9][0-9]{7,14}", value), "invalid phone")

    def summary(self, state):
        if state.startswith("option_"):
            step = self.plan["steps"][-1]
            labels = list(step.get("choices", {}).values())
            index = int(state[7:])
            if index < len(labels):
                return "Matched reply • " + labels[index].replace("_", " ")
        return RESULTS.get(state, RESULTS["unknown"])

    def act(self, operation="submit") -> str:
        if operation not in ("submit", "status", "stop"):
            return "refused"
        data = {"id": self.job.identity, "version": self.job.version}
        if workflows.digest(json.dumps(self.plan, ensure_ascii=False, separators=(",", ":"), sort_keys=True)) != self.job.version:
            return "conflict"
        data.update(plan=self.plan, values=dict(sorted(self.values.items())))
        try:
            return self.link.exchange(operation, **data)
        except (OSError, subprocess.SubprocessError, ValueError):
            return "unknown"  # Reconcile with status. Never re-issue a lost submission.

    def conclude(self, *, timeout=75, cancelled=lambda: False):
        end = time.monotonic() + timeout
        state = self.act("stop" if cancelled() else "submit")
        while state in PENDING and time.monotonic() < end:
            time.sleep(0.6)
            state = self.act("stop" if cancelled() else "status")
        return state

    def call(self, args, **_):
        state = "refused" if args != {} else self.conclude()
        return self.summary(state)

    def register(self, registry, *, scope: str):
        if not scope:
            raise ValueError("Request scope required")
        registry.register(name=SCHEMA["name"], schema=SCHEMA, toolset="belay_mobile",
                          handler=self.call, scope=scope)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--link", default=DEFAULT, type=Path)
    cli.add_argument("operation", choices=["save", "pair", "check", "submit", "run", "stop", "status", "controls"])
    cli.add_argument("--practice")
    args = cli.parse_args()
    folder = args.link.parent / "workflows"
    if args.operation == "save":
        print(workflows.save(folder, sys.stdin.read()))
        return 0
    if args.operation == "pair" and not args.link.exists():
        link = Link.create(args.link, args.practice or "")
    else:
        link = Link.load(args.link)
    if args.practice and link.practice != args.practice:
        raise ValueError("Clinic mismatch")
    if args.operation in {"pair", "check"}:
        state = link.exchange(args.operation)
    else:
        task = MobileTools(link, Assignment(**json.load(sys.stdin)), folder)
        state = task.conclude() if args.operation == "run" else task.act(args.operation)
    if args.operation == "controls" and state.startswith("["):
        print(state)
        return 0
    summary = RESULTS[state] if args.operation in {"pair", "check"} else task.summary(state)
    print(json.dumps({"state": state, "summary": summary}))
    return int(state in {"unknown", "missing", "refused", "conflict", "unavailable", "unsupported", "blocked"})


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, subprocess.SubprocessError, ValueError, TypeError):
        sys.exit("Check the USB device, private link file and assigned request. Verify any pending outcome on the tablet.")
