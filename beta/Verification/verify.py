"""Check archived outcomes without starting Android or opening a socket."""
from pathlib import Path
import xml.etree.ElementTree as ET
import csv, hashlib, zipfile
p=Path(__file__).resolve().parents[1]
b=p/'Evidence'
r=b/'independent'
def require(ok,item):
    if not ok: raise SystemExit('Check failed: '+str(item))
def sha(f):return hashlib.sha256(f.read_bytes()).hexdigest()
def tests(where,pattern='TEST-*.xml'):
    cases={}
    for f in sorted(where.glob(pattern)):
        for c in ET.parse(f).getroot().findall('testcase'):
            require(c.find('skipped') is None,c.get('name'))
            k=(c.get('classname'),c.get('name'))
            require(k not in cases,k)
            cases[k]=c.find('failure') is None and c.find('error') is None
    return cases
def verify(where,n,fails=0,pattern='TEST-*.xml'):
    results=tests(where,pattern)
    require((len(results),sum(not v for v in results.values()))==(n,fails),where)
    print(where.relative_to(p),pattern,n,'checks,',fails,'expected adverse results')
    return results
for name,count in [('b1-checkpoint',0),('b2-checkpoint',4),('34f8b8a',0)]:
    results=verify(r/name,12,count,'*ReleaseSafetyTest.xml')
    require(all('Earlier' in k[1] for k,v in results.items() if not v),name)
    log=(r/name/'TEST-dev.apexrelay.WireReleaseTest.xml').read_text()
    early='fullGas=30 zeroGas=0' if count else 'fullGas=0 zeroGas=30'
    require('UP offset=-1ms, signed input seq 12-41 '+early in log,name)
    require('UP offset=+1ms, signed input seq 12-41 fullGas=0 zeroGas=30' in log,name)
for name,fails in [('b2-checkpoint',0),('original-boundary-on-34f8b8a',6)]:
    result=verify(r/name,20,fails,'*BoundaryTest.xml')
    require(all(k[1].split('[')[0] in ('indexTieAndChronology','oldTimeFinalUp','canceledPointerConsumesWheel') for k,v in result.items() if not v),name)
    s=(r/name/'TEST-dev.apexrelay.BoundaryTest.xml').read_text()
    require(s.count('wireGas='+('0' if fails else '65535')+' brake=0.000 armed=true')==4,name)
red=verify(b/'red',23,14)
verify(b/'focused',23)
verify(b/'expanded',24)
verify(b/'clock',44)
verify(b/'legacy',4)
for d in ('full','clean-rebuild'):
    passing=verify(b/d/'junit',175)
    require(red.keys()<=passing.keys(),d)
    log=(b/d/'junit/TEST-dev.apexrelay.WireReleaseTest.xml').read_text()
    require(log.count('fullGas=0 zeroGas=30')==2,d)
    require('0 errors, 13 warnings' in (b/d/'lint-results-debug.txt').read_text(),d)
require((b/'matrix/expiry.log').read_text().count('12 neutral authenticated AR1 frames')==2,'socket expiry')
require((b/'matrix/go.log').read_text().count('--- PASS:')==15,'Go')
for name in ('steps.txt','steering.csv','dynamic.csv','noise.csv','mixer.csv','gestures.csv'):
    require(sha(b/'matrix'/name) in (b/'matrix/check.log').read_text(),name)
for variant in ('effects','Full','Dash','Left','Right'):
    for data in ('trials.csv','packets.csv','frames.csv','api.csv'):
        require(sha(b/'haptics'/variant/data)==sha(b/'haptics/B1'/data),variant)
for kind,image in [('fresh','touch'),('expired','touch-expired')]:
    require(sha(b/'clock'/('b2-checkpoint-'+kind+'.png'))==sha(b/'full/screens'/(image+'.png')),kind)
require(sha(p/'Rollback/ApexRelay-B2-Checkpoint.apk')=='be32d8d2de5240430f52707ef3729820535915f19f0d62821cf94a8b0274f746','B2 hash')
require(sha(p/'ApexRelay-B2.1-Checkpoint.apk') in (b/'signature.txt').read_text(),'B2.1 hash')
with zipfile.ZipFile(p/'Source/ApexRelay-B2.1-Source.zip') as z:
    require(z.testzip() is None,'source ZIP')
    require(z.read('android/app/src/test/java/dev/apexrelay/ReleaseSafetyTest.java')==(p/'Review/Original/ReleaseSafetyTest.java').read_bytes(),'original 12-case test')
with (p/'ApexRelay-B2.1-Register.csv').open(encoding='utf-8-sig') as f:
    rows=list(csv.DictReader(f))
    require(len(rows)==len({r['ID'] for r in rows})==62,'register')
print('Evidence checks passed. This script verifies stored records and does not repeat device tests.')
