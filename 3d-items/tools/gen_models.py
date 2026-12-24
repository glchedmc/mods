#!/usr/bin/env python3
"""Generates the custom 3D item models for 3D Items (items3d) from vanilla textures.

Every texture a model uses is aliased into the items atlas as items3d:<kind>/<name>
through assets/minecraft/atlases/items.json, so a model can mix block, item and entity
textures without tripping Minecraft's single-atlas check for item models.

Usage: gen_models.py <vanilla_assets_dir> <resources_out_dir>
"""
import json, math, os, sys, zipfile
from PIL import Image

VANILLA = sys.argv[1]          # .../assets/minecraft
OUT = sys.argv[2]              # .../src/main/resources
MODEL_DIR = os.path.join(OUT, "assets", "items3d", "models", "item")
os.makedirs(MODEL_DIR, exist_ok=True)

ALIASES = {}   # alias -> vanilla texture path (relative to textures/)

def tex(path):
    """Alias a vanilla texture (e.g. 'block/iron_block' or 'entity/boat/oak') into the items atlas."""
    kind, name = path.split("/", 1)
    alias = "items3d:%s/%s" % (kind, name)
    ALIASES[alias] = path
    return alias

def texsize(path):
    im = Image.open(os.path.join(VANILLA, "textures", path + ".png"))
    return im.size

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
    for d in ("north", "south", "east", "west", "up", "down"):
        if isinstance(uv, dict) and any(isinstance(v, dict) for v in uv.values()):
            faces = uv
            uv = None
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
    """Face UVs (0..16 space) of a Minecraft entity-model box at texOffs(u, v) with size w,h,d.
    Entity models are Y-down; our item boxes are Y-up, so entity UP lands on the item's DOWN face
    (and vice versa) when flip_y is True."""
    # The unwrap spans 2*(w+d) x (d+h) texture pixels; if the box is bigger than the
    # texture's unwrap (e.g. bell, tadpole) shrink the UV footprint so every face stays
    # inside the sprite (otherwise baking fails with "translucency out of bounds").
    span_u = u + 2.0 * (w + d)
    span_v = v + d + h
    k = 1.0
    if span_u > tw:
        k = min(k, tw / span_u)
    if span_v > th:
        k = min(k, th / span_v)
    if k < 1.0:
        u, v, w, h, d = u * k, v * k, w * k, h * k, d * k
    s, t = 16.0 / tw, 16.0 / th
    def r(a, b, c, e):
        return [a * s, b * t, c * s, e * t]
    down_e = r(u + d, v, u + d + w, v + d)                 # entity DOWN
    up_e = r(u + d + w, v + d, u + d + w + w, v)           # entity UP (v flipped)
    west = r(u, v + d, u + d, v + d + h)
    north = r(u + d, v + d, u + d + w, v + d + h)
    east = r(u + d + w, v + d, u + d + w + d, v + d + h)
    south = r(u + d + w + d, v + d, u + d + w + d + w, v + d + h)
    if flip_y:
        return {"up": down_e, "down": up_e, "west": west, "north": north, "east": east, "south": south}
    return {"down": down_e, "up": up_e, "west": west, "north": north, "east": east, "south": south}

def ebox(frm, to, texture, u, v, tw, th, tint=None, rotation=None, light=None, inflate=0.0):
    """Box textured with an entity-model UV layout; size is taken from the box."""
    w = to[0] - frm[0]; h = to[1] - frm[1]; d = to[2] - frm[2]
    f2 = [frm[0] - inflate, frm[1] - inflate, frm[2] - inflate]
    t2 = [to[0] + inflate, to[1] + inflate, to[2] + inflate]
    return box(f2, t2, texture, entity_uvs(u, v, w, h, d, tw, th), tint=tint, rotation=rotation, light=light)

DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [15, 25, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}

HANDHELD_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [15, 205, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 8, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
}

def face_viewer(display, chest=False, dy=1.6):
    """First-person transforms turned ~180 deg so the model's north (-Z) face (axolotl face /
    screaming chest mouth) looks at the player, with a slight X tilt and raised Y so the item
    is not clipped at the bottom edge of the screen."""
    out = json.loads(json.dumps(display))
    for key in ("firstperson_righthand", "firstperson_lefthand"):
        t = out[key]
        # left hand negates Y and Z (ItemTransform left-hand fix), so mirror the right-hand yaw: -225 == 135
        if chest:
            yaw = 135 if key == "firstperson_righthand" else 225
        else:
            # (+90 deg from the default 45/225: a quarter turn brings the side view round to the face)
            yaw = 135 if key == "firstperson_righthand" else 225
        t["rotation"] = [-10, yaw, 0]
        tr = list(t.get("translation", [0, 0, 0]))
        tr[1] = tr[1] + dy
        t["translation"] = tr
    return out

MODELS = {}  # item id -> category
VARIANT_FILES = set()

def write_model(item, elements, category, display=None, particle=None):
    # Always list every texture the model uses (plus particle) so the model never loads with missing textures.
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
IRON = None

def bucket_shell(els):
    iron = tex("block/iron_block")
    dark = tex("block/iron_block")
    # bottom and four walls (slightly tapered look: lower wall inset by 0.5)
    els.append(box([4, 1, 4], [12, 2, 12], iron))
    els.append(box([3.5, 2, 3.5], [12.5, 5, 4.5], iron))
    els.append(box([3.5, 2, 11.5], [12.5, 5, 12.5], iron))
    els.append(box([3.5, 2, 4.5], [4.5, 5, 11.5], iron))
    els.append(box([11.5, 2, 4.5], [12.5, 5, 11.5], iron))
    els.append(box([3, 5, 3], [13, 9, 4], iron))
    els.append(box([3, 5, 12], [13, 9, 13], iron))
    els.append(box([3, 5, 4], [4, 9, 12], iron))
    els.append(box([12, 5, 4], [13, 9, 12], iron))
    # rim
    els.append(box([2.5, 9, 2.5], [13.5, 10, 4], dark))
    els.append(box([2.5, 9, 12], [13.5, 10, 13.5], dark))
    els.append(box([2.5, 9, 4], [4, 10, 12], dark))
    els.append(box([12, 9, 4], [13.5, 10, 12], dark))
    # arched handle
    els.append(box([2.2, 9.5, 7.4], [3.2, 12.5, 8.6], iron))
    els.append(box([12.8, 9.5, 7.4], [13.8, 12.5, 8.6], iron))
    els.append(box([2.2, 12.5, 7.4], [13.8, 13.5, 8.6], iron))

