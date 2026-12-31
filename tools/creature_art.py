"""Repaint the baked box UVs. Run CreatureMeshCheck first, then
python tools/creature_art.py build/p5-check/mesh-new.txt [--check]. Requires Pillow.
"""
from collections import defaultdict
from pathlib import Path
import argparse
import random
import re
import zlib

from PIL import Image, ImageColor

ROOT = Path(__file__).resolve().parents[1]
TEX = ROOT / 'src/main/resources/assets/sixty_seconds/textures/entity'
ENTITY = ROOT / 'src/main/java/net/exmo/sixty_seconds/entity'
W, H = 512, 256  # two texels per model unit

# Cloth/dorsum, skin/flank, warning paint/fin, lens/photophores.
SWATCHES = """
shambler 535843 92906d e0b040 f6e06a
runner 98372d af957b f2ebbf ffde55
brute 4f453f 956758 e08d36 ff4e24
spitter 455c46 8d9c57 dbcf48 cdff55
stalker 292c3c 687377 81aec1 70ffec
howler 8b5339 95887b f5b845 ff8e3e
bloater 624a3c 978864 cbc557 d8f35c
juggernaut 415260 91816a f4b538 ff4c29
cinderling 462b2d 874139 ff7025 ffdd56
frostling 35587a 8cb9c5 b2f2ff 6bfaff
huskbrute 735e3b b19669 dfa445 ebef77
ravenor 332943 858092 c98154 f35069
wailer 645769 b3a496 b53442 ffd9ce
burster 872d24 97625a ff9b34 ffe75a
gorehound 53342e 884441 d89d43 ff4c36
shadowmute 232536 554661 c6a997 e663ff
bonelord 552d33 886c5e eac879 ff5b3d
spinewalker 535e50 978878 b0bf79 b3ef68
ravager 71372c 887564 e3aa50 ff6d27
colossus 344c55 62686a fbc041 7efafa
necromancer 443259 829179 c99956 93ff8a
plaguebearer 766525 859456 f5c135 b2ff38
specter 22344c 52888e 70b9b4 77fff1
inferno 562126 96402c ff6220 ffd54d
frostbite 28436b 70a7c5 e0f7ff 6eefff
swarmkeeper 49303e 784956 d69b39 ffcb29
stormherald 39396c 8587ac d9b454 fff595
voidweaver 2e2046 724988 d353ac fe8dfc
apex 591c2b 814646 f9cc62 ff3738
manta_ray 16364e 326984 78cbc7 bdffff
jellyfish 5847a0 9770df 7bd9f5 f9bfff
giant_squid 89375e c96573 ff9b69 6affeb
pufferfish 9e6b23 eeb744 ffe795 71ede1
starfish b2443a ed7845 f8bc75 ffeed6
seahorse 277968 55b991 e5ae49 fff4a4
lionfish 7a2225 b74025 ffe0ab f9be46
iron_crab 364859 738790 cf5933 ffc947
nautilus 9d5137 e1bb83 ffeaaf 81f9ec
barracuda 214451 7397a1 b5d8c9 ffd144
hermit_crab 76404b b85b43 f3a268 ffe45f
urchin 392455 6c4798 b176f0 ff6688
eel 244939 5d8859 babc54 e7ff52
wraith 22384e 386c7e 8fc8bf 6dffea
lurker 292b49 614772 9b52aa 65ffe3
guardian 1d4647 508a7c b78348 ff982d
reef_shark 325569 628b95 94d2cb ffcc59
tiger_shark 474433 927d55 d9b678 ffdc71
hammerhead 273a4c 53828e 7abead 87fcec
great_white 293446 5e758d a6c5d2 e3f9ff
megalodon 291e28 594552 b04337 ff8839
kraken 77283b ba4847 f49a6a ffd34a
serpent 185053 338e81 86c869 ffd245
leviathan 243351 524e80 c35988 a2ffeb
abyss_kraken 32264c 643764 be3c88 ff9847
trench_serpent 162940 365984 4688b3 8bfff9
sunken_leviathan 193d3f 3f6d64 ac623c b3ff73
abyss_whale 152e4a 32597b 529fbd 7ffffb
tempest_eel 242848 505986 ebac42 fffa86
barnacle_titan 504135 8f7257 bb673e 91ffdb
angler_lord 2c223d 624565 a44b75 dcff64
carapace_king 691f28 b03c2b f0a43a ffe691
ghost_medusa 3b367a 7565ba 59d8e0 ffadec
abyss_maw 372034 782b48 ed5f55 f9c352
coral_colossus 284d51 507775 f5785b fbc46a
wreck_wraith 263e46 59716a d59655 4dffeb
trident_sovereign 124258 317e89 e3b359 78fff4
coconut_crab 653927 ab663a f19c54 ffe197
mud_bird 69503b 9c8057 e39428 ffb425
cinder_lizard 382f32 6a4441 ec672c ffb426
reef_scallop 994b61 dd8680 ffca97 fff3e6
frost_seal 647f9f b9d2d5 f1ffff 74c5ef
crag_ram 675950 b1a18c dac297 d48c2f
glider 583626 ad7951 f6db97 ffbd4b
rubble_beetle 36353c 655d59 e3a037 ffd34a
store_rat 634439 967363 d99483 ffca63
pipe_rat 364248 586965 da8882 b4f74c
oil_bird 24303e 4e6666 e4aa52 fb6736
watch_dog 493027 906942 c74933 fbb949
blind_ray 182945 284b72 6995c7 85fff4
red_lizard 6c252e bd4230 ffad4a ffed6d
sail_gull 77899b e0e6da f5ae3b 67c4cf
crystal_bat 453675 8164b1 69bbd7 8efffb
mud_mussel 283432 435854 96705c ead3ba
dune_hare aa7144 e3b478 f6d9ba b74624
ash_crow 20202d 414155 988477 ff744b
echo_moth 123340 216364 45c5aa 86ffef
stone_crab 445060 74899c 9dbecf 80ffff
rivet_crab 4b3a32 966245 e0ad59 fbca49
marsh_bird 254936 797549 e7b449 fff1aa
cable_gull 4a535e b5b9b0 db7628 f9ba38
filter_clam 315456 599086 eecf70 c3ffea
"""


