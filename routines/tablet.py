"""Hermes script-only job. Copy beside adapter/ under the dedicated profile's scripts directory."""
import json
import os
from pathlib import Path
import sys
import tempfile

from adapter import workflows
from adapter.mobile import Assignment, Link, MobileTools

# One trusted, locally supplied assignment per routine. Never take an address from a model or a screen.
def run(script):
    folder = script.parent.parent / "mobile"
    spec = folder / (script.stem + ".json")
    if not spec.exists():
        return
    workflows.require(not spec.is_symlink() and spec.stat().st_uid == os.getuid()
                      and not spec.stat().st_mode & 0o077, "private assignment required")
    job = Assignment(**json.loads(spec.read_text()))
    link = Link.load(folder / "link.json")
    tool = MobileTools(link, job, folder / "workflows")
    state = tool.conclude()
    # The tablet owns effect deduplication. This marker only quiets repeated observations.
    marker = folder / (script.stem + ".last")
    event = workflows.digest(json.dumps([job.identity, job.version, state]))
    if marker.exists() and marker.read_text() == event:
        return
    if state != "waiting":
        print(tool.summary(state), flush=True)
    with tempfile.NamedTemporaryFile(dir=folder, mode="w", delete=False) as f:
        f.write(event)
    os.replace(f.name, marker)


if __name__ == "__main__":
    try:
        run(Path(__file__).resolve())
    except Exception:
        sys.exit("Unable to run the tablet workflow. Check the assigned version and the private connection.")
