from pathlib import Path
from zipfile import ZipFile
import hashlib
import json
import re

root = Path(__file__).parent
archive_head, candidate, tree = (root / "identity.txt").read_text().splitlines()
run, job, native, package = [
    json.loads((root / f"{name}.json").read_text())
    for name in ("run", "job", "native", "package")
]
assert run["id"] == 46312579159 and run["head_sha"] == archive_head and run["status"] == "completed"
assert job["id"] == 141502112908 and job["run_id"] == run["id"] and job["status"] == "completed"
def original(meta):
    assert meta["workflow_run"]["id"] == run["id"] and meta["workflow_run"]["head_sha"] == archive_head
    path = root / f'{meta["id"]}.zip'
    assert path.stat().st_size == meta["size_in_bytes"]
    assert meta["digest"] == "sha256:" + hashlib.sha256(path.read_bytes()).hexdigest()
    return ZipFile(path)

with original(native) as z, original(package) as p:
    assert z.testzip() is None and z.read("source.txt").decode().splitlines() == [candidate, tree]
    assert p.read("source.txt") == z.read("source.txt")
    expected = p.read("SHA256SUMS").decode().split()[0]
    assert hashlib.sha256(p.read("parlor-simulator.zip")).hexdigest() == expected
    [manifest] = [f for f in z.namelist() if f.endswith("/installed-app-manifest.json")]
    assert json.loads(z.read(manifest)) == json.loads(p.read("app-manifest.json"))
    assert z.read("harness-sha.txt").decode().strip() == "183887d37fc334c920549f3b1b208c1f07b922a0"
    files = set(z.namelist())
    geometry = json.loads(z.read("geometry-comparison.json")) if "geometry-comparison.json" in files else None
    measurements = set()
    for name in files:
        if name.startswith("live/") and not name.endswith("/"):
            for before, after in re.findall(rb"before=([0-9.]+) after=([0-9.]+)", z.read(name)):
                measurements.add((float(before), float(after)))
    assert len(measurements) <= 1
    live = next(iter(measurements), None)
    applied = z.read("content-size-live.txt").decode().strip() if "content-size-live.txt" in files else None
    if job["conclusion"] == "success":
        assert geometry and all(n > 0 for n in geometry["growthPoints"].values())
        assert applied == "accessibility-extra-large"
        assert live and live[1] > live[0] > 0
        for size in ("medium", "accessibility-extra-large"):
            assert z.read(f"content-size-{size}.txt").decode().strip() == size
            assert set(geometry["readings"][size]) == {"en", "ar"}
            assert all(v["hostEnabled"] and v["joinEnabled"] for v in geometry["readings"][size].values())
    for name in ("xctest-live.log", "xctest-medium.log", "xctest-accessibility-extra-large.log", "ios-provisioning.jsonl"):
        if name in files:
            (root / name).write_bytes(z.read(name))
receipt = {
    "run": run["id"], "job": job["id"], "conclusion": job["conclusion"], "candidate": candidate, "tree": tree,
    "native_artifact": native["id"], "package_artifact": package["id"], "native_digest": native["digest"],
    "cold_geometry": geometry, "live_before_after": live, "applied": applied,
    "simulator_cleanup": next(s["conclusion"] for s in job["steps"] if s["name"] == "Retire the owned simulator"),
}
(root / "verified.json").write_text(json.dumps(receipt, indent=2) + "\n")
print(json.dumps(receipt, indent=2))
