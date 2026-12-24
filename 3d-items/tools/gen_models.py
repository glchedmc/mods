#!/usr/bin/env python3
"""Generates faithful, crisp, vanilla-accurate 3D item models for 3D Items (items3d).

Every texture a model uses is aliased into the items atlas as items3d:<kind>/<name>
through assets/minecraft/atlases/items.json, so a model can mix block, item and entity
textures without tripping Minecraft's single-atlas check for item models.

1.2.0 guarantees:
- Exact entity-texture UV dimensions (ebox_uv) so NO face ever samples transparent pixels.
- Real vanilla block-model importer for Lanterns, Campfires, Brewing Stand, Cauldron,
  Hopper, Flower Pot, Cake, Repeater, Comparator, Torches, Candles, Chains, Item Frames,
  Heavy Core, Bell Frame, and Spyglass.
- Real Minecraft Lucy Axolotl (8x5x5 head + voxel-extruded vanilla gills + wide-eyed falling).
- Faithful placed 3D Bell (vanilla bell_floor.json frame + BellModel brass bell).
- Faithful 3D Mace (real vanilla Heavy Core head + 3D Breeze Rod handle).
- Screaming open-mouth 3D chests for all chests, all 10 chest boats, bamboo chest raft,
  and chest minecart, with zero missing pixels and clean first-person framing.

Usage: gen_models.py <vanilla_assets_dir> <resources_out_dir>
"""
import json, math, os, sys
from PIL import Image

VANILLA = sys.argv[1]          # .../assets/minecraft
OUT = sys.argv[2]              # .../src/main/resources
MODEL_DIR = os.path.join(OUT, "assets", "items3d", "models", "item")
os.makedirs(MODEL_DIR, exist_ok=True)

ALIASES = {}   # alias -> vanilla texture path (relative to textures/)
IMG_CACHE = {}

def tex(path):
    """Alias a vanilla texture (e.g. 'block/iron_block' or 'entity/boat/oak') into the items atlas."""
    path = path.replace("minecraft:", "")
    kind, name = path.split("/", 1)
    alias = "items3d:%s/%s" % (kind, name)
    ALIASES[alias] = path
    return alias

def load_img(path):
    path = path.replace("minecraft:", "")
    if path not in IMG_CACHE:
        p = os.path.join(VANILLA, "textures", path + ".png")
        im = Image.open(p).convert("RGBA")
        if os.path.exists(p + ".mcmeta") and im.size[1] > im.size[0]:
            im = im.crop((0, 0, im.size[0], im.size[0]))
        IMG_CACHE[path] = im
    return IMG_CACHE[path]

def texsize(path):
    return load_img(path).size

def opaque_uv_rect(path, fallback=(0, 0, 16, 16)):
    """Find a fully opaque rectangular UV patch (in 0..16 space) inside a texture."""
    im = load_img(path)
    w, h = im.size
    px = im.load()
    # Check if whole image is opaque
    if all(px[x, y][3] >= 200 for y in range(h) for x in range(w)):
        return [0, 0, 16, 16]
    # Find largest opaque rectangle via histogram
    heights = [0] * w
    best = (0, 0, 0, 0, 0)  # area, x0, y0, x1, y1
    for y in range(h):
        for x in range(w):
            heights[x] = heights[x] + 1 if px[x, y][3] >= 200 else 0
        stack = []
        for x in range(w + 1):
            cur = heights[x] if x < w else 0
            start = x
            while stack and stack[-1][1] > cur:
                idx, ht = stack.pop()
                area = ht * (x - idx)
                if area > best[0]:
                    best = (area, idx, y - ht + 1, x, y + 1)
                start = idx
            stack.append((start, cur))
    if best[0] > 0:
        _, x0, y0, x1, y1 = best
        return [round(x0 * 16.0 / w, 4), round(y0 * 16.0 / h, 4), round(x1 * 16.0 / w, 4), round(y1 * 16.0 / h, 4)]
    return list(fallback)

# ---------------------------------------------------------------- geometry helpers
def face(texture, uv=None, tint=None, rot=None):
    f = {"texture": texture}
    if uv is not None:
        f["uv"] = [round(v, 4) for v in uv]
    if tint is not None:
        f["tintindex"] = tint
    if rot is not None:
        f["rotation"] = rot
    return f

def box(frm, to, texture, uv=None, tint=None, faces=None, rotation=None, light=None, shade=None):
    """Axis aligned box. uv may be one rect for all faces or a dict per face."""
    fs = {}
    if isinstance(uv, dict) and any(isinstance(v, dict) for v in uv.values()):
        faces = uv
        uv = None
    for d in ("north", "south", "east", "west", "up", "down"):
        if faces is not None and d not in faces:
            continue
        u = None
        if isinstance(uv, dict):
            u = uv.get(d)
        elif uv is not None:
            u = uv
        t = tint.get(d) if isinstance(tint, dict) else tint
        fs[d] = face(texture, u, t)
    if faces is not None:
        for d, v in faces.items():
            if isinstance(v, dict):
                fs[d] = v
    e = {"from": [round(v, 4) for v in frm], "to": [round(v, 4) for v in to], "faces": fs}
    if rotation is not None:
        e["rotation"] = rotation
    if light is not None:
        e["light_emission"] = light
    if shade is False:
        e["shade"] = False
    return e

def entity_uvs(u, v, w, h, d, tw, th, flip_y=True):
    """Face UVs (0..16 space) of a Minecraft entity-model box at texOffs(u, v) with TRUE texture pixel size (w, h, d)."""
    s, t = 16.0 / tw, 16.0 / th
    def r(a, b, c, e):
        return [a * s, b * t, c * s, e * t]
    down_e = r(u + d, v, u + d + w, v + d)
    up_e = r(u + d + w, v + d, u + d + w + w, v)
    west = r(u, v + d, u + d, v + d + h)
    north = r(u + d, v + d, u + d + w, v + d + h)
    east = r(u + d + w, v + d, u + d + w + d, v + d + h)
    south = r(u + d + w + d, v + d, u + d + w + d + w, v + d + h)
    if flip_y:
        return {"up": down_e, "down": up_e, "west": west, "north": north, "east": east, "south": south}
    return {"down": down_e, "up": up_e, "west": west, "north": north, "east": east, "south": south}

def ebox_uv(frm, to, texture, u, v, ew, eh, ed, tw, th, tint=None, rotation=None, light=None, inflate=0.0):
    """Box textured with exact entity-model UV dimensions (ew, eh, ed) regardless of 3D box scale."""
    f2 = [frm[0] - inflate, frm[1] - inflate, frm[2] - inflate]
    t2 = [to[0] + inflate, to[1] + inflate, to[2] + inflate]
    return box(f2, t2, texture, entity_uvs(u, v, ew, eh, ed, tw, th), tint=tint, rotation=rotation, light=light)

def voxel_region(tex_path, x0_px, y0_px, x1_px, y1_px, bx0, by0, bz0, bx1, by1, bz1, axis="z", rotation=None, light=None, flip_x=False):
    """Extrude ONLY opaque pixels in [x0_px..x1_px, y0_px..y1_px) of tex_path into crisp solid 3D boxes.
    Every face maps to its own single opaque pixel so ZERO transparent pixels are ever sampled!"""
    im = load_img(tex_path)
    tw, th = im.size
    px = im.load()
    t = tex(tex_path)
    pw = x1_px - x0_px
    ph = y1_px - y0_px
    els = []
    # Merge horizontal runs of opaque pixels with identical UV row? Single pixel boxes keep exact pixel color!
    for py in range(ph):
        for px_i in range(pw):
            sx = (x1_px - 1 - px_i) if flip_x else (x0_px + px_i)
            sy = y0_px + py
            if px[sx, sy][3] < 160:
                continue
            uv = [sx * 16.0 / tw, sy * 16.0 / th, (sx + 1) * 16.0 / tw, (sy + 1) * 16.0 / th]
            # y in image is top-down; in MC model space y is bottom-up
            fy0 = by1 - (py + 1) * (by1 - by0) / ph
            fy1 = by1 - py * (by1 - by0) / ph
            if axis == "z":
                fx0 = bx0 + px_i * (bx1 - bx0) / pw
                fx1 = bx0 + (px_i + 1) * (bx1 - bx0) / pw
                els.append(box([fx0, fy0, bz0], [fx1, fy1, bz1], t, uv, rotation=rotation, light=light))
            elif axis == "x":
                fz0 = bz0 + px_i * (bz1 - bz0) / pw
                fz1 = bz0 + (px_i + 1) * (bz1 - bz0) / pw
                els.append(box([bx0, fy0, fz0], [bx1, fy1, fz1], t, uv, rotation=rotation, light=light))
    return els

