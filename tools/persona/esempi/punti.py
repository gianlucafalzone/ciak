# I 468 punti di un viso col modello di MediaPipe (face_landmark.tflite, dentro i pacchetti macOS di mediapipe su PyPI):
# punti.py modello.tflite immagine cx cy lato uscita.npy. Vuole ai-edge-litert, opencv-python-headless e numpy.
import sys, numpy as np, cv2
from ai_edge_litert.interpreter import Interpreter
model, path, cx, cy, size, out = sys.argv[1], sys.argv[2], *map(float, sys.argv[3:6]), sys.argv[6]
it = Interpreter(model_path=model); it.allocate_tensors()
inp = it.get_input_details()[0]; outs = it.get_output_details()
img = cv2.imread(path)
angle = 0.0
for k in range(5):
    M = cv2.getRotationMatrix2D((cx, cy), angle, 192 / size)
    M[:, 2] += (96 - cx, 96 - cy)
    crop = cv2.warpAffine(img, M, (192, 192), flags=cv2.INTER_AREA, borderMode=cv2.BORDER_REPLICATE)
    it.set_tensor(inp['index'], (cv2.cvtColor(crop, cv2.COLOR_BGR2RGB).astype(np.float32) / 255)[None]); it.invoke()
    res = [it.get_tensor(o['index']) for o in outs]
    pts = next(r for r in res if r.size == 1404).reshape(468, 3)
    score = [float(r.ravel()[0]) for r in res if r.size == 1]
    Mi = cv2.invertAffineTransform(M)
    xy = pts[:, :2] @ Mi[:, :2].T + Mi[:, 2]
    p = np.c_[xy, pts[:, 2] * size / 192]
    lo, hi = xy.min(0), xy.max(0)
    cx, cy = (lo + hi) / 2; size = 1.5 * max(hi - lo)
    d = p[[263, 362]].mean(0) - p[[33, 133]].mean(0)
    angle = np.degrees(np.arctan2(d[1], d[0]))
np.save(out, p)
print("score", score, "box", cx, cy, size, "roll", angle)
