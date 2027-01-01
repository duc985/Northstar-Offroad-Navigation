"""Puts the emulator's pictures into the user guide: update_images.py <folder with PNG> [docs/images]

Converts to WebP and replaces a picture only when something visible changed, so that a new version doesn't store sixty
pictures again because the clock moved on. Pictures nobody took this time stay as they are.
"""
import io
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

# Parts of a picture as a picture of their own: name -> (source, left, top, right, bottom) in the source's pixels
CROPS = {
    "status-line": ("obd2-live", 0, 0, 1280, 23),
    "dashboard-panels": ("obd2-live", 519, 24, 1274, 610),
}
# Pixels that must differ clearly (more than LEVEL of 255) before a picture is replaced: a single changed digit does
PIXELS, LEVEL = 12, 40
# Or a little everywhere, on average of a color channel: new background colors of the app
SHIFT = 4
# Height of the status line of a whole screen. Its clock and battery always differ, so it doesn't count
STATUS, SCREENS = 24, {(1280, 800), (800, 1280)}


def changed(old, new):
    if old.size != new.size:
        return True
    if max(ImageStat.Stat(ImageChops.difference(old, new)).mean) > SHIFT:
        return True
    diff = ImageChops.difference(old.convert("L"), new.convert("L"))
    if new.size in SCREENS:
        diff = diff.crop((0, STATUS, new.width, new.height))
    return sum(diff.histogram()[LEVEL:]) > PIXELS


def webp(picture):
    data = io.BytesIO()
    picture.save(data, "WEBP", quality=86, method=6)
    return data.getvalue()


def update(source, target):
    pictures = {p.stem: Image.open(p).convert("RGB") for p in sorted(source.glob("*.png")) if not p.stem.startswith("FAILED-")}
    for name, (of, *box) in CROPS.items():
        if of in pictures:
            pictures[name] = pictures[of].crop(box)
    replaced = []
    for name, picture in pictures.items():
        file = target / f"{name}.webp"
        data = webp(picture)
        if file.exists():
            # Both as WebP: otherwise the losses of the format would count as a change
            with Image.open(file) as old, Image.open(io.BytesIO(data)) as new:
                if not changed(old.convert("RGB"), new.convert("RGB")):
                    continue
        file.write_bytes(data)
        replaced.append(name)
    return replaced


if __name__ == "__main__":
    folder = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).parents[2] / "docs" / "images"
    names = update(Path(sys.argv[1]), folder)
    print(f"{len(names)} new or changed: {', '.join(names) or '-'}")
