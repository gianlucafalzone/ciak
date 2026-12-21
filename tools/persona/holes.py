# Dietro i capelli, tra l'orecchio e la testa, Cycles lascia qualche macchia nera piena (dove le lamine dei capelli
# finiscono dentro la testa). Nient'altro nella persona è così nero (le pupille e le ciglia no): quei pixel diventano
# trasparenti, col bordo appena più chiaro, e si vede quello che c'è dietro.
import numpy as np

BLACK = 0.035  # il canale più chiaro sotto questo: la macchia
EDGE = 0.12    # il bordo della macchia, solo se tocca la macchia


def clear(px):
    """px: righe × colonne × RGBA (0–1, colori già da vedere). Restituisce quanti pixel ha tolto."""
    mx = px[:, :, :3].max(axis=2)
    spot = (px[:, :, 3] > 0.5) & (mx < BLACK)
    if not spot.any():
        return 0
    near = np.zeros_like(spot)
    for dy in (-1, 0, 1):
        for dx in (-1, 0, 1):
            near |= np.roll(np.roll(spot, dy, 0), dx, 1)
    spot |= near & (mx < EDGE)
    px[spot, 3] = 0.0
    return int(spot.sum())
