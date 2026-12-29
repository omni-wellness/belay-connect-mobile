"""Two-sided physical test. Run from repo root with the pinned Hermes SDK on PYTHONPATH."""
import json
import os
import tempfile
from pathlib import Path
from types import SimpleNamespace
from adapter import workflows
from model_tools import handle_function_call
import secrets
import subprocess
import sys

from agent.codex_responses_adapter import _responses_tools, _normalize_codex_response
from tools.registry import registry

from adapter.mobile import Assignment, Link, MobileTools, PACKAGE, RESULTS, SCHEMA

NAME = SCHEMA["name"]
DEMO = "tablet-demo"
NUMBER = "+12025550164"


def require(test, label):
    if not test:
        raise RuntimeError(label)


def journey(path):
    link = Link.load(path) if path.exists() else Link.create(path, DEMO)
    require(link.practice == DEMO, "Use a separate tablet-demo link")
    run = secrets.token_hex(16)
    folder = path.parent / "workflows"
    def mobile(kind, **kw):
        body = Path("workflows", kind + ".json").read_text()
        scope = registry.current_scope_key()
        workflows.register_author(registry, folder, scope=scope)
        try:
            version = json.loads(registry.dispatch("tablet_save", {"body": body}))["version"]
        finally:
            registry.deregister("tablet_save", scope=scope)
        return MobileTools(link, Assignment(DEMO, run + kind, version, kw), folder)

    clock = mobile("clock")
    draft = mobile("prepare-text", number=NUMBER, message="Fictional check in")
    dial = mobile("prepare-call", number=NUMBER)

    def dispatch(tool, expected):
        scope = registry.current_scope_key()
        tool.register(registry, scope=scope)
        try:
            offered = _responses_tools(registry.get_definitions({NAME}))
            require(offered and offered[0]["name"] == NAME and not offered[0]["parameters"]["properties"],
                    "Incorrect schema")
            require(registry.get_entry(NAME, scope="unrelated-profile") is None, "Cross-profile exposure")
            require(registry.dispatch(NAME, {"number": NUMBER}) == RESULTS["refused"], "Override accepted")
            # Script the model decision only. The actual Hermes handler must operate the tablet.
            fixture = SimpleNamespace(status="completed", output=[SimpleNamespace(
                type="function_call", name=NAME, arguments="{}", id="fc_tablet", call_id="call_tablet")])
            response, _ = _normalize_codex_response(fixture)
            fn = response.tool_calls[0].function
            answer = handle_function_call(fn.name, json.loads(fn.arguments), enabled_tools=[NAME])
            print("Hermes", tool.plan["title"], answer, flush=True)
            require(answer == RESULTS[expected], "Unexpected tablet conclusion")
            received = tool.act("status")
            print("Receipt", tool.plan["title"], received, flush=True)
            require(received == expected, "Readback failed")
        finally:
            registry.deregister(NAME, scope=scope)

    process = subprocess.Popen(["adb", "-d", "shell", "am", "instrument", "-w", "-r", "-e", "class",
                                "dev.freedive.TabletJourney", PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"],
                               stdout=subprocess.PIPE, text=True)
    observed = []
    try:
        for line in process.stdout:
            if "INSTRUMENTATION_STATUS: tablet=" not in line:
                if "Error" in line or "Exception" in line or "FAILURES" in line or "INSTRUMENTATION_FAILED" in line:
                    print(line.strip()[:180], flush=True)
                continue
            step = line.strip().split("=")[-1]
            print("Android", step, flush=True)
            observed.append(step)
            if step in ("instrumented", "accessibility"):
                require(link.exchange("pair") in {"pairing", "linked"}, "Pairing failed")
            elif step == "linked":
                require(Link(DEMO, link.serial, "a" * 64).exchange("check") == "refused", "Wrong key")
                require(clock.act() == "review", "Clock review")
            elif step == "stop-ready":
                require(clock.act("stop") == "stopped" and clock.act() == "stopped", "Stop and retry")
            elif step == "stopped":
                dispatch(mobile("calculator"), "opened")
            elif step == "draft-ready":
                dispatch(draft, "attention")
            elif step == "dial-ready":
                dispatch(dial, "verified")
                require(dial.act() == "verified", "Replayed the number")
                changed = mobile("prepare-call", number="+12025550167")
                require(changed.act() == "conflict", "Changed target accepted")
            elif step == "repeat-dial-ready":
                with tempfile.TemporaryDirectory() as work:
                    home = Path(work) / "isolated-tablet-qa"
                    subprocess.run([sys.executable, "qa/cron_trial.py", str(path)], check=True,
                                   env={**os.environ, "HERMES_HOME": str(home)}, timeout=110)
            elif step == "recorded":
                require(dial.act("status") == "verified", "Missing readback")
        require(process.wait(timeout=6) == 0 and observed[0] == "synthetic-reply-evidence" and observed[2:] == [
            "linked", "stop-ready", "stopped", "calculator", "draft-ready", "sign-in",
            "dial-ready", "exact-number", "cleared", "repeat-dial-ready", "repeat-exact-number", "repeat-cleared", "recorded"], "Journey incomplete")
        require(dial.act("status") == "verified" and clock.act("status") == "stopped",
                "Receipts lost on process restart")
        print("PASS • non-sending synthetic journey, durable Stop and verified number")
    finally:
        if process.poll() is None:
            process.terminate()
            process.wait(timeout=5)


if __name__ == "__main__":
    journey(Path(sys.argv[1]))