def liquid(els, texture, top, light=None, tint=None):
    els.append(box([4.5, 2, 4.5], [11.5, top, 11.5], texture, tint=tint, light=light))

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
    # axolotl bucket: pink lucy axolotl poking out of the water
    els = []; bucket_shell(els); liquid(els, water, 8.3)
    ax = tex("entity/axolotl/axolotl_lucy")
    tw, th = texsize("entity/axolotl/axolotl_lucy")
    # body (w8 h4 d10) lying along z, head at the north (-z) end poking up
    els.append(ebox([4.5, 8.0, 5.5], [11.5, 11.0, 12.5], ax, 0, 11, tw, th))
    els.append(ebox([5.0, 9.4, 1.5], [11.0, 13.4, 5.5], ax, 0, 1, tw, th))
    # gill frills (flat planes -> thin boxes)
    els.append(box([5.0, 13.4, 3.4], [11.0, 15.4, 3.9], ax, entity_uvs(3, 37, 8, 3, 0.5, tw, th)))
    els.append(box([4.3, 9.6, 3.4], [5.0, 14.2, 3.9], ax, entity_uvs(0, 40, 3, 7, 0.5, tw, th)))
    els.append(box([11.0, 9.6, 3.4], [11.7, 14.2, 3.9], ax, entity_uvs(11, 40, 3, 7, 0.5, tw, th)))
    # tail fin rising out of the water at the back
    els.append(box([7.8, 9.0, 12.0], [8.2, 13.0, 15.6], ax, [4 * 16 / tw, 19 * 16 / th, 12 * 16 / tw, 24 * 16 / th]))
    write_model("axolotl_bucket", els, cat, face_viewer(scaled_display(DISPLAY, 0.92)))

    fish = {
        "cod_bucket": ("entity/fish/cod", (1.6, 3.2, 6.0)),
        "salmon_bucket": ("entity/fish/salmon", (1.6, 3.6, 7.0)),
        "pufferfish_bucket": ("entity/fish/pufferfish", (4.5, 4.5, 4.5)),
        "tropical_fish_bucket": ("entity/fish/tropical_a", (1.0, 3.6, 5.5)),
    }
    for item, (t, (w, h, d)) in fish.items():
        els = []; bucket_shell(els); liquid(els, water, 8.3)
        ft = tex(t); tw, th = texsize(t)
        # 1.1.0: fish are bigger (1.3x) and sit higher so they clearly poke out above the bucket rim
        k = 1.3
        w, h, d = w * k, h * k, d * k
        x0 = 8 - w / 2 - 0.6; z0 = 8 - d / 2
        yb = 7.9
        rot = {"origin": [8, 9.5, 8], "axis": "z", "angle": 22.5}
        els.append(ebox([x0, yb, z0], [x0 + w, yb + h + 2.2, z0 + d], ft, 0, 0, tw, th, rotation=rot))
        # tail fin
        els.append(box([x0 + w / 2 - 0.25, yb + 1.6, z0 + d - 0.2], [x0 + w / 2 + 0.25, yb + 5.4, min(15.5, z0 + d + 2.4)], ft, [0, 0, 4, 4],
                       rotation=rot))
        if item == "pufferfish_bucket":
            for (sx, sy, sz, ex, ey, ez) in ((x0 - 0.7, yb + 2.2, z0 + 1.5, x0, yb + 3.4, z0 + 2.7),
                                             (x0 + w, yb + 2.2, z0 + 1.5, x0 + w + 0.7, yb + 3.4, z0 + 2.7),
                                             (x0 + 1.2, yb + h + 2.2, z0 + 1.5, x0 + 2.4, yb + h + 3.0, z0 + 2.7)):
                els.append(box([sx, sy, sz], [ex, ey, ez], ft, [0, 0, 2, 2], rotation=rot))
        write_model(item, els, cat)

    # tadpole bucket (1.1.0: bigger and higher, above the rim)
    els = []; bucket_shell(els); liquid(els, water, 8.3)
    tp = tex("entity/tadpole/tadpole"); tw, th = texsize("entity/tadpole/tadpole")
    els.append(ebox([5.4, 8.2, 4.2], [10.6, 12.0, 10.0], tp, 0, 0, tw, th))
    els.append(box([7.8, 9.2, 10.0], [8.2, 11.4, 14.5], tp, [0, 0, 8, 8]))
    write_model("tadpole_bucket", els, cat)

    # sulfur cube bucket
    els = []; bucket_shell(els); liquid(els, water, 8.0)
    sc = tex("entity/sulfur_cube/sulfur_cube_outer_small"); tw, th = texsize("entity/sulfur_cube/sulfur_cube_outer_small")
    els.append(ebox([4.8, 6.8, 4.8], [11.2, 13.2, 11.2], sc, 0, 0, tw, th))
    write_model("sulfur_cube_bucket", els, cat, scaled_display(DISPLAY, 0.92))

# ---------------------------------------------------------------- boats
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar"]

def boat_hull(els, hull_tex, tw, th, raft):
    # bottom slab
    els.append(ebox([1, 1, 2], [15, 3, 14], hull_tex, 0, 0, tw, th))
    # side walls (port / starboard), bow (north) and stern (south)
    els.append(ebox([1, 3, 2], [2.5, 6.5, 14], hull_tex, 0, 43 if not raft else 0, tw, th))
    els.append(ebox([13.5, 3, 2], [15, 6.5, 14], hull_tex, 0, 35 if not raft else 0, tw, th))
    els.append(ebox([1, 3, 13], [15, 6.5, 14.5], hull_tex, 0, 19, tw, th))
    els.append(ebox([2.5, 3, 1.5], [13.5, 6.5, 3], hull_tex, 0, 27, tw, th))
    # raised prow tip
    els.append(ebox([5.5, 3, 0.5], [10.5, 7.5, 2], hull_tex, 0, 27, tw, th))
    # seat
    els.append(box([2.5, 3, 9.2], [13.5, 4.2, 11.2], hull_tex, [1, 1, 6, 2]))
    # gunwale trim
    trim = [0.5, 0.5, 3, 1.5]
    els.append(box([0.8, 6.5, 1.8], [2.6, 7.1, 14.2], hull_tex, trim))
    els.append(box([13.4, 6.5, 1.8], [15.2, 7.1, 14.2], hull_tex, trim))
    els.append(box([0.8, 6.5, 13.0], [15.2, 7.1, 14.7], hull_tex, trim))
    els.append(box([2.6, 6.5, 1.3], [13.4, 7.1, 3.1], hull_tex, trim))

def oars(els, hull_tex, tw, th, raft):
    ov = 24 if raft else 0
    ou = 0 if raft else 62
    shaft = entity_uvs(ou, ov, 1.2, 1.2, 9, tw, th)
    blade = entity_uvs(ou, ov + 4, 1.0, 4.0, 4.0, tw, th)
    els.append(box([14.6, 6.6, 4.5], [15.8, 7.8, 13.5], hull_tex, shaft, rotation={"origin": [15.2, 7.2, 9], "axis": "y", "angle": -22.5}))
    els.append(box([15.6, 5.2, 12.8], [16.6, 9.2, 16.8], hull_tex, blade, rotation={"origin": [15.2, 7.2, 9], "axis": "y", "angle": -22.5}))
    els.append(box([0.2, 6.6, 4.5], [1.4, 7.8, 13.5], hull_tex, shaft, rotation={"origin": [0.8, 7.2, 9], "axis": "y", "angle": 22.5}))
    els.append(box([-0.6, 5.2, 12.8], [0.4, 9.2, 16.8], hull_tex, blade, rotation={"origin": [0.8, 7.2, 9], "axis": "y", "angle": 22.5}))

def chest(els, x0, y0, z0, w, d, h_body, h_lid):
    ct = tex("entity/chest/normal")
    tw, th = texsize("entity/chest/normal")
    # chest entity texture is 64x64; the single chest model uses 14x10x14 body, 14x5x14 lid
    sx = w / 14.0
    els.append(ebox([x0, y0, z0], [x0 + w, y0 + h_body, z0 + d], ct, 0, 19, tw, th))
    els.append(ebox([x0, y0 + h_body, z0], [x0 + w, y0 + h_body + h_lid, z0 + d], ct, 0, 0, tw, th))
    # latch on the north face (front)
    lw = w / 7.0
    els.append(box([x0 + w / 2 - lw / 2, y0 + h_body - h_lid * 0.5, z0 - 0.6], [x0 + w / 2 + lw / 2, y0 + h_body + h_lid * 0.6, z0], ct,
                   entity_uvs(0, 0, 2, 4, 1, tw, th)))

def boats():
    cat = "boats"
    disp = scaled_display(DISPLAY, 0.95)
    for wood in WOODS + ["bamboo"]:
        raft = wood == "bamboo"
        base = "bamboo_raft" if raft else wood + "_boat"
        cbase = "bamboo_chest_raft" if raft else wood + "_chest_boat"
        t = "entity/boat/" + wood
        ht = tex(t); tw, th = texsize(t)
        els = []; boat_hull(els, ht, tw, th, raft); oars(els, ht, tw, th, raft)
        write_model(base, els, cat, disp)
        els = []; boat_hull(els, ht, tw, th, raft); oars(els, ht, tw, th, raft)
        chest(els, 3.5, 3.0, 3.2, 9, 5.6, 3.6, 1.8)
        write_model(cbase, els, cat, disp)

