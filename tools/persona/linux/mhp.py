# I file «.pack» di ara3d-data: gzip con «MHP1», la lunghezza, un indice JSON e i numeri uno dopo l'altro.
import gzip, json, struct, numpy as np
T = {"Uint32Array": "<u4", "Float32Array": "<f4", "Uint8Array": "u1", "Uint16Array": "<u2", "Int16Array": "<i2", "Int32Array": "<i4"}
def load(path):
    d = gzip.open(path).read()
    assert d[:4] == b"MHP1"
    n = struct.unpack("<I", d[4:8])[0]
    head = json.loads(d[8:8 + n])
    base = 8 + n
    base += (-base) % 4
    return head["meta"], {a["name"]: np.frombuffer(d, T[a["type"]], a["length"], base + a["offset"]) for a in head["arrays"]}
