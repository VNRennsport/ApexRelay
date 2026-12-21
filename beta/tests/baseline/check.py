"""Run from any directory with a JDK 21, Go and Python 3. Outputs go outside the source tree."""
import csv, gzip, hashlib, json, os, subprocess, sys, tempfile
from pathlib import Path

here=Path(__file__).resolve().parent
root=here.parents[1]
src=root/'android/app/src/main/java/dev/apexrelay'
out=Path(sys.argv[1]).resolve()
out.mkdir(parents=True,exist_ok=True)
def run(args,**kwargs):
    return subprocess.run(args,check=True,text=True,**kwargs)

with tempfile.TemporaryDirectory() as d:
    run(['javac','-d',d,src/'Drive.java',src/'SwipeControls.java',here/'Gestures.java',here/'Dynamic.java',here/'Traces.java'])
    for name in ['Traces','Dynamic','Gestures']:
        lines=run(['java','-Duser.language=en','-Duser.country=US','-cp',d,'dev.apexrelay.'+name],
                  cwd=out,stdout=subprocess.PIPE).stdout
        if name=='Traces': (out/'steps.txt').write_text(lines)
    path=Path(d)/'overlay.json'
    path.write_text(json.dumps({'Replace':{str(root/'bridge/baseline_force_test.go'):str(here/'force_test.go')}}))
    res=run(['go','test','-overlay',path,'-count=1','-v','-run','^TestForces$','.'],
            cwd=root/'bridge',stdout=subprocess.PIPE)
    (out/'forces.log').write_text(res.stdout)
    (out/'mixer.csv').write_text('trace,time_ms,peak_byte\n'+''.join(
        x[4:]+'\n' for x in res.stdout.splitlines() if x.startswith('mix,')))
for f in ['steps.txt','steering.csv','mixer.csv','dynamic.csv','noise.csv','gestures.csv']:
    data=(out/f).read_text().encode()
    ref=gzip.decompress((here/(f+'.gz')).read_bytes()) if f=='dynamic.csv' else (here/f).read_bytes()
    if data!=ref:
        raise AssertionError(f+' drift')
    print(f,len(data.splitlines())-(f!='steps.txt'),'rows match',hashlib.sha256(data).hexdigest())
