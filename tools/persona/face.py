# Il viso della donna: con la sola scelta «donna» resta squadrato, da uomo. Qualche ritocco con le forme di MakeHuman.
import os
from bl_ext.user_default.mpfb.services.targetservice import TargetService
import bl_ext.user_default.mpfb as mpfb

DATA = os.path.join(os.path.dirname(mpfb.__file__), "data", "targets")
# (cartella, forma, quanto); «?-» vale per il lato sinistro e il destro
SHAPES = [("chin", "chin-width-decr", 0.7), ("chin", "chin-bones-decr", 0.7), ("chin", "chin-height-decr", 0.3),
          ("head", "head-oval", 0.7), ("cheek", "?-cheek-bones-incr", 0.4), ("cheek", "?-cheek-volume-incr", 0.15),
          ("nose", "nose-width1-decr", 0.4), ("nose", "nose-width2-decr", 0.4), ("nose", "nose-scale-horiz-decr", 0.35),
          ("nose", "nose-point-up", 0.25), ("nose", "nose-volume-decr", 0.3),
          ("mouth", "mouth-upperlip-volume-incr", 0.6), ("mouth", "mouth-lowerlip-volume-incr", 0.5),
          ("mouth", "mouth-cupidsbow-incr", 0.4), ("mouth", "mouth-angles-up", 0.3),
          ("eyes", "?-eye-scale-incr", 0.3), ("eyes", "?-eye-corner2-up", 0.3), ("eyebrows", "eyebrows-angle-up", 0.3),
          ("eyebrows", "eyebrows-trans-up", 0.2), ("neck", "neck-scale-horiz-decr", 0.4)]


def feminine(base):
    for folder, name, weight in SHAPES:
        for side in (("l", "r") if name.startswith("?") else ("",)):
            path = os.path.join(DATA, folder, name.replace("?", side) + ".target.gz")
            TargetService.load_target(base, path, weight=weight)