# ---------------------------------------------------------------- mace
def mace():
    els = []
    rod = tex("item/breeze_rod")
    core = tex("block/heavy_core")
    iron = tex("block/iron_block")
    # breeze rod handle along the diagonal (rotate around z)
    rot = {"origin": [8, 8, 8], "axis": "z", "angle": 45}
    els.append(box([7.1, 0.5, 7.1], [8.9, 10.5, 8.9], rod, [6, 6, 9, 9], rotation=None))
    # grip wraps
    els.append(box([6.8, 1.0, 6.8], [9.2, 2.2, 9.2], iron, rotation=None))
    els.append(box([6.8, 4.0, 6.8], [9.2, 4.8, 9.2], iron, rotation=None))
    # heavy core head
    els.append(box([4.2, 9.6, 4.2], [11.8, 16.4, 11.8], core, {"north": [0, 8, 8, 16], "south": [0, 8, 8, 16], "east": [0, 8, 8, 16], "west": [0, 8, 8, 16], "up": [0, 0, 8, 8], "down": [8, 0, 16, 8]}, rotation=None))
    # iron studs on the head sides
    for (a, b) in ((3.6, 6.2), (9.8, 12.4)):
        els.append(box([a, 11.8, 7.0], [b, 14.2, 9.0], iron, rotation=None))
        els.append(box([7.0, 11.8, a], [9.0, 14.2, b], iron, rotation=None))
    els.append(box([6.6, 16.2, 6.6], [9.4, 17.6, 9.4], iron, rotation=None))
    els.append(box([5.6, 8.8, 5.6], [10.4, 10.0, 10.4], iron, rotation=None))
    write_model("mace", els, "mace", HANDHELD_DISPLAY)

# ---------------------------------------------------------------- minecarts
def minecarts():
    cat = "minecarts"
    mt = tex("entity/minecart/minecart"); tw, th = texsize("entity/minecart/minecart")
    def cart():
        els = []
        els.append(ebox([1, 2, 1], [15, 3.5, 15], mt, 0, 0, tw, th))        # floor
        els.append(ebox([1, 3.5, 1], [15, 8, 2.5], mt, 0, 0, tw, th))
        els.append(ebox([1, 3.5, 13.5], [15, 8, 15], mt, 0, 0, tw, th))
        els.append(ebox([1, 3.5, 2.5], [2.5, 8, 13.5], mt, 0, 0, tw, th))
        els.append(ebox([13.5, 3.5, 2.5], [15, 8, 13.5], mt, 0, 0, tw, th))
        # wheels
        iron = tex("block/iron_block")
        for x in (1.5, 12.5):
            for z in (2.0, 11.5):
                els.append(box([x, 0, z], [x + 2, 2.2, z + 2.5], iron))
        return els
    els = cart(); write_model("minecart", els, cat)
    els = cart(); chest(els, 3.2, 3.5, 3.2, 9.6, 9.6, 4.2, 2.0); write_model("chest_minecart", els, cat)
    els = cart()
    fs = tex("block/furnace_side"); ff = tex("block/furnace_front"); ft = tex("block/furnace_top")
    els.append(box([3, 3.5, 3], [13, 12, 13], fs, faces={"north": face(ff), "south": face(fs), "east": face(fs), "west": face(fs), "up": face(ft), "down": face(ft)}))
    write_model("furnace_minecart", els, cat)
    els = cart()
    hs = tex("block/hopper_outside"); hi = tex("block/hopper_inside"); htp = tex("block/hopper_top")
    els.append(box([3, 7.5, 3], [13, 12, 13], hs, faces={"up": face(htp), "down": face(hi)}))
    els.append(box([3, 7.5, 3], [13, 8.5, 13], htp))
    els.append(box([5.5, 5, 5.5], [10.5, 7.5, 10.5], hs))
    els.append(box([6.8, 3.5, 6.8], [9.2, 5, 9.2], hs))
    write_model("hopper_minecart", els, cat)
    els = cart()
    ts = tex("block/tnt_side"); tt = tex("block/tnt_top"); tb = tex("block/tnt_bottom")
    els.append(box([3.5, 3.5, 3.5], [12.5, 12.5, 12.5], ts, {"up": face(tt), "down": face(tb)}))
    write_model("tnt_minecart", els, cat)

# ---------------------------------------------------------------- potions & bottles
def flask(liquid_tex=None, tint=False, cork="item/glass_bottle", glow=None, liquid_top=6.2):
    els = []
    glass = tex("block/glass")
    g = [0, 0, 16, 16]
    # body (hollow look: glass shell + liquid core inside)
    if liquid_tex is not None:
        els.append(box([5, 1, 5], [11, liquid_top, 11], liquid_tex, tint=0 if tint else None, light=glow))
    els.append(box([4, 0, 4], [12, 1, 12], glass))
    for (a, b, c, d) in ((4, 12, 4, 4.6), (4, 12, 11.4, 12), (4, 4.6, 4.6, 11.4), (11.4, 12, 4.6, 11.4)):
        els.append(box([a, 1, c], [b, 7.5, d], glass))
    els.append(box([4, 7.5, 4], [12, 8.3, 12], glass))
    # neck
    for (a, b, c, d) in ((6.3, 9.7, 6.3, 6.9), (6.3, 9.7, 9.1, 9.7), (6.3, 6.9, 6.9, 9.1), (9.1, 9.7, 6.9, 9.1)):
        els.append(box([a, 8.3, c], [b, 12.5, d], glass))
    # lip
    els.append(box([5.8, 12.5, 5.8], [10.2, 13.4, 10.2], glass))
    return els

def potions():
    cat = "potions"
    cork = tex("block/oak_planks")
    pot = tex("item/potion_overlay")
    items = {
        "potion": (pot, True, None),
        "splash_potion": (pot, True, None),
        "lingering_potion": (pot, True, None),
        "experience_bottle": (tex("item/experience_bottle"), False, 10),
        "honey_bottle": (tex("block/honey_block_side"), False, None),
        "dragon_breath": (tex("item/dragon_breath"), False, 6),
        "ominous_bottle": (tex("item/ominous_bottle"), False, 4),
    }
    for item, (lt, tint, glow) in items.items():
        els = flask(lt, tint, glow=glow)
        els.append(box([6.5, 12.2, 6.5], [9.5, 14.6, 9.5], cork))
        if item in ("splash_potion", "lingering_potion"):
            # little powder band around the neck to tell splash/lingering apart
            band = tex("item/gunpowder") if item == "splash_potion" else tex("item/dragon_breath")
            els.append(box([5.9, 9.6, 5.9], [10.1, 10.8, 10.1], band))
        write_model(item, els, cat, scaled_display(DISPLAY, 0.95))
    els = flask(None)
    write_model("glass_bottle", els, cat, scaled_display(DISPLAY, 0.95))

# ---------------------------------------------------------------- hero items
def sprite_slab(item, thickness=2.0, texture=None, tint=None):
    """Extruded item sprite: front/back faces use the full sprite, edges use the sprite too."""
    t = texture or tex("item/" + item)
    z0 = 8 - thickness / 2; z1 = 8 + thickness / 2
    return box([0, 0, z0], [16, 16, z1], t, tint=tint)

