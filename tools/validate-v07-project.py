#!/usr/bin/env python3
"""Static source/resource checks for the Fractal Space 0.7 Fabric project."""
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[1]

def read(rel: str) -> str:
    path = ROOT / rel
    if not path.is_file():
        raise AssertionError(f"missing project file: {rel}")
    return path.read_text(encoding="utf-8")

mod = json.loads(read("src/main/resources/fabric.mod.json"))
assert mod["id"] == "fractalspace"
assert mod["version"] == "${version}"
assert mod["entrypoints"]["main"] == ["dev.fractalspace.fabric.FractalSpaceMod"]
assert mod["entrypoints"]["client"] == ["dev.fractalspace.fabric.FractalSpaceClient"]
assert mod["depends"]["minecraft"] == "1.21.11"
assert mod["depends"]["java"] == ">=21"

props = read("gradle.properties")
assert re.search(r"^mod_version=0\.7\.1$", props, re.M)
assert re.search(r"^minecraft_version=1\.21\.11$", props, re.M)
assert re.search(r"^loom_version=1\.14\.10$", props, re.M)
assert re.search(r"^loader_version=0\.18\.5$", props, re.M)
assert "net.fabricmc.fabric-loom-remap" in read("build.gradle")
assert "net.minecraft.resources.ResourceLocation" not in "\n".join(p.read_text(encoding="utf-8") for p in (ROOT / "src/main/java").rglob("*.java"))
assert "net.minecraft.resources.Identifier" in read("src/main/java/dev/fractalspace/fabric/FractalSpaceClient.java")

renderer = read("src/main/java/dev/fractalspace/client/FractalWorldRenderer.java")
assert "WorldRenderEvents.END_MAIN" in renderer
assert "chartProgram" in renderer and "fullProgram" in renderer
assert "BoundaryZoomChart.defaultMandelbulb()" in renderer
assert "uChartFocus" in renderer and "uChartDepthScale" in renderer
assert "GL30C.glBlitFramebuffer" in renderer
assert "UNIFORM_CACHE" in renderer
assert "GPU FLOAT LIMIT" in renderer
assert "return new Vector3f((float) v.x(), (float) v.y(), (float) v.z());" in renderer
assert ".normalize();" not in renderer[renderer.index("private static Vector3f toVector(Vec3d v)"):renderer.index("private record Quality")]
assert "entryChartDepth = lastChartDepth - CHART.depthForOctaves(zoomLevel)" in renderer
assert "boundaryZoomMode ? -MAX_MANUAL_ZOOM : 0" in renderer
assert "lastChartDepth = ENTRY_EXTERNAL_DEPTH" in renderer
assert "toggleBoundaryZoomMode(Minecraft client)" in renderer

chart = read("src/main/java/dev/fractalspace/core/BoundaryZoomChart.java")
assert "jacobianApply" in chart and "maxStretchUpperBound" in chart
shader = read("src/main/resources/assets/fractalspace/shaders/core/fractalspace_chart.fsh")
assert "chartToParameter(pInternal)" in shader
assert "chartMaxStretch(pInternal)" in shader
assert "MAX_INTERNAL_DISTANCE" in shader
assert "vec3 gradient = f1 * e1 + f2 * e2 + f3 * e3 + f4 * e4;" in shader
world_shader = read("src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.fsh")
assert "vec3 gradient = f1 * e1 + f2 * e2 + f3 * e3 + f4 * e4;" in world_shader
assert "MAX_INSIDE_PARAMETER_STEP" in shader and "chartDifferential(pInternal, rdInternal)" in shader

mod_entrypoint = read("src/main/java/dev/fractalspace/fabric/FractalSpaceMod.java")
assert "FractalRuntime.initialize()" not in mod_entrypoint, "unsynchronised server-side position rewrite must stay disabled"
assert not (ROOT / "src/main/java/dev/fractalspace/fabric/FractalRuntime.java").exists()

client = read("src/main/java/dev/fractalspace/fabric/FractalSpaceClient.java")
assert "HudElementRegistry.addLast" in client
assert "ClientLifecycleEvents.CLIENT_STOPPING" in client
assert "public static void shutdown()" in renderer
assert "new Category(" in client
assert "GLFW_KEY_V" in client and "GLFW_KEY_B" in client
assert "overlapsFractalAnchor(client)" in client
assert "anchorOverlappingLastTick" in client
assert "lastClientLevel != client.level" in client
assert "FractalWorldRenderer.enableFromAnchor(client)" in client
assert "FractalWorldRenderer.toggleBoundaryZoomMode(client)" in client
assert "FractalRuntime.initialize()" not in mod_entrypoint

blocks = read("src/main/java/dev/fractalspace/fabric/FractalBlocks.java")
assert "ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.INGREDIENTS)" in blocks
assert "BlockBehaviour.Properties.of()" in blocks and ".setId(FRACTAL_ANCHOR_KEY)" in blocks
assert "new Item.Properties()" in blocks and ".setId(FRACTAL_ANCHOR_ITEM_KEY)" in blocks
assert re.search(r"ResourceKey\.create\(\s*Registries\.BLOCK", blocks)
assert re.search(r"ResourceKey\.create\(\s*Registries\.ITEM", blocks)
assert "entries.accept(FRACTAL_ANCHOR_ITEM)" in blocks

for lang in ("en_us.json", "ru_ru.json"):
    data = json.loads(read(f"src/main/resources/assets/fractalspace/lang/{lang}"))
    for key in (
        "key.fractalspace.toggle_view", "key.fractalspace.zoom_in",
        "key.fractalspace.zoom_out", "key.fractalspace.recenter",
        "key.fractalspace.quality", "key.fractalspace.toggle_zoom_chart",
    ):
        assert key in data, f"{lang}: missing {key}"
    assert "item.fractalspace.fractal_anchor" in data

for script in ("build-arch.sh", "run-client-arch.sh", "test-renderer-arch.sh", "run-v07-tests.sh", "validate-v07-previews.py"):
    path = ROOT / "tools" / script
    assert path.is_file() and path.stat().st_mode & 0o111, f"script not executable: {script}"

assert (ROOT / "BUILD_ARCH_RU.md").is_file()
print("MOD_DESCRIPTOR=PASS")
print("FABRIC_VERSION_MATRIX=PASS")
print("MINECRAFT_1_21_11_IDENTIFIER_API=PASS")
print("DUAL_RENDER_PROGRAMS=PASS")
print("CURVED_BOUNDARY_RAYMARCH=PASS")
print("METRIC_AWARE_INTERIOR_STEPPING=PASS")
print("CLIENT_ANCHOR_ENTRY_TRIGGER=PASS")
print("ANCHOR_CREATIVE_TAB=PASS")
print("BLOCK_AND_ITEM_REGISTRY_KEYS=PASS")
print("RAW_CHART_FOCUS_UPLOAD=PASS")
print("TETRAHEDRAL_NORMAL_ESTIMATOR=PASS")
print("HUD_AND_CONTROLS=PASS")
print("SIGNED_REVERSE_ZOOM_AND_RECENTER=PASS")
print("RENDER_RESOURCE_CLEANUP=PASS")
print("RU_EN_TRANSLATIONS=PASS")
print("ARCH_LINUX_BUILD_GUIDE=PASS")