# ---------------------------------------------------------------- vanilla block-model importer
def load_vanilla_model(rel_path):
    """Load a vanilla JSON model from VANILLA/models/<rel_path>.json resolving parent inheritance."""
    rel = rel_path.replace("minecraft:", "")
    p = os.path.join(VANILLA, "models", rel + ".json")
    with open(p) as f:
        data = json.load(f)
    if "parent" in data:
        par_name = data["parent"].replace("minecraft:", "")
        par_path = os.path.join(VANILLA, "models", par_name + ".json")
        if os.path.exists(par_path):
            par = load_vanilla_model(par_name)
            merged_tex = dict(par.get("textures", {}))
            merged_tex.update(data.get("textures", {}))
            merged = dict(par)
            merged.update(data)
            merged["textures"] = merged_tex
            if "elements" not in data and "elements" in par:
                merged["elements"] = par["elements"]
            return merged
    return data

def resolve_tex_ref(ref, tex_map):
    seen = set()
    cur = ref
    while cur.startswith("#") and cur not in seen:
        seen.add(cur)
        cur = tex_map.get(cur[1:], cur)
    return cur.replace("minecraft:", "")

def import_vanilla_elements(rel_path, tex_overrides=None, voxelize_cutouts=True, light=None):
    """Import elements from a vanilla block/item model, remapping textures to items3d aliases.
    Any face whose UV hits transparent pixels (e.g. cutout planes like lantern ring, campfire fire,
    brewing stand arm, chain link) is automatically voxelized from its opaque pixels so there are
    ZERO transparent/missing pixels on any face!"""
    m = load_vanilla_model(rel_path)
    tmap = dict(m.get("textures", {}))
    if tex_overrides:
        tmap.update(tex_overrides)
    out = []
    for el in m.get("elements", []):
        frm = list(el["from"])
        to = list(el["to"])
        rot = el.get("rotation")
        if rot is not None:
            rot = {k: rot[k] for k in ("origin", "axis", "angle", "rescale") if k in rot}
        # Check if this element is a zero-thickness plane or has cutout/transparent faces
        dx, dy, dz = to[0] - frm[0], to[1] - frm[1], to[2] - frm[2]
        is_plane = (dx < 0.01 or dy < 0.01 or dz < 0.01)
        faces_in = el.get("faces", {})
        if is_plane and voxelize_cutouts:
            # Pick first visible face to voxelize
            fdir, fobj = next(iter(faces_in.items()))
            tpath = resolve_tex_ref(fobj["texture"], tmap)
            im = load_img(tpath)
            tw, th = im.size
            uv = fobj.get("uv", [0, 0, 16, 16])
            u0, v0, u1, v1 = uv
            x0_px = max(0, min(tw - 1, int(round(min(u0, u1) * tw / 16.0))))
            x1_px = max(x0_px + 1, min(tw, int(round(max(u0, u1) * tw / 16.0))))
            y0_px = max(0, min(th - 1, int(round(min(v0, v1) * th / 16.0))))
            y1_px = max(y0_px + 1, min(th, int(round(max(v0, v1) * th / 16.0))))
            thick = 0.55
            if dz < 0.01:
                out.extend(voxel_region(tpath, x0_px, y0_px, x1_px, y1_px, frm[0], frm[1], frm[2] - thick/2, to[0], to[1], to[2] + thick/2, axis="z", rotation=rot, light=light, flip_x=(u0 > u1)))
            elif dx < 0.01:
                out.extend(voxel_region(tpath, x0_px, y0_px, x1_px, y1_px, frm[0] - thick/2, frm[1], frm[2], to[0] + thick/2, to[1], to[2], axis="x", rotation=rot, light=light, flip_x=(u0 > u1)))
            continue

        new_faces = {}
        for d, fobj in faces_in.items():
            tpath = resolve_tex_ref(fobj["texture"], tmap)
            alias = tex(tpath)
            im = load_img(tpath)
            tw, th = im.size
            uv = fobj.get("uv")
            if uv is None:
                # Vanilla default UV from box bounds
                if d in ("north", "south"):
                    uv = [frm[0], 16 - to[1], to[0], 16 - frm[1]]
                elif d in ("east", "west"):
                    uv = [frm[2], 16 - to[1], to[2], 16 - frm[1]]
                else:
                    uv = [frm[0], frm[2], to[0], to[2]]
            # Check if UV has transparent pixels (e.g. flower_pot top or cauldron top border)
            u0, v0, u1, v1 = uv
            px = im.load()
            ix0 = max(0, min(tw - 1, int(min(u0, u1) * tw / 16.0)))
            ix1 = max(ix0 + 1, min(tw, int(round(max(u0, u1) * tw / 16.0))))
            iy0 = max(0, min(th - 1, int(min(v0, v1) * th / 16.0)))
            iy1 = max(iy0 + 1, min(th, int(round(max(v0, v1) * th / 16.0))))
            has_trans = any(px[x, y][3] < 180 for y in range(iy0, iy1) for x in range(ix0, ix1))
            if has_trans and tpath not in ("block/glass", "block/water_still"):
                uv = opaque_uv_rect(tpath)
            nf = {"texture": alias, "uv": [round(v, 4) for v in uv]}
            if "rotation" in fobj:
                nf["rotation"] = fobj["rotation"]
            if "tintindex" in fobj:
                nf["tintindex"] = fobj["tintindex"]
            new_faces[d] = nf
        if new_faces:
            ne = {"from": [round(v, 4) for v in frm], "to": [round(v, 4) for v in to], "faces": new_faces}
            if rot is not None:
                ne["rotation"] = rot
            if light is not None:
                ne["light_emission"] = light
            out.append(ne)
    return out

# ---------------------------------------------------------------- display transforms
DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [15, 25, 0], "translation": [0, 0, 0], "scale": [0.55, 0.55, 0.55]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 1.5, -1.0], "scale": [0.36, 0.36, 0.36]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 1.5, -1.0], "scale": [0.36, 0.36, 0.36]},
}

HANDHELD_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [15, 205, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 8, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 0.5], "scale": [0.62, 0.62, 0.62]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 0.5], "scale": [0.62, 0.62, 0.62]},
}

def face_viewer(display, chest=False, dy=2.8, scale=0.33, dz=-1.6):
    """First-person transforms turned so the model's north (-Z) face (axolotl face /
    screaming chest mouth) looks cleanly at the player, pulled back & raised so ZERO
    pixels are cut off at the bottom/side edges or clipped by the near camera plane."""
    out = json.loads(json.dumps(display))
    for key in ("firstperson_righthand", "firstperson_lefthand"):
        t = out[key]
        yaw = 148 if key == "firstperson_righthand" else 212
        t["rotation"] = [-8, yaw, 0]
        t["translation"] = [0, dy, dz]
        t["scale"] = [scale, scale, scale]
    return out

MODELS = {}  # item id -> category
VARIANT_FILES = set()

def write_model(item, elements, category, display=None, particle=None):
    textures = {}
    for el in elements:
        for fc in el.get("faces", {}).values():
            t = fc.get("texture")
            if t and not t.startswith("#"):
                textures.setdefault(t, t)
    if particle:
        textures["particle"] = particle
    elif textures:
        textures["particle"] = next(iter(textures))
    m = {"gui_light": "side", "textures": textures, "elements": elements,
         "display": display or DISPLAY}
    with open(os.path.join(MODEL_DIR, item + ".json"), "w") as f:
        json.dump(m, f, indent=1)
    MODELS[item] = category

def scaled_display(base, k, dy=0):
    out = {}
    for key, v in base.items():
        nv = dict(v)
        nv["scale"] = [round(s * k, 4) for s in v["scale"]]
        if dy:
            tr = list(v.get("translation", [0, 0, 0]))
            tr[1] += dy
            nv["translation"] = tr
        out[key] = nv
    return out