def heroes():
    cat = "hero"
    # lanterns: reuse vanilla 3D block geometry
    for item, t in (("lantern", "block/lantern"), ("soul_lantern", "block/soul_lantern")):
        lt = tex(t)
        els = [
            box([5, 0, 5], [11, 7, 11], lt, {"down": [0, 9, 6, 15], "up": [0, 9, 6, 15], "north": [0, 2, 6, 9], "south": [0, 2, 6, 9], "west": [0, 2, 6, 9], "east": [0, 2, 6, 9]}, light=15),
            box([6, 7, 6], [10, 9, 10], lt, {"up": [1, 10, 5, 14], "north": [1, 0, 5, 2], "south": [1, 0, 5, 2], "west": [1, 0, 5, 2], "east": [1, 0, 5, 2]}),
            box([6.5, 9, 8], [9.5, 11, 8], lt, {"north": [14, 1, 11, 3], "south": [11, 1, 14, 3]}, rotation={"origin": [8, 8, 8], "axis": "y", "angle": 45}),
            box([8, 9, 6.5], [8, 11, 9.5], lt, {"west": [14, 10, 11, 12], "east": [11, 10, 14, 12]}, rotation={"origin": [8, 8, 8], "axis": "y", "angle": 45}),
        ]
        write_model(item, els, cat)
    # campfires: vanilla block geometry
    for item, log, lit, fire in (("campfire", "block/campfire_log", "block/campfire_log_lit", "block/campfire_fire"),
                                 ("soul_campfire", "block/campfire_log", "block/soul_campfire_log_lit", "block/soul_campfire_fire")):
        L = tex(log); T = tex(lit); F = tex(fire)
        els = [
            box([1, 0, 0], [5, 4, 16], L, {"north": [0, 4, 4, 8], "east": face(T, [0, 1, 16, 5]), "south": [0, 4, 4, 8], "west": [16, 0, 0, 4], "up": [0, 0, 16, 4], "down": [0, 0, 16, 4]}),
            box([0, 3, 11], [16, 7, 15], L, {"north": face(T, [16, 0, 0, 4]), "east": [0, 4, 4, 8], "south": face(T, [0, 0, 16, 4]), "west": [0, 4, 4, 8], "up": [0, 0, 16, 4], "down": face(T, [0, 4, 16, 8])}),
            box([11, 0, 0], [15, 4, 16], L, {"north": [0, 4, 4, 8], "east": [0, 0, 16, 4], "south": [0, 4, 4, 8], "west": [16, 0, 0, 4], "up": [0, 0, 16, 4], "down": [0, 0, 16, 4]}),
            box([0, 3, 1], [16, 7, 5], L, {"north": face(T, [0, 0, 16, 4]), "east": [0, 4, 4, 8], "south": face(T, [16, 0, 0, 4]), "west": [0, 4, 4, 8], "up": [0, 0, 16, 4], "down": face(T, [0, 4, 16, 8])}),
            box([5, 0, 0], [11, 1, 16], L, {"north": [0, 15, 6, 16], "south": [10, 15, 16, 16], "up": face(T, [0, 8, 16, 14]), "down": [0, 8, 16, 14]}),
            box([0.8, 1, 8], [15.2, 17, 8], F, {"north": [0, 0, 16, 16], "south": [0, 0, 16, 16]}, rotation={"origin": [8, 8, 8], "axis": "y", "angle": 45}, light=15),
            box([8, 1, 0.8], [8, 17, 15.2], F, {"west": [0, 0, 16, 16], "east": [0, 0, 16, 16]}, rotation={"origin": [8, 8, 8], "axis": "y", "angle": 45}, light=15),
        ]
        write_model(item, els, cat, scaled_display(DISPLAY, 0.85))
    # torches
    for item, t, light in (("torch", "block/torch", 14), ("soul_torch", "block/soul_torch", 10), ("redstone_torch", "block/redstone_torch", 7)):
        tt = tex(t)
        els = [box([6.5, 0, 6.5], [9.5, 13, 9.5], tt, {"down": [7, 13, 9, 15], "up": [7, 6, 9, 8], "north": [7, 3, 9, 16], "east": [7, 3, 9, 16], "south": [7, 3, 9, 16], "west": [7, 3, 9, 16]}, light=light)]
        els.append(box([6.2, 12.6, 6.2], [9.8, 15.4, 9.8], tt, [5, 3, 11, 7], light=light))
        write_model(item, els, cat, HANDHELD_DISPLAY)
    # brewing stand
    st = tex("block/brewing_stand"); bs = tex("block/brewing_stand_base")
    els = [
        box([7, 0, 7], [9, 14, 9], st, {"down": [7, 7, 9, 9], "up": [7, 7, 9, 9], "north": [7, 2, 9, 16], "south": [7, 2, 9, 16], "west": [7, 2, 9, 16], "east": [7, 2, 9, 16]}),
        box([9, 0, 5], [15, 2, 11], bs),
        box([1, 0, 1], [7, 2, 7], bs),
        box([1, 0, 9], [7, 2, 15], bs),
    ]
    # three small bottles around the stand
    glass = tex("block/glass")
    for (x, z) in ((11.2, 6.8), (2.8, 2.8), (2.8, 10.8)):
        els.append(box([x - 1.4, 2, z - 1.4], [x + 1.4, 5.6, z + 1.4], glass))
    write_model("brewing_stand", els, cat)
    # cauldron (vanilla geometry)
    cs = tex("block/cauldron_side"); ctp = tex("block/cauldron_top"); cb = tex("block/cauldron_bottom"); ci = tex("block/cauldron_inner")
    els = [
        box([0, 3, 0], [2, 16, 16], cs, faces={"north": face(cs), "south": face(cs), "east": face(cs), "west": face(cs), "up": face(ctp), "down": face(cb)}),
        box([14, 3, 0], [16, 16, 16], cs, faces={"north": face(cs), "south": face(cs), "east": face(cs), "west": face(cs), "up": face(ctp), "down": face(cb)}),
        box([2, 3, 0], [14, 16, 2], cs, faces={"north": face(cs), "south": face(cs), "east": face(cs), "west": face(cs), "up": face(ctp), "down": face(cb)}),
        box([2, 3, 14], [14, 16, 16], cs, faces={"north": face(cs), "south": face(cs), "east": face(cs), "west": face(cs), "up": face(ctp), "down": face(cb)}),
        box([2, 3, 2], [14, 4, 14], ci, {"up": face(ci)}),
        box([0, 0, 0], [4, 3, 2], cs), box([12, 0, 0], [16, 3, 2], cs),
        box([0, 0, 14], [4, 3, 16], cs), box([12, 0, 14], [16, 3, 16], cs),
    ]
    write_model("cauldron", els, cat)
    # hopper (vanilla geometry)
    ho = tex("block/hopper_outside"); htp = tex("block/hopper_top"); hi = tex("block/hopper_inside")
    els = [
        box([0, 10, 0], [16, 11, 16], htp),
        box([0, 11, 0], [2, 16, 16], ho, faces={"north": face(ho), "south": face(ho), "east": face(ho), "west": face(ho), "up": face(htp), "down": face(ho)}),
        box([14, 11, 0], [16, 16, 16], ho, faces={"north": face(ho), "south": face(ho), "east": face(ho), "west": face(ho), "up": face(htp), "down": face(ho)}),
        box([2, 11, 0], [14, 16, 2], ho, faces={"north": face(ho), "south": face(ho), "east": face(ho), "west": face(ho), "up": face(htp), "down": face(ho)}),
        box([2, 11, 14], [14, 16, 16], ho, faces={"north": face(ho), "south": face(ho), "east": face(ho), "west": face(ho), "up": face(htp), "down": face(ho)}),
        box([2, 11, 2], [14, 12, 14], hi),
        box([4, 4, 4], [12, 10, 12], ho),
        box([6, 0, 6], [10, 4, 10], ho),
    ]
    write_model("hopper", els, cat)
    # bell: 1.1.0 refined flared silhouette - wide lip, tapering body, rounded crown, dark mouth + clapper
    bt = tex("entity/bell/bell_body"); tw, th = texsize("entity/bell/bell_body")
    dark = tex("block/black_concrete")
    els = [
        ebox([2.0, 2.2, 2.0], [14.0, 4.0, 14.0], bt, 0, 0, tw, th),     # flared lip
        ebox([3.0, 4.0, 3.0], [13.0, 6.5, 13.0], bt, 0, 0, tw, th),
        ebox([3.8, 6.5, 3.8], [12.2, 9.5, 12.2], bt, 0, 0, tw, th),
        ebox([4.6, 9.5, 4.6], [11.4, 11.5, 11.4], bt, 0, 0, tw, th),
        ebox([5.4, 11.5, 5.4], [10.6, 13.0, 10.6], bt, 0, 0, tw, th),   # crown
        box([6.8, 13.0, 6.8], [9.2, 14.2, 9.2], bt, [1, 1, 4, 3]),      # loop base
        box([7.2, 14.2, 7.2], [8.8, 15.6, 8.8], tex("block/dark_oak_planks")),
        box([2.6, 1.9, 2.6], [13.4, 2.2, 13.4], dark),                  # dark mouth under the lip
        box([7.0, 0.6, 7.0], [9.0, 2.2, 9.0], bt, [1, 1, 4, 3]),        # clapper
    ]
    write_model("bell", els, cat)
    # compass / recovery compass / clock: round 3D casing with the face on front and back
    for item, t, case in (("compass", "item/compass_16", "block/iron_block"), ("recovery_compass", "item/recovery_compass_16", "block/iron_block"), ("clock", "item/clock_00", "block/gold_block")):
        ft = tex(t); ct = tex(case)
        els = [
            box([2, 2, 6.5], [14, 14, 9.5], ct, {"north": face(ft), "south": face(ft)}),
            box([4, 0.5, 6.5], [12, 2, 9.5], ct),
            box([4, 14, 6.5], [12, 15.5, 9.5], ct),
            box([0.5, 4, 6.5], [2, 12, 9.5], ct),
            box([14, 4, 6.5], [15.5, 12, 9.5], ct),
        ]
        write_model(item, els, cat)
    # spyglass
    sp = tex("item/spyglass_model"); cp = tex("block/copper_block")
    rot = {"origin": [8, 8, 8], "axis": "z", "angle": 45}
    els = [
        box([6.5, 0, 6.5], [9.5, 10, 9.5], cp, rotation=rot),
        box([6, 10, 6], [10, 15.5, 10], sp, rotation=rot),
        box([6.2, 4, 6.2], [9.8, 5.2, 9.8], tex("block/amethyst_block"), rotation=rot),
    ]
    write_model("spyglass", els, cat, HANDHELD_DISPLAY)
    # totem of undying: sculpted golden idol
    gold = tex("block/gold_block"); em = tex("block/emerald_block"); tt = tex("item/totem_of_undying")
    els = [
        box([5.5, 0, 6], [10.5, 7, 10], gold),                           # body
        box([5, 7, 5.5], [11, 12.5, 10.5], gold, {"north": face(tt, [4, 3, 12, 9])}),  # head with the totem face
        box([1.5, 5.5, 7], [5.5, 10, 9], gold),                           # wings / arms
        box([10.5, 5.5, 7], [14.5, 10, 9], gold),
        box([0.5, 8.5, 7.2], [1.5, 11.5, 8.8], gold),
        box([14.5, 8.5, 7.2], [15.5, 11.5, 8.8], gold),
        box([6.6, 4.5, 5.6], [9.4, 6.3, 6], em),                          # emerald on the chest
        box([3.5, 0, 6.5], [5.5, 4.5, 9.5], gold),
        box([10.5, 0, 6.5], [12.5, 4.5, 9.5], gold),
    ]
    write_model("totem_of_undying", els, cat)
    # ender pearl / eye of ender: voxel spheres
    for item, t, glow in (("ender_pearl", "item/ender_pearl", 3), ("ender_eye", "item/ender_eye", 7)):
        pt = tex(t)
        els = [
            box([4, 2.5, 4], [12, 13.5, 12], pt, light=glow),
            box([2.5, 4, 4], [13.5, 12, 12], pt, light=glow),
            box([4, 4, 2.5], [12, 12, 13.5], pt, light=glow),
        ]
        write_model(item, els, cat)
    # apples: voxel sphere + stem
    for item in ("apple", "golden_apple", "enchanted_golden_apple"):
        at = tex("item/golden_apple" if item == "enchanted_golden_apple" else "item/" + item); stem = tex("block/oak_planks")
        els = [
            box([3.5, 1, 4.5], [12.5, 12, 11.5], at),
            box([2.5, 2.5, 4.5], [13.5, 10.5, 11.5], at),
            box([3.5, 2.5, 3.5], [12.5, 10.5, 12.5], at),
            box([7.4, 12, 7.4], [8.6, 15, 8.6], stem),
        ]
        write_model(item, els, cat)
    # bread / cooked beef: chunky loaf / steak
    for item, th_ in (("bread", 6.0), ("cooked_beef", 3.5)):
        bt_ = tex("item/" + item)
        els = [box([1, 3, 8 - th_ / 2], [15, 13, 8 + th_ / 2], bt_, {"north": face(bt_), "south": face(bt_)})]
        if item == "bread":
            for x in (3.5, 7.0, 10.5):
                els.append(box([x, 12.4, 8 - th_ / 2 + 0.8], [x + 1.6, 13.8, 8 + th_ / 2 - 0.8], bt_))
        else:
            els.append(box([2.5, 4.5, 8 - th_ / 2 - 0.4], [13.5, 11.5, 8 - th_ / 2], bt_))
            els.append(box([2.5, 4.5, 8 + th_ / 2], [13.5, 11.5, 8 + th_ / 2 + 0.4], bt_))
        write_model(item, els, cat)
    # gems: octahedron-ish stacked diamonds
    for item, t in (("diamond", "item/diamond"), ("emerald", "item/emerald")):
        gt = tex(t)
        els = [
            box([5, 1, 5], [11, 3, 11], gt),
            box([3, 3, 3], [13, 9, 13], gt),
            box([5, 9, 5], [11, 12, 11], gt),
            box([6.5, 12, 6.5], [9.5, 14, 9.5], gt),
        ]
        write_model(item, els, cat)
    # ingots: trapezoid stack
    for item in ("gold_ingot", "iron_ingot", "netherite_ingot"):
        it = tex("item/" + item)
        els = [
            box([1, 4, 4.5], [15, 7.5, 11.5], it),
            box([2, 7.5, 5.5], [14, 10, 10.5], it),
        ]
        write_model(item, els, cat)
    # books
    for item, cover in (("book", "item/book"), ("enchanted_book", "item/enchanted_book"), ("writable_book", "item/writable_book")):
        cv = tex(cover); pg = tex("item/paper")
        els = [
            box([2, 1, 4.5], [14, 15, 5.5], cv, {"south": face(cv), "north": face(cv)}),
            box([2, 1, 10.5], [14, 15, 11.5], cv, {"south": face(cv), "north": face(cv)}),
            box([2.6, 1.6, 5.5], [13.6, 14.4, 10.5], pg),
            box([1.6, 1, 4.5], [2.6, 15, 11.5], cv),
        ]
        write_model(item, els, cat)
    # cake
    cks = tex("block/cake_side"); ckt = tex("block/cake_top"); ckb = tex("block/cake_bottom")
    els = [box([1, 0, 1], [15, 8, 15], cks, {"up": face(ckt), "down": face(ckb)})]
    for (x, z) in ((3, 3), (11, 3), (3, 11), (11, 11), (7, 7)):
        els.append(box([x, 8, z], [x + 2, 9, z + 2], ckt))
    write_model("cake", els, cat)


