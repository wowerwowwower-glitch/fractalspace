#!/usr/bin/env python3
"""Static project/resource consistency checks for the 0.6 Fabric client integration."""
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[1]
mod = json.loads((root / "src/main/resources/fabric.mod.json").read_text())
assert mod["id"] == "fractalspace"
assert "dev.fractalspace.fabric.FractalSpaceMod" in mod["entrypoints"]["main"]
assert "dev.fractalspace.fabric.FractalSpaceClient" in mod["entrypoints"]["client"]
assert mod["depends"]["minecraft"] == "1.21.11"
assert mod["depends"]["java"] == ">=21"

client_java = (root / "src/main/java/dev/fractalspace/fabric/FractalSpaceClient.java").read_text()
renderer_java = (root / "src/main/java/dev/fractalspace/client/FractalWorldRenderer.java").read_text()
assert "WorldRenderEvents.END_MAIN" in renderer_java
assert "glCompileShader" in renderer_java and "glLinkProgram" in renderer_java
assert "glBlitFramebuffer" in renderer_java
assert "MAX_ZOOM_LEVEL = 10" in renderer_java
assert "GLFW_KEY_V" in client_java and "GLFW_KEY_B" in client_java

for resource in (
    "src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.vsh",
    "src/main/resources/assets/fractalspace/shaders/core/fractalspace_world.fsh",
):
    assert (root / resource).is_file(), resource

for lang in ("en_us.json", "ru_ru.json"):
    data = json.loads((root / f"src/main/resources/assets/fractalspace/lang/{lang}").read_text())
    for key in ("key.fractalspace.toggle_view", "key.fractalspace.zoom_in",
                "key.fractalspace.zoom_out", "key.fractalspace.recenter",
                "key.fractalspace.quality", "key.fractalspace.toggle_zoom_chart"):
        assert key in data, f"{lang}: missing {key}"

build = (root / "build.gradle").read_text()
assert "https://maven.fabricmc.net/" in build
print("MOD_DESCRIPTOR=PASS")
print("CLIENT_ENTRYPOINT=PASS")
print("WORLD_RENDER_HOOK=PASS")
print("GLSL_RESOURCES=PASS")
print("KEY_TRANSLATIONS=PASS")
print("FABRIC_MAVEN_REPOSITORY=PASS")