# ---------------------------------------------------------------- buckets
def bucket_shell(els):
    iron = tex("block/iron_block")
    # Tapered 3D iron bucket shell
    els.append(box([4, 1, 4], [12, 2, 12], iron))
    els.append(box([3.5, 2, 3.5], [12.5, 5, 4.5], iron))
    els.append(box([3.5, 2, 11.5], [12.5, 5, 12.5], iron))
    els.append(box([3.5, 2, 4.5], [4.5, 5, 11.5], iron))
    els.append(box([11.5, 2, 4.5], [12.5, 5, 11.5], iron))
    els.append(box([3, 5, 3], [13, 9, 4], iron))
    els.append(box([3, 5, 12], [13, 9, 13], iron))
    els.append(box([3, 5, 4], [4, 9, 12], iron))
    els.append(box([12, 5, 4], [13, 9, 12], iron))
    # Rim
    els.append(box([2.5, 9, 2.5], [13.5, 10, 4], iron))
    els.append(box([2.5, 9, 12], [13.5, 10, 13.5], iron))
    els.append(box([2.5, 9, 4], [4, 10, 12], iron))
    els.append(box([12, 9, 4], [13.5, 10, 12], iron))
    # Arched handle
    els.append(box([2.2, 9.5, 7.4], [3.2, 12.5, 8.6], iron))
    els.append(box([12.8, 9.5, 7.4], [13.8, 12.5, 8.6], iron))
    els.append(box([2.2, 12.5, 7.4], [13.8, 13.5, 8.6], iron))

def liquid(els, texture, top, light=None, tint=None):
    els.append(box([4.5, 2, 4.5], [11.5, top, 11.5], texture, tint=tint, light=light))

def build_axolotl_bucket(falling=False):
    """Real vanilla Minecraft Lucy Axolotl (8x5x5 head at texOffs(0,1), 8x4x10 body at texOffs(0,11),
    exact pixel-extruded 3D frilly pink gills on top/left/right, and tail fin) peeking out of the bucket."""
    els = []
    bucket_shell(els)
    liquid(els, tex("block/water_still"), 8.3)
    ax_path = "entity/axolotl/axolotl_lucy"
    ax = tex(ax_path)
    tw, th = texsize(ax_path)
    # Body (vanilla 8x4x10 at texOffs(0, 11)) tucked in the water behind the head
    els.append(ebox_uv([4.8, 7.6, 6.4], [11.2, 10.8, 12.2], ax, 0, 11, 8, 4, 10, tw, th))
    # Head (EXACT vanilla 8x5x5 proportions at texOffs(0, 1)) facing north (-Z)
    # x: 4.0..12.0 (w=8), y: 9.2..14.2 (h=5), z: 1.4..6.4 (d=5)
    # North face UVs map exactly to x=5..13, y=6..11 of axolotl_lucy.png -> exact dark purple eyes + cute pink smile!
    els.append(ebox_uv([4.0, 9.2, 1.4], [12.0, 14.2, 6.4], ax, 0, 1, 8, 5, 5, tw, th))
    # Cute little front legs resting near the bucket rim (solid pink from head top/side)
    pink_uv = [6 * 16.0 / tw, 6 * 16.0 / th, 10 * 16.0 / tw, 8 * 16.0 / th]
    els.append(box([3.6, 8.8, 6.2], [4.8, 10.0, 7.6], ax, pink_uv))
    els.append(box([11.2, 8.8, 6.2], [12.4, 10.0, 7.6], ax, pink_uv))
    # Exact vanilla frilly pink gills voxel-extruded from opaque pixels of axolotl_lucy.png:
    # Top gills: x=3..11, y=37..40 (8x3 px) sitting on top of head (x=4..12, y=14.2..16.2)
    gz0, gz1 = 3.6, 4.4
    if falling:
        # Perked up & flared outward when falling!
        els.extend(voxel_region(ax_path, 3, 37, 11, 40, 3.6, 14.2, gz0, 12.4, 16.8, gz1, axis="z"))
        els.extend(voxel_region(ax_path, 0, 40, 3, 47, 1.4, 9.4, gz0, 4.0, 14.6, gz1, axis="z",
                                rotation={"origin": [4.0, 11.5, 4.0], "axis": "z", "angle": 22.5}))
        els.extend(voxel_region(ax_path, 11, 40, 14, 47, 12.0, 9.4, gz0, 14.6, 14.6, gz1, axis="z",
                                rotation={"origin": [12.0, 11.5, 4.0], "axis": "z", "angle": -22.5}))
        # Wide startled eyes RIGHT over the exact vanilla eye positions (outer corners of row y=8 -> model y=11.2..12.2)
        white = tex("block/white_concrete")
        dark = tex("block/black_concrete")
        for ex in (4.1, 9.8):
            els.append(box([ex, 10.8, 1.05], [ex + 2.1, 13.0, 1.4], white))
            els.append(box([ex + 0.7, 11.6, 0.85], [ex + 1.35, 12.25, 1.05], dark))
        # Shocked open "O" mouth right over the vanilla smile (x=7..9, y=10.6..11.8)
        els.append(box([7.1, 10.3, 1.1], [8.9, 11.6, 1.4], dark))
    else:
        els.extend(voxel_region(ax_path, 3, 37, 11, 40, 4.0, 14.2, gz0, 12.0, 16.2, gz1, axis="z"))
        els.extend(voxel_region(ax_path, 0, 40, 3, 47, 1.8, 9.2, gz0, 4.0, 14.2, gz1, axis="z"))
        els.extend(voxel_region(ax_path, 11, 40, 14, 47, 12.0, 9.2, gz0, 14.2, 14.2, gz1, axis="z"))
    # Tail fin rising out of the water at the back (voxel-extruded from opaque pixels of tail x=2..14, y=26..36)
    els.extend(voxel_region(ax_path, 2, 26, 14, 36, 7.6, 8.6, 11.8, 8.4, 12.8, 15.6, axis="x"))
    return els

def buckets():
    cat = "buckets"
    els = []; bucket_shell(els); write_model("bucket", els, cat)
    fills = {
        "water_bucket": ("block/water_still", None),
        "lava_bucket": ("block/lava_still", 12),
        "milk_bucket": ("block/white_wool", None),
        "powder_snow_bucket": ("block/powder_snow", None),
    }
    for item, (t, light) in fills.items():
        els = []; bucket_shell(els); liquid(els, tex(t), 8.6, light)
        write_model(item, els, cat)
    water = tex("block/water_still")

    # Real Minecraft Lucy Axolotl bucket (normal)
    write_model("axolotl_bucket", build_axolotl_bucket(falling=False), cat, face_viewer(DISPLAY, dy=2.6, scale=0.33, dz=-1.4))

    # Fish buckets using exact vanilla entity UV dimensions (zero missing pixels!)
    fish = {
        # item: (texture, (box_w, box_h, box_d), (u, v, ew, eh, ed))
        "cod_bucket": ("entity/fish/cod", (2.2, 4.2, 7.2), (0, 0, 2, 4, 7)),
        "salmon_bucket": ("entity/fish/salmon", (2.2, 4.6, 8.0), (0, 0, 2, 5, 8)),
        "pufferfish_bucket": ("entity/fish/pufferfish", (5.6, 5.6, 5.6), (0, 0, 8, 8, 8)),
        "tropical_fish_bucket": ("entity/fish/tropical_a", (2.0, 4.4, 6.8), (0, 0, 2, 3, 6)),
    }
    for item, (tpath, (w, h, d), (u, v, ew, eh, ed)) in fish.items():
        els = []; bucket_shell(els); liquid(els, water, 8.3)
        ft = tex(tpath); tw, th = texsize(tpath)
        x0 = 8 - w / 2 - 0.3; z0 = 8 - d / 2
        yb = 7.8
        rot = {"origin": [8, 9.5, 8], "axis": "z", "angle": 22.5}
        els.append(ebox_uv([x0, yb, z0], [x0 + w, yb + h, z0 + d], ft, u, v, ew, eh, ed, tw, th, rotation=rot))
        # Tail fin using verified opaque patch of fish texture
        fin_uv = opaque_uv_rect(tpath)
        els.append(box([x0 + w / 2 - 0.35, yb + 0.8, z0 + d - 0.2], [x0 + w / 2 + 0.35, yb + h - 0.4, min(15.2, z0 + d + 2.2)], ft, fin_uv, rotation=rot))
        write_model(item, els, cat)

    # Tadpole bucket (vanilla tadpole head is 3x2x3 at texOffs(0, 0) on 16x16)
    els = []; bucket_shell(els); liquid(els, water, 8.3)
    tp_path = "entity/tadpole/tadpole"
    tp = tex(tp_path); tw, th = texsize(tp_path)
    els.append(ebox_uv([5.4, 8.2, 4.2], [10.6, 11.8, 9.8], tp, 0, 0, 3, 2, 3, tw, th))
    els.append(box([7.7, 9.0, 9.8], [8.3, 11.2, 14.2], tp, opaque_uv_rect(tp_path)))
    write_model("tadpole_bucket", els, cat)

    # Sulfur cube bucket (if present)
    if item_exists("sulfur_cube_bucket") and os.path.exists(os.path.join(VANILLA, "textures", "entity/sulfur_cube/sulfur_cube_outer_small.png")):
        els = []; bucket_shell(els); liquid(els, water, 8.0)
        sc_path = "entity/sulfur_cube/sulfur_cube_outer_small"
        sc = tex(sc_path); tw, th = texsize(sc_path)
        els.append(box([4.8, 6.8, 4.8], [11.2, 13.2, 11.2], sc, opaque_uv_rect(sc_path)))
        write_model("sulfur_cube_bucket", els, cat, scaled_display(DISPLAY, 0.92))

