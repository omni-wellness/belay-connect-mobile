"""Run an isolated no-agent Hermes routine over the same Belay WorkflowSkill as the USB test."""
import json
import os
from pathlib import Path
import shutil
import sys
import uuid

from cron import jobs, scheduler
from workflow_skills import WorkflowSkill, WorkflowTurn
from adapter.workflows import digest, from_skill
from adapter.mobile import Link, RESULTS


def test_routine(link_path):
    home = Path(os.environ["HERMES_HOME"])
    if home.name != "isolated-tablet-qa" or (home / "mobile").exists():
        raise ValueError("Use a disposable profile")
    scripts, mobile = home / "scripts", home / "mobile"
    scripts.mkdir(mode=0o700, parents=True, exist_ok=True)
    mobile.mkdir(mode=0o700)
    shutil.copytree("adapter", scripts / "adapter", ignore=shutil.ignore_patterns("__pycache__"))
    shutil.copy("routines/tablet.py", scripts / "tablet.py")
    link = Link.load(link_path)
    if link.practice != "tablet-demo":
        raise ValueError("Test practice required")
    shutil.copy(link_path, mobile / "link.json")
    body = Path("workflows/prepare-call.json").read_text()
    skill = WorkflowSkill(key="tablet-qa", title="Prepare a call", description="Enter a number for review",
                          body=body, revision=1, sha256=digest(body))
    turn = WorkflowTurn([skill], frozen=True)
    if json.loads(turn.view(name=skill.key))["content"] != body or turn.finish():
        raise ValueError("Workflow mismatch")
    version = from_skill(mobile / "workflows", skill, key=skill.key, revision=1, sha256=skill.sha256)
    job = jobs.create_job(prompt=None, name="Tablet verification", schedule="every 15m",
                          deliver="local", script="tablet.py", no_agent=True)
    try:
        if not job["no_agent"] or not jobs.pause_job(job["id"]) or not jobs.resume_job(job["id"]):
            raise RuntimeError("Hermes schedule lifecycle failed")
        spec = mobile / "tablet.json"
        spec.touch(mode=0o600)
        spec.write_text(json.dumps({"version": version, "practice": link.practice,
                                    "request_id": uuid.uuid4().hex, "values": {"number": "+12025550165"}}))
        ok, _, result, error = scheduler.run_job(job)
        if not ok or result != RESULTS["verified"] or error:
            raise RuntimeError("Hermes replay did not verify" if not ok else result[:120])
        ok, _, duplicate, error = scheduler.run_job(job)
        if not ok or duplicate != scheduler.SILENT_MARKER or error:
            raise RuntimeError("Repeated run was not quiet")
        print("Hermes routine passed. Fresh input verified. Duplicate suppressed.")
    finally:
        jobs.remove_job(job["id"])


if __name__ == "__main__":
    test_routine(Path(sys.argv[1]))
