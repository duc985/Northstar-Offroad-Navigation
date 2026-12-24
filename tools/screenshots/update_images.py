"""Puts the emulator's pictures into the user guide: update_images.py <folder with PNG> [docs/images]

Converts to WebP and replaces a picture only when something visible changed, so that a new version doesn't store sixty
pictures again because the clock moved on. Pictures nobody took this time stay as they are.
"""
import sys
from pathlib import Path

from PIL import Image, ImageChops

# Parts of a picture as a picture of their own: name -> (source, left, top, right, bottom) in the source's pixels
CROPS = {
    "status-line": ("obd2-live", 0, 0, 1280, 23),
    "dashboard-panels": ("obd2-live", 519, 24, 1274, 610),
}
# Share of the pixels that must differ clearly (more than LEVEL of 255) before a picture is replaced
CHANGED, LEVEL = 0.004, 40


def changed(old, new):
    if old.size != new.size:
        return True
    hist = ImageChops.difference(old.convert("L"), new.convert("L")).histogram()
    return sum(hist[LEVEL:]) > CHANGED * new.width * new.height


def update(source, target):
    pictures = {p.stem: Image.open(p).convert("RGB") for p in sorted(source.glob("*.png")) if not p.stem.startswith("FAILED-")}
    for name, (of, *box) in CROPS.items():
        if of in pictures:
            pictures[name] = pictures[of].crop(box)
    replaced = []
    for name, picture in pictures.items():
        file = target / f"{name}.webp"
        if file.exists():
            with Image.open(file) as old:
                if not changed(old.convert("RGB"), picture):
                    continue
        picture.save(file, "WEBP", quality=86, method=6)
        replaced.append(name)
    return replaced


if __name__ == "__main__":
    folder = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).parents[2] / "docs" / "images"
    names = update(Path(sys.argv[1]), folder)
    print(f"{len(names)} new or changed: {', '.join(names) or '-'}")
