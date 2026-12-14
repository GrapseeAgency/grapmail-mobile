"""Fail a native screenshot gate if the illustration region is blank or repeated."""
from pathlib import Path
from PIL import Image
import hashlib
import sys

directory = Path(sys.argv[1])
hashes = set()
for scene in range(1, 6):
    path = directory / f"onboarding-{scene}.png"
    with Image.open(path) as image:
        width, height = image.size
        # Central artwork above the localized copy and native CTA.
        crop = image.convert("RGB").crop(
            (int(width * .15), int(height * .18), int(width * .85), int(height * .43))
        )
        colors = crop.getdata()
        painted = sum(max(rgb) >= 105 and max(rgb) - min(rgb) >= 28 for rgb in colors)
        ratio = painted / (crop.width * crop.height)
        assert ratio >= .018, f"Scene {scene}: insufficient painted artwork ({ratio:.2%})"
        digest = hashlib.sha256(crop.tobytes()).hexdigest()
        assert digest not in hashes, f"Scene {scene}: identical artwork crop"
        hashes.add(digest)
        print(f"Scene {scene}: {ratio:.2%} colored artwork")
