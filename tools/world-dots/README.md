# World Dots Generator

Generates `app/src/main/res/raw/world_dots.bin` for the Music Map globe and flat dot-map.

## Source

- **Dataset:** Natural Earth `110m_physical/ne_110m_land` (Public Domain — https://www.naturalearthdata.com/about/terms-of-use/)
- **GeoJSON mirror:** `nvkelso/natural-earth-vector` (`ne_110m_land.geojson`)

## Sampling

- Latitude range: `-56°` to `+82°`
- Uniform surface density via `lon_step = step / max(0.35, cos(lat))`
- Binary format (big-endian): `uint32 count`, followed by `count` pairs of `(int16 lon * 100, int16 lat * 100)`.

## Usage

```bash
python tools/world-dots/generate_world_dots.py
```

## Country shapes for the Music Map (`generate_map_shapes.py`)

Writes `app/src/main/res/raw/music_map_shapes.bin`: the country each globe dot belongs to and a dotted outline per country.
It reads two files that are not in this repo: `world_lines.json` (country rings, believed to be Natural Earth, origin not confirmed)
and the Organic Maps `data/borders/*.poly` files, used only to tell which country a ring is.