# ================================================================ 1.1.0 additions
VARIANTS = {}   # item id -> (falling model name, category)

def item_exists(item):
    return os.path.exists(os.path.join(VANILLA, "items", item + ".json"))

def sprite_path(item):
    for k in ("item/" + item, "block/" + item):
        if os.path.exists(os.path.join(VANILLA, "textures", k + ".png")):
            return k
    return None

def sprite_image(path):
    im = Image.open(os.path.join(VANILLA, "textures", path + ".png")).convert("RGBA")
    w = im.size[0]
    return im.crop((0, 0, w, w))   # first frame of animated strips

def sprite_voxel(item, depth=3.0, texture=None, alpha=40, scale=1.0, cx=8.0, cy=8.0, extra_depth=None):
    """Extrude an item sprite into crisp 3D voxels (greedy-merged rectangles), front/back faces
    textured per pixel with the sprite itself, sides with the pixel colour. Returns elements."""
    path = texture or sprite_path(item)
    im = sprite_image(path)
    n = im.size[0]
    t = tex(path)
    px = im.load()
    solid = [[px[x, y][3] >= alpha for x in range(n)] for y in range(n)]
    used = [[False] * n for _ in range(n)]
    u = 16.0 / n * scale
    els = []
    z0 = 8.0 - depth / 2; z1 = 8.0 + depth / 2
    ox = cx - 8.0 * scale; oy = cy - 8.0 * scale
    for y in range(n):
        for x in range(n):
            if not solid[y][x] or used[y][x]:
                continue
            x2 = x
            while x2 + 1 < n and solid[y][x2 + 1] and not used[y][x2 + 1]:
                x2 += 1
            y2 = y
            while y2 + 1 < n and all(solid[y2 + 1][xx] and not used[y2 + 1][xx] for xx in range(x, x2 + 1)):
                y2 += 1
            for yy in range(y, y2 + 1):
                for xx in range(x, x2 + 1):
                    used[yy][xx] = True
            uv = [x * 16.0 / n, y * 16.0 / n, (x2 + 1) * 16.0 / n, (y2 + 1) * 16.0 / n]
            mx0 = ox + x * u; mx1 = ox + (x2 + 1) * u
            my1 = oy + 16.0 * scale - y * u; my0 = oy + 16.0 * scale - (y2 + 1) * u
            side = [uv[0], uv[1], min(16, uv[0] + 16.0 / n), min(16, uv[1] + 16.0 / n)]
            els.append(box([mx0, my0, z0], [mx1, my1, z1], t,
                           {"north": face(t, uv), "south": face(t, uv), "east": face(t, side), "west": face(t, side),
                            "up": face(t, side), "down": face(t, side)}))
    return els

