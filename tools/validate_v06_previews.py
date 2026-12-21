#!/usr/bin/env python3
"""Sanity-check rendered 0.6 preview images; not a perceptual quality benchmark."""
from pathlib import Path
from PIL import Image
import numpy as np

root = Path(__file__).resolve().parents[1] / "artifacts"
checks = {
    "minecraft-full-mandelbulb-preview.png": (640, 420),
    "minecraft-boundary-zoom-preview.png": (640, 420),
    "minecraft-full-mandelbulb-low-preview.png": (320, 210),
}
arrays = {}
for name, expected_size in checks.items():
    path = root / name
    if not path.is_file():
        raise SystemExit(f"FAIL: missing {path}")
    image = Image.open(path).convert("RGB")
    if image.size != expected_size:
        raise SystemExit(f"FAIL: {name} has size {image.size}, expected {expected_size}")
    data = np.asarray(image, dtype=np.int16)
    unique = len(np.unique(data.reshape(-1, 3), axis=0))
    background = data[0, 0]
    coverage = float(np.any(np.abs(data - background) > 4, axis=2).mean())
    if unique < 1000 or coverage < 0.15:
        raise SystemExit(f"FAIL: {name} appears blank/degenerate (unique={unique}, coverage={coverage:.3f})")
    arrays[name] = data
    print(f"IMAGE={name} SIZE={image.width}x{image.height} UNIQUE_RGB={unique} COVERAGE={coverage:.3f} PASS")

full = arrays["minecraft-full-mandelbulb-preview.png"]
zoom = arrays["minecraft-boundary-zoom-preview.png"]
if np.array_equal(full, zoom):
    raise SystemExit("FAIL: full-object and boundary-zoom renders are identical")
print("MODE_DIFFERENCE=PASS")
