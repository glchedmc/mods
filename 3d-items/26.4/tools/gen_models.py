#!/usr/bin/env python3
"""Generates the custom 3D item models for 3D Items (items3d) from vanilla textures.

Every texture a model uses is aliased into the items atlas as items3d:<kind>/<name>
through assets/minecraft/atlases/items.json, so a model can mix block, item and entity
textures without tripping Minecraft's single-atlas check for item models.

Usage: gen_models.py <vanilla_assets_dir> <resources_out_dir>
"""
import json, os, sys, zipfile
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
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "thirdperson_lefthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.375, 0.375, 0.375]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.4, 0.4, 0.4]},
}

HANDHELD_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.3, 0.3, 0.3]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.6, 0.6, 0.6]},
    "head": {"rotation": [0, 180, 0], "translation": [0, 8, 0], "scale": [1, 1, 1]},
    "thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 4.0, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
    "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
}

MODELS = {}  # item id -> category

def write_model(item, elements, category, display=None, particle=None):
    m = {"gui_light": "side", "textures": {}, "elements": elements,
         "display": display or DISPLAY}
    if particle:
        m["textures"]["particle"] = particle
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
    write_model("axolotl_bucket", els, cat, scaled_display(DISPLAY, 0.92))

    fish = {
        "cod_bucket": ("entity/fish/cod", (1.6, 3.2, 6.0)),
        "salmon_bucket": ("entity/fish/salmon", (1.6, 3.6, 7.0)),
        "pufferfish_bucket": ("entity/fish/pufferfish", (4.5, 4.5, 4.5)),
        "tropical_fish_bucket": ("entity/fish/tropical_a", (1.0, 3.6, 5.5)),
    }
    for item, (t, (w, h, d)) in fish.items():
        els = []; bucket_shell(els); liquid(els, water, 8.3)
        ft = tex(t); tw, th = texsize(t)
        x0 = 8 - w / 2 - 0.6; z0 = 8 - d / 2
        els.append(ebox([x0, 6.5, z0], [x0 + w, 6.5 + h + 2.2, z0 + d], ft, 0, 0, tw, th, rotation={"origin": [8, 8, 8], "axis": "z", "angle": 22.5}))
        # tail fin
        els.append(box([x0 + w / 2 - 0.2, 8.0, z0 + d - 0.2], [x0 + w / 2 + 0.2, 11.5, min(15.5, z0 + d + 2.0)], ft, [0, 0, 4, 4],
                       rotation={"origin": [8, 8, 8], "axis": "z", "angle": 22.5}))
        write_model(item, els, cat)

    # tadpole bucket
    els = []; bucket_shell(els); liquid(els, water, 8.3)
    tp = tex("entity/tadpole/tadpole"); tw, th = texsize("entity/tadpole/tadpole")
    els.append(ebox([6, 7.6, 5], [10, 10.4, 9.5], tp, 0, 0, tw, th))
    els.append(box([7.8, 8.4, 9.5], [8.2, 10.0, 13.5], tp, [0, 0, 8, 8]))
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
    # bell: hand built body + top
    bt = tex("entity/bell/bell_body"); tw, th = texsize("entity/bell/bell_body")
    els = [
        ebox([3, 1, 3], [13, 10, 13], bt, 0, 0, tw, th),
        ebox([4, 10, 4], [12, 13, 12], bt, 0, 0, tw, th),
        box([7, 13, 7], [9, 15, 9], tex("block/dark_oak_planks")),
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

def atlas_and_index():
    sources = []
    for alias, path in sorted(ALIASES.items()):
        src = {"type": "minecraft:single", "resource": "minecraft:" + path, "sprite": alias}
        sources.append(src)
    p = os.path.join(OUT, "assets", "minecraft", "atlases")
    os.makedirs(p, exist_ok=True)
    with open(os.path.join(p, "items.json"), "w") as f:
        json.dump({"sources": sources}, f, indent=1)
    idx = {"models": {k: {"model": "items3d:item/" + k, "category": v} for k, v in sorted(MODELS.items())}}
    with open(os.path.join(OUT, "assets", "items3d", "models_index.json"), "w") as f:
        json.dump(idx, f, indent=1)
    with open(os.path.join(OUT, "assets", "items3d", "texture_aliases.json"), "w") as f:
        json.dump({k: "minecraft:" + v for k, v in sorted(ALIASES.items())}, f, indent=1)

if __name__ == "__main__":
    buckets(); boats(); mace(); minecarts(); potions(); heroes()
    atlas_and_index()
    print("generated", len(MODELS), "models,", len(ALIASES), "texture aliases")