def rgb(code):
    return ImageColor.getrgb('#' + code)


PALETTES = {k: list(map(rgb, cols)) for k, *cols in map(str.split, SWATCHES.strip().splitlines())}
INK, BONE, WHITE, BLOOD, STEEL, OXIDE = map(rgb, '141523 e5d5ae fffbea 903632 87929a a24d2e'.split())


def mix(a, b, t):
    return tuple(round(x+(y-x)*t) for x, y in zip(a, b))


def meshes(path):
    groups = defaultdict(list)
    for line in path.read_text().splitlines():
        label, *nums = line.split()
        group, key, part = label.split('/', 2)
        key = {'classic': 'leviathan', 'sea_serpent': 'serpent'}.get(key, key.lower())
        assert len(nums) == 120, label
        verts = list(zip(*[iter(map(float, nums))]*5))
        for i in range(6):
            quad = verts[i*4:i*4+4]
            u, v = zip(*[p[3:] for p in quad])
            rect = (round(min(u)*W), round(min(v)*H), round(max(u)*W), round(max(v)*H))
            assert 0 <= rect[0] <= rect[2] <= W and 0 <= rect[1] <= rect[3] <= H, label
            if rect[0] < rect[2] and rect[1] < rect[3]:
                groups[group, key].append((part, i, rect, quad))
    species = re.findall(r'(\w+)\(Type\.\w+, Body\.(\w+)\)', (ENTITY/'ShoreSpecies.java').read_text('utf8'))
    result = {}
    for (group, key), faces in groups.items():
        prefix = {'mob': 'sixty_seconds_', 'boss': 'sixty_seconds_boss_', 'titan': 'ocean_titan_',
                  'shore': 'shore_'}.get(group, 'ocean_')
        names = [s.lower() for s, b in species if b.lower() == key] if group == 'shore' else [key]
        for name in names:
            result[name] = (group, TEX/(prefix+name+'.png'), faces)
    assert set(result) == set(PALETTES), set(result) ^ set(PALETTES)
    return result