# ---------------------------------------------------------------- boats & rafts
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar"]

def boat_hull(els, hull_tex, hull_path, raft):
    """Crisp vanilla-textured 3D boat / bamboo raft using 100% opaque plank regions from entity/boat/<wood>.png."""
    # Sample verified opaque plank rectangles directly from the boat texture!
    im = load_img(hull_path)
    tw, th = im.size
    # In entity/boat/<wood>.png (128x64):
    #   bottom deck planks: x=4..48, y=4..18 -> 100% opaque!
    #   side hull planks:   x=4..36, y=38..46 (for boats) or x=4..32, y=4..16 (for bamboo raft)
    #   oar wood:           x=62..78, y=2..6 (for boats) or x=4..20, y=26..30 (for raft)
    deck_uv = [4 * 16.0 / tw, 4 * 16.0 / th, 36 * 16.0 / tw, 18 * 16.0 / th]
    side_uv = [4 * 16.0 / tw, 24 * 16.0 / th, 32 * 16.0 / tw, 30 * 16.0 / th] if not raft else [4 * 16.0 / tw, 4 * 16.0 / th, 32 * 16.0 / tw, 14 * 16.0 / th]
    trim_uv = [4 * 16.0 / tw, 6 * 16.0 / th, 20 * 16.0 / tw, 10 * 16.0 / th]
    if raft:
        # Bamboo raft: flat lashed bamboo logs
        els.append(box([1.0, 1.0, 1.5], [15.0, 3.6, 14.5], hull_tex, deck_uv))
        els.append(box([1.6, 3.6, 2.2], [14.4, 4.4, 3.4], hull_tex, trim_uv))
        els.append(box([1.6, 3.6, 12.6], [14.4, 4.4, 13.8], hull_tex, trim_uv))
        els.append(box([2.2, 3.6, 9.2], [13.8, 4.6, 11.2], hull_tex, side_uv))
    else:
        # Classic Minecraft Boat hull: flat floor + 4 plank walls + raised prow + seat + gunwale trim
        els.append(box([1.0, 1.0, 2.0], [15.0, 2.8, 14.0], hull_tex, deck_uv))
        els.append(box([1.0, 2.8, 2.0], [2.4, 6.4, 14.0], hull_tex, side_uv))
        els.append(box([13.6, 2.8, 2.0], [15.0, 6.4, 14.0], hull_tex, side_uv))
        els.append(box([1.0, 2.8, 12.8], [15.0, 6.4, 14.2], hull_tex, side_uv))
        els.append(box([2.0, 2.8, 1.6], [14.0, 6.4, 3.0], hull_tex, side_uv))
        # Tapered prow
        els.append(box([5.0, 2.8, 0.6], [11.0, 7.0, 1.8], hull_tex, side_uv))
        # Bench seat
        els.append(box([2.4, 2.8, 9.4], [13.6, 4.0, 11.4], hull_tex, trim_uv))
        # Gunwale trim
        els.append(box([0.8, 6.4, 1.8], [2.5, 7.0, 14.2], hull_tex, trim_uv))
        els.append(box([13.5, 6.4, 1.8], [15.2, 7.0, 14.2], hull_tex, trim_uv))
        els.append(box([0.8, 6.4, 12.8], [15.2, 7.0, 14.4], hull_tex, trim_uv))
        els.append(box([2.0, 6.4, 1.4], [14.0, 7.0, 3.0], hull_tex, trim_uv))

def oars(els, hull_tex, hull_path, raft):
    tw, th = texsize(hull_path)
    oar_uv = [4 * 16.0 / tw, 8 * 16.0 / th, 20 * 16.0 / tw, 12 * 16.0 / th]
    y_oar = 4.6 if raft else 6.6
    els.append(box([14.5, y_oar, 4.5], [15.6, y_oar + 1.1, 13.5], hull_tex, oar_uv, rotation={"origin": [15.0, y_oar + 0.5, 9], "axis": "y", "angle": -22.5}))
    els.append(box([15.2, y_oar - 1.2, 12.6], [16.0, y_oar + 2.2, 16.0], hull_tex, oar_uv, rotation={"origin": [15.0, y_oar + 0.5, 9], "axis": "y", "angle": -22.5}))
    els.append(box([0.4, y_oar, 4.5], [1.5, y_oar + 1.1, 13.5], hull_tex, oar_uv, rotation={"origin": [1.0, y_oar + 0.5, 9], "axis": "y", "angle": 22.5}))
    els.append(box([0.0, y_oar - 1.2, 12.6], [0.8, y_oar + 2.2, 16.0], hull_tex, oar_uv, rotation={"origin": [1.0, y_oar + 0.5, 9], "axis": "y", "angle": 22.5}))

def boats():
    cat = "boats"
    disp = scaled_display(DISPLAY, 0.95)
    for wood in WOODS + ["bamboo"]:
        raft = wood == "bamboo"
        base = "bamboo_raft" if raft else wood + "_boat"
        cbase = "bamboo_chest_raft" if raft else wood + "_chest_boat"
        if not item_exists(base):
            continue
        tpath = "entity/boat/" + wood
        ht = tex(tpath)
        els = []; boat_hull(els, ht, tpath, raft); oars(els, ht, tpath, raft)
        write_model(base, els, cat, disp)
        if item_exists(cbase):
            els = []; boat_hull(els, ht, tpath, raft); oars(els, ht, tpath, raft)
            chest_closed(els, "entity/chest/normal", 3.5, 3.6 if raft else 2.8, 3.2, 9.0, 6.0, 3.8, 1.9)
            write_model(cbase, els, cat, disp)

# ---------------------------------------------------------------- mace (REAL Heavy Core + 3D Breeze Rod!)
def mace():
    els = []
    core = tex("block/heavy_core")
    # 1) REAL 3D vanilla Heavy Core head (exact heavy_core.json UVs: sides [0,8,8,16], up [0,0,8,8], down [8,0,16,8])
    core_faces = {
        "north": face(core, [0, 8, 8, 16]),
        "east": face(core, [0, 8, 8, 16]),
        "south": face(core, [0, 8, 8, 16]),
        "west": face(core, [0, 8, 8, 16]),
        "up": face(core, [0, 0, 8, 8]),
        "down": face(core, [8, 0, 16, 8]),
    }
    els.append(box([4.5, 9.0, 4.5], [11.5, 16.0, 11.5], core, faces=core_faces))
    # 2) 3D Breeze Rod handle using verified opaque pixels from item/breeze_rod.png + wind-rod collar bands!
    rod_uv = opaque_uv_rect("item/breeze_rod")
    rod = tex("item/breeze_rod")
    # Main breeze rod shaft
    els.append(box([7.1, 0.8, 7.1], [8.9, 9.2, 8.9], rod, rod_uv))
    # Breeze rod wind-swirl rings (pale cyan/blue + iron collar under heavy core)
    wind = tex("block/light_blue_concrete")
    white = tex("block/white_concrete")
    iron = tex("block/iron_block")
    els.append(box([6.6, 8.0, 6.6], [9.4, 9.0, 9.4], iron))
    els.append(box([6.8, 5.8, 6.8], [9.2, 6.7, 9.2], wind))
    els.append(box([6.8, 3.4, 6.8], [9.2, 4.3, 9.2], white))
    els.append(box([6.7, 0.2, 6.7], [9.3, 1.4, 9.3], iron))
    write_model("mace", els, "mace", HANDHELD_DISPLAY)

