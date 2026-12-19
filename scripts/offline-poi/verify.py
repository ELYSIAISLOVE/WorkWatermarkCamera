#!/usr/bin/env python3
"""Validate the exact static directory or URL before building a public APK."""
import gzip
import hashlib
import io
import pathlib
import re
import sys
import urllib.request

source=sys.argv[1].rstrip('/')
if source.startswith('https://'):
    class NoRedirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self,*args,**kw): return None
    opener=urllib.request.build_opener(NoRedirect)
    def fetch(name,n):
        with opener.open(source+'/'+name,timeout=10) as src:
            data=src.read(n+1)
        if len(data)>n:
            raise ValueError(name+' exceeds size cap')
        return data
else:
    def fetch(name,n):
        with (pathlib.Path(source)/name).open('rb') as src:
            data=src.read(n+1)
        if len(data)>n:
            raise ValueError(name+' exceeds size cap')
        return data
version,*entries=fetch('index.tsv',2*1024**2).decode().splitlines()
assert version=='WMC_POI_INDEX_V1'
assert entries,'empty index'
seen=set()
total=0
for e in entries:
    key,n,h=e.split('\t')
    if key in seen or not re.fullmatch(r'-?[0-9]{1,4}_-?[0-9]{1,4}',key):
        raise ValueError('bad cell: '+key)
    seen.add(key)
    n=int(n)
    if not 1<=n<=4*1024**2:
        raise ValueError('oversized cell: '+key)
    suffix='.poi' if not source.startswith('https://') and (pathlib.Path(source)/(key+'.poi')).is_file() else '.tsv.gz'
    blob=fetch(key+suffix,n)
    assert len(blob)==n and hashlib.sha256(blob).hexdigest()==h, 'failed hash '+key
    with gzip.GzipFile(fileobj=io.BytesIO(blob)) as f:
        raw=f.read(8*1024**2+1)
    assert len(raw)<=8*1024**2
    tag,*rows=raw.decode().splitlines()
    assert tag=='WMC_POI_V1\t'+key and len(rows)<=20_000
    y,x=map(int,key.split('_'))
    for row in rows:
        lat,lon,name=row.split('\t')
        assert y/10-.00401<=float(lat)<=(y+1)/10+.00401
        assert x/10-.00401<=float(lon)<=(x+1)/10+.00401
        assert name.strip()
    total+=len(rows)
assert b'OpenStreetMap' in fetch('ATTRIBUTION.txt',32768)
print(len(seen),'cells; ',total,'rows including edge overlap; all checks passed')
