"""Journal-first ownership of one fresh x86sim device on a GitHub-hosted Ubuntu runner.

Never a pre-existing device, never a name heuristic beyond the exact
nonce-derived name, and an intent journal before the first resource-creating
command. All subprocesses are invoked only by
the explicit CI entry point; tests inject a synthetic backend.
"""
from __future__ import annotations

import json
import os
import re
import subprocess
from pathlib import Path

from scripts.ci.verification_hygiene import timestamp, write_new

MAX_DEVICES = 64
MAX_RECORD = 1024 * 1024
NAME = re.compile(r"[a-z0-9][a-z0-9-]{0,62}")
# x86sim names a phone's folder device-a64-<slug>, the slug cut to 24 characters to keep the
# phone's Unix socket paths short (tools/launcher/core/src/devlife.rs). Owned names fit
# within it, so their folder identity is exact and never a collision-suffixed variant.
MAX_SLUG = 24
MODEL = "iPhone 17 Pro"


def read_record(path: Path) -> dict:
    if path.is_symlink() or not path.is_file() or path.stat().st_size > MAX_RECORD:
        raise RuntimeError("Missing, redirected, or oversized ownership record")
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise RuntimeError("Invalid ownership record")
    return value


def paths(prefix: Path) -> tuple[Path, Path]:
    return Path(str(prefix) + "-simulator-plan.json"), Path(str(prefix) + "-simulator-create.json")


def adoption_path(prefix: Path) -> Path:
    return Path(str(prefix) + "-simulator-adopted.json")


def device_name(claim: dict) -> str:
    nonce = claim.get("nonce")
    if not isinstance(nonce, str) or not re.fullmatch(r"[0-9a-f]{32}", nonce):
        raise RuntimeError("Invalid cycle nonce for an owned x86sim device")
    return "parlor-ci-" + nonce[:MAX_SLUG - len("parlor-ci-")]


def x86sim_slug(name: str) -> str:
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")[:MAX_SLUG].strip("-")


def phones(inventory: dict) -> list[dict]:
    if not isinstance(inventory, dict) or inventory.get("schema") != 1:
        raise RuntimeError("Invalid x86sim device inventory")
    entries = inventory.get("phones")
    if not isinstance(entries, list) or len(entries) > MAX_DEVICES:
        raise RuntimeError("Invalid or excessive x86sim device inventory")
    result, seen = [], set()
    for item in entries:
        if not isinstance(item, dict):
            raise RuntimeError("Invalid x86sim device record")
        name, identifier = item.get("name"), item.get("id")
        if (not isinstance(name, str) or not NAME.fullmatch(name) or
                not isinstance(identifier, str) or identifier != "device-a64-" + x86sim_slug(name)):
            raise RuntimeError("Unexpected x86sim device identity")
        if name in seen:
            raise RuntimeError("Duplicate x86sim device name")
        seen.add(name)
        result.append(item)
    return result


class X86simBackend:
    def __init__(self, executable: Path | None = None):
        if executable is None:
            temp = os.environ.get("RUNNER_TEMP", "")
            if not temp or not Path(temp).is_absolute():
                raise RuntimeError("Owned x86sim devices require the runner temporary directory")
            executable = Path(temp) / "darwinkit-tools" / "bin" / "x86sim"
        if executable.is_symlink() or not executable.is_file() or not os.access(executable, os.X_OK):
            raise RuntimeError("Missing pinned x86sim launcher")
        self.executable = str(executable)

    def run(self, *args: str, timeout: int = 180) -> tuple[int, str]:
        # Fixed, trusted executable/arguments only; the child is always waited for.
        result = subprocess.run([self.executable, *args], text=True, stdout=subprocess.PIPE,
                                stderr=subprocess.PIPE, timeout=timeout, check=False)
        if len(result.stdout) > MAX_RECORD or len(result.stderr) > MAX_RECORD:
            raise RuntimeError("Oversized x86sim response")
        return result.returncode, result.stdout

    def inventory(self) -> dict:
        code, output = self.run("device", "list", "--json", timeout=60)
        if code != 0:
            raise RuntimeError("x86sim device inventory failed")
        return json.loads(output)