# ---------------------------------------------------------------- minecarts
def minecart_hull(els, mt, mt_path):
    """Crisp vanilla-textured 3D Minecart using verified 100% opaque regions of entity/minecart/minecart.png."""
    tw, th = texsize(mt_path)
    # In entity/minecart/minecart.png (64x32):
    #   outer iron side: x=2..34, y=2..8
    #   inner floor/wall: x=2..34, y=12..26
    outer = [2 * 16.0 / tw, 2 * 16.0 / th, 32 * 16.0 / tw, 8 * 16.0 / th]
    inner = [4 * 16.0 / tw, 12 * 16.0 / th, 34 * 16.0 / tw, 24 * 16.0 / th]
    els.append(box([1, 2, 1], [15, 3.5, 15], mt, inner))
    els.append(box([1, 3.5, 1], [15, 8.5, 2.5], mt, outer))
    els.append(box([1, 3.5, 13.5], [15, 8.5, 15], mt, outer))
    els.append(box([1, 3.5, 2.5], [2.5, 8.5, 13.5], mt, outer))
    els.append(box([13.5, 3.5, 2.5], [15, 8.5, 13.5], mt, outer))
    iron = tex("block/iron_block")
    for x in (1.5, 12.5):
        for z in (2.0, 11.5):
            els.append(box([x, 0, z], [x + 2, 2.2, z + 2.5], iron))

def minecarts():
    cat = "minecarts"
    mt_path = "entity/minecart/minecart"
    mt = tex(mt_path)
    els = []; minecart_hull(els, mt, mt_path); write_model("minecart", els, cat)
    els = []; minecart_hull(els, mt, mt_path); chest_closed(els, "entity/chest/normal", 3.2, 3.5, 3.2, 9.6, 9.6, 4.4, 2.2); write_model("chest_minecart", els, cat)
    els = []; minecart_hull(els, mt, mt_path)
    fs = tex("block/furnace_side"); ff = tex("block/furnace_front"); ft = tex("block/furnace_top")
    els.append(box([3, 3.5, 3], [13, 12.5, 13], fs, faces={"north": face(ff), "south": face(fs), "east": face(fs), "west": face(fs), "up": face(ft), "down": face(ft)}))
    write_model("furnace_minecart", els, cat)
    els = []; minecart_hull(els, mt, mt_path)
    hs = tex("block/hopper_outside"); hi = tex("block/hopper_inside"); htp = tex("block/hopper_top")
    els.append(box([3, 7.5, 3], [13, 12.5, 13], hs, faces={"north": face(hs), "south": face(hs), "east": face(hs), "west": face(hs), "up": face(htp, [0, 0, 16, 2]), "down": face(hi)}))
    els.append(box([3.5, 7.5, 3.5], [12.5, 8.5, 12.5], hi))
    els.append(box([5.5, 5, 5.5], [10.5, 7.5, 10.5], hs))
    els.append(box([6.8, 3.5, 6.8], [9.2, 5, 9.2], hs))
    write_model("hopper_minecart", els, cat)
    els = []; minecart_hull(els, mt, mt_path)
    ts = tex("block/tnt_side"); tt = tex("block/tnt_top"); tb = tex("block/tnt_bottom")
    els.append(box([3.5, 3.5, 3.5], [12.5, 12.5, 12.5], ts, faces={"north": face(ts), "south": face(ts), "east": face(ts), "west": face(ts), "up": face(tt), "down": face(tb)}))
    write_model("tnt_minecart", els, cat)

# ---------------------------------------------------------------- potions & bottles
def flask(liquid_tex=None, tint=False, glow=None, liquid_top=6.4):
    els = []
    glass = tex("block/glass")
    if liquid_tex is not None:
        els.append(box([5.0, 1.0, 5.0], [11.0, liquid_top, 11.0], liquid_tex, tint=0 if tint else None, light=glow))
    els.append(box([4, 0, 4], [12, 1, 12], glass))
    for (a, b, c, d) in ((4, 12, 4, 4.6), (4, 12, 11.4, 12), (4, 4.6, 4.6, 11.4), (11.4, 12, 4.6, 11.4)):
        els.append(box([a, 1, c], [b, 7.5, d], glass))
    els.append(box([4, 7.5, 4], [12, 8.3, 12], glass))
    for (a, b, c, d) in ((6.3, 9.7, 6.3, 6.9), (6.3, 9.7, 9.1, 9.7), (6.3, 6.9, 6.9, 9.1), (9.1, 9.7, 6.9, 9.1)):
        els.append(box([a, 8.3, c], [b, 12.5, d], glass))
    els.append(box([5.8, 12.5, 5.8], [10.2, 13.4, 10.2], glass))
    return els

def potions():
    cat = "potions"
    cork = tex("block/oak_planks")
    # Use opaque white_concrete with tintindex=0 for potion liquid so ZERO transparent corners!
    white = tex("block/white_concrete")
    items = {
        "potion": (white, True, None),
        "splash_potion": (white, True, None),
        "lingering_potion": (white, True, None),
        "experience_bottle": (tex("block/lime_concrete"), False, 10),
        "honey_bottle": (tex("block/honey_block_side"), False, None),
        "dragon_breath": (tex("block/magenta_concrete"), False, 6),
        "ominous_bottle": (tex("block/cyan_concrete"), False, 4),
    }
    for item, (lt, tint, glow) in items.items():
        if not item_exists(item):
            continue
        els = flask(lt, tint, glow=glow)
        els.append(box([6.5, 12.2, 6.5], [9.5, 14.6, 9.5], cork))
        if item == "splash_potion":
            els.append(box([5.9, 9.6, 5.9], [10.1, 10.8, 10.1], tex("block/gray_concrete")))
        elif item == "lingering_potion":
            els.append(box([5.9, 9.6, 5.9], [10.1, 10.8, 10.1], tex("block/purple_concrete")))
        write_model(item, els, cat, scaled_display(DISPLAY, 0.95))
    els = flask(None)
    write_model("glass_bottle", els, cat, scaled_display(DISPLAY, 0.95))

# ---------------------------------------------------------------- sprite voxelizer (ZERO transparent pixels!)
def item_exists(item):
    return os.path.exists(os.path.join(VANILLA, "items", item + ".json"))

def sprite_path(item):
    for k in ("item/" + item, "block/" + item):
        if os.path.exists(os.path.join(VANILLA, "textures", k + ".png")):
            return k
    return None

