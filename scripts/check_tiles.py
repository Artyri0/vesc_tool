"""Probe the style's TileJSON and one vector tile at the default camera, without a device."""
import gzip
import json
import math
from pathlib import Path
from urllib.request import Request, urlopen


def fetch(url):
    request = Request(url, headers={"User-Agent": "OpenMiRide/2.0 (map smoke test)"})
    with urlopen(request, timeout=12) as response:
        data = response.read()
        print(response.status, response.headers.get_content_type(), len(data), url)
        return gzip.decompress(data) if data.startswith(b"\x1f\x8b") else data


def check():
    style = json.loads((Path(__file__).resolve().parents[1] / "app/src/main/assets/styles/dark_3d.json").read_text())
    buildings = next(layer for layer in style["layers"] if layer["id"] == "building-3d")
    assert buildings["type"] == "fill-extrusion"
    source = style["sources"][buildings["source"]]
    metadata = json.loads(fetch(source["url"]))
    z = min(14, int(metadata["maxzoom"]))
    x = int((30.5234 + 180) / 360 * 2**z)
    y = int((1 - math.asinh(math.tan(math.radians(50.4501))) / math.pi) * 2**(z - 1))
    url = metadata["tiles"][0].format(z=z, x=x, y=y)
    tile = fetch(url)
    # MVT layers have an uncompressed UTF-8 name in protobuf field 1.
    for name in (buildings["source-layer"], "transportation"):
        encoded = name.encode()
        if b"\x0a" + bytes([len(encoded)]) + encoded not in tile:
            raise ValueError(f"Missing {name} in vector tile")
    print("Found building and transportation layers in Kyiv tile")


if __name__ == "__main__":
    check()