def owned(plan: dict, inventory: list[dict]) -> dict | None:
    baseline = plan.get("baseline")
    if not isinstance(baseline, list) or len(baseline) > MAX_DEVICES or len(set(baseline)) != len(baseline):
        raise RuntimeError("Invalid pre-create x86sim baseline")
    if plan.get("name") in baseline:
        raise RuntimeError("Owned x86sim device name predates this task")
    matches = [item for item in inventory if item["name"] == plan.get("name")]
    if not matches:
        return None
    device = matches[0]
    if device.get("model") != plan.get("model"):
        raise RuntimeError("x86sim device identity disagrees with pre-create journal")
    return device


def create(prefix: Path, claim: dict, backend, runtime_build: str) -> str:
    plan_path, result_path = paths(prefix)
    if any(path.exists() or path.is_symlink() for path in (*paths(prefix), adoption_path(prefix))):
        raise RuntimeError("x86sim device creation cannot reuse a historical journal")
    if not re.fullmatch(r"[0-9]{2}[A-Z][0-9]{1,5}[a-z]?", runtime_build):
        raise RuntimeError("Invalid iOS runtime build")
    inventory = phones(backend.inventory())
    name = device_name(claim)
    if any(item["name"] == name for item in inventory):
        raise RuntimeError("Refusing an existing x86sim device name")
    plan = {"task": claim["task"], "cycle": claim["cycle"], "nonce": claim["nonce"], "name": name,
            "model": MODEL, "runtime_build": runtime_build, "backend": "x86sim",
            "baseline": sorted(item["name"] for item in inventory), "planned_at": timestamp()}
    # Exclusive, fsynced intent precedes the first resource-creating command.
    write_new(plan_path, plan)
    code, _ = backend.run("device", "create", "--model", MODEL, "--ios", runtime_build, name)
    device = owned(plan, phones(backend.inventory())) if code == 0 else None
    write_new(result_path, {"task": claim["task"], "nonce": claim["nonce"], "exit_code": code,
                            "finished_at": timestamp(), "udid": device["id"] if device else None})
    if code != 0 or device is None:
        raise RuntimeError("x86sim device create did not return a valid successful receipt")
    return name


def cleanup(prefix: Path, claim: dict, backend) -> dict:
    plan_path, result_path = paths(prefix)
    adopted_path = adoption_path(prefix)
    if not plan_path.exists() and not plan_path.is_symlink():
        if any(path.exists() or path.is_symlink() for path in (result_path, adopted_path)):
            raise RuntimeError("Creation receipt without pre-create journal")
        return {"result": "NOT_CREATED", "reason": "No create intent was written"}
    plan = read_record(plan_path)
    if any(plan.get(key) != claim[key] for key in ("task", "cycle", "nonce")):
        raise RuntimeError("x86sim device journal belongs to another cycle")
    if plan.get("name") != device_name(claim) or plan.get("backend") != "x86sim":
        raise RuntimeError("x86sim device journal name is not task-owned")
    result = read_record(result_path) if result_path.exists() or result_path.is_symlink() else None
    if result is not None and (any(result.get(key) != claim[key] for key in ("task", "nonce")) or
                               type(result.get("exit_code")) is not int):
        raise RuntimeError("Invalid x86sim device creation receipt")
    device = owned(plan, phones(backend.inventory()))
    if device is None:
        # The exact nonce-derived name is absent: never created, or already deleted.
        return {"result": "PASS", "name": plan["name"], "already_absent": True}
    if not adopted_path.exists() and not adopted_path.is_symlink():
        # Persist the independently verified identity before the first stop/delete.
        write_new(adopted_path, {"task": claim["task"], "cycle": claim["cycle"], "nonce": claim["nonce"],
                                 "udid": device["id"], "adopted_at": timestamp()})
    # Since darwinkit v1.0.1 `delete --stop` also removes the prefix's overlay work folder on hosted
    # runners and exits 0; any other exit status is a failed cleanup.
    code, _ = backend.run("device", "delete", plan["name"], "--stop", "--json", timeout=300)
    if owned(plan, phones(backend.inventory())) is not None:
        raise RuntimeError("Owned x86sim device remains after delete")
    actions = [{"command": "delete --stop", "exit_code": code}]
    if code != 0:
        raise RuntimeError("x86sim device deletion returned failure; inspect retained journal")
    return {"result": "PASS", "name": plan["name"], "actions": actions,
            "recovered_from_intent": result is None or result.get("udid") is None}
