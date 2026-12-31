"""Orthographic contact sheets from the actual mesh and texture files (Pillow)."""
from math import sin, cos, radians, ceil
from pathlib import Path
import argparse
from PIL import Image, ImageDraw, ImageFont
from creature_art import meshes, W, H


def tile(path, faces, size, angle, tilt):
    image = Image.new('RGB', (size, size), '#263441')
    depth = [float('inf')]*(size*size)
    ca, sa, ct, st = cos(angle), sin(angle), cos(tilt), sin(tilt)

    def project(x,y,z,u,v):
        z1 = z*ca-x*sa
        return x*ca+z*sa, y*ct-z1*st, y*st+z1*ct, u*W, v*H

    polygons = [[project(*p) for p in q] for _,_,_,q in faces]
    xs,ys,*_ = zip(*(p for q in polygons for p in q))
    scale = (size-16)/max(max(xs)-min(xs), max(ys)-min(ys))
    tx = (size-scale*(max(xs)+min(xs)))/2
    ty = (size-scale*(max(ys)+min(ys)))/2
    out = image.load()
    texture = Image.open(path).convert('RGB')
    tex = texture.load()
    for quad in polygons:
        q = [(x*scale+tx,y*scale+ty,z,u,v) for x,y,z,u,v in quad]
        x0,y0,z0,u0,v0 = q[0]
        dx,dy,dz,du,dv = (a-b for a,b in zip(q[1],q[0]))
        ex,ey,ez,eu,ev = (a-b for a,b in zip(q[3],q[0]))
        det = dx*ey-ex*dy
        if abs(det)<.001:
            continue
        nx, ny = (dy*ez-ey*dz)*scale/det, (ex*dz-dx*ez)*scale/det
        light = .70+.47*max(0,(nx*.42+ny*.72+.55)/(1+nx*nx+ny*ny)**.5)
        xx, yy, *_ = zip(*q)
        for y in range(int(min(yy)),ceil(max(yy))):
            for x in range(int(min(xx)),ceil(max(xx))):
                a = ((x+.5-x0)*ey-(y+.5-y0)*ex)/det
                b = ((y+.5-y0)*dx-(x+.5-x0)*dy)/det
                if 0<=a<1 and 0<=b<1:
                    z = z0+a*dz+b*ez
                    if depth[y*size+x] > z:
                        depth[y*size+x] = z
                        color = tex[min(W-1,int(u0+a*du+b*eu)),min(H-1,int(v0+a*dv+b*ev))]
                        out[x,y] = tuple(min(255,int(c*light)) for c in color)
    return image


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mesh', type=Path)
    parser.add_argument('--angle', type=float, default=32)
    parser.add_argument('--size', type=int, default=192)
    parser.add_argument('--output', type=Path, default=Path('build/creature-previews'))
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    data = meshes(args.mesh)
    size = args.size
    for title, groups in [('wasteland', ['boss','mob']),('ocean', ['shark','fauna','floor','titan','sea']),('shore',['shore'])]:
        names = [k for group in groups for k in sorted(data) if data[k][0]==group]
        cols = 6 if title=='wasteland' else 5 if title=='shore' else 7
        sheet = Image.new('RGB', ((size+4)*cols,(size+24)*ceil(len(names)/cols)), '#14202b')
        draw = ImageDraw.Draw(sheet)
        for i,k in enumerate(names):
            group, path, faces = data[k]
            x,y = i%cols*(size+4), i//cols*(size+24)
            tilt = 12 if title=='wasteland' else 23 if k not in ('starfish','manta_ray','blind_ray') else 44
            sheet.paste(tile(path,faces,size,radians(args.angle),radians(tilt)),(x,y))
            draw.text((x+size//2,y+size+10), k.replace('_',' ').upper(), anchor='mm',fill='#c2dfed',font=ImageFont.load_default(size=12))
        sheet.save(args.output/f'{title}-{args.angle:g}.png')