def diagonal_rod(texture, thickness, length=22.0, uv=None, light=None):
    """Rod along the sprite diagonal (bottom-left to top-right), like handheld vanilla items."""
    t = tex(texture)
    h = length / 2
    return box([8 - thickness / 2, 8 - h, 8 - thickness / 2], [8 + thickness / 2, 8 + h, 8 + thickness / 2], t, uv,
               rotation={"origin": [8, 8, 8], "axis": "z", "angle": -45}, light=light)

WOOD_TYPES = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar", "bamboo", "crimson", "warped"]
COLORS = ["white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"]

def extras():
    cat = "hero"
    made = []
    def emit(item, els, display=None, category=cat):
        if not item_exists(item):
            return
        write_model(item, els, category, display)
        made.append(item)

    # ---- voxel-extruded iconic sprites (depth 3)
    voxel_items = {
        "trident": 2.6, "bow": 2.4, "crossbow": 3.0, "wind_charge": 4.0, "fire_charge": 4.0, "snowball": 4.0, "egg": 4.0,
        "blue_egg": 4.0, "brown_egg": 4.0, "nether_star": 3.0, "firework_rocket": 3.0, "brush": 2.6, "goat_horn": 3.0,
        "saddle": 3.0, "elytra": 2.6, "lead": 2.4, "fishing_rod": 2.4, "flint_and_steel": 2.6, "shears": 2.4,
        "flower_pot": 4.0, "armor_stand": 2.6, "heart_of_the_sea": 4.0, "turtle_egg": 4.0, "blaze_rod": 2.6,
        "breeze_rod": 2.6, "amethyst_shard": 2.6, "echo_shard": 2.6, "name_tag": 2.2, "bone": 2.6,
    }
    for item, depth in voxel_items.items():
        if not item_exists(item):
            continue
        src = "crossbow_standby" if item == "crossbow" else item
        if sprite_path(src) is None:
            src = item
        els = sprite_voxel(src, depth)
        if item == "trident":
            # raised 3D centre prong + collar so the head reads in 3D
            tt = tex("entity/trident/trident")
            els.append(box([7.2, 10.5, 6.4], [8.8, 15.8, 9.6], tt, [2, 2, 4, 8], rotation={"origin": [8, 8, 8], "axis": "z", "angle": -45}))
            els.append(box([6.9, 9.6, 6.6], [9.1, 10.8, 9.4], tt, [0, 0, 4, 2], rotation={"origin": [8, 8, 8], "axis": "z", "angle": -45}))
        if item in ("wind_charge", "fire_charge", "snowball", "egg", "blue_egg", "brown_egg", "heart_of_the_sea", "turtle_egg"):
            # rounded core: second slab rotated 45 degrees around y gives an octagonal orb silhouette
            els2 = sprite_voxel("crossbow_standby" if item == "crossbow" else item, depth * 0.72)
            for e in els2:
                e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
            els += els2
        if item == "nether_star":
            glow = sprite_voxel(item, depth * 0.6)
            for e in glow:
                e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
                e["light_emission"] = 12
            for e in els:
                e["light_emission"] = 12
            els += glow
        disp = HANDHELD_DISPLAY if item in ("trident", "brush", "fishing_rod", "blaze_rod", "breeze_rod") else None
        emit(item, els, disp)

    # ---- bundles: 3D tied leather pouch (all colours)
    for c in [""] + [c + "_" for c in COLORS]:
        item = c + "bundle"
        if item_exists(item) and sprite_path(item):
            els = sprite_voxel(item, 5.0)
            emit(item, els)

    # ---- chains: 3D linked chain (item texture extruded, plus cross links)
    for item in ["iron_chain"] + [p + "copper_chain" for p in ("", "exposed_", "weathered_", "oxidized_", "waxed_", "waxed_exposed_", "waxed_weathered_", "waxed_oxidized_")]:
        if not item_exists(item):
            continue
        sp = sprite_path(item) or sprite_path(item.replace("waxed_", ""))
        if sp is None:
            continue
        els = sprite_voxel(item, 2.0, texture=sp)
        cross = sprite_voxel(item, 2.0, texture=sp)
        for e in cross:
            e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": 45}
        emit(item, els + cross)

    # ---- item frames & painting: 3D wooden frame with a recessed canvas
    for item in ("item_frame", "glow_item_frame"):
        if not item_exists(item):
            continue
        ft = tex("item/" + item)
        els = sprite_voxel(item, 1.6)
        emit(item, els)
    if item_exists("painting"):
        emit("painting", sprite_voxel("painting", 1.6))

    # ---- redstone: repeater & comparator (board + torches), lever, tripwire hook
    stone = tex("block/smooth_stone")
    for item, torches in (("repeater", [(4.0, False), (11.0, False)]), ("comparator", [(3.5, False), (10.0, True)])):
        if not item_exists(item):
            continue
        bt = tex("item/" + item)
        rt = tex("block/redstone_torch")
        els = [box([1, 6.5, 1], [15, 8.5, 15], stone, {"up": face(bt), "down": face(stone)})]
        for (z, front) in torches:
            els.append(box([7.0, 8.5, z - 1.0], [9.0, 12.5, z + 1.0], rt, [7, 4, 9, 12], light=7))
            els.append(box([6.8, 12.3, z - 1.2], [9.2, 13.3, z + 1.2], rt, [6, 6, 10, 8], light=7))
        if item == "comparator":
            qt = tex("item/nether_quartz") if os.path.exists(os.path.join(VANILLA, "textures", "item", "nether_quartz.png")) else stone
            els.append(box([7.0, 8.5, 12.0], [9.0, 11.0, 14.0], qt))
        emit(item, els)
    if item_exists("lever"):
        lt = tex("block/lever"); cob = tex("block/cobblestone") if os.path.exists(os.path.join(VANILLA, "textures", "block", "cobblestone.png")) else stone
        els = [box([3, 0, 4], [13, 3, 12], cob),
               box([7.0, 3, 7.0], [9.0, 15.0, 9.0], lt, [7, 0, 9, 12], rotation={"origin": [8, 3, 8], "axis": "x", "angle": -22.5})]
        emit("lever", els)
    if item_exists("tripwire_hook"):
        emit("tripwire_hook", sprite_voxel("tripwire_hook", 2.6))

    # ---- music discs: 3D beveled vinyl record lying flat-ish, label in the middle
    discs = sorted(f[:-5] for f in os.listdir(os.path.join(VANILLA, "items")) if f.startswith("music_disc_"))
    for item in discs:
        dt = tex("item/" + item)
        els = []
        # octagonal disc approximation from three stacked slabs
        for (inset, y0, y1) in ((0.0, 0.6, 1.6), (0.0, 0.0, 0.6)):
            pass
        els.append(box([1.0, 6.6, 3.0], [15.0, 9.4, 13.0], dt, {"north": face(dt), "south": face(dt), "up": face(dt), "down": face(dt)}))
        els.append(box([3.0, 6.6, 1.0], [13.0, 9.4, 15.0], dt, {"east": face(dt), "west": face(dt), "up": face(dt), "down": face(dt)}))
        els.append(box([2.0, 6.6, 2.0], [14.0, 9.4, 14.0], dt))
        # bevelled rim
        els.append(box([1.6, 6.3, 3.4], [14.4, 6.6, 12.6], dt))
        els.append(box([3.4, 6.3, 1.6], [12.6, 6.6, 14.4], dt))
        els.append(box([1.6, 9.4, 3.4], [14.4, 9.7, 12.6], dt))
        els.append(box([3.4, 9.4, 1.6], [12.6, 9.7, 14.4], dt))
        # centre hole
        els.append(box([7.3, 6.2, 7.3], [8.7, 9.8, 8.7], tex("block/black_concrete")))
        emit(item, els)

    # ---- signs, hanging signs, doors, beds: extruded item sprites with real depth + 3D posts / legs
    for w in WOOD_TYPES:
        item = w + "_sign"
        if item_exists(item) and sprite_path(item):
            els = sprite_voxel(item, 1.6)
            st = tex(sprite_path(item))
            els.append(box([7.0, 0.0, 7.2], [9.0, 6.0, 8.8], st, [6, 10, 10, 16]))
            emit(item, els)
        item = w + "_hanging_sign"
        if item_exists(item) and sprite_path(item):
            els = sprite_voxel(item, 1.6)
            emit(item, els)
        item = w + "_door"
        if item_exists(item):
            sp = sprite_path(item)
            if sp:
                els = sprite_voxel(item, 3.0, texture=sp)
                if len(els) == 1:
                    # solid door sprite (birch, spruce, dark oak, ...): add a raised frame trim and a 3D handle/knocker
                    # so the door reads as genuinely 3D instead of a single extruded slab.
                    e0 = els[0]
                    x0, y0, z0 = e0["from"]; x1, y1, z1 = e0["to"]
                    dt = tex(sp)
                    trim = 1.0
                    f, b = 0.45, 0.45   # how far the trim / handle stands out of the front and back faces
                    for zz0, zz1 in ((z0 - f, z0 + 0.05), (z1 - 0.05, z1 + b)):
                        els.append(box([x0, y1 - trim, zz0], [x1, y1, zz1], dt, [x0, 16 - y1, x1, 16 - (y1 - trim)]))       # top rail
                        els.append(box([x0, y0, zz0], [x1, y0 + trim, zz1], dt, [x0, 16 - (y0 + trim), x1, 16 - y0]))       # bottom rail
                        els.append(box([x0, y0 + trim, zz0], [x0 + trim, y1 - trim, zz1], dt, [x0, 16 - (y1 - trim), x0 + trim, 16 - (y0 + trim)]))  # left stile
                        els.append(box([x1 - trim, y0 + trim, zz0], [x1, y1 - trim, zz1], dt, [x1 - trim, 16 - (y1 - trim), x1, 16 - (y0 + trim)]))  # right stile
                        els.append(box([x0 + trim, 8.0, zz0], [x1 - trim, 9.0, zz1], dt, [x0 + trim, 7.0, x1 - trim, 8.0]))   # middle rail
                    # handle: back plate + knob sticking out on both faces, on the latch side (right)
                    hx0, hx1 = x1 - 3.0, x1 - 1.6
                    hy = 7.0
                    els.append(box([hx0, hy - 1.4, z0 - 0.75], [hx1, hy + 1.4, z0], dt, [hx0, 16 - (hy + 1.4), hx1, 16 - (hy - 1.4)]))
                    els.append(box([hx0, hy - 1.4, z1], [hx1, hy + 1.4, z1 + 0.75], dt, [hx0, 16 - (hy + 1.4), hx1, 16 - (hy - 1.4)]))
                    kx0, kx1 = hx0 + 0.3, hx1 - 0.3
                    els.append(box([kx0, hy - 0.4, z0 - 1.35], [kx1, hy + 0.4, z0 - 0.7], dt, [kx0, 16 - (hy + 0.4), kx1, 16 - (hy - 0.4)]))
                    els.append(box([kx0, hy - 0.4, z1 + 0.7], [kx1, hy + 0.4, z1 + 1.35], dt, [kx0, 16 - (hy + 0.4), kx1, 16 - (hy - 0.4)]))
                emit(item, els)
    for c in COLORS + ["straw"]:
        item = c + "_bed"
        if item_exists(item) and sprite_path(item):
            emit(item, sprite_voxel(item, 3.4))
    return made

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
    "fixed": {"rotation": [15, 205, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 315, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 315, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 315, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 315, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}

def chest_closed(els, texture, x0, y0, z0, w, d, h_body, h_lid):
    ct = tex(texture); tw, th = texsize(texture)
    els.append(ebox([x0, y0, z0], [x0 + w, y0 + h_body, z0 + d], ct, 0, 19, tw, th))
    els.append(ebox([x0, y0 + h_body, z0], [x0 + w, y0 + h_body + h_lid, z0 + d], ct, 0, 0, tw, th))
    lw = w / 7.0
    els.append(box([x0 + w / 2 - lw / 2, y0 + h_body - h_lid * 0.5, z0 - 0.6], [x0 + w / 2 + lw / 2, y0 + h_body + h_lid * 0.6, z0], ct,
                   entity_uvs(0, 0, 2, 4, 1, tw, th)))

def chest_screaming(els, texture, x0, y0, z0, w, d, h_body, h_lid, face_details=True):
    """Chest with its lid flung wide open (~75 degrees, leaning back) showing a dark hollow mouth,
    with teeth along the rim and the lid edge, wide scared eyes and the latch as a tongue."""
    ct = tex(texture); tw, th = texsize(texture)
    dark = tex("block/black_concrete")
    white = tex("block/bone_block_side") if os.path.exists(os.path.join(VANILLA, "textures", "block", "bone_block_side.png")) else tex("block/white_wool")
    pupil = tex("block/black_concrete")
    tongue = tex("block/red_wool") if os.path.exists(os.path.join(VANILLA, "textures", "block", "red_wool.png")) else ct
    wall = max(0.6, w * 0.08)
    top = y0 + h_body
    # hollow body: floor + 4 walls
    els.append(ebox([x0, y0, z0], [x0 + w, y0 + wall, z0 + d], ct, 0, 19, tw, th))
    els.append(box([x0, y0 + wall, z0], [x0 + w, top, z0 + wall], ct, entity_uvs(0, 19, 14, 10, 14, tw, th)["north"]))
    els.append(box([x0, y0 + wall, z0 + d - wall], [x0 + w, top, z0 + d], ct, entity_uvs(0, 19, 14, 10, 14, tw, th)["south"]))
    els.append(box([x0, y0 + wall, z0 + wall], [x0 + wall, top, z0 + d - wall], ct, entity_uvs(0, 19, 14, 10, 14, tw, th)["west"]))
    els.append(box([x0 + w - wall, y0 + wall, z0 + wall], [x0 + w, top, z0 + d - wall], ct, entity_uvs(0, 19, 14, 10, 14, tw, th)["east"]))
    # dark hollow interior, slightly below the rim
    ins = wall * 0.9
    els.append(box([x0 + ins, y0 + wall, z0 + ins], [x0 + w - ins, top - h_body * 0.25, z0 + d - ins], dark))
    # lid flung open: upright slab at the back, leaning back ~15 degrees from vertical (= ~75 degrees open)
    lid_h = d * 0.92
    hinge = [x0 + w / 2, top, z0 + d]
    rot = {"origin": hinge, "axis": "x", "angle": 15}
    els.append(ebox([x0, top, z0 + d - h_lid], [x0 + w, top + lid_h, z0 + d], ct, 0, 0, tw, th, rotation=rot))
    # teeth: upper teeth hanging from the lid's front edge, lower teeth on the front rim
    n = 4 if w >= 8 else 3
    step = (w - 2 * wall) / n
    twd = step * 0.55
    lean = math.tan(math.radians(15))
    for i in range(n):
        tx = x0 + wall + step * i + (step - twd) / 2
        # lower jaw teeth on the front rim
        els.append(box([tx, top - 0.1, z0 - 0.15], [tx + twd, top + h_body * 0.28, z0 + wall * 0.8], white))
        # upper teeth under the open lid front edge (lid front edge is near z0 + d - h_lid, shifted back by lean)
        zt = z0 + d - h_lid
        els.append(box([tx + step * 0.2, top + lid_h - h_body * 0.3, zt - 0.1], [tx + step * 0.2 + twd, top + lid_h, zt + 0.6], white, rotation=rot))
    # latch tongue hanging out over the front rim
    lw = w / 7.0
    els.append(box([x0 + w / 2 - lw / 2, top - h_body * 0.55, z0 - 0.7], [x0 + w / 2 + lw / 2, top - h_body * 0.05, z0], ct, entity_uvs(0, 0, 2, 4, 1, tw, th)))
    els.append(box([x0 + w / 2 - lw * 0.45, top - h_body * 0.5, z0 - 1.9], [x0 + w / 2 + lw * 0.45, top - h_body * 0.25, z0 - 0.6], tongue))
    if face_details:
        # wide scared eyes on the front face
        ew = w * 0.2
        ey0 = y0 + h_body * 0.3; ey1 = ey0 + ew
        for ex in (x0 + w * 0.14, x0 + w - w * 0.14 - ew):
            els.append(box([ex, ey0, z0 - 0.35], [ex + ew, ey1, z0], white))
            p = ew * 0.4
            els.append(box([ex + (ew - p) / 2, ey0 + (ew - p) / 2, z0 - 0.5], [ex + (ew + p) / 2, ey0 + (ew + p) / 2, z0 - 0.35], pupil))

def chests():
    for item, texture in CHEST_ITEMS.items():
        if not item_exists(item):
            continue
        if not os.path.exists(os.path.join(VANILLA, "textures", texture + ".png")):
            continue
        els = []
        chest_screaming(els, texture, 1, 1, 1, 14, 14, 9, 4.5)
        name = item + "_falling"
        write_model(name, els, "hero", face_viewer(CHEST_DISPLAY, chest=True))
        VARIANTS[item] = (name, "hero")

def falling_variants():
    chests()
    disp = scaled_display(DISPLAY, 0.95)
    for wood in WOODS + ["bamboo"]:
        raft = wood == "bamboo"
        cbase = "bamboo_chest_raft" if raft else wood + "_chest_boat"
        t = "entity/boat/" + wood
        ht = tex(t); tw, th = texsize(t)
        els = []; boat_hull(els, ht, tw, th, raft); oars(els, ht, tw, th, raft)
        chest_screaming(els, "entity/chest/normal", 3.5, 3.0, 3.2, 9, 5.6, 3.6, 1.8, face_details=True)
        name = cbase + "_falling"
        write_model(name, els, "boats", face_viewer(disp))
        VARIANTS[cbase] = (name, "boats")
    mt = tex("entity/minecart/minecart"); tw, th = texsize("entity/minecart/minecart")
    els = []
    els.append(ebox([1, 2, 1], [15, 3.5, 15], mt, 0, 0, tw, th))
    els.append(ebox([1, 3.5, 1], [15, 8, 2.5], mt, 0, 0, tw, th))
    els.append(ebox([1, 3.5, 13.5], [15, 8, 15], mt, 0, 0, tw, th))
    els.append(ebox([1, 3.5, 2.5], [2.5, 8, 13.5], mt, 0, 0, tw, th))
    els.append(ebox([13.5, 3.5, 2.5], [15, 8, 13.5], mt, 0, 0, tw, th))
    iron = tex("block/iron_block")
    for x in (1.5, 12.5):
        for z in (2.0, 11.5):
            els.append(box([x, 0, z], [x + 2, 2.2, z + 2.5], iron))
    chest_screaming(els, "entity/chest/normal", 3.2, 3.5, 3.2, 9.6, 9.6, 4.2, 2.0)
    write_model("chest_minecart_falling", els, "minecarts", face_viewer(DISPLAY))
    VARIANTS["chest_minecart"] = ("chest_minecart_falling", "minecarts")
    # wide-eyed panicked axolotl
    els = []; bucket_shell(els); liquid(els, tex("block/water_still"), 8.3)
    ax = tex("entity/axolotl/axolotl_lucy")
    tw, th = texsize("entity/axolotl/axolotl_lucy")
    white = tex("block/white_concrete"); dark = tex("block/black_concrete")
    els.append(ebox([4.5, 8.0, 5.5], [11.5, 11.0, 12.5], ax, 0, 11, tw, th))
    els.append(ebox([5.0, 9.4, 1.5], [11.0, 13.4, 5.5], ax, 0, 1, tw, th))
    # gills perked up and splayed outward
    els.append(box([5.0, 13.4, 3.4], [11.0, 16.0, 3.9], ax, entity_uvs(3, 37, 8, 3, 0.5, tw, th)))
    els.append(box([4.3, 9.6, 3.4], [5.0, 14.6, 3.9], ax, entity_uvs(0, 40, 3, 7, 0.5, tw, th), rotation={"origin": [5.0, 10.0, 3.6], "axis": "z", "angle": 45}))
    els.append(box([11.0, 9.6, 3.4], [11.7, 14.6, 3.9], ax, entity_uvs(11, 40, 3, 7, 0.5, tw, th), rotation={"origin": [11.0, 10.0, 3.6], "axis": "z", "angle": -45}))
    els.append(box([7.8, 9.0, 12.0], [8.2, 13.0, 15.6], ax, [4 * 16 / tw, 19 * 16 / th, 12 * 16 / tw, 24 * 16 / th]))
    # big wide white eyes on the front of the head with tiny startled pupils
    for ex in (5.1, 8.7):
        els.append(box([ex, 10.9, 1.05], [ex + 2.2, 13.2, 1.5], white))
        els.append(box([ex + 0.85, 11.8, 0.85], [ex + 1.35, 12.3, 1.05], dark))
    # tiny startled open "O" mouth
    els.append(box([7.35, 9.65, 1.2], [8.65, 10.75, 1.5], dark))
    els.append(box([7.65, 9.9, 1.1], [8.35, 10.5, 1.2], tex("block/black_wool") if os.path.exists(os.path.join(VANILLA, "textures", "block", "black_wool.png")) else dark))
    write_model("axolotl_bucket_falling", els, "buckets", face_viewer(scaled_display(DISPLAY, 0.92)))
    VARIANTS["axolotl_bucket"] = ("axolotl_bucket_falling", "buckets")

def atlas_and_index():
    sources = []
    for alias, path in sorted(ALIASES.items()):
        src = {"type": "minecraft:single", "resource": "minecraft:" + path, "sprite": alias}
        sources.append(src)
    p = os.path.join(OUT, "assets", "minecraft", "atlases")
    os.makedirs(p, exist_ok=True)
    with open(os.path.join(p, "items.json"), "w") as f:
        json.dump({"sources": sources}, f, indent=1)
    idx = {"models": {k: {"model": "items3d:item/" + k, "category": v} for k, v in sorted(MODELS.items()) if k not in VARIANT_FILES}}
    idx["variants"] = {k: {"model": "items3d:item/" + m, "category": c} for k, (m, c) in sorted(VARIANTS.items())}
    with open(os.path.join(OUT, "assets", "items3d", "models_index.json"), "w") as f:
        json.dump(idx, f, indent=1)
    with open(os.path.join(OUT, "assets", "items3d", "texture_aliases.json"), "w") as f:
        json.dump({k: "minecraft:" + v for k, v in sorted(ALIASES.items())}, f, indent=1)

if __name__ == "__main__":
    for f in os.listdir(MODEL_DIR):
        if f.endswith(".json"):
            os.remove(os.path.join(MODEL_DIR, f))
    buckets(); boats(); mace(); minecarts(); potions(); heroes()
    extras(); falling_variants()
    VARIANT_FILES.update(m for m, c in VARIANTS.values())
    atlas_and_index()
    print("generated", len(MODELS) - len(VARIANT_FILES), "normal models +", len(VARIANT_FILES), "falling variants,", len(ALIASES), "texture aliases")
