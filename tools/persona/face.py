# Il viso della donna: con la sola scelta «donna» resta squadrato, da uomo. Ritocchi con le forme di MakeHuman.
import os
from bl_ext.user_default.mpfb.services.targetservice import TargetService
import bl_ext.user_default.mpfb as mpfb

DATA = os.path.join(os.path.dirname(mpfb.__file__), "data", "targets")
# (cartella, forma, quanto); «?-» vale per il lato sinistro e il destro. «a» è il viso dell'app; gli altri sono gli esempi
# fra cui scegliere (assets/visi)
FACES = {
    # a cuore: zigomi alti e pieni, mento piccolo, occhi grandi, naso piccolo all'insù, labbra piene
    "a": [("head", "head-invertedtriangular", 0.45), ("head", "head-oval", 0.35), ("chin", "chin-width-decr", 0.55),
          ("chin", "chin-bones-decr", 0.45), ("chin", "chin-height-decr", 0.15), ("chin", "chin-prominent-incr", 0.25),
          ("cheek", "?-cheek-bones-incr", 0.45), ("cheek", "?-cheek-volume-decr", 0.2),
          ("nose", "nose-scale-vert-decr", 0.15), ("nose", "nose-width1-decr", 0.4), ("nose", "nose-width2-decr", 0.4),
          ("nose", "nose-point-up", 0.12), ("nose", "nose-volume-decr", 0.3),
          ("mouth", "mouth-scale-horiz-incr", 0.25), ("mouth", "mouth-upperlip-volume-incr", 0.55),
          ("mouth", "mouth-lowerlip-volume-incr", 0.6), ("mouth", "mouth-cupidsbow-incr", 0.4), ("mouth", "mouth-angles-up", 0.45),
          ("eyes", "?-eye-scale-incr", 0.45), ("eyes", "?-eye-corner2-up", 0.4), ("eyes", "?-eye-height2-incr", 0.25),
          ("eyebrows", "eyebrows-angle-up", 0.4), ("eyebrows", "eyebrows-trans-up", 0.25), ("forehead", "forehead-scale-vert-decr", 0.25),
          ("neck", "neck-scale-horiz-decr", 0.45)],
    # tondo e morbido
    "b": [("head", "head-round", 0.55), ("chin", "chin-height-decr", 0.3), ("chin", "chin-bones-decr", 0.8),
          ("cheek", "?-cheek-volume-incr", 0.3), ("nose", "nose-scale-vert-decr", 0.4), ("nose", "nose-point-width-incr", 0.2),
          ("nose", "nose-point-up", 0.1), ("mouth", "mouth-scale-horiz-decr", 0.2), ("mouth", "mouth-lowerlip-volume-incr", 0.8),
          ("mouth", "mouth-upperlip-volume-incr", 0.6), ("mouth", "mouth-angles-up", 0.5), ("mouth", "mouth-dimples-in", 0.5),
          ("eyes", "?-eye-scale-incr", 0.4), ("eyebrows", "eyebrows-angle-down", 0.2), ("neck", "neck-scale-horiz-decr", 0.3)],
    # lungo e deciso, mediterraneo
    "c": [("head", "head-oval", 0.5), ("head", "head-scale-vert-incr", 0.3), ("chin", "chin-height-incr", 0.1),
          ("chin", "chin-width-decr", 0.55), ("chin", "chin-bones-decr", 0.4), ("cheek", "?-cheek-bones-incr", 0.65), ("cheek", "?-cheek-volume-decr", 0.45),
          ("nose", "nose-scale-vert-incr", 0.25), ("nose", "nose-width1-decr", 0.5), ("nose", "nose-hump-incr", 0.2),
          ("mouth", "mouth-scale-horiz-incr", 0.45), ("mouth", "mouth-upperlip-volume-incr", 0.4),
          ("eyes", "?-eye-height2-decr", 0.25), ("eyes", "?-eye-corner2-up", 0.55), ("eyebrows", "eyebrows-angle-up", 0.55),
          ("neck", "neck-scale-vert-incr", 0.3), ("neck", "neck-scale-horiz-decr", 0.4)],
    # ovale e delicato, occhi distanti e orientali
    "d": [("head", "head-oval", 0.8), ("chin", "chin-width-decr", 0.45), ("chin", "chin-bones-decr", 0.5),
          ("cheek", "?-cheek-bones-incr", 0.35), ("cheek", "?-cheek-volume-incr", 0.2), ("nose", "nose-volume-decr", 0.6),
          ("nose", "nose-width3-decr", 0.3), ("nose", "nose-scale-depth-decr", 0.3), ("mouth", "mouth-scale-horiz-decr", 0.35),
          ("mouth", "mouth-upperlip-volume-incr", 0.6), ("mouth", "mouth-lowerlip-volume-incr", 0.4),
          ("eyes", "?-eye-epicanthus-in", 0.5), ("eyes", "?-eye-corner2-up", 0.45), ("eyes", "?-eye-trans-out", 0.2),
          ("eyebrows", "eyebrows-trans-up", 0.4), ("neck", "neck-scale-horiz-decr", 0.45)],
}


def feminine(base, face="a"):
    for folder, name, weight in FACES[face]:
        for side in (("l", "r") if name.startswith("?") else ("",)):
            path = os.path.join(DATA, folder, name.replace("?", side) + ".target.gz")
            TargetService.load_target(base, path, weight=weight)