def paint(image, name, group, part, face, rect):
    u, v, end_u, end_v = rect
    w, h = end_u-u, end_v-v
    base, skin, trim, light = PALETTES[name]
    rng = random.Random(zlib.crc32(f'{name}/{part}/{face}'.encode()))
    mat = re.split(r'[_\d-]', part.split('/')[-1].lower())[0]
    land = group in ('mob', 'boss')
    shore = group == 'shore'
    metal = mix(base, STEEL, .53)
    rust = mix(base, OXIDE, .54)
    leather = mix(base, rgb('65402e'), .55)
    dark = mix(INK, base, .25)
    pale = mix(WHITE, skin, .26)
    glow = mix(light, WHITE, .52)
    land_colors = dict(skin=skin, coat=base, trousers=mix(base, INK, .23), plate=metal,
                       hide=leather, bone=BONE, boot=dark, wrap=mix(BONE, skin, .38),
                       lens=light, tar=INK, rust=rust, hazard=trim, growth=light,
                       filter=metal, glass=mix(base, light, .54), rib=BONE)
    fins = mat in ('fin','fluke','pect','pectoral','dorsal','spine','caudal','fringe','wing','tip','crest','feather')
    shell = mat in ('plate','carapace','shell','crown','barnacle','whorl','base','lid','claw','pincer','ridge')
    arm = mat in ('tentacle','arm','seg') and name in ('kraken','abyss_kraken','leviathan','giant_squid','jellyfish','ghost_medusa','nautilus')
    color = land_colors[mat] if land else skin
    if not land:
        if mat in ('fang','teeth','rib','horn','barb','spike','whisker'): color = mix(BONE, trim, .21)
        if mat in ('glow','lamp','pearl','rune','hover','detail') or 'bulb' in part: color = light
        if mat in ('beak','foot','collar','coral','trident','suck'): color = trim
        if mat in ('jaw','belly','muzzle'): color = pale
        if mat in ('jaw','maw','lower') and name in ('abyss_maw','angler_lord','lurker','sunken_leviathan'): color = mix(BLOOD, skin, .5)
        if mat in ('pupil','nose','gill','mouth','throat'): color = INK
        if mat in ('ear','leg','hood','sail','cloak','rag','chain'): color = base
    pen = image.load()
    for y in range(h):
        fy = (y+.5)/h
        for x in range(w):
            fx = (x+.5)/w
            edge = min(x, y, w-x-1, h-y-1)
            n = rng.random()
            c = color
            shade = (1.07, .77, .91, 1, .94, .88)[face] - .15*(fy-.5)
            if land:
                if mat in ('plate','rust','boot','filter'):
                    # Rolled edges, soot at the joins, chipped primer and corner bolts.
                    if edge == 0: c = STEEL if (y == 0 or x == 0) and n > .24 else dark
                    elif edge == 1: c = mix(c, INK, .48)
                    elif (x+y//2)%13 < 2: shade += .13
                    if mat == 'filter' and edge > 0: c = dark if x%3 else STEEL
                    if min(w,h) >= 7 and x in (2,w-3) and y in (2,h-3): c = BONE
                    if n < (.2 if mat == 'rust' else .055): c = OXIDE
                    if mat == 'boot' and y >= h-2: c = INK
                elif mat in ('coat','trousers','hide','wrap'):
                    seam = (y+x//3)%5 if mat == 'wrap' else x%12
                    if seam == 0 or y == h-2: shade -= .24
                    if seam == 1 and y%3: shade += .19
                    if edge == 0: shade -= .13
                    if y > h-2-rng.randrange(3) and n < .46: c = leather
                    if mat == 'wrap' and (x*3+y)%11 == 1: c = mix(c, BLOOD, .55)
                    if mat == 'coat' and w >= 12 and face == 5 and 2 <= y < 6 and abs(x-w//2) == y-2: c = trim
                elif mat == 'hazard':
                    c = trim if (x+y)//3%2 else dark
                    if n < .08: c = OXIDE
                elif mat == 'skin':
                    if (x+y//2)%11 in (1,2) and y%9 < 5: c = mix(c, BLOOD, .54)
                    if n < .09: c = mix(c, dark, .55)
                    if '/head/' in part and (y < 2 or y > h-3): shade -= .2
                elif mat in ('bone','rib'):
                    if x%5 == 1: shade -= .21
                    if fy > .75: c = mix(c, rust, .42)
                elif mat in ('lens','glass','growth'):
                    shade = 1.07
                    if mat == 'lens': c = WHITE if x == 0 and y == 0 else light
                    elif mat == 'glass': c = glow if (x+y//3)%5 == 0 else mix(base, light, .7 if x < w//2 else .42)
                    else:
                        c = glow if (x+y//2)%5 == 0 else light
                        if edge == 0: c = mix(light, BLOOD, .56)
                        if n < .13: c = mix(c, dark, .52)
            elif mat == 'eye' and 'stalk' not in part:
                dx, dy = abs(fx-.5), abs(fy-.5)
                c = light if dx+dy < .68 else dark
                if dx <= .16 and dy <= .36 or shore: c = INK
                if x == (w-1)//3 and y == (h-1)//3: c = WHITE
                if name == 'blind_ray': c = base
                shade = 1.1
            elif mat in ('mouth','gill','teeth','suck','glow','lamp','pearl') or 'bulb' in part:
                if mat == 'mouth' and y == h-1: c = BLOOD
                if mat == 'gill' and x == 0: c = mix(base, BLOOD, .38)
                if mat == 'teeth' and (x//2)%2 and fy < .65: c = BLOOD
                if mat == 'suck': c = dark if 0 < x < w-1 and y%4 in (1,2) else trim
                if color == light: c = glow if edge > 0 else light
            elif fins:
                # Branching fin rays, dark tips and a contrasting leading edge.
                c = mix(base, trim, .28 if group == 'shark' else .63)
                if (x + (y//3 if x < w//2 else -y//3))%4 == 0: c = base
                if edge == 0: c = trim if y == 0 or x == 0 else base
                if name in ('echo_moth','crystal_bat','blind_ray','manta_ray') and (x+y*3)%13 == 2: c = light
                if name == 'lionfish' and (x+y)//4%2: c = base
            elif shell:
                c = mix(skin, trim, .34)
                if edge == 0: c = base
                if edge == 1: c = trim
                if mat in ('lid','shell','whorl','ridge','barnacle'):
                    if int(((x-w/2)**2+(y-h/2)**2)**.5)%4 == 1: shade -= .24
                elif (x+y//2)%9 == 0: shade += .14
                if name in ('iron_crab','rivet_crab','guardian','sunken_leviathan'):
                    if edge > 1 and n < .18: c = OXIDE
                    if x in (2,w-3) and y in (2,h-3): c = BONE
            elif arm:
                c = base if edge == 0 else skin
                if y%6 in (0,1): c = trim
                if x%4 == 2 and y%6 in (3,4): c = light
            elif mat in ('body','torso','head','skull','snout','back','hammer','peduncle','seg','tail','bell','dome','mantle','core','upper'):
                # Countershading, broken lateral line and staggered scale rows.
                level = 0 if face == 0 else 1 if face == 1 else fy
                if level < .27: c = base
                elif level > .74+(x//3%3)*.035: c = mix(skin, pale, .79 if group == 'shark' else .43)
                if not shore and level < .78:
                    if (x+y//3*2)%5 in (0,1) and y%3 == 0: shade -= .13
                    if y == h//2 and x%5 < 3 and face in (2,4): c = trim
                if name in ('tiger_shark','lionfish','barracuda','red_lizard','cinder_lizard'):
                    if (x+y//3)%7 < 3 and level < .74: c = trim if name == 'lionfish' else mix(INK,base,.46)
                elif name in ('jellyfish','ghost_medusa','tempest_eel','wraith','wreck_wraith','trench_serpent'):
                    if (x+abs(y%8-4)//2)%8 == 0: c = light if y%5 else trim
                elif name in ('megalodon','great_white'):
                    if 2 < y < h-2 and (x+y//2)%19 in (3,6): c = BLOOD if name == 'megalodon' else pale
                elif name in ('manta_ray','pufferfish','starfish','frost_seal','blind_ray'):
                    if (x+3*(y//5))%7 < 2 and y%5 < 2: c = trim
                elif shore:
                    if mat == 'head' and y in (2,3): c = base
                    if (x+y//2)%5 == 0: shade -= .12
                elif n < .034: c = trim
            shade += rng.choice((-.085, -.045, 0, 0, 0, .045, .085))
            pen[u+x,v+y] = tuple(max(0,min(255,round(channel*shade))) for channel in c) + (255,)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mesh', type=Path)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    data = meshes(args.mesh)
    for name, (group, path, faces) in sorted(data.items()):
        image = Image.new('RGBA', (W,H))
        for part, face, rect, _ in faces:
            if image.crop(rect).getbbox():
                raise ValueError(f'Overlapping UVs: {name}/{part} {rect}')
            paint(image, name, group, part, face, rect)
        if args.check:
            with Image.open(path) as existing:
                assert image.size == existing.size and image.tobytes() == existing.convert('RGBA').tobytes(), path
        else:
            image.save(path)
    print(f'{len(data)} atlases, {sum(len(row[2]) for row in data.values())} textured faces')


if __name__ == '__main__':
    main()

