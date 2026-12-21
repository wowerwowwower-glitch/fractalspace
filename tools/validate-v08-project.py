#!/usr/bin/env python3
"""Static validation for the 0.8 world-space geometry build."""
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[1]

def read(rel: str) -> str:
    p = ROOT / rel
    if not p.is_file():
        raise AssertionError(f"missing file: {rel}")
    return p.read_text(encoding="utf-8")

props = read("gradle.properties")
assert re.search(r"^mod_version=0\.8\.0$", props, re.M)
assert re.search(r"^minecraft_version=1\.21\.11$", props, re.M)
assert re.search(r"^loom_version=1\.14\.10$", props, re.M)

mod = json.loads(read("src/main/resources/fabric.mod.json"))
assert mod["id"] == "fractalspace"
assert "fractalspace.mixins.json" in mod["mixins"]
assert mod["depends"]["minecraft"] == "1.21.11"
assert mod["depends"]["java"] == ">=21"

mixins = json.loads(read("src/main/resources/fractalspace.mixins.json"))
assert mixins["client"] == ["client.EntityMoveMixin"]
mixin = read("src/main/java/dev/fractalspace/mixin/client/EntityMoveMixin.java")
assert "@ModifyVariable" in mixin and "FractalWorldPhysics.clipLocalPlayer" in mixin
assert "@Inject" in mixin and "FractalWorldPhysics.applyContactFlags" in mixin

blocks = read("src/main/java/dev/fractalspace/fabric/FractalBlocks.java")
assert "new FractalAnchorBlock" in blocks
assert ".setId(FRACTAL_ANCHOR_KEY)" in blocks
assert ".setId(FRACTAL_ANCHOR_ITEM_KEY)" in blocks
anchor = read("src/main/java/dev/fractalspace/fabric/FractalAnchorBlock.java")
assert "onRemove" in anchor and "setClientRemovalListener" in anchor
client = read("src/main/java/dev/fractalspace/fabric/FractalSpaceClient.java")
assert "findOverlappingAnchor" in client and "setClientRemovalListener" in client
assert "FractalWorldRenderer.tick(client)" in client

volume = read("src/main/java/dev/fractalspace/core/FractalVolume.java")
assert "right.cross(up).dot(forward)" in volume
assert "toParameter" in volume and "effectiveRadius" in volume
volume_test = read("tools/FractalVolumeSelfTest.java")
assert "0.267, 0.82" in volume_test and "INTERIOR_TEST_ORIGIN_IS_NON_ESCAPED" in volume_test
manager = read("src/main/java/dev/fractalspace/client/FractalVolumeManager.java")
assert "CENTER_OFFSET = 9.0" in manager
assert "BASE_WORLD_RADIUS = 4.2" in manager
assert "Math.max(0.25, Math.min(4.0" in manager

physics = read("src/main/java/dev/fractalspace/client/FractalWorldPhysics.java")
assert "new WorldFractalCollider" in physics
assert "applyContactFlags" in physics and "setOnGround(true)" in physics
assert "setDeltaMovement" in physics
collider = read("src/main/java/dev/fractalspace/core/WorldFractalCollider.java")
assert "capsuleClearance" in collider and "BISECTION_STEPS" in collider
assert "MAX_SWEEP_STEPS" in collider and "iterationLimited" in collider
assert "RING_SAMPLES = 16" in collider and "height - radius * 0.5" in collider
assert "endpoint as well" in collider and "recovery.limited" in collider

renderer = read("src/main/java/dev/fractalspace/client/FractalWorldRenderer.java")
assert "WorldRenderEvents.END_MAIN" in renderer
assert "glDepthMask(true)" in renderer
assert "uCameraOrigin" in renderer and "uCameraForward" in renderer
assert "FractalVolumeManager.validate" in renderer
assert "onAnchorRemoved" in renderer and "FractalVolumeManager.clear" in renderer
assert "lastFailedAnchor" in renderer and "getMainRenderTarget().width" in renderer

shader = read("src/main/resources/assets/fractalspace/shaders/core/fractalspace_volume.fsh")
assert "gl_FragDepth" in shader and "discard" in shader
egl_test = read("tools/test_world_volume_egl.py")
assert "world-volume-inside-preview.png" in egl_test and "0.267, 0.82" in egl_test
assert "BOUND_RADIUS" in shader and "mandelbulb(" in shader
assert "estimateNormal" in shader and "smoothPotential" in shader
assert "ndc.y = -ndc.y" not in shader

block_model = json.loads(read("src/main/resources/assets/fractalspace/models/block/fractal_anchor.json"))
assert block_model["textures"]["all"] == "fractalspace:block/fractal_anchor"
assert (ROOT / "src/main/resources/assets/fractalspace/textures/block/fractal_anchor.png").is_file()

for lang in ("en_us.json", "ru_ru.json"):
    data = json.loads(read(f"src/main/resources/assets/fractalspace/lang/{lang}"))
    assert "item.fractalspace.fractal_anchor" in data

for script in ("run-v08-tests.sh", "build-arch.sh", "run-client-arch.sh", "test_world_volume_egl.py"):
    p = ROOT / "tools" / script
    assert p.is_file(), f"missing tool: {script}"
    if p.suffix == ".sh":
        assert p.stat().st_mode & 0o111, f"not executable: {script}"

print("MOD_DESCRIPTOR=PASS")
print("FABRIC_MIXIN_CONFIG=PASS")
print("ANCHOR_REGISTRY_KEYS=PASS")
print("ANCHOR_REMOVAL_LIFECYCLE=PASS")
print("WORLD_SPACE_VOLUME_FRAME=PASS")
print("CAPSULE_COLLISION_HOOK=PASS")
print("COLLISION_CONTACT_FLAGS=PASS")
print("COLLISION_ENDPOINT_AND_RECOVERY_GUARDS=PASS")
print("RENDERER_FAILURE_LIFECYCLE=PASS")
print("WORLD_DEPTH_SHADER=PASS")
print("ANCHOR_CUSTOM_TEXTURE=PASS")
print("ARCH_BUILD_TOOLS=PASS")
