"""Hermes plugin discovery and workflow authoring in an isolated profile, with no device access."""
import json
import os
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory

with TemporaryDirectory() as directory:
    home = Path(directory)
    os.environ["HERMES_HOME"] = directory
    (home / "config.yaml").write_text("plugins:\n  enabled:\n    - belay-mobile\n")
    shutil.copytree("adapter", home / "plugins/belay-mobile", ignore=shutil.ignore_patterns("__pycache__"))
    from hermes_cli.plugins import discover_plugins
    from tools.registry import registry
    from agent.codex_responses_adapter import _responses_tools
    discover_plugins()
    names = {"tablet_save", "tablet_controls", "delegate_tablet"}
    offered = _responses_tools(registry.get_definitions(names)) or []
    assert {tool["name"] for tool in offered} == names, "Missing plugin registration"
    for path in Path("workflows").glob("*.json"):
        args = {"body": path.read_text()}
        version = json.loads(registry.dispatch("tablet_save", args))["version"]
        assert json.loads(registry.dispatch("tablet_save", args))["version"] == version
        assert (home / "mobile/workflows" / (version + ".json")).is_file()
    assert "declined" in registry.dispatch("delegate_tablet", {})
    print("Plugin discovered, schemas serialized, workflows saved and missing assignment refused.")
