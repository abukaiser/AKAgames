"""Turns the raw 3D pictures IconRenderCheck draws into the garages' small WebP pictures.

    ./gradlew testDebugUnitTest --tests '*IconRenderCheck*' -Pmoto3d.jni=<filament>/out/jnidesk -Pmoto3d.out=/tmp/icons
    python3 art/moto3d/icons.py /tmp/icons app/src/main/res/drawable-nodpi

Each `<name>.rgba` (a line "w h", then premultiplied RGBA rows) is cropped to the model, centred
on a clear canvas the shape of its slot in the list, and saved as `<name>.webp`.
"""
import glob
import os
import sys

from PIL import Image

# The slots' shapes, width by height: the cars' and the bikes' cards.
SIZES = {"car3d_": (336, 160), "bike3d_": (320, 176)}


def read(path):
    with open(path, "rb") as f:
        w, h = map(int, f.readline().split())
        data = bytearray(f.read(w * h * 4))
    # Filament writes premultiplied colour; WebP wants it straight.
    for i in range(0, len(data), 4):
        a = data[i + 3]
        if 0 < a < 255:
            for k in range(3):
                data[i + k] = min(255, data[i + k] * 255 // a)
    return Image.frombytes("RGBA", (w, h), bytes(data))


def frame(im, size):
    box = im.getchannel("A").point(lambda a: 255 if a > 8 else 0).getbbox()
    if box:
        im = im.crop(box)
    tw, th = size
    # A small margin all round.
    k = min(tw * 0.94 / im.width, th * 0.92 / im.height)
    im = im.resize((max(1, round(im.width * k)), max(1, round(im.height * k))), Image.LANCZOS)
    out = Image.new("RGBA", size, (0, 0, 0, 0))
    out.paste(im, ((tw - im.width) // 2, (th - im.height) // 2), im)
    return out


def main(src, dst):
    for path in sorted(glob.glob(os.path.join(src, "*.rgba"))):
        name = os.path.basename(path)[:-5]
        size = next(s for p, s in SIZES.items() if name.startswith(p))
        frame(read(path), size).save(os.path.join(dst, name + ".webp"), "WEBP", quality=90, method=6)
        print(name)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
