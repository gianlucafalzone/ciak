import os
SMALL = {"head-fat-decr": .2, "chin-bones-decr": .7, "nose-scale-horiz-decr": .4, "nose-width1-decr": .3, "nose-width2-decr": .4, "nose-width3-decr": .35,
         "nose-flaring-decr": .3, "nose-volume-decr": .3, "nose-hump-decr": .3, "eye-scale-incr": .55, "eye-bag-decr": .6, "eye-corner2-up": .25, "eyebrows-trans-up": .3,
         "mouth-angles-up": .6, "mouth-upperlip-volume-incr": .4, "mouth-lowerlip-volume-incr": .45, "mouth-upperlip-height-incr": .3, "mouth-lowerlip-height-incr": .25,
         "mouth-cupidsbow-incr": .3, "neck-scale-horiz-decr": .45, "measure-shoulder-dist-decr": .5, "forehead-scale-vert-decr": .5}
R = {
 # taglio cortissimo, castano scuro, occhi verdi, viso a cuore
 "1": dict(face={"head-invertedtriangular": .55, "chin-triangle": .4, "chin-width-decr": .6, "chin-height-decr": .3, "cheek-bones-incr": .5, "nose-point-up": .35, "nose-scale-vert-decr": .3},
           race=(0, 1, 0), skin="young_caucasian_female", brow="eyebrow001", eye="green", cut="garcon", part=.032, color=(.88, .72, .4), tone=(1.05, 1.12, 1.17)),
 # caschetto liscio nero, tratti un po' orientali
 "2": dict(face={"head-oval": .7, "chin-width-decr": .5, "chin-height-decr": .2, "cheek-bones-incr": .3, "cheek-volume-incr": .1, "nose-point-up": .2},
           race=(.6, .4, 0), skin="young_asian_female", brow="eyebrow001", eye="brown", cut="bob", part=.0, color=(.985, .95, .3), tone=(1.03, 1.08, 1.12)),
 # caschetto mosso biondo scuro, viso tondo e dolce, occhi azzurri
 "3": dict(face={"head-round": .45, "chin-width-decr": .35, "chin-height-decr": .35, "cheek-volume-incr": .3, "nose-point-up": .5, "nose-scale-vert-decr": .35, "mouth-scale-horiz-decr": .1},
           race=(0, 1, 0), skin="young_caucasian_female2", brow="eyebrow001", eye="blue", cut="mosso", part=.028, color=(.52, .27, .35), tone=(1.03, 1.07, 1.08)),
 # caschetto ramato con la frangia
 "4": dict(face={"head-oval": .5, "head-diamond": .3, "chin-width-decr": .7, "chin-triangle": .25, "cheek-bones-incr": .4, "nose-point-up": .3, "eye-height2-incr": .2},
           race=(0, 1, 0), skin="young_caucasian_female", brow="eyebrow006", eye="bluegreen", cut="frangia", part=.0, color=(.60, .45, .95), tone=(1.0, 1.05, 1.05)),
 # riccia, corta, pelle scura
 "5": dict(face={"head-oval": .8, "chin-width-decr": .6, "chin-height-decr": .2, "cheek-bones-incr": .5, "nose-point-width-decr": .3},
           race=(0, .35, .65), skin="young_african_female", brow="eyebrow001", eye="brown", cut="ricci", part=.02, color=(.985, .93, .4), tone=(.86, .86, .87)),
 # mediterranea: corto mosso fino alla mandibola, scuro, pelle olivastra
 "6": dict(face={"head-oval": .9, "chin-width-decr": .6, "chin-height-decr": .1, "cheek-bones-incr": .35, "nose-greek-incr": .15, "eye-height2-incr": .15, "mouth-scale-horiz-incr": .15},
           race=(.1, .8, .1), skin="young_caucasian_female2", brow="eyebrow010", eye="brownlight", cut="corto", part=.03, color=(.94, .80, .35), tone=(1.14, 1.28, 1.42)),
 # dal riferimento: ovale, dorata con qualche lentiggine, nocciola, castano mosso, maglia chiara
 "7": dict(face={"head-oval": .75, "chin-width-decr": .5, "chin-triangle": .2, "chin-height-decr": .1, "cheek-bones-incr": .4, "nose-point-up": .2, "nose-point-width-decr": .2,
                 "mouth-scale-horiz-incr": .25, "eye-scale-incr": .4, "eye-height2-decr": .2, "head-scale-horiz-decr": .4, "forehead-scale-vert-decr": .9, "mouth-upperlip-volume-incr": .25, "mouth-lowerlip-volume-incr": .3, "mouth-angles-up": .85, "eyebrows-angle-down": .22, "eyebrows-trans-up": 0, "eye-eyefold-down": .2},
           race=(.05, .9, .05), skin="young_caucasian_female", brow="eyebrow001", eye="brownlight", cut="morbido", part=.004, color=(.84, .56, .48), tone=(1.13, 1.38, 1.60),
           hazel=(.86, .84, .80), cloth="cream", glow=True),
}
R["8"] = {**R["7"], "end": 1.465}
R["9"] = {**R["7"], "end": 1.375}
ME = R[os.environ["CHI"]]
FACE = {**SMALL, **ME["face"]}
