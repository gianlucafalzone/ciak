# Dove Blender e i siti di MakeHuman non si raggiungono (le sessioni cloud): al posto delle risorse ufficiali, quelle CC0
# di MakeHuman ripubblicate nel pacchetto npm «ara3d-data», rimesse nel formato di MPFB (.mhclo, .obj, .mhmat). Serve solo
# per la donna. Questi passi rifanno quella di prima, in maglietta blu e coi capelli a lamine: quella di adesso (donna.py)
# si fa con ../make.sh; qui servirebbe anche la giacca (male_casualsuit05). Passi:
#   uv venv -p python3.11 venv && uv pip install -p venv/bin/python 'bpy==4.5.*' numpy
#   copiare src/mpfb di github.com/makehumancommunity/mpfb2 in ~/.config/blender/4.5/extensions/user_default/mpfb
#   npm pack ara3d-data@1.4.0 && tar -xzf ara3d-data-1.4.0.tgz
#   venv/bin/python conv.py ~/.config/blender/4.5/extensions/.user/user_default/mpfb/data package/assets
#   venv/bin/python bl.py - ../donna_tex.py <data>/clothes/female_casualsuit01/outfit_female_casualsuit01.jpg
#   venv/bin/python bl.py - ../build.py <cartella>/donna.blend female_casualsuit01 shoes01 long01 young_caucasian_female woman subject
#   venv/bin/python bl.py donna.blend ../render_set.py <assets/persona> wm 640 80 m.list     (e le altre come in ../make.sh)
import json, os, shutil, sys, numpy as np, mhp
data, A = sys.argv[1], os.path.join(sys.argv[2], "")  # cartella data di MPFB, «assets» di ara3d-data
base = mhp.load(A + "base.pack")[1]["positions"].reshape(-1, 3).astype(float)
cat = json.load(open(A + "catalog.json"))


def material(folder, name, mat):
    lines = ["name " + name]
    for key, tag in (("diffuse", "diffuseTexture"), ("normal", "normalmapTexture")):
        t = mat.get(key)
        if t:
            shutil.copy(A + "textures/" + t, folder)
            lines.append("%s %s" % (tag, t))
    lines.append("roughness %s" % mat.get("roughness", 0.6))
    if mat.get("alpha") in ("mask", "blend"):
        lines += ["transparent True", "alphaToCoverage True", "backfaceCull False"]
    open(os.path.join(folder, name + ".mhmat"), "w").write("\n".join(lines) + "\n")


def proxy(kind, name, pack):
    meta, a = mhp.load(A + "proxies/" + pack + ".pack")
    folder = os.path.join(data, kind, name)
    os.makedirs(folder, exist_ok=True)
    refs, w, off = [a[k].reshape(-1, 3) for k in ("refs", "weights", "offsets")]
    sc = meta.get("scale")
    s = np.ones(3)
    if sc:
        for i, (v1, v2, den) in enumerate(sc):
            s[i] = abs(base[v1][i] - base[v2][i]) / den
    pos = (base[refs] * w[:, :, None]).sum(axis=1) + off * s
    obj = ["v %f %f %f" % tuple(p) for p in pos] + ["vt %f %f" % tuple(t) for t in a["uvs"].reshape(-1, 2)]
    i = 0
    for n in a["faceSizes"]:
        obj.append("f " + " ".join("%d/%d" % (a["faceVerts"][i + j] + 1, a["faceUVs"][i + j] + 1) for j in range(n)))
        i += n
    open(os.path.join(folder, name + ".obj"), "w").write("\n".join(obj) + "\n")
    clo = ["basemesh hm08", "name " + name, "obj_file %s.obj" % name, "z_depth %d" % meta.get("zDepth", 50)]
    if sc:
        clo += ["%s_scale %d %d %f" % ("xyz"[i], *sc[i]) for i in range(3)]
    mat = meta.get("material")
    if mat:
        clo.append("material %s.mhmat" % name)
        material(folder, name, mat)
    clo.append("verts 0")
    clo += ["%d %d %d %f %f %f %f %f %f" % (*r, *ww, *o) for r, ww, o in zip(refs, w, off)]
    if len(a.get("deleteVerts", [])):
        clo += ["", "delete_verts"]
        clo.append(" ".join(str(v) for v in a["deleteVerts"]))
    open(os.path.join(folder, name + ".mhclo"), "w").write("\n".join(clo) + "\n")


proxy("hair", "long01", "hair_long01")
proxy("clothes", "female_casualsuit01", "outfit_female_casualsuit01")
proxy("clothes", "shoes01", "shoes_shoes01")
proxy("eyes", "high-poly", "eyes_high-poly")
proxy("eyebrows", "eyebrow001", "eyebrows_eyebrow001")
proxy("eyelashes", "eyelashes01", "eyelashes_eyelashes01")
proxy("teeth", "teeth_base", "teeth_teeth_base")
for sk in cat["skins"]:
    if sk["id"] == "young_caucasian_female":
        f = os.path.join(data, "skins", sk["id"]); os.makedirs(f, exist_ok=True)
        material(f, sk["id"], sk["material"])
# gli occhi castani
f = os.path.join(data, "eyes", "high-poly")
material(f, "high-poly", {"diffuse": "eyes_brown.png", "roughness": 0.1})
s = open(f + "/high-poly.mhclo").read().replace("verts 0", "material high-poly.mhmat\nverts 0"); open(f + "/high-poly.mhclo", "w").write(s)
