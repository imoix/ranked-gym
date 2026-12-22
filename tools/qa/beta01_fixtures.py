#!/usr/bin/env python3
"""Offline Room schema/fixture evidence; this does NOT execute Android/Room migrations."""
import argparse, hashlib, json, pathlib, sqlite3, sys, tempfile

STAMP=1730721600000
ROWS={
    'Session':dict(id='qa-b01-session',title='QA Pull',started=STAMP,ended=STAMP+90000,note='QA заметка'),
    'Effort':dict(id='qa-b01-set',session='qa-b01-session',name='Bench press',muscle='CHEST',kg=67.5,reps=8,rir=2,warmup=0,recorded=STAMP+30000,note='QA set',kind='WORK',movementId='rg001'),
    'Entry':dict(id='qa-b01-food',day='2024-11-04',name='QA meal',kcal=250,protein=10.5,fat=5.25,carbs=28.0,water=200,stamped=STAMP),
    'LocalSnapshot':dict(slot='rollback',content=bytes([17,31,93])),
}
def q(s): return '"'+s.replace('"','""')+'"'
def run(schemas,out):
    out.mkdir(exist_ok=False,parents=True)
    files=sorted(schemas.glob('[0-9]*.json'),key=lambda p:int(p.stem))
    if not files or [int(f.stem) for f in files]!=list(range(1,int(files[-1].stem)+1)): raise ValueError('Missing numbered schema')
    result=[]
    for f in files:
        data=json.loads(f.read_bytes())['database']; v=int(f.stem)
        if v!=data['version']: raise ValueError(f.name)
        fx=out/('room-%02d.sqlite'%v)
        db=sqlite3.connect(fx)
        try:
            db.execute('PRAGMA foreign_keys=ON')
            for e in data['entities']:
                sql=lambda s:s.replace('${TABLE_NAME}',e['tableName'])
                db.execute(sql(e['createSql']))
                for i in e.get('indices',[]): db.execute(sql(i['createSql']))
            for view in data.get('views',[]): db.execute(view['createSql'].replace('${VIEW_NAME}',view['viewName']))
            for query in data['setupQueries']: db.execute(query)
            db.execute('PRAGMA user_version=%d'%v)
            counts={}
            for e in data['entities']:
                t=e['tableName']
                if t not in ROWS: continue
                cols={fld['columnName'] for fld in e['fields']}; d={k:x for k,x in ROWS[t].items() if k in cols}
                quoted=','.join(map(q,d)); marks=','.join('?' for _ in d)
                db.execute('INSERT INTO '+q(t)+' ('+quoted+') VALUES ('+marks+')',tuple(d.values()))
                actual=db.execute('SELECT '+quoted+' FROM '+q(t)).fetchall()
                if actual!=[tuple(d.values())]:raise ValueError('Fixture data mismatch '+t)
                counts[t]=len(actual)
            if list(db.execute('PRAGMA foreign_key_check')) or db.execute('PRAGMA integrity_check').fetchone()!=('ok',): raise ValueError('Invalid fixture '+f.name)
            db.commit()
        finally:db.close()
        result.append(dict(version=v,identity=data['identityHash'],schema_sha256=hashlib.sha256(f.read_bytes()).hexdigest(),fixture_sha256=hashlib.sha256(fx.read_bytes()).hexdigest(),tables=len(data['entities']),seeded=counts))
    return result
def main():
    p=argparse.ArgumentParser();p.add_argument('--schemas',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
    with tempfile.TemporaryDirectory() as scratch:
        second=run(a.schemas,pathlib.Path(scratch)/'independent')
        first=run(a.schemas,a.out)
    if first!=second: raise RuntimeError('Independent clean fixture builds differ')
    evidence=dict(scope='HOST FIXTURE CONSTRUCTION ONLY, not an Android migration or APK install',sqlite=sqlite3.sqlite_version,python=sys.version.split()[0],profiles=2,schemas=first)
    (a.out/'manifest.json').write_text(json.dumps(evidence,ensure_ascii=False,indent=2),encoding='utf-8')
    print('OK: two identical synthetic fixture sets, Room 1..%d; no Android/device claims.'%len(first))
if __name__=='__main__':main()
