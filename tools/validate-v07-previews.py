#!/usr/bin/env python3
"""Fail if the 0.7 render smoke frames are missing, blank, or identical."""
from pathlib import Path
from PIL import Image, ImageChops, ImageStat

ROOT = Path(__file__).resolve().parents[1]
FRAMES = {
    "full": ROOT / "artifacts/minecraft-full-mandelbulb-preview.png",
    "outside": ROOT / "artifacts/v07-boundary-outside-test.png",
    "inside": ROOT / "artifacts/v07-boundary-inside-test.png",
}
images = {}
for name, path in FRAMES.items():
    if not path.is_file():
        raise SystemExit(f"MISSING_FRAME={name}: {path}")
    image = Image.open(path).convert("RGB")
    if image.width < 128 or image.height < 96:
        raise SystemExit(f"FRAME_TOO_SMALL={name}: {image.size}")
    pixels = image.get_flattened_data()
    visible = sum(1 for r, g, b in pixels if max(r, g, b) > 28)
    ratio = visible / len(pixels)
    if ratio < 0.01:
        raise SystemExit(f"FRAME_NEARLY_EMPTY={name}: visible={ratio:.2%}")
    images[name] = image
    print(f"FRAME_{name.upper()}=PASS size={image.width}x{image.height} visible={ratio:.2%}")

outside = images["outside"]
inside = images["inside"]
if outside.size != inside.size:
    raise SystemExit("OUTSIDE_INSIDE_DIMENSIONS_DIFFER")
diff = ImageChops.difference(outside, inside)
mean_difference = sum(ImageStat.Stat(diff).mean) / 3.0
if mean_difference < 1.0:
    raise SystemExit(f"OUTSIDE_INSIDE_VIEWS_TOO_SIMILAR: mean channel delta={mean_difference:.3f}")
print(f"SIGNED_BOUNDARY_VIEWS_DIFFER=PASS mean_channel_delta={mean_difference:.3f}")