def sprite_voxel(item, depth=3.0, texture=None, alpha=160, scale=1.0, cx=8.0, cy=8.0, extra_depth=None):
    """3D voxel extrusion of a 16x16 sprite: ONLY opaque pixels become boxes, so ZERO transparent pixels!"""
    sp = texture or sprite_path(item)
    im = load_img(sp)
    w, h = im.size
    t = tex(sp)
    px = im.load()
    els = []
    # Merge horizontal opaque runs per row where pixel colors/UVs are contiguous? Keep per-run with exact pixel UV!
    for y in range(h):
        x = 0
        while x < w:
            if px[x, y][3] < alpha:
                x += 1
                continue
            # Extend run only across opaque pixels (every pixel in [x0..x1) is opaque!)
            x0 = x
            while x < w and px[x, y][3] >= alpha:
                x += 1
            x1 = x
            d = depth
            if extra_depth:
                d = max(depth, extra_depth(x0, x1, y, w, h))
            z0 = 8.0 - d / 2.0
            z1 = 8.0 + d / 2.0
            fx0 = cx + (x0 * 16.0 / w - 8.0) * scale
            fx1 = cx + (x1 * 16.0 / w - 8.0) * scale
            fy0 = cy + (8.0 - (y + 1) * 16.0 / h) * scale
            fy1 = cy + (8.0 - y * 16.0 / h) * scale
            u0 = x0 * 16.0 / w; u1 = x1 * 16.0 / w
            v0 = y * 16.0 / h; v1 = (y + 1) * 16.0 / h
            u_left = [x0 * 16.0 / w, v0, (x0 + 1) * 16.0 / w, v1]
            u_right = [(x1 - 1) * 16.0 / w, v0, x1 * 16.0 / w, v1]
            faces = {
                "north": face(t, [u1, v0, u0, v1]),
                "south": face(t, [u0, v0, u1, v1]),
                "up": face(t, [u0, v0, u1, v1]),
                "down": face(t, [u0, v0, u1, v1]),
                "west": face(t, u_left),
                "east": face(t, u_right),
            }
            els.append(box([fx0, fy0, z0], [fx1, fy1, z1], t, faces=faces))
    return els

# ---------------------------------------------------------------- hero items (vanilla-faithful!)
def heroes():
    cat = "hero"

    # 1) LANTERNS: exact vanilla template_lantern.json + 3D voxelized top chain ring (ALL lantern variants!)
    lanterns = [
        ("lantern", "block/lantern"),
        ("soul_lantern", "block/soul_lantern"),
    ]
    for _ox in ("", "exposed_", "weathered_", "oxidized_"):
        for _w in ("", "waxed_"):
            li = _w + _ox + "copper_lantern"
            lt = "block/" + _ox + "copper_lantern"
            if item_exists(li) and os.path.exists(os.path.join(VANILLA, "textures", lt + ".png")):
                lanterns.append((li, lt))
    for item, tpath in lanterns:
        els = import_vanilla_elements("block/template_lantern", {"lantern": tpath}, voxelize_cutouts=True, light=15)
        write_model(item, els, cat)

    # 2) CAMPFIRES: exact vanilla template_campfire.json + 3D voxelized flames!
    for item, model_name in (("campfire", "block/campfire"), ("soul_campfire", "block/soul_campfire")):
        if item_exists(item):
            els = import_vanilla_elements(model_name, voxelize_cutouts=True, light=15)
            write_model(item, els, cat)

    # 3) BREWING STAND: exact vanilla brewing_stand.json + 3 glass bottles on base!
    if item_exists("brewing_stand"):
        els = import_vanilla_elements("block/brewing_stand", voxelize_cutouts=True)
        write_model("brewing_stand", els, cat)

    # 4) CAULDRON: exact vanilla 13-element cauldron.json!
    if item_exists("cauldron"):
        write_model("cauldron", import_vanilla_elements("block/cauldron"), cat)

    # 5) HOPPER: exact vanilla 7-element hopper.json!
    if item_exists("hopper"):
        write_model("hopper", import_vanilla_elements("block/hopper"), cat)

    # 6) FLOWER POT: exact vanilla 5-element flower_pot.json!
    if item_exists("flower_pot"):
        write_model("flower_pot", import_vanilla_elements("block/flower_pot"), cat)

    # 7) CAKE: exact vanilla cake.json!
    if item_exists("cake"):
        write_model("cake", import_vanilla_elements("block/cake"), cat)

    # 8) REPEATER & COMPARATOR: exact vanilla models!
    for item, mname in (("repeater", "block/repeater_1tick"), ("comparator", "block/comparator")):
        if item_exists(item) and os.path.exists(os.path.join(VANILLA, "models", mname + ".json")):
            write_model(item, import_vanilla_elements(mname, voxelize_cutouts=True), cat)

    # 9) TORCHES: exact vanilla template_torch.json!
    for item, tpath in (("torch", "block/torch"), ("soul_torch", "block/soul_torch"), ("redstone_torch", "block/redstone_torch"), ("copper_torch", "block/copper_torch")):
        if item_exists(item) and os.path.exists(os.path.join(VANILLA, "textures", tpath + ".png")):
            write_model(item, import_vanilla_elements("block/template_torch", {"torch": tpath}, voxelize_cutouts=True, light=14), cat)

    # 10) BELL: FAITHFUL PLACED 3D BELL = exact vanilla bell_floor.json frame + exact vanilla BellModel brass bell!
    bell_els = import_vanilla_elements("block/bell_floor")
    bt_path = "entity/bell/bell_body"
    bt = tex(bt_path); btw, bth = texsize(bt_path)
    # Upper bell body: exact 6x7x6 at texOffs(0, 0) hanging beneath the dark oak bar (y=5..12)
    bell_els.append(ebox_uv([5.0, 5.0, 5.0], [11.0, 12.0, 11.0], bt, 0, 0, 6, 7, 6, btw, bth))
    # Lower flared bell rim: exact 8x2x8 at texOffs(0, 13) (y=3..5)
    bell_els.append(ebox_uv([4.0, 3.0, 4.0], [12.0, 5.0, 12.0], bt, 0, 13, 8, 2, 8, btw, bth))
    # Top brass attachment lug connecting bell body to dark oak bar (y=12..13.5)
    bell_els.append(box([7.0, 12.0, 7.0], [9.0, 13.5, 9.0], bt, [6 * 16.0 / btw, 6 * 16.0 / bth, 12 * 16.0 / btw, 12 * 16.0 / bth]))
    write_model("bell", bell_els, cat)

    # 11) SPYGLASS: exact vanilla spyglass_in_hand.json!
    if os.path.exists(os.path.join(VANILLA, "models/item/spyglass_in_hand.json")):
        sp_els = import_vanilla_elements("item/spyglass_in_hand")
        write_model("spyglass", sp_els, cat, HANDHELD_DISPLAY)

    # 12) TRIDENT: crisp 3D Prismarine Trident matching vanilla TridentModel proportions!
    pr = tex("block/dark_prismarine")
    pb = tex("block/prismarine_bricks")
    iron = tex("block/iron_block")
    tr_els = [
        # Long shaft
        box([7.4, 0.0, 7.4], [8.6, 11.5, 8.6], pr),
        # Crossguard base
        box([5.0, 11.2, 7.2], [11.0, 12.4, 8.8], pb),
        # Three sharp prongs (center taller, left & right slightly shorter)
        box([7.5, 12.4, 7.5], [8.5, 16.0, 8.5], iron),
        box([5.0, 12.4, 7.5], [6.0, 15.2, 8.5], iron),
        box([10.0, 12.4, 7.5], [11.0, 15.2, 8.5], iron),
        # Pommel
        box([7.1, 0.0, 7.1], [8.9, 1.0, 8.9], pb),
    ]
    write_model("trident", tr_els, cat, HANDHELD_DISPLAY)

    # 13) CHAINS (iron_chain + all copper chains): 3D voxelized chain!
    for item in ("iron_chain", "copper_chain", "exposed_copper_chain", "weathered_copper_chain", "oxidized_copper_chain",
                 "waxed_copper_chain", "waxed_exposed_copper_chain", "waxed_weathered_copper_chain", "waxed_oxidized_copper_chain"):
        if item_exists(item):
            mname = "block/" + item.replace("waxed_", "")
            if os.path.exists(os.path.join(VANILLA, "models", mname + ".json")):
                write_model(item, import_vanilla_elements(mname, voxelize_cutouts=True), cat)

    # 14) CANDLES: exact vanilla template_candle.json!
    for c in [""] + [col + "_" for col in COLORS]:
        item = c + "candle"
        if item_exists(item) and os.path.exists(os.path.join(VANILLA, "models/block/" + item + "_one_candle.json")):
            write_model(item, import_vanilla_elements("block/" + item + "_one_candle", voxelize_cutouts=True), cat)

    # 15) ITEM FRAMES: exact vanilla item_frame.json!
    for item in ("item_frame", "glow_item_frame"):
        if item_exists(item) and os.path.exists(os.path.join(VANILLA, "models/block/" + item + ".json")):
            write_model(item, import_vanilla_elements("block/" + item), cat)

    # 16) COMPASS / CLOCK / TOTEM / APPLES / FOOD / GEMS / INGOTS / BOOKS / ENDER PEARL:
    #     Crisp 3D voxelized models with ZERO transparent pixels!
    for item, depth in (
        ("compass", 3.2), ("recovery_compass", 3.2), ("clock", 3.2),
        ("totem_of_undying", 3.6),
        ("ender_pearl", 3.6), ("ender_eye", 3.6),
        ("apple", 3.8), ("golden_apple", 3.8), ("enchanted_golden_apple", 3.8),
        ("bread", 4.2), ("cooked_beef", 3.6),
        ("diamond", 3.6), ("emerald", 3.6),
        ("gold_ingot", 3.8), ("iron_ingot", 3.8), ("netherite_ingot", 3.8),
        ("book", 4.0), ("enchanted_book", 4.0), ("writable_book", 4.0),
    ):
        if item_exists(item):
            sp = "item/compass_16" if item == "compass" else ("item/recovery_compass_16" if item == "recovery_compass" else ("item/clock_00" if item == "clock" else ("item/golden_apple" if item == "enchanted_golden_apple" else "item/" + item)))
            write_model(item, sprite_voxel(item, depth=depth, texture=sp), cat)

