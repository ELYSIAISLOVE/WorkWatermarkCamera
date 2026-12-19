#!/usr/bin/env python3
"""Build self-contained WGS84 0.1-degree shop sheets from public OSM PBF extracts.
Install pyosmium (pip install osmium). Run on a trusted machine, not on Android.
"""
import argparse, collections, gzip, hashlib, math, pathlib
import osmium

p=argparse.ArgumentParser()
p.add_argument('pbf', type=pathlib.Path)
p.add_argument('out', type=pathlib.Path)
p.add_argument('--bbox', type=float, nargs=4, required=True, metavar=('W','S','E','N'))
p.add_argument('--android-assets', action='store_true', help='Use .poi to prevent aapt2 from unpacking .gz assets')
p.add_argument('--source', required=True, help='Source extract URL for attribution')
p.add_argument('--build', required=True, help='Snapshot label, e.g. YYYY-MM-DD')
a=p.parse_args()
west,south,east,north=a.bbox
# Local grid with 300+ m padding for boundary disambiguation at Guangdong latitude.
pad=.004
cells=collections.defaultdict(set)
food={'restaurant','cafe','fast_food','ice_cream','food_court','bar','pub'}
def point(lat,lon,tags):
    if not (south-pad<=lat<=north+pad and west-pad<=lon<=east+pad):
        return
    shop=tags.get('shop')
    if (not shop or shop in ('no','vacant','yes')) and tags.get('amenity') not in food:
        return
    if tags.get('disused')=='yes' or tags.get('abandoned')=='yes':
        return
    name=tags.get('name:zh-Hans') or tags.get('name:zh') or tags.get('name')
    if not name:
        return
    name=' '.join(''.join(c for c in name if c.isprintable()).split())[:80]
    if not name:
        return
    rec=(f'{lat:.6f}', f'{lon:.6f}', name)
    for y in range(math.floor((lat-pad)*10),math.floor((lat+pad)*10)+1):
        for x in range(math.floor((lon-pad)*10),math.floor((lon+pad)*10)+1):
            if math.floor(south*10)<=y<math.ceil(north*10) and math.floor(west*10)<=x<math.ceil(east*10):
                cells[(y,x)].add(rec)

class H(osmium.SimpleHandler):
    def node(self,n):
        if n.location.valid():
            point(n.location.lat,n.location.lon,n.tags)
    def way(self,w):
        # Only closed outlines and use their bounding-box center. Huge footprints
        # are not viable shop-level centroids, so skip them.
        if not w.is_closed() or not (w.tags.get('shop') or w.tags.get('amenity') in food):
            return
        pts=[(n.lat,n.lon) for n in w.nodes if n.location.valid()]
        if len(pts)!=len(w.nodes) or not pts:
            return
        ys,xs=zip(*pts)
        if max(ys)-min(ys)>.001 or max(xs)-min(xs)>.001:
            return
        point((min(ys)+max(ys))/2,(min(xs)+max(xs))/2,w.tags)

H().apply_file(str(a.pbf),locations=True,idx='flex_mem')
a.out.mkdir(parents=True,exist_ok=True)
idx=[]
for (y,x),rows in sorted(cells.items()):
    key=f'{y}_{x}'
    body=(f'WMC_POI_V1\t{key}\n'+'\n'.join('\t'.join(r) for r in sorted(rows))+'\n').encode()
    gz=gzip.compress(body,compresslevel=9,mtime=0)
    if len(rows)>20000 or len(gz)>4194304:
        raise SystemExit(f'cell too large: {key}')
    suffix='.poi' if a.android_assets else '.tsv.gz'
    (a.out/f'{key}{suffix}').write_bytes(gz)
    idx.append(f'{key}\t{len(gz)}\t{hashlib.sha256(gz).hexdigest()}')
(a.out/'index.tsv').write_text('WMC_POI_INDEX_V1\n'+'\n'.join(idx)+'\n')
(a.out/'ATTRIBUTION.txt').write_text(f'© OpenStreetMap contributors\nhttps://www.openstreetmap.org/copyright\nODbL 1.0\nhttps://opendatacommons.org/licenses/odbl/1-0/\nSource: {a.source}\nSnapshot: {a.build}\nCoverage bounds W S E N: {a.bbox}\nGenerated WGS84 subset of named shops and food venues; not a complete directory.\n',encoding='utf-8')
print(f'{len(cells)} cells; {sum(map(len,cells.values()))} rows including overlaps')