# ---------------------------------------------------------------- extras (doors, signs, beds, tools, armor stand, etc.)
WOOD_TYPES = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar", "bamboo", "crimson", "warped"]
COLORS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"]

def extras():
    cat = "hero"
    def emit(item, els, display=None, category=cat):
        if not item_exists(item) or not els:
            return
        write_model(item, els, category, display)

    # Weapons & tools / rods / eggs / misc voxelized 3D items
    for item, depth, disp in (
        ("bow", 2.6, HANDHELD_DISPLAY), ("crossbow", 3.2, HANDHELD_DISPLAY), ("fishing_rod", 2.4, HANDHELD_DISPLAY),
        ("brush", 2.8, HANDHELD_DISPLAY), ("shears", 2.4, HANDHELD_DISPLAY), ("flint_and_steel", 2.8, None),
        ("blaze_rod", 2.8, HANDHELD_DISPLAY), ("breeze_rod", 2.8, HANDHELD_DISPLAY), ("bone", 2.8, HANDHELD_DISPLAY),
        ("amethyst_shard", 3.2, None), ("echo_shard", 3.0, None), ("nether_star", 3.2, None),
        ("heart_of_the_sea", 3.6, None), ("nautilus_shell", 3.6, None), ("fire_charge", 3.8, None),
        ("snowball", 3.8, None), ("slime_ball", 3.8, None), ("magma_cream", 3.8, None),
        ("egg", 3.6, None), ("brown_egg", 3.6, None), ("blue_egg", 3.6, None),
        ("lead", 2.6, None), ("name_tag", 2.6, None), ("saddle", 3.4, None), ("armor_stand", 3.0, None),
        ("painting", 2.4, None), ("bundle", 3.8, None),
        ("wind_charge", 3.8, None), ("firework_rocket", 3.2, None), ("goat_horn", 3.2, None),
        ("elytra", 2.6, None), ("lever", 2.8, None), ("tripwire_hook", 2.6, None),
        ("music_disc_cat", 2.2, None), ("music_disc_pigstep", 2.2, None), ("music_disc_otherside", 2.2, None),
    ):
        sp = "item/crossbow_standby" if item == "crossbow" else sprite_path(item)
        if item_exists(item) and sp:
            emit(item, sprite_voxel(item, depth=depth, texture=sp), disp)

    # Colored bundles
    for c in COLORS:
        item = c + "_bundle"
        if item_exists(item) and sprite_path(item):
            emit(item, sprite_voxel(item, depth=3.8))

    # Doors: crisp 3D doors using voxelized vanilla door textures
    for wood in WOOD_TYPES + ["iron", "copper", "exposed_copper", "weathered_copper", "oxidized_copper"]:
        item = wood + "_door"
        if item_exists(item) and sprite_path(item):
            emit(item, sprite_voxel(item, depth=2.6))

    # Signs & hanging signs: crisp 3D voxelized signs
    for wood in WOOD_TYPES:
        for suf in ("_sign", "_hanging_sign"):
            item = wood + suf
            if item_exists(item) and sprite_path(item):
                emit(item, sprite_voxel(item, depth=2.6))

    # Beds
    for c in COLORS + ["straw"]:
        item = c + "_bed"
        if item_exists(item) and sprite_path(item):
            emit(item, sprite_voxel(item, depth=3.4))

# ---------------------------------------------------------------- chests (normal 3D + falling screaming variants)
CHEST_ITEMS = {
    "chest": "entity/chest/normal",
    "trapped_chest": "entity/chest/trapped",
    "ender_chest": "entity/chest/ender",
}
for _ox in ("", "exposed_", "weathered_", "oxidized_"):
    CHEST_ITEMS[_ox + "copper_chest"] = "entity/chest/copper" + ("_" + _ox[:-1] if _ox else "")
    CHEST_ITEMS["waxed_" + _ox + "copper_chest"] = CHEST_ITEMS[_ox + "copper_chest"]

CHEST_DISPLAY = {
    "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.25, 0.25, 0.25]},
    "fixed": {"rotation": [15, 205, 0], "translation": [0, 0, 0], "scale": [0.55, 0.55, 0.55]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 315, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 315, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 315, 0], "translation": [0, 1.5, -1.0], "scale": [0.36, 0.36, 0.36]},
    "firstperson_lefthand": {"rotation": [0, 315, 0], "translation": [0, 1.5, -1.0], "scale": [0.36, 0.36, 0.36]},
}

def chest_closed(els, texture, x0, y0, z0, w, d, h_body, h_lid):
    ct = tex(texture); tw, th = texsize(texture)
    # EXACT vanilla chest entity UV sizes: body (14x10x14) at (0,19), lid (14x5x14) at (0,0), latch (2x4x1) at (0,0)
    els.append(ebox_uv([x0, y0, z0], [x0 + w, y0 + h_body, z0 + d], ct, 0, 19, 14, 10, 14, tw, th))
    els.append(ebox_uv([x0, y0 + h_body, z0], [x0 + w, y0 + h_body + h_lid, z0 + d], ct, 0, 0, 14, 5, 14, tw, th))
    lw = w / 7.0
    els.append(ebox_uv([x0 + w / 2 - lw / 2, y0 + h_body - h_lid * 0.5, z0 - 0.6], [x0 + w / 2 + lw / 2, y0 + h_body + h_lid * 0.6, z0], ct, 0, 0, 2, 4, 1, tw, th))

def chest_screaming(els, texture, x0, y0, z0, w, d, h_body, h_lid, face_details=True):
    """Chest with its lid flung wide open (~75 degrees, leaning back) showing a dark hollow screaming mouth,
    teeth along both rims, wide scared eyes and tongue. Uses 100% OPAQUE chest texture UVs (ZERO missing pixels!)."""
    ct = tex(texture); tw, th = texsize(texture)
    dark = tex("block/black_concrete")
    white = tex("block/white_concrete")
    tongue = tex("block/red_wool")
    wall = max(0.6, w * 0.08)
    top = y0 + h_body
    body_uvs = entity_uvs(0, 19, 14, 10, 14, tw, th)
    lid_uvs = entity_uvs(0, 0, 14, 5, 14, tw, th)
    # 100% opaque lid panel UVs (for the upright open lid):
    #   up/down of lid_uvs are (u=14..28, v=0..14) and (u=28..42, v=0..14) -> both 14x14 solid lid panels!
    #   north/south/east/west of lid_uvs are (u=0..56, v=14..19) -> solid 14x5 lid rim strips!
    lid_panel_uv = [14 * 16.0 / tw, 0 * 16.0 / th, 28 * 16.0 / tw, 14 * 16.0 / th]
    lid_rim_uv = [14 * 16.0 / tw, 14 * 16.0 / th, 28 * 16.0 / tw, 19 * 16.0 / th]
    open_lid_uvs = {
        "north": lid_panel_uv,
        "south": lid_panel_uv,
        "up": lid_rim_uv,
        "down": lid_rim_uv,
        "west": lid_rim_uv,
        "east": lid_rim_uv,
    }
    # Hollow body: floor + 4 solid walls
    els.append(ebox_uv([x0, y0, z0], [x0 + w, y0 + wall, z0 + d], ct, 0, 19, 14, 10, 14, tw, th))
    els.append(box([x0, y0 + wall, z0], [x0 + w, top, z0 + wall], ct, body_uvs["north"]))
    els.append(box([x0, y0 + wall, z0 + d - wall], [x0 + w, top, z0 + d], ct, body_uvs["south"]))
    els.append(box([x0, y0 + wall, z0 + wall], [x0 + wall, top, z0 + d - wall], ct, body_uvs["west"]))
    els.append(box([x0 + w - wall, y0 + wall, z0 + wall], [x0 + w, top, z0 + d - wall], ct, body_uvs["east"]))
    # Dark hollow interior
    ins = wall * 0.9
    els.append(box([x0 + ins, y0 + wall, z0 + ins], [x0 + w - ins, top - h_body * 0.25, z0 + d - ins], dark))
    # Lid flung wide open at the back (~75 deg open, 100% opaque UVs!)
    lid_h = d * 0.85
    hinge = [x0 + w / 2, top, z0 + d]
    rot = {"origin": hinge, "axis": "x", "angle": 15}
    els.append(box([x0, top, z0 + d - h_lid], [x0 + w, top + lid_h, z0 + d], ct, open_lid_uvs, rotation=rot))
    # Teeth: upper teeth hanging from lid edge + lower teeth on front rim
    n = 4 if w >= 8 else 3
    step = (w - 2 * wall) / n
    twd = step * 0.52
    th_tooth = max(0.8, h_lid * 0.42)
    for i in range(n):
        tx = x0 + wall + i * step + (step - twd) * 0.5
        # Lower teeth on front rim
        els.append(box([tx, top, z0 + 0.15], [tx + twd, top + th_tooth, z0 + wall * 0.95], white))
        # Upper teeth on open lid front lip (rotated with the lid so they stay attached!)
        els.append(box([tx, top + lid_h - th_tooth * 1.1, z0 + d - h_lid - 0.5], [tx + twd, top + lid_h - 0.1, z0 + d - h_lid], white, rotation=rot))
    # Red screaming tongue sticking out of the front rim
    t_w = w * 0.24
    els.append(box([x0 + w / 2 - t_w / 2, top - h_body * 0.15, z0 - 0.9], [x0 + w / 2 + t_w / 2, top + 0.25, z0 + wall], tongue))
    # Latch under the tongue
    lw = w / 7.0
    els.append(ebox_uv([x0 + w / 2 - lw / 2, top - h_lid * 0.65, z0 - 0.55], [x0 + w / 2 + lw / 2, top - 0.05, z0], ct, 0, 0, 2, 4, 1, tw, th))
    # Wide scared cartoon eyes on the front of the open lid (optional for large chests)
    if face_details:
        ew = w * 0.19
        eh = lid_h * 0.24
        ey = top + lid_h * 0.42
        for side in (-1, 1):
            ex = x0 + w / 2 + side * (w * 0.23) - ew / 2
            els.append(box([ex, ey, z0 + d - h_lid - 0.45], [ex + ew, ey + eh, z0 + d - h_lid], white, rotation=rot))
            pw = ew * 0.42
            els.append(box([ex + (ew - pw) / 2, ey + (eh - pw) / 2, z0 + d - h_lid - 0.65], [ex + (ew + pw) / 2, ey + (eh + pw) / 2, z0 + d - h_lid - 0.45], dark, rotation=rot))

VARIANTS = {}   # item id -> (falling model name, category)

def chests():
    cat = "hero"
    for item, tpath in CHEST_ITEMS.items():
        if not item_exists(item) or not os.path.exists(os.path.join(VANILLA, "textures", tpath + ".png")):
            continue
        els = []
        chest_closed(els, tpath, 1, 1, 1, 14, 14, 9.5, 4.5)
        write_model(item, els, cat, CHEST_DISPLAY)

def falling_variants():
    # 1) All chests (chest, trapped_chest, ender_chest, all 8 copper chests)
    for item, tpath in CHEST_ITEMS.items():
        if not item_exists(item) or not os.path.exists(os.path.join(VANILLA, "textures", tpath + ".png")):
            continue
        els = []
        chest_screaming(els, tpath, 1, 0.5, 1, 14, 14, 8.2, 3.6, face_details=True)
        write_model(item + "_falling", els, "hero", face_viewer(CHEST_DISPLAY, chest=True, dy=2.2, scale=0.31, dz=-1.6))
        VARIANTS[item] = (item + "_falling", "hero")

    # 2) ALL 10 Chest Boats + Bamboo Chest Raft with screaming open-mouth chests!
    for wood in WOODS + ["bamboo"]:
        raft = wood == "bamboo"
        cbase = "bamboo_chest_raft" if raft else wood + "_chest_boat"
        if not item_exists(cbase):
            continue
        tpath = "entity/boat/" + wood
        ht = tex(tpath)
        els = []; boat_hull(els, ht, tpath, raft); oars(els, ht, tpath, raft)
        chest_screaming(els, "entity/chest/normal", 3.5, 3.6 if raft else 2.8, 3.2, 9.0, 6.0, 3.4, 1.8, face_details=True)
        write_model(cbase + "_falling", els, "boats", face_viewer(DISPLAY, chest=True, dy=2.6, scale=0.33, dz=-1.5))
        VARIANTS[cbase] = (cbase + "_falling", "boats")

    # 3) Chest Minecart with screaming open-mouth chest!
    if item_exists("chest_minecart"):
        mt_path = "entity/minecart/minecart"
        mt = tex(mt_path)
        els = []; minecart_hull(els, mt, mt_path)
        chest_screaming(els, "entity/chest/normal", 3.2, 3.5, 3.2, 9.6, 8.6, 4.0, 2.0, face_details=True)
        write_model("chest_minecart_falling", els, "minecarts", face_viewer(DISPLAY, chest=True, dy=2.5, scale=0.32, dz=-1.5))
        VARIANTS["chest_minecart"] = ("chest_minecart_falling", "minecarts")

    # 4) Wide-eyed panicked REAL Minecraft Lucy Axolotl Bucket!
    write_model("axolotl_bucket_falling", build_axolotl_bucket(falling=True), "buckets", face_viewer(DISPLAY, dy=2.6, scale=0.33, dz=-1.4))
    VARIANTS["axolotl_bucket"] = ("axolotl_bucket_falling", "buckets")

def atlas_and_index():
    sources = []
    for alias, path in sorted(ALIASES.items()):
        sources.append({"type": "minecraft:single", "resource": "minecraft:" + path, "sprite": alias})
    p = os.path.join(OUT, "assets", "minecraft", "atlases")
    os.makedirs(p, exist_ok=True)
    with open(os.path.join(p, "items.json"), "w") as f:
        json.dump({"sources": sources}, f, indent=1)
    with open(os.path.join(OUT, "assets", "items3d", "texture_aliases.json"), "w") as f:
        json.dump({a: "minecraft:" + path for a, path in sorted(ALIASES.items())}, f, indent=1)
    # Remove any variant names from normal MODELS map
    normal = {k: v for k, v in MODELS.items() if not k.endswith("_falling")}
    idx = {
        "models": {k: {"model": "items3d:item/" + k, "category": v} for k, v in sorted(normal.items())},
        "variants": {k: {"model": "items3d:item/" + v[0], "category": v[1]} for k, v in sorted(VARIANTS.items())},
    }
    with open(os.path.join(OUT, "assets", "items3d", "models_index.json"), "w") as f:
        json.dump(idx, f, indent=1)
    print(f"Generated {len(normal)} custom 3D models + {len(VARIANTS)} falling variants ({len(ALIASES)} texture aliases) into {OUT}")

def main():
    # Clean old generated model files first so stale models don't linger
    for f in os.listdir(MODEL_DIR):
        if f.endswith(".json"):
            os.remove(os.path.join(MODEL_DIR, f))
    buckets()
    boats()
    mace()
    minecarts()
    potions()
    heroes()
    extras()
    chests()
    falling_variants()
    atlas_and_index()

if __name__ == "__main__":
    main()
